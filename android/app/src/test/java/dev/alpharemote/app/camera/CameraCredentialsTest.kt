package dev.alpharemote.app.camera

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CameraCredentialsTest {
    @Test
    fun readsSonyQrCode() {
        val wifi = CameraCredentials.fromQr("W01:S:mRE1;P:ft67rvUx;C:ILCE-7RM3;M:707414B1EFA7")
        assertEquals("DIRECT-mRE1:ILCE-7RM3", wifi?.ssid)
        assertEquals("ft67rvUx", wifi?.password)
        assertEquals("ILCE-7RM3", wifi?.model)
    }

    @Test
    fun readsStandardWifiQrCode() {
        val wifi = CameraCredentials.fromQr("WIFI:T:WPA;S:DIRECT-abcd:ILCE-7RM3;P:secret12;;")
        assertEquals("DIRECT-abcd:ILCE-7RM3", wifi?.ssid)
        assertEquals("secret12", wifi?.password)
    }

    @Test
    fun rejectsUnrelatedQrCode() {
        assertNull(CameraCredentials.fromQr("https://example.com"))
    }

    @Test
    fun readsSonyNfcPayload() {
        val ssid = "DIRECT-mRE1:ILCE-7RM3"
        val password = "ft67rvUx"
        val payload = byteArrayOf(0, 1, 0, 1, 0x10, 0x10, 0x00, 0x00, ssid.length.toByte()) +
            ssid.toByteArray() +
            byteArrayOf(0x10, 0x01, 0x00, password.length.toByte()) +
            password.toByteArray()
        val wifi = CameraCredentials.fromNdef("application/x-sony-pmm", payload)
        assertEquals(ssid, wifi?.ssid)
        assertEquals(password, wifi?.password)
    }

    @Test
    fun readsWifiSimpleConfigPayload() {
        val ssid = "DIRECT-cam"
        val password = "password"
        val credential = tlv(0x1026, byteArrayOf(1)) +
            tlv(0x1045, ssid.toByteArray()) +
            tlv(0x1003, byteArrayOf(0x00, 0x22)) +
            tlv(0x100F, byteArrayOf(0x00, 0x08)) +
            tlv(0x1027, password.toByteArray()) +
            tlv(0x1020, ByteArray(6) { 0xFF.toByte() })
        val payload = tlv(0x100E, credential)
        val wifi = CameraCredentials.fromNdef("application/vnd.wfa.wsc", payload)
        assertEquals(ssid, wifi?.ssid)
        assertEquals(password, wifi?.password)
    }

    private fun tlv(type: Int, value: ByteArray): ByteArray {
        return byteArrayOf(
            (type shr 8).toByte(),
            type.toByte(),
            (value.size shr 8).toByte(),
            value.size.toByte(),
        ) + value
    }
}
