package com.gymnote.app.training

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.util.LruCache
import java.io.ByteArrayOutputStream
import java.io.IOException
import kotlin.math.roundToInt

/**
 * GIF 이미지 블록은 Android 디코더에 맡기고, 논리 화면의 투명도와 disposal은 직접 합성한다.
 * 표시용 알파는 합성 상태와 분리해 다음 프레임에 잘못 누적되지 않게 한다.
 */
internal class WorkoutGifFrames private constructor(
    val width: Int,
    val height: Int,
    private val source: ByteArray,
    private val frames: List<ImageBlock>,
    private val background: Int,
    private val loopBackground: Int,
    val playCount: Int?,
) {
    private data class Control(val disposal: Int = 0, val delayMs: Int = 100, val transparentIndex: Int = -1)
    private class ImageBlock(
        val left: Int, val top: Int, val width: Int, val height: Int, val interlaced: Boolean,
        val colors: ByteArray, val dataStart: Int, val dataEnd: Int, val control: Control,
    )

    private val endTimes = LongArray(frames.size)
    private val canvas = IntArray(width * height) { loopBackground }
    private val previous = IntArray(canvas.size)
    private val display = IntArray(canvas.size)
    private val patch = IntArray(canvas.size)
    private val visited = BooleanArray(canvas.size)
    private val queue = IntArray(canvas.size)
    private var composed = -1
    private val cache = object : LruCache<Int, Bitmap>(12 * 1024 * 1024) {
        override fun sizeOf(key: Int, value: Bitmap): Int = value.allocationByteCount
    }

    init {
        var end = 0L
        for (index in frames.indices) {
            end += frames[index].control.delayMs
            endTimes[index] = end
        }
    }

    val durationMs: Long get() = endTimes.last()
    val count: Int get() = frames.size

    fun indexAt(elapsed: Long): Int {
        val result = endTimes.binarySearch(elapsed)
        return if (result >= 0) (result + 1).coerceAtMost(frames.lastIndex) else -result - 1
    }

    fun remaining(index: Int, elapsed: Long): Long = (endTimes[index] - elapsed).coerceAtLeast(1L)

    @Synchronized
    fun bitmap(index: Int): Bitmap {
        cache.get(index)?.let { return it }
        if (index < composed) {
            canvas.fill(loopBackground)
            composed = -1
        }
        while (composed < index) {
            if (composed >= 0) dispose(frames[composed])
            val next = frames[composed + 1]
            if (next.control.disposal == 3) canvas.copyInto(previous)
            draw(next)
            composed++
        }
        canvas.copyInto(display)
        removeBackdrop()
        return Bitmap.createBitmap(display, width, height, Bitmap.Config.ARGB_8888).also { cache.put(index, it) }
    }

    private fun dispose(frame: ImageBlock) {
        when (frame.control.disposal) {
            2 -> {
                val clear = if (frame.control.transparentIndex >= 0) Color.TRANSPARENT else background
                for (y in frame.top until frame.top + frame.height) {
                    val start = y * width + frame.left
                    canvas.fill(clear, start, start + frame.width)
                }
            }
            3 -> previous.copyInto(canvas)
        }
    }

    private fun draw(frame: ImageBlock) {
        // 독립 이미지 블록으로 디코드해 플랫폼이 이전 프레임의 불투명 배경을 복원하지 않게 한다.
        val bytes = ByteArrayOutputStream(frame.colors.size + frame.dataEnd - frame.dataStart + 34).apply {
            write(byteArrayOf(71, 73, 70, 56, 57, 97)) // GIF89a
            word(frame.width)
            word(frame.height)
            val colorBits = Integer.numberOfTrailingZeros(frame.colors.size / 3) - 1
            write(0xF0 or colorBits)
            write(frame.control.transparentIndex.coerceAtLeast(0))
            write(0)
            write(frame.colors)
            if (frame.control.transparentIndex >= 0) {
                write(byteArrayOf(0x21, 0xF9.toByte(), 4, 1, 0, 0, frame.control.transparentIndex.toByte(), 0))
            }
            write(0x2C)
            word(0)
            word(0)
            word(frame.width)
            word(frame.height)
            write(if (frame.interlaced) 0x40 else 0)
            write(source, frame.dataStart, frame.dataEnd - frame.dataStart)
            write(0x3B)
        }.toByteArray()
        val bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
            ?: throw IOException("Unable to decode GIF image block")
        try {
            bitmap.getPixels(patch, 0, frame.width, 0, 0, frame.width, frame.height)
        } finally {
            bitmap.recycle()
        }
        for (y in 0 until frame.height) {
            val input = y * frame.width
            val output = (frame.top + y) * width + frame.left
            for (x in 0 until frame.width) {
                val ink = patch[input + x]
                if (Color.alpha(ink) != 0) canvas[output + x] = ink
            }
        }
    }

    private fun removeBackdrop() {
        val d = WorkoutDesign
        visited.fill(false)
        var head = 0
        var tail = 0
        fun enqueue(index: Int) {
            if (visited[index]) return
            visited[index] = true
            val ink = display[index]
            val alpha = Color.alpha(ink)
            if (alpha == 0 || !isBackdrop(ink)) return
            val light = minOf(Color.red(ink), Color.green(ink), Color.blue(ink))
            val opacity = ((d.backdropSolid - light).toFloat() /
                (d.backdropSolid - d.backdropMin).coerceAtLeast(1)).coerceIn(0f, 1f)
            display[index] = (ink and 0x00FFFFFF) or ((alpha * opacity).roundToInt() shl 24)
            queue[tail++] = index
        }
        for (x in 0 until width) {
            enqueue(x)
            enqueue((height - 1) * width + x)
        }
        for (y in 0 until height) {
            enqueue(y * width)
            enqueue(y * width + width - 1)
        }
        while (head < tail) {
            val index = queue[head++]
            if (index % width > 0) enqueue(index - 1)
            if (index % width + 1 < width) enqueue(index + 1)
            if (index >= width) enqueue(index - width)
            if (index + width < canvas.size) enqueue(index + width)
        }
    }

    companion object {
        fun read(source: ByteArray, customSize: Boolean = false): WorkoutGifFrames {
            val reader = GifReader(source)
            val version = reader.bytes(6).decodeToString()
            require(version == "GIF87a" || version == "GIF89a")
            val width = reader.word()
            val height = reader.word()
            // ZIP 가져오기 단계에서 검증한 원본 논리 화면을 그대로 사용한다.
            require(if (customSize) width in 1..1024 && height in 1..1024 && width * height <= 512 * 512
                else width == 180 && height == 180)
            val flags = reader.byte()
            val backgroundIndex = reader.byte()
            reader.byte()
            val globalColors = if (flags and 0x80 != 0) reader.palette(flags) else null
            val frames = mutableListOf<ImageBlock>()
            var control = Control()
            var playCount: Int? = 1
            scan@ while (reader.hasRemaining) {
                when (reader.byte()) {
                    0x3B -> break@scan
                    0x21 -> {
                        val label = reader.byte()
                        if (label == 0xF9) {
                            require(reader.byte() == 4)
                            val data = reader.byte()
                            val delay = reader.word()
                            val transparent = reader.byte()
                            require(reader.byte() == 0)
                            control = Control((data shr 2) and 7,
                                if (delay == 0) 100 else delay * 10,
                                if (data and 1 != 0) transparent else -1)
                        } else if (label == 0xFF) {
                            val size = reader.byte()
                            val application = reader.bytes(size).decodeToString()
                            if (application == "NETSCAPE2.0" || application == "ANIMEXTS1.0") {
                                val length = reader.byte()
                                if (length == 0) continue@scan
                                val loop = reader.bytes(length)
                                if (length == 3 && loop[0].toInt() == 1) {
                                    val repetitions = (loop[1].toInt() and 255) or ((loop[2].toInt() and 255) shl 8)
                                    playCount = if (repetitions == 0) null else repetitions + 1
                                }
                            }
                            reader.skipBlocks()
                        } else {
                            reader.skipBlocks()
                            if (label == 0x01) control = Control()
                        }
                    }
                    0x2C -> {
                        val left = reader.word()
                        val top = reader.word()
                        val w = reader.word()
                        val h = reader.word()
                        require(w > 0 && h > 0 && left + w <= width && top + h <= height)
                        val layout = reader.byte()
                        val colors = if (layout and 0x80 != 0) reader.palette(layout) else requireNotNull(globalColors)
                        val start = reader.position
                        reader.byte() // LZW minimum code size
                        reader.skipBlocks()
                        frames += ImageBlock(left, top, w, h, layout and 0x40 != 0,
                            colors, start, reader.position, control)
                        control = Control()
                    }
                    else -> throw IOException("Invalid GIF block")
                }
            }
            require(frames.isNotEmpty())
            val offset = backgroundIndex * 3
            val logicalBackground = if (globalColors != null && offset + 2 < globalColors.size) {
                Color.rgb(globalColors[offset].toInt() and 255,
                    globalColors[offset + 1].toInt() and 255, globalColors[offset + 2].toInt() and 255)
            } else Color.TRANSPARENT
            val background = if (isBackdrop(logicalBackground)) Color.TRANSPARENT
                else logicalBackground
            val initial = if (frames.first().control.transparentIndex >= 0) Color.TRANSPARENT else background
            return WorkoutGifFrames(width, height, source, frames, background, initial, playCount)
        }
    }
}

private fun isBackdrop(color: Int): Boolean {
    val red = Color.red(color)
    val green = Color.green(color)
    val blue = Color.blue(color)
    val light = minOf(red, green, blue)
    return light >= WorkoutDesign.backdropMin && maxOf(red, green, blue) - light <= WorkoutDesign.backdropMaxChroma
}

private fun ByteArrayOutputStream.word(value: Int) {
    write(value and 255)
    write(value ushr 8)
}

private class GifReader(private val data: ByteArray) {
    var position = 0
        private set
    val hasRemaining get() = position < data.size

    fun byte(): Int {
        if (!hasRemaining) throw IOException("Truncated GIF")
        return data[position++].toInt() and 255
    }

    fun word(): Int = byte() or (byte() shl 8)

    fun bytes(count: Int): ByteArray {
        val first = position
        skip(count)
        return data.copyOfRange(first, position)
    }

    fun palette(flags: Int): ByteArray = bytes(3 * (2 shl (flags and 7)))

    fun skipBlocks() {
        while (true) {
            val length = byte()
            if (length == 0) return
            skip(length)
        }
    }

    private fun skip(count: Int) {
        if (count > data.size - position) throw IOException("Truncated GIF block")
        position += count
    }
}
