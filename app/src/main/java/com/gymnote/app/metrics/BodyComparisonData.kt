package com.gymnote.app.metrics

import com.gymnote.app.data.BodyRecord

internal data class BodyPhoto(
    val id: String,
    val date: String,
    val file: String,
    val weightKg: Double?,
    val muscleKg: Double?,
    val fatPercent: Double?,
)

internal fun bodyPhotos(records: List<BodyRecord>): List<BodyPhoto> =
    records.filter { it.deletedAt == null && dateOrNull(it.date) != null }.groupBy { it.date }
        .toSortedMap().flatMap { (date, day) ->
            val latest = day.sortedWith(compareByDescending<BodyRecord> { it.createdAt }.thenBy { it.id })
            day.filter { !it.photo.isNullOrBlank() }
                .sortedWith(compareBy<BodyRecord> { it.createdAt }.thenBy { it.id })
                .map { row ->
                    fun measurement(read: (BodyRecord) -> Double?, valid: (Double) -> Boolean): Double? =
                        sequenceOf(row).plus(latest.asSequence())
                            .firstNotNullOfOrNull { read(it)?.takeIf { value -> value.isFinite() && valid(value) } }
                    BodyPhoto(row.id, date, requireNotNull(row.photo),
                        measurement({ it.weightKg }) { it > 0 }, measurement({ it.muscleKg }) { it >= 0 },
                        measurement({ it.fatPercent }) { it in 0.0..100.0 })
                }
        }

internal fun bodyPhotoPair(photos: List<BodyPhoto>, previousId: String?, currentId: String?): Pair<BodyPhoto, BodyPhoto>? {
    if (photos.size < 2) return null
    val current = photos.firstOrNull { it.id == currentId } ?: photos.last { it.id != previousId }
    val previous = photos.firstOrNull { it.id == previousId && it.id != current.id }
        ?: photos.getOrNull(photos.indexOf(current) - 1)
        ?: photos.first { it.id != current.id }
    return previous to current
}

internal data class BodyPhotoMeasure(val previous: Double?, val current: Double?, val delta: Double?)

internal fun bodyPhotoMeasures(previous: BodyPhoto, current: BodyPhoto, unit: String): List<BodyPhotoMeasure> {
    fun compare(before: Double?, after: Double?, mass: Boolean): BodyPhotoMeasure {
        fun convert(value: Double?): Double? = if (mass) value?.let { FitnessMath.display(it, unit) } else value
        return BodyPhotoMeasure(convert(before), convert(after), convert(if (before != null && after != null) after - before else null))
    }
    return listOf(compare(previous.weightKg, current.weightKg, true),
        compare(previous.muscleKg, current.muscleKg, true), compare(previous.fatPercent, current.fatPercent, false))
}

internal data class BodyPhotoPose(val zoom: Float = 1f, val x: Float = 0f, val y: Float = 0f)

internal data class BodyPhotoFrame(val left: Float, val top: Float, val width: Float, val height: Float)

internal const val BODY_PHOTO_ASPECT = .8f
internal const val BODY_PHOTO_MAX_ZOOM = 5f

internal fun bodyPhotoFrame(width: Float, height: Float, imageAspect: Float, pose: BodyPhotoPose): BodyPhotoFrame {
    val imageWidth = maxOf(width, height * imageAspect) * pose.zoom
    val imageHeight = imageWidth / imageAspect
    val maxX = (imageWidth - width).coerceAtLeast(0f) / 2
    val maxY = (imageHeight - height).coerceAtLeast(0f) / 2
    return BodyPhotoFrame((width - imageWidth) / 2 + (pose.x * width).coerceIn(-maxX, maxX),
        (height - imageHeight) / 2 + (pose.y * height).coerceIn(-maxY, maxY), imageWidth, imageHeight)
}

internal fun moveBodyPhoto(
    pose: BodyPhotoPose, width: Float, height: Float, aspect: Float, dx: Float, dy: Float, zoom: Float,
): BodyPhotoPose {
    if (width <= 0 || height <= 0) return pose
    val next = BodyPhotoPose((pose.zoom * zoom).coerceIn(1f, BODY_PHOTO_MAX_ZOOM), pose.x + dx / width, pose.y + dy / height)
    val frame = bodyPhotoFrame(width, height, aspect, next)
    return next.copy(x = (frame.left - (width - frame.width) / 2) / width,
        y = (frame.top - (height - frame.height) / 2) / height)
}
