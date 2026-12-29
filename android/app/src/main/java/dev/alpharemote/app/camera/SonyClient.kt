package dev.alpharemote.app.camera

import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.net.URI
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

class SonyCameraException(message: String, val code: Int? = null) : Exception(message)

class SonyClient(
    val host: String,
    val endpoint: String,
    private val http: OkHttpClient,
) {
    private val nextId = AtomicInteger(1)

    fun call(
        method: String,
        params: JSONArray = JSONArray(),
        version: String = "1.0",
        timeoutMs: Long = 8000,
    ): Any? {
        val id = nextId.getAndIncrement()
        val body = JSONObject()
            .put("method", method)
            .put("params", params)
            .put("id", id)
            .put("version", version)
            .toString()
            .toRequestBody(JSON)
        val client = http.newBuilder()
            .callTimeout(timeoutMs, TimeUnit.MILLISECONDS)
            .build()
        val request = Request.Builder()
            .url("$endpoint/camera")
            .post(body)
            .build()
        client.newCall(request).execute().use { response ->
            val text = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                throw SonyCameraException("Camera HTTP ${response.code} while calling $method.")
            }
            val payload = parseJson(text)
            if (payload.has("error")) {
                throw sonyError(payload.get("error"))
            }
            return if (payload.has("result")) payload.get("result") else null
        }
    }

    fun fetch(url: String): ByteArray {
        assertCameraUrl(url, host)
        val request = Request.Builder().url(url).get().build()
        http.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                throw SonyCameraException("Could not download the image (${response.code}).")
            }
            return response.body?.bytes() ?: ByteArray(0)
        }
    }

    fun openLiveview(url: String): okhttp3.Response {
        assertCameraUrl(url, host)
        val request = Request.Builder().url(url).get().build()
        val response = http.newCall(request).execute()
        if (!response.isSuccessful || response.body == null) {
            response.close()
            throw SonyCameraException("The camera live view stream did not start.")
        }
        return response
    }

    companion object {
        private val JSON = "application/json; charset=utf-8".toMediaType()

        fun discover(hostInput: String, http: OkHttpClient): SonyClient {
            val host = hostInput.trim().lowercase().let { if (it == "localhost") "127.0.0.1" else it }
            if (!isPrivateHost(host)) {
                throw SonyCameraException("Enter the camera's local address, usually 192.168.122.1.")
            }
            val short = http.newBuilder().callTimeout(2500, TimeUnit.MILLISECONDS).build()
            try {
                val request = Request.Builder().url("http://$host:64321/dd.xml").get().build()
                short.newCall(request).execute().use { response ->
                    if (response.isSuccessful) {
                        val endpoint = endpointFromDdXml(response.body?.string().orEmpty(), host)
                        if (endpoint != null && probe(endpoint, short)) {
                            return SonyClient(host, endpoint, http)
                        }
                    }
                }
            } catch (_: Exception) {
                // Fall through to the ports Alpha bodies usually expose.
            }
            for (port in listOf(8080, 10000)) {
                val endpoint = "http://$host:$port/sony"
                if (probe(endpoint, short)) return SonyClient(host, endpoint, http)
            }
            throw SonyCameraException(
                "No camera answered at $host. Join the A7R III Wi-Fi network, then try again.",
            )
        }

        fun isPrivateHost(host: String): Boolean {
            if (host == "localhost" || host == "127.0.0.1") return true
            val parts = host.split(".")
            if (parts.size != 4) return false
            val nums = parts.map { it.toIntOrNull() ?: return false }
            if (nums.any { it !in 0..255 }) return false
            return nums[0] == 10 ||
                (nums[0] == 192 && nums[1] == 168) ||
                (nums[0] == 172 && nums[1] in 16..31) ||
                nums[0] == 127
        }

        private fun probe(endpoint: String, http: OkHttpClient): Boolean {
            return try {
                SonyClient("probe", endpoint, http).call("getAvailableApiList", timeoutMs = 2500)
                true
            } catch (_: Exception) {
                false
            }
        }

        private fun endpointFromDdXml(xml: String, host: String): String? {
            val blocks = xml.split("<av:X_ScalarWebAPI_Service>", ignoreCase = true)
            for (block in blocks) {
                if (!block.contains("camera", ignoreCase = true)) continue
                val match = Regex("X_ScalarWebAPI_ActionList_URL>([^<]+)<").find(block) ?: continue
                val url = match.groupValues[1].trim()
                assertCameraUrl(url, host)
                return url.trimEnd('/')
            }
            return null
        }

        private fun assertCameraUrl(raw: String, expectedHost: String) {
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
            if (!isPrivateHost(host)) {
                throw SonyCameraException("Camera address is not on a local network.")
            }
        }

        private fun parseJson(text: String): JSONObject {
            return try {
                JSONObject(text)
            } catch (_: Exception) {
                JSONObject(text.replace(Regex(",\\s*([}\\]])"), "$1"))
            }
        }

        private fun sonyError(error: Any): SonyCameraException {
            if (error is JSONArray && error.length() > 0) {
                val code = error.optInt(0)
                val detail = error.optString(1)
                val message = when (code) {
                    1 -> "The camera does not recognize that command."
                    2 -> "The camera rejected a parameter."
                    3 -> "The camera is busy or not ready for that command."
                    40400 -> "That command is not available right now."
                    40401 -> "The camera is not ready."
                    40403 -> "The exposure is still running."
                    else -> detail.ifBlank { "Camera error $code" }
                }
                return SonyCameraException(message, code)
            }
            return SonyCameraException("The camera returned an error.")
        }
    }
}
