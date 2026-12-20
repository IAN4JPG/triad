package id.mikuduo.app

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Stores only labels, roles, manual status, notes, and coordination tasks.
 * It never stores cookies, passwords, tokens, or WebView session data.
 * The payload is encrypted with AES-GCM using a non-exportable Android
 * Keystore key. The IV is stored beside the ciphertext, as required by GCM.
 */
class SecureStore(context: Context) {
    private val file = File(context.filesDir, FILE_NAME)

    fun load(): DuoState {
        if (!file.exists()) return DuoState()
        return runCatching {
            val envelope = JSONObject(file.readText(Charsets.UTF_8))
            val iv = Base64.decode(envelope.getString("iv"), Base64.NO_WRAP)
            val ciphertext = Base64.decode(envelope.getString("data"), Base64.NO_WRAP)
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(), GCMParameterSpec(128, iv))
            decodeState(JSONObject(String(cipher.doFinal(ciphertext), Charsets.UTF_8)))
        }.getOrElse {
            // A corrupt or key-invalidated local note must not crash the app.
            // We do not log the payload or exception details.
            DuoState()
        }
    }

    fun save(state: DuoState) {
        val plaintext = encodeState(state).toString().toByteArray(Charsets.UTF_8)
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

    private fun getOrCreateKey(): SecretKey {
        val keyStore = KeyStore.getInstance(KEYSTORE).apply { load(null) }
        (keyStore.getEntry(KEY_ALIAS, null) as? KeyStore.SecretKeyEntry)?.let {
            return it.secretKey
        }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE)
        generator.init(
            KeyGenParameterSpec.Builder(
                KEY_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .setRandomizedEncryptionRequired(true)
                .build()
        )
        return generator.generateKey()
    }

    private fun encodeState(state: DuoState): JSONObject {
        val accounts = JSONObject()
        AccountSlot.entries.forEach { slot ->
            val account = state.accounts.getValue(slot)
            accounts.put(
                slot.name,
                JSONObject()
                    .put("label", account.label)
                    .put("role", account.role)
                    .put("manualStatus", account.manualStatus)
            )
        }
        val tasks = JSONArray()
        state.tasks.forEach { task ->
            tasks.put(
                JSONObject()
                    .put("id", task.id)
                    .put("title", task.title)
                    .put("target", task.target.name)
                    .put("message", task.message)
                    .put("status", task.status.name)
                    .put("priority", task.priority.name)
                    .put("reviewResult", task.reviewResult)
                    .put("createdAtMillis", task.createdAtMillis)
            )
        }
        val missions = JSONArray()
        state.missions.forEach { mission ->
            val assignments = JSONArray()
            mission.assignments.forEach { assignment ->
                assignments.put(
                    JSONObject()
                        .put("worker", assignment.worker.name)
                        .put("status", assignment.status.name)
                        .put("resultSummary", assignment.resultSummary)
                        .put("reviewNote", assignment.reviewNote)
                )
            }
            missions.put(
                JSONObject()
                    .put("id", mission.id)
                    .put("title", mission.title)
                    .put("goal", mission.goal)
                    .put("boundaries", mission.boundaries)
                    .put("evidence", mission.evidence)
                    .put("forbidden", mission.forbidden)
                    .put("priority", mission.priority.name)
                    .put("leader", mission.leader.name)
                    .put("status", mission.status.name)
                    .put("createdAtMillis", mission.createdAtMillis)
                    .put("assignments", assignments)
            )
        }
        return JSONObject()
            .put("accounts", accounts)
            .put("tasks", tasks)
            .put("missions", missions)
            .put("coordinationNote", state.coordinationNote)
            .put("notificationsEnabled", state.notificationsEnabled)
            .put("assistedSendEnabled", state.assistedSendEnabled)
    }

    private fun decodeState(root: JSONObject): DuoState {
        val state = DuoState()
        val accounts = root.optJSONObject("accounts")
        AccountSlot.entries.forEach { slot ->
            val legacyName = when (slot) {
                AccountSlot.MUSE_LEADER -> "LEADER"
                AccountSlot.MUSE_WORKER -> "WORKER"
                else -> null
            }
            val item = accounts?.optJSONObject(slot.name)
                ?: legacyName?.let { accounts?.optJSONObject(it) }
                ?: return@forEach
            state.accounts[slot] = AccountSettings(
                label = item.optString("label", slot.defaultLabel).ifBlank { slot.defaultLabel },
                role = item.optString("role", slot.defaultRole).ifBlank { slot.defaultRole },
                manualStatus = item.optString("manualStatus", "Belum dicek")
            )
        }
        val tasks = root.optJSONArray("tasks") ?: JSONArray()
        for (index in 0 until tasks.length()) {
            val item = tasks.optJSONObject(index) ?: continue
            val target = AccountSlot.fromStoredName(
                item.optString("target", AccountSlot.MUSE_WORKER.name)
            ) ?: AccountSlot.MUSE_WORKER
            val status = runCatching {
                TaskStatus.valueOf(item.optString("status", TaskStatus.DRAFT.name))
            }.getOrDefault(TaskStatus.DRAFT)
            val priority = runCatching {
                TaskPriority.valueOf(item.optString("priority", TaskPriority.NORMAL.name))
            }.getOrDefault(TaskPriority.NORMAL)
            state.tasks += CoordinationTask(
                id = item.optString("id").ifBlank { java.util.UUID.randomUUID().toString() },
                title = item.optString("title", "Tugas tanpa judul"),
                target = target,
                message = item.optString("message"),
                status = status,
                priority = priority,
                reviewResult = item.optString("reviewResult"),
                createdAtMillis = item.optLong("createdAtMillis", System.currentTimeMillis())
            )
        }
        // Data versi lama tidak punya kunci missions. Itu normal saat update
        // menimpa: misi mulai kosong, akun tugas dan catatan lama tetap utuh.
        val missions = root.optJSONArray("missions") ?: JSONArray()
        for (index in 0 until missions.length()) {
            val item = missions.optJSONObject(index) ?: continue
            val leader = AccountSlot.fromStoredName(
                item.optString("leader", AccountSlot.MUSE_LEADER.name)
            ) ?: AccountSlot.MUSE_LEADER
            val assignments = mutableListOf<WorkerAssignment>()
            val rawAssignments = item.optJSONArray("assignments") ?: JSONArray()
            for (aIndex in 0 until rawAssignments.length()) {
                val raw = rawAssignments.optJSONObject(aIndex) ?: continue
                val worker = AccountSlot.fromStoredName(raw.optString("worker")) ?: continue
                val assignmentStatus = runCatching {
                    MissionStatus.valueOf(raw.optString("status", MissionStatus.BRIEF_READY.name))
                }.getOrDefault(MissionStatus.BRIEF_READY)
                assignments += WorkerAssignment(
                    worker = worker,
                    status = assignmentStatus,
                    resultSummary = raw.optString("resultSummary"),
                    reviewNote = raw.optString("reviewNote")
                )
            }
            if (assignments.isEmpty()) continue
            val mission = OrchestraMission(
                id = item.optString("id").ifBlank { java.util.UUID.randomUUID().toString() },
                title = item.optString("title", "Misi tanpa judul"),
                goal = item.optString("goal"),
                boundaries = item.optString("boundaries"),
                evidence = item.optString("evidence"),
                forbidden = item.optString("forbidden"),
                priority = runCatching {
                    TaskPriority.valueOf(item.optString("priority", TaskPriority.NORMAL.name))
                }.getOrDefault(TaskPriority.NORMAL),
                leader = leader,
                assignments = assignments,
                createdAtMillis = item.optLong("createdAtMillis", System.currentTimeMillis())
            )
            OrchestraLogic.syncMissionStatus(mission)
            state.missions += mission
        }
        state.coordinationNote = root.optString("coordinationNote")
        state.notificationsEnabled = root.optBoolean("notificationsEnabled", false)
        // Data lama belum punya kunci ini. Default aktif hanya karena fitur
        // diminta eksplisit pengguna; preview dan konfirmasi tetap wajib.
        state.assistedSendEnabled = root.optBoolean("assistedSendEnabled", true)
        return state
    }

    private companion object {
        const val FILE_NAME = "coordination.enc.json"
        const val KEYSTORE = "AndroidKeyStore"
        const val KEY_ALIAS = "miku_duo_coordination_v1"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
    }
}
