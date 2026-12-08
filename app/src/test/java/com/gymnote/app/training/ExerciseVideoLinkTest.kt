package com.gymnote.app.training

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ExerciseVideoLinkTest {
    @Test fun supportedLinksResolveToTheSameId() {
        val id = "dQw4w9WgXcQ"
        listOf("https://www.youtube.com/watch?t=30&v=$id",
            "https://youtu.be/$id?si=example", "youtube.com/shorts/$id").forEach {
            assertEquals(id, youtubeVideoId(it))
        }
    }

    @Test fun invalidAndNonVideoLinksAreRejected() {
        listOf("", "https://youtube.com.evil.test/watch?v=dQw4w9WgXcQ",
            "https://youtube.com@evil.test/watch?v=dQw4w9WgXcQ", "https://youtube.com/playlist?list=abc",
            "https://youtu.be/not-an-id", "https://youtube.com/watch?v=dQw4w9WgXcQ&v=another",
            "/foo://bar", "ftp://youtu.be/dQw4w9WgXcQ").forEach {
            assertNull(youtubeVideoId(it))
        }
    }
}
