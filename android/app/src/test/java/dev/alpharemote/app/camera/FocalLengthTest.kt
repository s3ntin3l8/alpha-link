package dev.alpharemote.app.camera

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class FocalLengthTest {
    @Test
    fun readsWholeAndFractionalMillimetres() {
        assertEquals("50mm", focalLengthMm("50/1"))
        assertEquals("35mm", focalLengthMm("70/2"))
        assertNull(focalLengthMm(null))
        assertNull(focalLengthMm("0/1"))
        assertNull(focalLengthMm("lens"))
    }
}
