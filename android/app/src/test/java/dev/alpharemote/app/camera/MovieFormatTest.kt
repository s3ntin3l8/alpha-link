package dev.alpharemote.app.camera

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MovieFormatTest {
    @Test
    fun readsAvailableMovieFileFormats() {
        val result = JSONArray().put(
            JSONObject()
                .put("movieFileFormat", "XAVC S")
                .put("candidate", JSONArray().put("MP4").put("XAVC S")),
        )
        assertEquals("XAVC S" to listOf("MP4", "XAVC S"), movieFileFormatsFromResult(result))
    }

    @Test
    fun hidesTheControlUntilTheSetterIsListed() {
        assertFalse(movieFileFormatVisible(false, listOf("getSupportedMovieFileFormat"), listOf("XAVC S")))
        assertTrue(movieFileFormatVisible(false, listOf("setMovieFileFormat"), listOf("XAVC S")))
        assertTrue(movieFileFormatVisible(true, emptyList(), listOf("XAVC S")))
    }
}
