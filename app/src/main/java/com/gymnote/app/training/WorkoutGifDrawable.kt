package com.gymnote.app.training

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.drawable.Animatable
import android.graphics.drawable.Drawable
import android.os.SystemClock
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException

internal class WorkoutGifDrawable(
    private val frames: WorkoutGifFrames, first: Bitmap, loop: Boolean,
    private val prepareFrame: (Bitmap) -> Bitmap,
) : Drawable(), Animatable {
    private val endAt = if (loop) null else frames.playCount?.let { frames.durationMs * it }
    private val scope = CoroutineScope(Dispatchers.Main.immediate)
    private val paint = Paint(Paint.FILTER_BITMAP_FLAG)
    private var shown = first
    private var shownIndex = 0
    private var prepared: Pair<Int, Bitmap>? = null
    private var pending: Job? = null
    private var running = false
    private var failed = false
    private var started = 0L
    private var position = 0L
    private val tick = Runnable { invalidateSelf() }

    override fun getIntrinsicWidth() = frames.width
    override fun getIntrinsicHeight() = frames.height
    override fun isRunning() = running

    override fun start() {
        if (running || failed || frames.count < 2) return
        started = SystemClock.uptimeMillis() - position
        running = true
        invalidateSelf()
    }

    override fun stop() {
        if (running) position = (SystemClock.uptimeMillis() - started).coerceAtMost(endAt ?: Long.MAX_VALUE)
        running = false
        pending?.cancel()
        pending = null
        unscheduleSelf(tick)
    }

    override fun draw(canvas: Canvas) {
        val now = SystemClock.uptimeMillis()
        if (running) position = (now - started).coerceAtMost(endAt ?: Long.MAX_VALUE)
        val atEnd = endAt != null && position >= endAt
        val elapsed = if (atEnd) frames.durationMs - 1L else position % frames.durationMs
        val index = frames.indexAt(elapsed)
        prepared?.takeIf { it.first == index }?.let { (nextIndex, bitmap) ->
            shownIndex = nextIndex
            shown = bitmap
            prepared = null
        }
        canvas.drawBitmap(shown, null, bounds, paint)
        if (!running) return
        if (atEnd && shownIndex == index) {
            stop()
            return
        }
        val wanted = if (shownIndex == index) (index + 1) % frames.count else index
        if (pending == null && prepared?.first != wanted) request(wanted)
        unscheduleSelf(tick)
        if (!atEnd) scheduleSelf(tick, now + frames.remaining(index, elapsed))
    }

    private fun request(index: Int) {
        pending = scope.launch {
            val bitmap = try {
                withContext(Dispatchers.Default) { prepareFrame(frames.bitmap(index)) }
            } catch (_: IOException) {
                null
            } catch (_: IllegalArgumentException) {
                null
            }
            pending = null
            if (bitmap == null) {
                // 손상된 후속 프레임을 흰 화면으로 교체하거나 반복 디코드하지 않는다.
                failed = true
                stop()
            } else {
                prepared = index to bitmap
                invalidateSelf()
            }
        }
    }

    override fun setAlpha(alpha: Int) {
        paint.alpha = alpha
        invalidateSelf()
    }

    override fun setColorFilter(colorFilter: ColorFilter?) {
        paint.colorFilter = colorFilter
        invalidateSelf()
    }

    @Deprecated("Drawable opacity is unused")
    override fun getOpacity() = PixelFormat.TRANSLUCENT
}
