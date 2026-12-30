package dev.alpharemote.app.camera

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SavedCameraTest {
    @Test
    fun roundTripsSsidPasswordAndHost() {
        val saved = SavedCamera("DIRECT-mRE1:ILCE-7RM3", "ft67rvUx", "192.168.122.1", "ILCE-7RM3")
        assertEquals(saved, SavedCameraCodec.decode(SavedCameraCodec.encode(saved)))
    }

    @Test
    fun rejectsIncompleteOrShortSecrets() {
        assertNull(SavedCameraCodec.decode(null))
        assertNull(SavedCameraCodec.decode("DIRECT-only"))
        assertNull(SavedCameraCodec.decode("DIRECT-mRE1\nshort\n192.168.122.1"))
    }
}
