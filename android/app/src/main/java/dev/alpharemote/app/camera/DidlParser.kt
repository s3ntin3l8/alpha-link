package dev.alpharemote.app.camera

data class TransferResource(
    val url: String,
    val protocolInfo: String,
    val size: Long?,
    val resolution: String?,
)

data class TransferContainer(
    val id: String,
    val title: String,
)

data class TransferObject(
    val id: String,
    val title: String,
    val takenAt: String?,
    val contentClass: String,
    val kind: String,
    val resources: List<TransferResource>,
)

data class DidlListing(
    val containers: List<TransferContainer>,
    val items: List<TransferObject>,
)

data class BrowsePage(
    val containers: List<TransferContainer>,
    val items: List<TransferObject>,
    val numberReturned: Int,
    val totalMatches: Int,
)

object DidlParser {
    fun decodeXml(text: String): String {
        return ENTITY.replace(text) { match ->
            val body = match.groupValues[1]
            if (body.startsWith("#")) {
                val hex = body.startsWith("#x") || body.startsWith("#X")
                val code = body.substring(if (hex) 2 else 1).toIntOrNull(if (hex) 16 else 10)
                if (code != null) String(Character.toChars(code)) else match.value
            } else {
                ENTITIES[body] ?: match.value
            }
        }
    }

    fun parseBrowseResponse(xml: String): BrowsePage {
        soapFault(xml)?.let { throw SonyCameraException(it) }
        val result = soapValue(xml, "Result")
        val listing = parseDidl(result)
        val numberReturned = soapValue(xml, "NumberReturned").toIntOrNull()
            ?: (listing.items.size + listing.containers.size)
        val totalMatches = soapValue(xml, "TotalMatches").toIntOrNull() ?: numberReturned
        return BrowsePage(listing.containers, listing.items, numberReturned, totalMatches)
    }

    fun parseDidl(xml: String): DidlListing {
        val containers = blocks(xml, "container").mapNotNull { block ->
            val id = attr(block.attrs, "id")
            if (id.isBlank()) null
            else TransferContainer(id, innerText(block.body, "title").ifBlank { id })
        }
        val items = blocks(xml, "item").mapNotNull { block ->
            val id = attr(block.attrs, "id")
            val resources = blocks(block.body, "res").mapNotNull { resource ->
                val url = decodeXml(resource.body.replace(Regex("<[^>]+>"), "").trim())
                if (!url.startsWith("http://")) return@mapNotNull null
                TransferResource(
                    url = url,
                    protocolInfo = attr(resource.attrs, "protocolInfo"),
                    size = attr(resource.attrs, "size").toLongOrNull(),
                    resolution = attr(resource.attrs, "resolution").ifBlank { null },
                )
            }
            if (id.isBlank() || resources.isEmpty()) return@mapNotNull null
            val contentClass = innerText(block.body, "class")
            val movie = contentClass.contains("video", ignoreCase = true) ||
                contentClass.contains("movie", ignoreCase = true) ||
                resources.any { it.protocolInfo.contains("video/", ignoreCase = true) }
            TransferObject(
                id = id,
                title = innerText(block.body, "title").ifBlank { id },
                takenAt = innerText(block.body, "date").ifBlank { null },
                contentClass = contentClass,
                kind = if (movie) "movie" else "still",
                resources = resources,
            )
        }
        return DidlListing(containers, items)
    }

    fun pickOriginal(item: TransferObject): TransferResource? {
        return item.resources.maxByOrNull { originalScore(it) }
    }

    fun pickTransferSize(item: TransferObject, size: String): TransferResource? {
        if (item.kind == "movie" || size == "original") return pickOriginal(item)
        val copies = item.resources.filter { resource ->
            !resource.protocolInfo.contains("video/", ignoreCase = true) && !isThumbnail(resource)
        }
        val measured = copies.filter { area(it) > 0 }
        if (size == "vga") {
            val vga = measured
                .filter { area(it) in (200L * 150L)..(640L * 480L * 135L / 100L) }
                .minByOrNull { kotlin.math.abs(area(it) - 640L * 480L) }
            if (vga != null) return vga
            if (measured.isNotEmpty()) return null
            return copies.firstOrNull { isSmallCopy(it) }
        }
        return measured
            .filter { area(it) in 1_200_000L..2_800_000L }
            .minByOrNull { kotlin.math.abs(area(it) - 1920L * 1080L) }
    }

    private fun isThumbnail(resource: TransferResource): Boolean {
        return resource.protocolInfo.contains("JPEG_TN", ignoreCase = true) ||
            Regex("/TN[_-]", RegexOption.IGNORE_CASE).containsMatchIn(resource.url)
    }

    private fun isSmallCopy(resource: TransferResource): Boolean {
        return resource.protocolInfo.contains("JPEG_SM", ignoreCase = true) ||
            Regex("/SM[_-]", RegexOption.IGNORE_CASE).containsMatchIn(resource.url)
    }

    fun pickThumbnail(item: TransferObject): TransferResource? {
        return item.resources.maxWithOrNull(
            compareBy<TransferResource> { thumbnailScore(it) }.thenBy { -originalScore(it) },
        )
    }

    fun downloadName(item: TransferObject, resource: TransferResource?): String {
        val title = item.title.trim().ifBlank { item.id }
        val jpeg = resource == null ||
            resource.protocolInfo.contains("image/jpeg", ignoreCase = true) ||
            Regex("\\.jpe?g(\\?|$)", RegexOption.IGNORE_CASE).containsMatchIn(resource.url)
        return if (jpeg && Regex("\\.(arw|raw|sr2|srf)$", RegexOption.IGNORE_CASE).containsMatchIn(title)) {
            title.replace(Regex("\\.(arw|raw|sr2|srf)$", RegexOption.IGNORE_CASE), ".JPG")
        } else {
            title
        }
    }

    fun contentDirectoryControlUrl(descriptionXml: String, fallback: String): String {
        val services = descriptionXml.split(Regex("<service[\\s>]", RegexOption.IGNORE_CASE))
        for (service in services) {
            if (!service.contains("ContentDirectory:1", ignoreCase = true)) continue
            val match = Regex("<controlURL>\\s*([^<]+)\\s*</controlURL>", RegexOption.IGNORE_CASE).find(service)
            if (match != null) return match.groupValues[1].trim()
        }
        return fallback
    }

    fun browseEnvelope(objectId: String, startingIndex: Int, requestedCount: Int): String {
        return """<?xml version="1.0"?><s:Envelope xmlns:s="http://schemas.xmlsoap.org/soap/envelope/" s:encodingStyle="http://schemas.xmlsoap.org/soap/encoding/"><s:Body><u:Browse xmlns:u="urn:schemas-upnp-org:service:ContentDirectory:1"><ObjectID>${escapeXml(objectId)}</ObjectID><BrowseFlag>BrowseDirectChildren</BrowseFlag><Filter>*</Filter><StartingIndex>$startingIndex</StartingIndex><RequestedCount>$requestedCount</RequestedCount><SortCriteria></SortCriteria></u:Browse></s:Body></s:Envelope>"""
    }

    fun transferStartEnvelope(): String {
        return """<?xml version="1.0"?><s:Envelope xmlns:s="http://schemas.xmlsoap.org/soap/envelope/" s:encodingStyle="http://schemas.xmlsoap.org/soap/encoding/"><s:Body><u:X_TransferStart xmlns:u="urn:schemas-sony-com:service:XPushList:1"></u:X_TransferStart></s:Body></s:Envelope>"""
    }

    fun transferEndEnvelope(): String {
        return """<?xml version="1.0"?><s:Envelope xmlns:s="http://schemas.xmlsoap.org/soap/envelope/" s:encodingStyle="http://schemas.xmlsoap.org/soap/encoding/"><s:Body><u:X_TransferEnd xmlns:u="urn:schemas-sony-com:service:XPushList:1"><ErrCode>0</ErrCode></u:X_TransferEnd></s:Body></s:Envelope>"""
    }

    private fun soapFault(xml: String): String? {
        if (!Regex("<(?:[\\w.-]+:)?Fault\\b", RegexOption.IGNORE_CASE).containsMatchIn(xml) &&
            !xml.contains("<faultstring", ignoreCase = true)
        ) {
            return null
        }
        return innerText(xml, "faultstring").ifBlank { "The camera rejected the transfer request." }
    }

    private fun soapValue(xml: String, name: String): String {
        val block = blocks(xml, name).firstOrNull() ?: return ""
        return decodeXml(block.body.trim())
    }

    private data class Block(val attrs: String, val body: String)

    private fun blocks(xml: String, name: String): List<Block> {
        val found = mutableListOf<Block>()
        val open = Regex("<(?:[\\w.-]+:)?$name\\b([^>]*)>", RegexOption.IGNORE_CASE)
        var index = 0
        while (index < xml.length) {
            val match = open.find(xml, index) ?: break
            val attrs = match.groupValues[1]
            if (attrs.trim().endsWith("/")) {
                found += Block(attrs, "")
                index = match.range.last + 1
                continue
            }
            val close = Regex("</(?:[\\w.-]+:)?$name\\s*>", RegexOption.IGNORE_CASE)
            val restStart = match.range.last + 1
            val end = close.find(xml, restStart) ?: break
            found += Block(attrs, xml.substring(restStart, end.range.first))
            index = end.range.last + 1
        }
        return found
    }

    private fun attr(source: String, name: String): String {
        val match = Regex("(?:^|\\s)$name\\s*=\\s*(\"([^\"]*)\"|'([^']*)')", RegexOption.IGNORE_CASE).find(source)
        return decodeXml(match?.groupValues?.get(2).orEmpty().ifBlank { match?.groupValues?.get(3).orEmpty() })
    }

    private fun innerText(xml: String, name: String): String {
        val match = Regex(
            "<(?:[\\w.-]+:)?$name\\b[^>]*>([\\s\\S]*?)</(?:[\\w.-]+:)?$name>",
            RegexOption.IGNORE_CASE,
        ).find(xml) ?: return ""
        return decodeXml(match.groupValues[1].replace(Regex("<[^>]+>"), "").trim())
    }

    private fun originalScore(resource: TransferResource): Long {
        val info = resource.protocolInfo.uppercase()
        var score = resource.size ?: 0L
        score += area(resource)
        score += when {
            info.contains("JPEG_TN") -> -50_000_000L
            info.contains("JPEG_SM") -> -20_000_000L
            info.contains("JPEG_LRG") -> 2_000_000L
            else -> 4_000_000L
        }
        if (resource.url.contains("/ORG", ignoreCase = true) ||
            resource.protocolInfo.contains("image/jpeg:*", ignoreCase = true)
        ) {
            score += 3_000_000L
        }
        if (resource.protocolInfo.contains("video/", ignoreCase = true)) {
            score += resource.size ?: 1_000_000L
        }
        return score
    }

    private fun thumbnailScore(resource: TransferResource): Int {
        val info = resource.protocolInfo.uppercase()
        return when {
            info.contains("JPEG_TN") -> 4
            info.contains("JPEG_SM") -> 3
            info.contains("JPEG_LRG") -> 2
            else -> 1
        }
    }

    private fun area(resource: TransferResource): Long {
        val match = Regex("^(\\d+)\\s*x\\s*(\\d+)$", RegexOption.IGNORE_CASE).find(resource.resolution.orEmpty())
            ?: return 0
        return match.groupValues[1].toLong() * match.groupValues[2].toLong()
    }

    private fun escapeXml(value: String): String {
        return value.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")
    }

    private val ENTITY = Regex("&(#x?[0-9a-fA-F]+|[a-zA-Z]+);")
    private val ENTITIES = mapOf("amp" to "&", "lt" to "<", "gt" to ">", "quot" to "\"", "apos" to "'")
}
