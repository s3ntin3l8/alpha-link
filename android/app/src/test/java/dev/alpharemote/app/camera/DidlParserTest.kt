package dev.alpharemote.app.camera

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DidlParserTest {
    private val browseXml = """
        <?xml version="1.0"?>
        <s:Envelope xmlns:s="http://schemas.xmlsoap.org/soap/envelope/">
          <s:Body>
            <u:BrowseResponse xmlns:u="urn:schemas-upnp-org:service:ContentDirectory:1">
              <Result>&lt;DIDL-Lite xmlns="urn:schemas-upnp-org:metadata-1-0/DIDL-Lite/" xmlns:dc="http://purl.org/dc/elements/1.1/" xmlns:upnp="urn:schemas-upnp-org:metadata-1-0/upnp/"&gt;&lt;container id="PhotoRoot/2024" parentID="PhotoRoot"&gt;&lt;dc:title&gt;2024-06-12&lt;/dc:title&gt;&lt;/container&gt;&lt;item id="still-1" parentID="PhotoRoot"&gt;&lt;dc:title&gt;DSC00043.ARW&lt;/dc:title&gt;&lt;dc:date&gt;2024-06-12T09:02:00&lt;/dc:date&gt;&lt;upnp:class&gt;object.item.imageItem.photo&lt;/upnp:class&gt;&lt;res protocolInfo="http-get:*:image/jpeg:DLNA.ORG_PN=JPEG_TN"&gt;http://192.168.122.1:60151/TN_DSC00043.JPG&lt;/res&gt;&lt;res protocolInfo="http-get:*:image/jpeg:DLNA.ORG_PN=JPEG_LRG" size="180000"&gt;http://192.168.122.1:60151/LRG_DSC00043.JPG&lt;/res&gt;&lt;/item&gt;&lt;item id="movie-1" parentID="PhotoRoot"&gt;&lt;dc:title&gt;C0006.MP4&lt;/dc:title&gt;&lt;upnp:class&gt;object.item.videoItem&lt;/upnp:class&gt;&lt;res protocolInfo="http-get:*:video/mp4:*" size="9000000"&gt;http://192.168.122.1:60151/C0006.MP4&lt;/res&gt;&lt;/item&gt;&lt;/DIDL-Lite&gt;</Result>
              <NumberReturned>3</NumberReturned>
              <TotalMatches>3</TotalMatches>
            </u:BrowseResponse>
          </s:Body>
        </s:Envelope>
    """.trimIndent()

    @Test
    fun readsFoldersStillsAndMoviesFromEscapedDidl() {
        val page = DidlParser.parseBrowseResponse(browseXml)
        assertEquals("PhotoRoot/2024", page.containers[0].id)
        assertEquals(2, page.items.size)
        val raw = page.items[0]
        assertEquals("DSC00043.ARW", raw.title)
        assertEquals("still", raw.kind)
        assertEquals("http://192.168.122.1:60151/TN_DSC00043.JPG", DidlParser.pickThumbnail(raw)?.url)
        assertEquals("http://192.168.122.1:60151/LRG_DSC00043.JPG", DidlParser.pickOriginal(raw)?.url)
        assertEquals("DSC00043.JPG", DidlParser.downloadName(raw, DidlParser.pickOriginal(raw)))
        assertEquals("movie", page.items[1].kind)
        assertEquals("http://192.168.122.1:60151/C0006.MP4", DidlParser.pickOriginal(page.items[1])?.url)
        assertEquals("http://192.168.122.1:60151/LRG_DSC00043.JPG", DidlParser.pickTransferSize(raw, "original")?.url)
        assertEquals(null, DidlParser.pickTransferSize(raw, "2m"))
        assertEquals(null, DidlParser.pickTransferSize(raw, "vga"))
        assertEquals("DSC00043.JPG", DidlParser.downloadName(raw, DidlParser.pickTransferSize(raw, "original")))
    }

    @Test
    fun picksListedOriginalTwoMegAndVgaCopies() {
        val xml = """
            <?xml version="1.0"?>
            <s:Envelope xmlns:s="http://schemas.xmlsoap.org/soap/envelope/">
              <s:Body>
                <u:BrowseResponse xmlns:u="urn:schemas-upnp-org:service:ContentDirectory:1">
                  <Result>&lt;DIDL-Lite xmlns:dc="http://purl.org/dc/elements/1.1/" xmlns:upnp="urn:schemas-upnp-org:metadata-1-0/upnp/"&gt;&lt;item id="still-2" parentID="PhotoRoot"&gt;&lt;dc:title&gt;DSC00044.ARW&lt;/dc:title&gt;&lt;upnp:class&gt;object.item.imageItem.photo&lt;/upnp:class&gt;&lt;res protocolInfo="http-get:*:image/jpeg:DLNA.ORG_PN=JPEG_TN" resolution="160x107"&gt;http://192.168.122.1:60151/TN_DSC00044.JPG&lt;/res&gt;&lt;res protocolInfo="http-get:*:image/jpeg:DLNA.ORG_PN=JPEG_SM" resolution="640x427"&gt;http://192.168.122.1:60151/SM_DSC00044.JPG&lt;/res&gt;&lt;res protocolInfo="http-get:*:image/jpeg:DLNA.ORG_PN=JPEG_LRG" resolution="1920x1280"&gt;http://192.168.122.1:60151/LRG_DSC00044.JPG&lt;/res&gt;&lt;res protocolInfo="http-get:*:image/jpeg:*" size="8000000" resolution="7952x5304"&gt;http://192.168.122.1:60151/ORG_DSC00044.JPG&lt;/res&gt;&lt;/item&gt;&lt;/DIDL-Lite&gt;</Result>
                  <NumberReturned>1</NumberReturned>
                  <TotalMatches>1</TotalMatches>
                </u:BrowseResponse>
              </s:Body>
            </s:Envelope>
        """.trimIndent()
        val item = DidlParser.parseBrowseResponse(xml).items[0]
        assertEquals("http://192.168.122.1:60151/ORG_DSC00044.JPG", DidlParser.pickTransferSize(item, "original")?.url)
        assertEquals("http://192.168.122.1:60151/LRG_DSC00044.JPG", DidlParser.pickTransferSize(item, "2m")?.url)
        assertEquals("http://192.168.122.1:60151/SM_DSC00044.JPG", DidlParser.pickTransferSize(item, "vga")?.url)
        assertEquals("DSC00044.JPG", DidlParser.downloadName(item, DidlParser.pickTransferSize(item, "vga")))
    }

    @Test
    fun refusesDownloadsFromAnotherHost() {
        TransferClient.assertCameraUrl("http://192.168.122.1:60151/LRG_DSC00043.JPG", "192.168.122.1")
        var refused = false
        try {
            TransferClient.assertCameraUrl("http://8.8.8.8/LRG_DSC00043.JPG", "192.168.122.1")
        } catch (error: SonyCameraException) {
            refused = true
            assertTrue(error.message!!.contains("camera") || error.message!!.contains("local"))
        }
        assertTrue(refused)
    }
}
