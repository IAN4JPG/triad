package id.mikuduo.app

import java.net.URI
import java.net.URLDecoder
import java.nio.charset.StandardCharsets
import java.util.Locale

enum class DownloadDecision {
    OFFICIAL_HTTPS,
    EXTERNAL_HTTPS,
    BLOB,
    DATA,
    BLOCK
}

data class DataUrlPayload(
    val mimeType: String,
    val isBase64: Boolean,
    val encodedBody: String
)

/**
 * Pure download policy and naming rules. The activity owns Android I/O, while
 * every decision that can leak a session or write a surprising file is kept
 * here and unit tested.
 */
object DownloadLogic {
    const val MAX_INLINE_BYTES: Long = 50L * 1024L * 1024L

    private val mimeExtensions = mapOf(
        "application/pdf" to "pdf",
        "application/vnd.android.package-archive" to "apk",
        "application/zip" to "zip",
        "application/x-zip-compressed" to "zip",
        "application/gzip" to "gz",
        "application/x-tar" to "tar",
        "application/json" to "json",
        "application/msword" to "doc",
        "application/vnd.openxmlformats-officedocument.wordprocessingml.document" to "docx",
        "application/vnd.ms-excel" to "xls",
        "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet" to "xlsx",
        "application/vnd.ms-powerpoint" to "ppt",
        "application/vnd.openxmlformats-officedocument.presentationml.presentation" to "pptx",
        "application/rtf" to "rtf",
        "text/plain" to "txt",
        "text/markdown" to "md",
        "text/csv" to "csv",
        "text/html" to "html",
        "image/jpeg" to "jpg",
        "image/png" to "png",
        "image/gif" to "gif",
        "image/webp" to "webp",
        "image/heic" to "heic",
        "image/heif" to "heif",
        "image/svg+xml" to "svg",
        "audio/mpeg" to "mp3",
        "audio/mp4" to "m4a",
        "audio/wav" to "wav",
        "audio/x-wav" to "wav",
        "audio/ogg" to "ogg",
        "video/mp4" to "mp4",
        "video/quicktime" to "mov",
        "video/webm" to "webm"
    )

    private val extensionMimes = mimeExtensions.entries
        .groupBy({ it.value }, { it.key })
        .mapValues { (_, values) -> values.first() } + mapOf(
        "jpeg" to "image/jpeg",
        "tgz" to "application/gzip",
        "rar" to "application/vnd.rar",
        "7z" to "application/x-7z-compressed",
        "epub" to "application/epub+zip",
        "odt" to "application/vnd.oasis.opendocument.text",
        "ods" to "application/vnd.oasis.opendocument.spreadsheet",
        "odp" to "application/vnd.oasis.opendocument.presentation"
    )

    // HTML stays a web page for navigation purposes; an explicit download
    // listener event for an HTML file is still handled by classify().
    val downloadableExtensions: Set<String> = extensionMimes.keys - "html"

    fun classify(url: String?, service: ServiceKind): DownloadDecision {
        val raw = url?.trim().orEmpty()
        if (raw.isBlank()) return DownloadDecision.BLOCK
        val lower = raw.lowercase(Locale.ROOT)
        return when {
            lower.startsWith("blob:") -> {
                val inner = raw.substring(5)
                if (UrlPolicy.decide(inner, service) == NavigationDecision.ALLOW_IN_WEBVIEW) {
                    DownloadDecision.BLOB
                } else {
                    DownloadDecision.BLOCK
                }
            }
            lower.startsWith("data:") ->
                if (parseDataUrl(raw) != null) DownloadDecision.DATA else DownloadDecision.BLOCK
            lower.startsWith("https://") -> when (UrlPolicy.decide(raw, service)) {
                NavigationDecision.ALLOW_IN_WEBVIEW -> DownloadDecision.OFFICIAL_HTTPS
                NavigationDecision.OPEN_EXTERNAL -> DownloadDecision.EXTERNAL_HTTPS
                NavigationDecision.BLOCK -> DownloadDecision.BLOCK
            }
            else -> DownloadDecision.BLOCK
        }
    }

    /** Cookie headers may only travel back to the selected official service. */
    fun mayAttachSessionCookie(url: String?, service: ServiceKind): Boolean =
        classify(url, service) == DownloadDecision.OFFICIAL_HTTPS

    fun looksLikeDownloadableFile(url: String?): Boolean {
        val path = runCatching { URI(url.orEmpty()).path }.getOrNull().orEmpty()
        val extension = path.substringAfterLast('.', "").lowercase(Locale.ROOT)
        return extension in downloadableExtensions
    }

    fun fileName(
        url: String?,
        contentDisposition: String?,
        mimeType: String?,
        suggestedName: String? = null
    ): String {
        val fromHeader = contentDispositionFileName(contentDisposition)
        val fromUrl = urlPathFileName(url)
        val genericStems = setOf("download", "file", "files", "attachment", "index", "api")
        fun useful(name: String?): String? = name?.trim()?.takeIf {
            it.isNotBlank() &&
                it.substringBeforeLast('.', it).lowercase(Locale.ROOT) !in genericStems &&
                it.substringBeforeLast('.', it).lowercase(Locale.ROOT) != "miku-duo-download"
        }
        val raw = useful(fromHeader)
            ?: useful(suggestedName)
            ?: useful(fromUrl)
            ?: "miku-duo-download"
        return ensureExtension(sanitize(raw), normalizeMime(mimeType))
    }

    fun isGenericFileName(fileName: String?): Boolean {
        val stem = fileName.orEmpty()
            .substringBeforeLast('.', fileName.orEmpty())
            .lowercase(Locale.ROOT)
        return stem.isBlank() || stem == "miku-duo-download" ||
            stem in setOf("download", "file", "files", "attachment", "index", "api")
    }

    fun sanitize(rawName: String?): String {
        val decoded = decodePercent(rawName.orEmpty())
        val leaf = decoded
            .substringAfterLast('/')
            .substringAfterLast('\\')
            .replace(Regex("[\\u0000-\\u001f\\u007f<>:\"|?*]"), "_")
            .replace(Regex("\\s+"), " ")
            .trim()
            .trim('.')
            .take(140)
            .trim()
            .trim('.')
        // Windows-reserved stems are harmless on Android, but avoiding them
        // keeps files portable when the user moves them to a PC.
        val stem = leaf.substringBefore('.').uppercase(Locale.ROOT)
        val safe = if (stem in setOf("CON", "PRN", "AUX", "NUL") ||
            Regex("^(COM|LPT)[1-9]$").matches(stem)
        ) {
            "_$leaf"
        } else {
            leaf
        }
        return safe.ifBlank { "miku-duo-download" }
    }

    fun ensureExtension(fileName: String, mimeType: String?): String {
        val clean = sanitize(fileName)
        val extension = clean.substringAfterLast('.', "").lowercase(Locale.ROOT)
        val mime = normalizeMime(mimeType)
        val wanted = mime?.let { mimeExtensions[it] }
        return when {
            extension.isNotBlank() && extension != "bin" && extension.length <= 12 -> clean
            wanted != null -> clean.substringBeforeLast('.', clean) + "." + wanted
            extension == "bin" -> clean
            else -> clean
        }
    }

    fun mimeType(fileName: String, reportedMimeType: String?): String {
        val reported = normalizeMime(reportedMimeType)
        if (reported != null && reported != "application/octet-stream") return reported
        val extension = fileName.substringAfterLast('.', "").lowercase(Locale.ROOT)
        return extensionMimes[extension] ?: reported ?: "application/octet-stream"
    }

    fun uniqueFileName(fileName: String, existingNames: Set<String>): String {
        val clean = sanitize(fileName)
        if (clean !in existingNames) return clean
        val dot = clean.lastIndexOf('.')
        val stem = if (dot > 0) clean.substring(0, dot) else clean
        val suffix = if (dot > 0) clean.substring(dot) else ""
        var index = 1
        while (true) {
            val candidate = "$stem ($index)$suffix"
            if (candidate !in existingNames) return candidate
            index++
        }
    }

    fun parseDataUrl(url: String?): DataUrlPayload? {
        val raw = url?.trim().orEmpty()
        if (!raw.startsWith("data:", ignoreCase = true)) return null
        val comma = raw.indexOf(',')
        if (comma < 0) return null
        val metadata = raw.substring(5, comma)
        val body = raw.substring(comma + 1)
        if (body.isBlank()) return null
        val parts = metadata.split(';').map { it.trim() }
        val mime = normalizeMime(parts.firstOrNull()) ?: "text/plain"
        val isBase64 = parts.any { it.equals("base64", ignoreCase = true) }
        val estimatedBytes = if (isBase64) {
            body.count { !it.isWhitespace() }.toLong() * 3L / 4L
        } else {
            body.length.toLong()
        }
        if (estimatedBytes > MAX_INLINE_BYTES) return null
        return DataUrlPayload(mime, isBase64, body)
    }

    fun normalizeMime(mimeType: String?): String? {
        val mime = mimeType.orEmpty()
            .substringBefore(';')
            .trim()
            .lowercase(Locale.ROOT)
        return mime.takeIf {
            Regex("^[a-z0-9][a-z0-9!#$&^_.+-]*/[a-z0-9][a-z0-9!#$&^_.+-]*$").matches(it)
        }
    }

    private fun contentDispositionFileName(header: String?): String? {
        if (header.isNullOrBlank()) return null
        Regex("filename\\*\\s*=\\s*([^;]+)", RegexOption.IGNORE_CASE)
            .find(header)?.groupValues?.getOrNull(1)?.trim()?.trim('"')?.let { value ->
                val encoded = value.substringAfter("''", value)
                return decodePercent(encoded)
            }
        Regex("filename\\s*=\\s*\"([^\"]*)\"", RegexOption.IGNORE_CASE)
            .find(header)?.groupValues?.getOrNull(1)?.let { return it }
        return Regex("filename\\s*=\\s*([^;]+)", RegexOption.IGNORE_CASE)
            .find(header)?.groupValues?.getOrNull(1)?.trim()?.trim('"')
    }

    private fun urlPathFileName(url: String?): String? {
        val raw = url?.trim().orEmpty()
        if (raw.startsWith("blob:", ignoreCase = true) ||
            raw.startsWith("data:", ignoreCase = true)
        ) {
            return null
        }
        val path = runCatching { URI(raw).path }.getOrNull() ?: return null
        return path.substringAfterLast('/').takeIf { it.isNotBlank() }
    }

    private fun decodePercent(value: String): String = runCatching {
        // URLDecoder turns plus into space, which is wrong in a file name.
        URLDecoder.decode(value.replace("+", "%2B"), StandardCharsets.UTF_8.name())
    }.getOrDefault(value)
}
