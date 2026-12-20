package id.mikuduo.app

import java.util.Locale

enum class CaptureKind {
    NONE,
    IMAGE,
    VIDEO,
    AUDIO
}

data class FileChooserPlan(
    val mimeTypes: List<String>,
    val intentType: String,
    val allowMultiple: Boolean,
    val captureKind: CaptureKind
)

/**
 * Pure decisions for WebView file upload, media permission, and downloads.
 * Keeping this separate from Android views makes the safety rules testable.
 */
object WebUploadLogic {
    private val extensionMimeTypes = mapOf(
        ".jpg" to "image/jpeg",
        ".jpeg" to "image/jpeg",
        ".png" to "image/png",
        ".gif" to "image/gif",
        ".webp" to "image/webp",
        ".heic" to "image/heic",
        ".heif" to "image/heif",
        ".pdf" to "application/pdf",
        ".txt" to "text/plain",
        ".md" to "text/markdown",
        ".csv" to "text/csv",
        ".json" to "application/json",
        ".zip" to "application/zip",
        ".doc" to "application/msword",
        ".docx" to "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
        ".xls" to "application/vnd.ms-excel",
        ".xlsx" to "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
        ".ppt" to "application/vnd.ms-powerpoint",
        ".pptx" to "application/vnd.openxmlformats-officedocument.presentationml.presentation",
        ".mp3" to "audio/mpeg",
        ".m4a" to "audio/mp4",
        ".wav" to "audio/wav",
        ".ogg" to "audio/ogg",
        ".mp4" to "video/mp4",
        ".mov" to "video/quicktime",
        ".webm" to "video/webm"
    )

    private val mimePattern = Regex(
        "^[a-z0-9][a-z0-9!#$&^_.+-]*/(?:\\*|[a-z0-9][a-z0-9!#$&^_.+-]*)$"
    )

    fun plan(
        acceptTypes: Array<String>?,
        allowMultiple: Boolean,
        captureEnabled: Boolean
    ): FileChooserPlan {
        val normalized = normalizeAcceptTypes(acceptTypes)
        return FileChooserPlan(
            mimeTypes = normalized,
            intentType = intentType(normalized),
            allowMultiple = allowMultiple,
            captureKind = captureKind(normalized, captureEnabled)
        )
    }

    fun normalizeAcceptTypes(acceptTypes: Array<String>?): List<String> {
        val values = acceptTypes.orEmpty()
            .flatMap { it.split(',') }
            .map { it.trim().lowercase(Locale.ROOT).substringBefore(';').trim() }
            .mapNotNull { value ->
                when {
                    value.isBlank() -> null
                    value.startsWith(".") -> extensionMimeTypes[value]
                    mimePattern.matches(value) -> value
                    else -> null
                }
            }
            .distinct()

        return when {
            values.isEmpty() || "*/*" in values -> listOf("*/*")
            else -> values
        }
    }

    fun intentType(mimeTypes: List<String>): String {
        if (mimeTypes.isEmpty() || "*/*" in mimeTypes) return "*/*"
        if (mimeTypes.size == 1) return mimeTypes.single()
        val topLevels = mimeTypes.map { it.substringBefore('/') }.distinct()
        return if (topLevels.size == 1) "${topLevels.single()}/*" else "*/*"
    }

    fun captureKind(mimeTypes: List<String>, captureEnabled: Boolean): CaptureKind {
        if (!captureEnabled) return CaptureKind.NONE
        return when {
            mimeTypes.any { it == "*/*" || it.startsWith("image/") } -> CaptureKind.IMAGE
            mimeTypes.any { it.startsWith("video/") } -> CaptureKind.VIDEO
            mimeTypes.any { it.startsWith("audio/") } -> CaptureKind.AUDIO
            else -> CaptureKind.NONE
        }
    }

    /**
     * Maps WebView media resources to Android runtime permissions. Unknown
     * resources, including protected media and MIDI, are never granted here.
     */
    fun androidPermissionsFor(resources: Array<String>?): Set<String> {
        val permissions = linkedSetOf<String>()
        resources.orEmpty().forEach { resource ->
            when (resource) {
                "android.webkit.resource.VIDEO_CAPTURE" ->
                    permissions += "android.permission.CAMERA"
                "android.webkit.resource.AUDIO_CAPTURE" ->
                    permissions += "android.permission.RECORD_AUDIO"
            }
        }
        return permissions
    }

    fun webViewResourcesFor(
        requestedResources: Array<String>?,
        grantedAndroidPermissions: Set<String>
    ): Array<String> = requestedResources.orEmpty().filter { resource ->
        when (resource) {
            "android.webkit.resource.VIDEO_CAPTURE" ->
                "android.permission.CAMERA" in grantedAndroidPermissions
            "android.webkit.resource.AUDIO_CAPTURE" ->
                "android.permission.RECORD_AUDIO" in grantedAndroidPermissions
            else -> false
        }
    }.toTypedArray()

    fun downloadAllowed(
        url: String?,
        service: ServiceKind = ServiceKind.MUSE
    ): Boolean = UrlPolicy.decide(url, service) == NavigationDecision.ALLOW_IN_WEBVIEW

    fun safeFileName(rawName: String?): String {
        val leaf = rawName.orEmpty()
            .substringAfterLast('/')
            .substringAfterLast('\\')
            .replace(Regex("[\\u0000-\\u001f\\u007f<>:\"|?*]"), "_")
            .trim()
            .trim('.')
            .take(120)
            .trim()
            .trim('.')
        return leaf.ifBlank { "miku-duo-download" }
    }
}
