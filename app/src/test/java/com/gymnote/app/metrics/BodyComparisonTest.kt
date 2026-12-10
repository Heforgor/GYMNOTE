package com.gymnote.app.metrics

import com.gymnote.app.data.BodyRecord
import org.junit.Assert.*
import org.junit.Test

class BodyComparisonTest {
    @Test fun defaultsToTwoLatestAndHonorsManualSelections() {
        val photos = bodyPhotos(listOf(photo("latest", "2026-12-03"), photo("first", "2026-11-01"),
            photo("middle", "2026-12-01").copy(createdAt = 20), photo("deleted", "2020-01-01").copy(deletedAt = 1),
            photo("invalid", "invalid"), photo("no-photo", "2026-12-05").copy(photo = null)))
        assertEquals(listOf("first", "middle", "latest"), photos.map { it.id })
        assertEquals("middle" to "latest", bodyPhotoPair(photos, null, null)?.let { it.first.id to it.second.id })
        assertEquals("first" to "latest", bodyPhotoPair(photos, "first", null)?.let { it.first.id to it.second.id })
        assertEquals("first" to "middle", bodyPhotoPair(photos, null, "middle")?.let { it.first.id to it.second.id })
        assertNull(bodyPhotoPair(photos.take(1), null, null))
    }

    @Test fun measurementsUseOnlyTheSelectedDayAndFatChangeUsesPoints() {
        val photos = bodyPhotos(listOf(photo("first", "2026-12-01").copy(weightKg = 70.0, fatPercent = 20.0),
            photo("after", "2026-12-03").copy(weightKg = 72.0, fatPercent = 19.0),
            BodyRecord(date = "2026-12-03", muscleKg = 31.5),
            BodyRecord(date = "2026-12-02", muscleKg = 30.0)))
        val kg = bodyPhotoMeasures(photos.first(), photos.last(), "kg")
        assertEquals(BodyPhotoMeasure(70.0, 72.0, 2.0), kg[0])
        assertEquals(BodyPhotoMeasure(null, 31.5, null), kg[1])
        assertEquals(BodyPhotoMeasure(20.0, 19.0, -1.0), kg[2])
        assertEquals(2.0 / FitnessMath.LB_IN_KG, bodyPhotoMeasures(photos.first(), photos.last(), "lb")[0].delta!!, .0001)
    }

    @Test fun registeredPhotosOnTheSameDateRemainIndividuallySelectable() {
        val photos = bodyPhotos(listOf(photo("second", "2026-12-01").copy(createdAt = 2, weightKg = 71.0),
            photo("first", "2026-12-01").copy(createdAt = 1, weightKg = 70.0)))
        val pair = bodyPhotoPair(photos, null, null)!!
        assertEquals("first", pair.first.id)
        assertEquals("second", pair.second.id)
        assertEquals(1.0, bodyPhotoMeasures(pair.first, pair.second, "kg")[0].delta)
    }

    @Test fun coverCropAndPanNeverExposeBlankEdgesAndScaleWithExportSize() {
        val moved = moveBodyPhoto(BodyPhotoPose(), 200f, 250f, 1.5f, 1000f, -1000f, 10f)
        assertEquals(BODY_PHOTO_MAX_ZOOM, moved.zoom)
        val preview = bodyPhotoFrame(200f, 250f, 1.5f, moved)
        assertTrue(preview.left <= .001f && preview.top <= .001f)
        assertTrue(preview.left + preview.width >= 199.999f && preview.top + preview.height >= 249.999f)
        val export = bodyPhotoFrame(400f, 500f, 1.5f, moved)
        assertEquals(preview.left * 2, export.left, .001f)
        assertEquals(preview.top * 2, export.top, .001f)
    }

    private fun photo(id: String, day: String) = BodyRecord(id = id, date = day, photo = "$id.jpg")
}
