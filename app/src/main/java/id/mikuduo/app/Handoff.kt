package id.mikuduo.app

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedOutputStream
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.security.KeyStore
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

data class HandoffFile(
    val id: String,
    val code: String,
    val title: String,
    val sender: String,
    val status: String,
    val note: String,
    val filename: String,
    val contentType: String,
    val size: Long,
    val sha256: String,
    val createdAt: String
)

data class HandoffUploadDraft(
    val code: String,
    val title: String,
    val sender: String,
    val status: String,
    val note: String
)

data class HandoffCredentials(
    var passphrase: String = "",
    var token: String = "",
    var notificationsEnabled: Boolean = false,
    var baselineReady: Boolean = false,
    var knownIds: MutableSet<String> = mutableSetOf()
) {
    val loggedIn: Boolean get() = passphrase.isNotBlank() && token.isNotBlank()
}

class HandoffException(message: String, val statusCode: Int = 0) : Exception(message)

object HandoffLogic {
    const val BASE_URL = "https://example.invalid"
    const val MAX_FILE_BYTES = 20L * 1024L * 1024L
    val senders = listOf("Worker", "Leader", "User")
    val statuses = listOf("Hasil masuk", "Brief", "Dikerjakan", "Direview", "Perlu revisi", "Selesai")
    private val codePattern = Regex("^[A-Z0-9][A-Z0-9._-]{1,39}$")

    fun normalizeCode(value: String): String = value.trim().uppercase(Locale.US)
    fun validCode(value: String): Boolean = codePattern.matches(normalizeCode(value))
    fun validPassphrase(value: String): Boolean = value.length in 12..256
    fun validDraft(draft: HandoffUploadDraft): Boolean =
        validCode(draft.code) && draft.title.trim().isNotEmpty() &&
            draft.sender in senders && draft.status in statuses

    fun parseFiles(json: String): List<HandoffFile> {
        val root = JSONObject(json)
        val array = root.optJSONArray("files") ?: JSONArray()
        return buildList {
            for (index in 0 until array.length()) {
                val item = array.optJSONObject(index) ?: continue
                val id = item.optString("id")
                if (id.isBlank()) continue
                add(
                    HandoffFile(
                        id = id,
                        code = item.optString("code"),
                        title = item.optString("title"),
                        sender = item.optString("sender"),
                        status = item.optString("status"),
                        note = item.optString("note"),
                        filename = item.optString("filename", "berkas"),
                        contentType = item.optString("contentType", "application/octet-stream"),
                        size = item.optLong("size", 0L),
                        sha256 = item.optString("sha256"),
                        createdAt = item.optString("createdAt")
                    )
                )
            }
        }.sortedByDescending { it.createdAt }
    }

    fun filterFiles(files: List<HandoffFile>, sender: String?, status: String?): List<HandoffFile> =
        files.filter { (sender == null || it.sender == sender) && (status == null || it.status == status) }

    fun newFiles(files: List<HandoffFile>, knownIds: Set<String>, baselineReady: Boolean): List<HandoffFile> =
        if (!baselineReady) emptyList() else files.filter { it.id !in knownIds }

    fun shortHash(hash: String): String = hash.take(12).ifBlank { "tanpa hash" }

    fun formatSize(bytes: Long): String = when {
        bytes < 1024L -> "$bytes B"
        bytes < 1024L * 1024L -> String.format(Locale.US, "%.1f KB", bytes / 1024.0)
        else -> String.format(Locale.US, "%.2f MB", bytes / (1024.0 * 1024.0))
    }

    fun formatTime(iso: String): String = runCatching {
        val parser = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }
        val date: Date = parser.parse(iso) ?: return iso
        SimpleDateFormat("d MMM yyyy HH.mm", Locale("id", "ID")).format(date)
    }.getOrDefault(iso)

    fun safeDownloadName(name: String): String =
        name.replace(Regex("[\\\\/:*?\"<>|\\u0000-\\u001f]"), "_").trim()
            .take(180).ifBlank { "berkas-handoff" }
}

/** Encrypted local Handoff session. Passphrase and token never enter logs. */
class HandoffStore(context: Context) {
    private val file = File(context.filesDir, FILE_NAME)

    fun load(): HandoffCredentials {
        if (!file.exists()) return HandoffCredentials()
        return runCatching {
            val envelope = JSONObject(file.readText(Charsets.UTF_8))
            val iv = Base64.decode(envelope.getString("iv"), Base64.NO_WRAP)
            val ciphertext = Base64.decode(envelope.getString("data"), Base64.NO_WRAP)
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(), GCMParameterSpec(128, iv))
            val root = JSONObject(String(cipher.doFinal(ciphertext), Charsets.UTF_8))
            val known = mutableSetOf<String>()
            val array = root.optJSONArray("knownIds") ?: JSONArray()
            for (index in 0 until array.length()) array.optString(index).takeIf { it.isNotBlank() }?.let(known::add)
            HandoffCredentials(
                passphrase = root.optString("passphrase"),
                token = root.optString("token"),
                notificationsEnabled = root.optBoolean("notificationsEnabled", false),
                baselineReady = root.optBoolean("baselineReady", false),
                knownIds = known
            )
        }.getOrElse { HandoffCredentials() }
    }

    fun save(credentials: HandoffCredentials) {
        val known = JSONArray().apply { credentials.knownIds.sorted().forEach(::put) }
        val plaintext = JSONObject()
            .put("passphrase", credentials.passphrase)
            .put("token", credentials.token)
            .put("notificationsEnabled", credentials.notificationsEnabled)
            .put("baselineReady", credentials.baselineReady)
            .put("knownIds", known)
            .toString().toByteArray(Charsets.UTF_8)
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
        val envelope = JSONObject()
            .put("version", 1)
            .put("iv", Base64.encodeToString(cipher.iv, Base64.NO_WRAP))
            .put("data", Base64.encodeToString(cipher.doFinal(plaintext), Base64.NO_WRAP))
        val temp = File(file.parentFile, "$FILE_NAME.tmp")
        temp.writeText(envelope.toString(), Charsets.UTF_8)
        if (!temp.renameTo(file)) {
            file.writeText(envelope.toString(), Charsets.UTF_8)
            temp.delete()
        }
    }

    fun saveSafely(credentials: HandoffCredentials): Boolean =
        runCatching { save(credentials) }.isSuccess

    fun clearSession() {
        val current = load()
        save(current.copy(passphrase = "", token = "", notificationsEnabled = false, baselineReady = false, knownIds = mutableSetOf()))
    }

    private fun getOrCreateKey(): SecretKey {
        val keyStore = KeyStore.getInstance(KEYSTORE).apply { load(null) }
        (keyStore.getEntry(KEY_ALIAS, null) as? KeyStore.SecretKeyEntry)?.let { return it.secretKey }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE)
        generator.init(
            KeyGenParameterSpec.Builder(KEY_ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .setRandomizedEncryptionRequired(true)
                .build()
        )
        return generator.generateKey()
    }

    private companion object {
        const val FILE_NAME = "handoff.enc.json"
        const val KEYSTORE = "AndroidKeyStore"
        const val KEY_ALIAS = "triad_handoff_v1"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
    }
}

class HandoffApi {
    fun status(token: String): Pair<Boolean, Boolean> {
        val root = JSONObject(request("GET", "/api/status", token = token))
        return root.optBoolean("setupRequired", false) to root.optBoolean("authenticated", false)
    }

    fun setup(passphrase: String): String = auth("/api/setup", passphrase)
    fun login(passphrase: String): String = auth("/api/login", passphrase)

    fun logout(token: String) {
        request("POST", "/api/logout", token = token)
    }

    fun files(token: String): List<HandoffFile> =
        HandoffLogic.parseFiles(request("GET", "/api/files", token = token))

    fun upload(
        token: String,
        draft: HandoffUploadDraft,
        filename: String,
        mimeType: String,
        size: Long,
        input: InputStream
    ): HandoffFile {
        if (size > HandoffLogic.MAX_FILE_BYTES) throw HandoffException("File melewati 20 MB.")
        val boundary = "TriadHandoff" + System.nanoTime().toString(16)
        val connection = open("/api/files", "POST", token).apply {
            doOutput = true
            setRequestProperty("Content-Type", "multipart/form-data; boundary=$boundary")
            setChunkedStreamingMode(64 * 1024)
        }
        BufferedOutputStream(connection.outputStream).use { output ->
            fun field(name: String, value: String) {
                output.write("--$boundary\r\nContent-Disposition: form-data; name=\"$name\"\r\n\r\n$value\r\n".toByteArray(Charsets.UTF_8))
            }
            field("code", HandoffLogic.normalizeCode(draft.code))
            field("title", draft.title.trim().take(160))
            field("sender", draft.sender)
            field("status", draft.status)
            field("note", draft.note.trim().take(1000))
            val safeName = HandoffLogic.safeDownloadName(filename).replace("\"", "_")
            output.write(
                ("--$boundary\r\nContent-Disposition: form-data; name=\"file\"; filename=\"$safeName\"\r\n" +
                    "Content-Type: ${mimeType.ifBlank { "application/octet-stream" }}\r\n\r\n").toByteArray(Charsets.UTF_8)
            )
            input.use { it.copyTo(output, 64 * 1024) }
            output.write("\r\n--$boundary--\r\n".toByteArray(Charsets.UTF_8))
        }
        val response = readResponse(connection)
        val file = JSONObject(response).optJSONObject("file") ?: throw HandoffException("Respons unggah tidak lengkap.")
        return HandoffLogic.parseFiles(JSONObject().put("files", JSONArray().put(file)).toString()).first()
    }

    fun download(token: String, file: HandoffFile, output: OutputStream) {
        val encodedId = URLEncoder.encode(file.id, Charsets.UTF_8.name()).replace("+", "%20")
        val connection = open("/api/files/$encodedId/download", "GET", token)
        val code = connection.responseCode
        if (code !in 200..299) {
            val body = runCatching { connection.errorStream?.bufferedReader()?.readText().orEmpty() }.getOrDefault("")
            throw HandoffException(errorMessage(body, code), code)
        }
        connection.inputStream.use { it.copyTo(output, 64 * 1024) }
    }

    private fun auth(path: String, passphrase: String): String {
        val body = JSONObject().put("passphrase", passphrase).toString()
        val root = JSONObject(request("POST", path, body = body, contentType = "application/json"))
        return root.optString("token").ifBlank { throw HandoffException("Sesi Handoff tidak diterima.") }
    }

    private fun request(
        method: String,
        path: String,
        token: String = "",
        body: String? = null,
        contentType: String? = null
    ): String {
        val connection = open(path, method, token)
        if (body != null) {
            connection.doOutput = true
            if (contentType != null) connection.setRequestProperty("Content-Type", contentType)
            connection.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
        }
        return readResponse(connection)
    }

    private fun open(path: String, method: String, token: String): HttpURLConnection =
        (URL(HandoffLogic.BASE_URL + path).openConnection() as HttpURLConnection).apply {
            requestMethod = method
            connectTimeout = 15_000
            readTimeout = 60_000
            useCaches = false
            setRequestProperty("Accept", "application/json")
            setRequestProperty("x-triad-csrf", "1")
            if (token.isNotBlank()) setRequestProperty("Authorization", "Bearer $token")
        }

    private fun readResponse(connection: HttpURLConnection): String {
        val code = connection.responseCode
        val stream = if (code in 200..299) connection.inputStream else connection.errorStream
        val body = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
        if (code !in 200..299) throw HandoffException(errorMessage(body, code), code)
        return body
    }

    private fun errorMessage(body: String, code: Int): String =
        runCatching { JSONObject(body).optString("error") }.getOrDefault("")
            .ifBlank { "Triad Handoff menolak permintaan ($code)." }
}
