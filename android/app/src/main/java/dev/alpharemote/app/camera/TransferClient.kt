package dev.alpharemote.app.camera

import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.net.URI
import java.util.concurrent.TimeUnit

data class CardItem(
    val id: String,
    val title: String,
    val takenAt: String?,
    val kind: String,
    val savedName: String,
    val thumbnailUrl: String?,
    val originalUrl: String,
    val thumbnail: ByteArray? = null,
    val thumbnailFailed: Boolean = false,
    val saved: Boolean = false,
    val twoMegUrl: String? = null,
    val vgaUrl: String? = null,
) {
    fun urlFor(size: String): String? {
        return when (size) {
            "2m" -> twoMegUrl
            "vga" -> vgaUrl
            else -> originalUrl
        }
    }
}

data class TransferSession(
    val host: String,
    val port: Int,
    val contentUrl: String,
    val pushUrl: String?,
    var root: String,
    var items: List<CardItem>,
    var started: Boolean,
    var saved: Int = 0,
)

class TransferClient(
    private val http: OkHttpClient,
) {
    fun available(hostInput: String, port: Int = TRANSFER_PORT): Boolean {
        val host = hostInput.trim().lowercase().let { if (it == "localhost") "127.0.0.1" else it }
        if (!SonyClient.isPrivateHost(host)) return false
        val short = http.newBuilder().callTimeout(1500, TimeUnit.MILLISECONDS).build()
        return DESCRIPTION_PATHS.any { path -> get(short, "http://$host:$port$path")?.contains("ContentDirectory", ignoreCase = true) == true }
    }

    fun open(hostInput: String, port: Int = TRANSFER_PORT): TransferSession {
        val host = hostInput.trim().lowercase().let { if (it == "localhost") "127.0.0.1" else it }
        if (!SonyClient.isPrivateHost(host)) {
            throw SonyCameraException("Enter the camera's local address, usually 192.168.122.1.")
        }
        val endpoints = discover(host, port)
        val started = startPush(endpoints.second)
        val errors = mutableListOf<String>()
        for (root in ROOTS) {
            try {
                val items = walk(endpoints.first, host, root)
                if (items.isEmpty() && root != "0") continue
                if (items.isEmpty()) continue
                return TransferSession(host, port, endpoints.first, endpoints.second, root, items, started)
            } catch (error: Exception) {
                errors += error.message ?: "Could not browse $root."
            }
        }
        try {
            browse(endpoints.first, "PhotoRoot", 0)
            return TransferSession(host, port, endpoints.first, endpoints.second, "PhotoRoot", emptyList(), started)
        } catch (error: Exception) {
            errors += error.message ?: "PhotoRoot browse failed."
        }
        throw SonyCameraException(
            errors.firstOrNull()
                ?: "No picture transfer service answered at $host. On the A7R III, open MENU, Network, Send to Smartphone, then join that Wi-Fi.",
        )
    }

    fun refresh(session: TransferSession): List<CardItem> {
        session.items = walk(session.contentUrl, session.host, session.root)
        return session.items
    }

    fun fetch(session: TransferSession, rawUrl: String): Pair<ByteArray, String> {
        assertCameraUrl(rawUrl, session.host)
        val client = http.newBuilder().callTimeout(60, TimeUnit.SECONDS).followRedirects(false).build()
        val request = Request.Builder().url(rawUrl).get().build()
        client.newCall(request).execute().use { response ->
            if (response.isRedirect) {
                throw SonyCameraException("The camera tried to redirect the picture download.")
            }
            if (!response.isSuccessful) {
                throw SonyCameraException("Could not download the picture (${response.code}).")
            }
            val bytes = response.body?.bytes() ?: ByteArray(0)
            val type = response.header("Content-Type") ?: "application/octet-stream"
            return bytes to type
        }
    }

    fun end(session: TransferSession) {
        val pushUrl = session.pushUrl ?: return
        if (!session.started) return
        runCatching {
            soap(pushUrl, "urn:schemas-sony-com:service:XPushList:1#X_TransferEnd", DidlParser.transferEndEnvelope(), 5000)
        }
        session.started = false
    }

    private fun discover(host: String, port: Int): Pair<String, String?> {
        val fallbackContent = "http://$host:$port/upnp/control/ContentDirectory"
        val fallbackPush = "http://$host:$port/upnp/control/XPushList"
        val short = http.newBuilder().callTimeout(2500, TimeUnit.MILLISECONDS).build()
        for (path in DESCRIPTION_PATHS) {
            val xml = get(short, "http://$host:$port$path") ?: continue
            val control = DidlParser.contentDirectoryControlUrl(xml, "/upnp/control/ContentDirectory")
            val contentUrl = absolute(control, host, port)
            assertCameraUrl(contentUrl, host)
            val pushMatch = Regex("XPushList:1[\\s\\S]*?<controlURL>\\s*([^<]+)\\s*</controlURL>", RegexOption.IGNORE_CASE)
                .find(xml)
            val pushUrl = pushMatch?.groupValues?.get(1)?.trim()?.let { absolute(it, host, port) } ?: fallbackPush
            return try {
                assertCameraUrl(pushUrl, host)
                contentUrl to pushUrl
            } catch (_: Exception) {
                contentUrl to fallbackPush
            }
        }
        return fallbackContent to fallbackPush
    }

    private fun startPush(pushUrl: String?): Boolean {
        if (pushUrl == null) return false
        return try {
            soap(pushUrl, "urn:schemas-sony-com:service:XPushList:1#X_TransferStart", DidlParser.transferStartEnvelope(), 5000)
            true
        } catch (_: Exception) {
            false
        }
    }

    private fun walk(contentUrl: String, host: String, objectId: String): List<CardItem> {
        val items = mutableListOf<CardItem>()
        walkInto(contentUrl, host, objectId, mutableSetOf(), 0, items)
        return items
    }

    private fun walkInto(
        contentUrl: String,
        host: String,
        objectId: String,
        visited: MutableSet<String>,
        depth: Int,
        into: MutableList<CardItem>,
    ) {
        if (depth > MAX_DEPTH || !visited.add(objectId) || into.size >= MAX_ITEMS) return
        var start = 0
        while (start < MAX_ITEMS && into.size < MAX_ITEMS) {
            val page = browse(contentUrl, objectId, start)
            for (item in page.items) {
                toCardItem(item, host)?.let { into += it }
            }
            for (container in page.containers) {
                walkInto(contentUrl, host, container.id, visited, depth + 1, into)
            }
            val returned = if (page.numberReturned > 0) page.numberReturned else page.items.size + page.containers.size
            if (returned <= 0) break
            start += returned
            if (start >= page.totalMatches) break
        }
    }

    private fun browse(contentUrl: String, objectId: String, startingIndex: Int): BrowsePage {
        val xml = soap(
            contentUrl,
            "urn:schemas-upnp-org:service:ContentDirectory:1#Browse",
            DidlParser.browseEnvelope(objectId, startingIndex, PAGE_SIZE),
            12000,
        )
        return DidlParser.parseBrowseResponse(xml)
    }

    private fun toCardItem(item: TransferObject, host: String): CardItem? {
        val original = DidlParser.pickOriginal(item) ?: return null
        assertCameraUrl(original.url, host)
        val thumbnail = DidlParser.pickThumbnail(item)
        thumbnail?.url?.let { assertCameraUrl(it, host) }
        val twoMeg = if (item.kind == "movie") original else DidlParser.pickTransferSize(item, "2m")
        val vga = if (item.kind == "movie") original else DidlParser.pickTransferSize(item, "vga")
        twoMeg?.url?.let { assertCameraUrl(it, host) }
        vga?.url?.let { assertCameraUrl(it, host) }
        return CardItem(
            id = item.id,
            title = item.title,
            takenAt = item.takenAt,
            kind = item.kind,
            savedName = DidlParser.downloadName(item, original),
            thumbnailUrl = thumbnail?.url ?: original.url,
            originalUrl = original.url,
            twoMegUrl = twoMeg?.url,
            vgaUrl = vga?.url,
        )
    }

    private fun soap(url: String, action: String, body: String, timeoutMs: Long): String {
        val client = http.newBuilder().callTimeout(timeoutMs, TimeUnit.MILLISECONDS).build()
        val request = Request.Builder()
            .url(url)
            .header("SOAPACTION", "\"$action\"")
            .post(body.toRequestBody(XML))
            .build()
        client.newCall(request).execute().use { response ->
            val text = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                throw SonyCameraException("The camera transfer service returned HTTP ${response.code}.")
            }
            return text
        }
    }

    private fun get(client: OkHttpClient, url: String): String? {
        return try {
            client.newCall(Request.Builder().url(url).get().build()).execute().use { response ->
                if (!response.isSuccessful) null else response.body?.string()
            }
        } catch (_: Exception) {
            null
        }
    }

    companion object {
        const val TRANSFER_PORT = 64321
        const val TRANSFER_NOTE =
            "The A7R III does not list card images on the remote shooting API. Put the camera in Send to Smartphone, then connect again. RAW files arrive as JPEG. This transfer service has no command that sets Original, 2M, or VGA. The size choice downloads the matching JPEG the camera lists, and the app does not resize it."
        private val XML = "text/xml; charset=utf-8".toMediaType()
        private val DESCRIPTION_PATHS = listOf("/DmsDescPush.xml", "/DmsDesc.xml", "/dms/ddd.xml", "/DDD.xml")
        private val ROOTS = listOf("PushRoot", "PhotoRoot", "0")
        private const val PAGE_SIZE = 64
        private const val MAX_DEPTH = 6
        private const val MAX_ITEMS = 2000

        fun absolute(control: String, host: String, port: Int): String {
            if (control.startsWith("http://") || control.startsWith("https://")) return control
            val path = if (control.startsWith("/")) control else "/$control"
            return "http://$host:$port$path"
        }

        fun assertCameraUrl(raw: String, expectedHost: String) {
            val uri = try {
                URI(raw)
            } catch (_: Exception) {
                throw SonyCameraException("The camera returned an address that could not be read.")
            }
            if (uri.scheme != "http") {
                throw SonyCameraException("Camera transfers must stay on the camera's local HTTP service.")
            }
            val host = uri.host?.lowercase().orEmpty()
            if (host != expectedHost && !(expectedHost == "localhost" && host == "127.0.0.1")) {
                throw SonyCameraException("Refusing to fetch a file from an address other than the connected camera.")
            }
            if (!SonyClient.isPrivateHost(host)) {
                throw SonyCameraException("Camera address is not on a local network.")
            }
        }
    }
}
