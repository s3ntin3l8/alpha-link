package dev.alpharemote.app.camera

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SonyClientTest {
    @Test
    fun acceptsOnlyLocalCameraAddresses() {
        assertTrue(SonyClient.isPrivateHost("192.168.122.1"))
        assertTrue(SonyClient.isPrivateHost("10.0.0.4"))
        assertTrue(SonyClient.isPrivateHost("172.16.0.8"))
        assertTrue(SonyClient.isPrivateHost("127.0.0.1"))
        assertFalse(SonyClient.isPrivateHost("8.8.8.8"))
        assertFalse(SonyClient.isPrivateHost("example.com"))
        assertFalse(SonyClient.isPrivateHost("192.168.122"))
    }
}
