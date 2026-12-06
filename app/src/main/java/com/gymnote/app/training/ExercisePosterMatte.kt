package com.gymnote.app.training

import kotlin.math.abs
import kotlin.math.roundToInt

/** Masks a studio backdrop on a single, downsampled preview. Opaque subject pixels are the default. */
internal object ExercisePosterMatte {
    fun apply(pixels: IntArray, width: Int, height: Int, enclosed: Boolean): Boolean {
        if (width < 10 || height < 10) return false
        val corners = intArrayOf(0, width - 1, pixels.size - width, pixels.lastIndex)
        // Keep existing mattes and photographs without a consistent, near-white studio backdrop.
        if (corners.any { alpha(pixels[it]) < 240 }) return false
        val samples = corners.map { pixels[it] }.filter(::studioWhite)
        val backdrop = samples.maxByOrNull { color -> samples.count { distance(color, it) <= 7 } } ?: return false
        if (samples.count { distance(it, backdrop) <= 7 } < 3) return false

        val mask = ByteArray(pixels.size)
        val queue = IntArray(pixels.size)
        var head = 0
        var tail = 0
        var tolerance = 13
        fun enqueue(index: Int) {
            if (mask[index] != 0.toByte() || distance(backdrop, pixels[index]) > tolerance) return
            mask[index] = 1
            queue[tail++] = index
        }
        fun expand() {
            while (head < tail) neighbors(queue[head++], width, height, ::enqueue)
        }
        for (x in 0 until width) {
            enqueue(x)
            enqueue((height - 1) * width + x)
        }
        for (y in 0 until height) {
            enqueue(y * width)
            enqueue(y * width + width - 1)
        }
        expand()
        if (tail < pixels.size / 12 || tail >= pixels.size * .96) return false
        if (enclosed) {
            // A closed opening has the same flat color as the exterior. Narrow highlights,
            // white pieces with shading and regions with an exposed edge stay opaque.
            tolerance = 4
            val minArea = maxOf(20, pixels.size / 420)
            for (index in pixels.indices) {
                head = 0
                tail = 0
                enqueue(index)
                if (tail == 0) continue
                expand()
                var broad = 0
                var rim = 0
                var distinctRim = 0
                for (i in 0 until tail) {
                    val position = queue[i]
                    val x = position % width
                    val y = position / width
                    if (x in 2 until width - 2 && y in 2 until height - 2 &&
                        (-2..2).all { offset ->
                            distance(backdrop, pixels[position + offset]) <= tolerance &&
                                distance(backdrop, pixels[position + offset * width]) <= tolerance
                        }) broad++
                    neighbors(position, width, height) { adjacent ->
                        if (mask[adjacent] != 1.toByte()) {
                            rim++
                            if (distance(backdrop, pixels[adjacent]) >= 18) distinctRim++
                        }
                    }
                }
                val isOpening = tail >= minArea && broad >= tail / 5 && rim > 0 && distinctRim * 3 >= rim
                for (i in 0 until tail) mask[queue[i]] = if (isOpening) 2 else 3
            }
        }

        // Soften only the immediate fringe of a removed region and undo its white color spill.
        for (i in pixels.indices) {
            if (mask[i] == 1.toByte() || mask[i] == 2.toByte()) {
                pixels[i] = 0
                continue
            }
            val rgb = pixels[i]
            val delta = distance(backdrop, rgb)
            if (delta !in 8..34 || !studioWhite(rgb, 209, 14)) continue
            var touchesBackdrop = false
            neighbors(i, width, height) { n ->
                if (mask[n] == 1.toByte() || mask[n] == 2.toByte()) touchesBackdrop = true
            }
            if (touchesBackdrop) {
                val coverage = (delta / 46f).coerceIn(.2f, .9f)
                fun channel(shift: Int): Int {
                    val white = channel(backdrop, shift)
                    return ((channel(rgb, shift) - white * (1 - coverage)) / coverage).roundToInt().coerceIn(0, 255)
                }
                pixels[i] = ((alpha(rgb) * coverage).roundToInt() shl 24) or
                    (channel(16) shl 16) or (channel(8) shl 8) or channel(0)
            }
        }
        return true
    }

    private inline fun neighbors(index: Int, width: Int, height: Int, visit: (Int) -> Unit) {
        val x = index % width
        if (x > 0) visit(index - 1)
        if (x + 1 < width) visit(index + 1)
        if (index >= width) visit(index - width)
        if (index < width * (height - 1)) visit(index + width)
    }

    private fun alpha(color: Int) = color ushr 24
    private fun channel(color: Int, shift: Int) = (color ushr shift) and 255
    private fun distance(a: Int, b: Int) =
        maxOf(abs(channel(a, 16) - channel(b, 16)), abs(channel(a, 8) - channel(b, 8)), abs(channel(a, 0) - channel(b, 0)))

    private fun studioWhite(color: Int, min: Int = 235, chroma: Int = 12): Boolean {
        val r = channel(color, 16)
        val g = channel(color, 8)
        val b = channel(color, 0)
        return minOf(r, g, b) >= min && maxOf(r, g, b) - minOf(r, g, b) <= chroma
    }
}
