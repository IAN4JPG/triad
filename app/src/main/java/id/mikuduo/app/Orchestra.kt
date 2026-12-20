package id.mikuduo.app

import java.util.UUID

/**
 * Mode Orkestra semi otomatis tanpa API key.
 *
 * Aplikasi membuat brief, membuka ruang resmi yang tepat, dan mencatat status
 * lokal. Aplikasi tidak membaca riwayat chat Muse, Claude, atau Gemini dan
 * tidak mengirim pesan diam diam. Kirim terbantu hanya berjalan sesudah
 * preview lengkap dan ketuk Kirim sekarang dari pengguna, lalu memeriksa
 * composer kosong atau terisi persis dan tombol kirim spesifik layanan.
 * Salin atau Bagikan manual tetap tersedia sebagai fallback.
 */
enum class MissionStatus(val label: String) {
    DRAFT("Draf"),
    BRIEF_READY("Brief siap"),
    SENT_MANUAL("Dikirim manual"),
    SENT_ASSISTED("Terkirim terbantu"),
    WORKING("Dikerjakan"),
    RESULT_IN("Hasil masuk"),
    LEADER_REVIEW("Review Leader"),
    NEEDS_FIX("Perlu perbaikan"),
    DONE("Selesai");

    fun next(): MissionStatus = when (this) {
        DRAFT -> BRIEF_READY
        BRIEF_READY -> SENT_MANUAL
        SENT_MANUAL -> WORKING
        SENT_ASSISTED -> WORKING
        WORKING -> RESULT_IN
        RESULT_IN -> LEADER_REVIEW
        LEADER_REVIEW -> DONE
        NEEDS_FIX -> WORKING
        DONE -> DONE
    }
}

data class WorkerAssignment(
    val worker: AccountSlot,
    var status: MissionStatus = MissionStatus.BRIEF_READY,
    var resultSummary: String = "",
    var reviewNote: String = ""
)

data class OrchestraMission(
    val id: String = UUID.randomUUID().toString(),
    var title: String,
    var goal: String,
    var boundaries: String = "",
    var evidence: String = "",
    var forbidden: String = "",
    var priority: TaskPriority = TaskPriority.NORMAL,
    var leader: AccountSlot = AccountSlot.MUSE_LEADER,
    val assignments: MutableList<WorkerAssignment> = mutableListOf(),
    var status: MissionStatus = MissionStatus.BRIEF_READY,
    val createdAtMillis: Long = System.currentTimeMillis()
) {
    val workers: List<AccountSlot> get() = assignments.map { it.worker }
}

object RoleTemplates {
    fun defaultRole(slot: AccountSlot): String = when (slot) {
        AccountSlot.MUSE_LEADER -> "Koordinator utama: membagi misi, memberi brief, mereview bukti, dan memutuskan selesai atau perlu perbaikan."
        AccountSlot.MUSE_WORKER -> "Worker umum: mengerjakan tugas, mengembalikan hasil dan bukti, lalu memperbaiki sesuai review Leader."
        AccountSlot.CLAUDE_LEADER -> "Leader coding dan review: merancang solusi, memeriksa kualitas, dan memberi koreksi teknis."
        AccountSlot.CLAUDE_WORKER -> "Worker coding dan review: menulis atau memeriksa kode, menguji, dan melaporkan bukti hasil tes."
        AccountSlot.GEMINI_LEADER -> "Leader riset: menyusun pertanyaan, membandingkan sumber, dan menyimpulkan temuan."
        AccountSlot.GEMINI_WORKER -> "Worker riset dan ide: mencari informasi, memberi opsi, dan mencatat sumber atau alasan."
    }

    /** Peran tersimpan pengguna menang; template hanya pengisi awal. */
    fun effectiveRole(slot: AccountSlot, storedRole: String): String {
        val clean = storedRole.trim()
        return if (clean.isBlank() || clean == slot.roleKind.label) {
            defaultRole(slot)
        } else {
            clean
        }
    }
}

object OrchestraLogic {
    const val MAX_WORKERS = 2

    fun validateWorkers(leader: AccountSlot, workers: List<AccountSlot>): String? = when {
        workers.isEmpty() -> "Pilih minimal satu Worker."
        workers.size > MAX_WORKERS -> "Maksimal dua Worker untuk satu misi."
        workers.distinct().size != workers.size -> "Worker tidak boleh dobel."
        leader in workers -> "Leader tidak boleh menjadi Worker di misi yang sama."
        workers.any { it.roleKind != AccountRole.WORKER } ->
            "Worker harus dari ruang Worker Muse, Claude, atau Gemini."
        else -> null
    }

    fun createMission(
        title: String,
        goal: String,
        boundaries: String,
        evidence: String,
        forbidden: String,
        priority: TaskPriority,
        leader: AccountSlot,
        workers: List<AccountSlot>
    ): OrchestraMission {
        require(title.isNotBlank()) { "Judul misi wajib diisi." }
        require(goal.isNotBlank()) { "Tujuan misi wajib diisi." }
        validateWorkers(leader, workers)?.let { throw IllegalArgumentException(it) }
        return OrchestraMission(
            title = title.trim(),
            goal = goal.trim(),
            boundaries = boundaries.trim(),
            evidence = evidence.trim(),
            forbidden = forbidden.trim(),
            priority = priority,
            leader = leader,
            assignments = workers.map { WorkerAssignment(it) }.toMutableList(),
            status = MissionStatus.BRIEF_READY
        )
    }

    /** Status misi diturunkan dari status assignment, bukan ditebak. */
    fun deriveMissionStatus(mission: OrchestraMission): MissionStatus {
        if (mission.assignments.isEmpty()) return MissionStatus.DRAFT
        val statuses = mission.assignments.map { it.status }
        return when {
            statuses.all { it == MissionStatus.DONE } -> MissionStatus.DONE
            statuses.any { it == MissionStatus.NEEDS_FIX } -> MissionStatus.NEEDS_FIX
            statuses.any { it == MissionStatus.LEADER_REVIEW } -> MissionStatus.LEADER_REVIEW
            statuses.any { it == MissionStatus.RESULT_IN } -> MissionStatus.RESULT_IN
            statuses.any { it == MissionStatus.WORKING } -> MissionStatus.WORKING
            statuses.any { it == MissionStatus.SENT_ASSISTED } -> MissionStatus.SENT_ASSISTED
            statuses.any { it == MissionStatus.SENT_MANUAL } -> MissionStatus.SENT_MANUAL
            else -> MissionStatus.BRIEF_READY
        }
    }

    fun syncMissionStatus(mission: OrchestraMission): MissionStatus {
        mission.status = deriveMissionStatus(mission)
        return mission.status
    }

    fun sorted(missions: List<OrchestraMission>): List<OrchestraMission> =
        missions.sortedWith(
            compareBy<OrchestraMission> { it.status == MissionStatus.DONE }
                .thenByDescending { it.priority.rank }
                .thenByDescending { it.createdAtMillis }
        )

    fun activeCount(missions: List<OrchestraMission>): Int =
        missions.count { it.status != MissionStatus.DONE }
}

object OrchestraBriefs {
    private fun orDefault(value: String, fallback: String): String =
        value.trim().ifBlank { fallback }

    fun workerBrief(
        mission: OrchestraMission,
        assignment: WorkerAssignment,
        leaderRole: String,
        workerRole: String
    ): String = buildString {
        appendLine("BRIEF MISI: ${mission.title}")
        appendLine()
        appendLine("Peranmu: ${assignment.worker.displayName}. $workerRole")
        appendLine("Leader: ${mission.leader.displayName}. $leaderRole")
        appendLine("Prioritas: ${mission.priority.label}")
        appendLine()
        appendLine("Tujuan:")
        appendLine(mission.goal)
        appendLine()
        appendLine("Tugas spesifikmu:")
        appendLine(
            "Kerjakan bagian yang sesuai peranmu untuk mencapai tujuan di atas. " +
                "Fokus pada hasil yang bisa diperiksa Leader, bukan janji."
        )
        appendLine()
        appendLine("Batas kerja:")
        appendLine(orDefault(mission.boundaries, "Kerjakan hanya ruang lingkup misi ini. Tanyakan hal yang belum jelas sebelum melangkah jauh."))
        appendLine()
        appendLine("Bukti yang harus dikembalikan:")
        appendLine(orDefault(mission.evidence, "Ringkasan hasil, langkah yang dilakukan, dan bukti yang bisa diverifikasi Leader."))
        appendLine()
        appendLine("Hal yang dilarang:")
        appendLine(orDefault(mission.forbidden, "Jangan mengarang hasil atau bukti."))
        appendLine(
            "Dilarang melakukan aksi berisiko tanpa tiket eksplisit pengguna: submit, transaksi, " +
                "posting, hapus data, ubah akun, atau memakai kredensial. Berhenti dan laporkan bila " +
                "langkah berikutnya termasuk kategori itu."
        )
        appendLine()
        appendLine("Format balasan:")
        appendLine("1. Hasil")
        appendLine("2. Bukti")
        appendLine("3. Kendala atau risiko")
        appendLine("4. Usulan langkah berikutnya")
        if (assignment.reviewNote.isNotBlank()) {
            appendLine()
            appendLine("Catatan perbaikan dari review sebelumnya:")
            appendLine(assignment.reviewNote.trim())
        }
    }.trim()

    fun reviewBrief(
        mission: OrchestraMission,
        assignment: WorkerAssignment,
        leaderRole: String
    ): String = buildString {
        appendLine("REVIEW MISI: ${mission.title}")
        appendLine()
        appendLine("Peranmu: ${mission.leader.displayName}. $leaderRole")
        appendLine("Worker yang direview: ${assignment.worker.displayName}")
        appendLine("Prioritas: ${mission.priority.label}")
        appendLine()
        appendLine("Tujuan misi:")
        appendLine(mission.goal)
        appendLine()
        appendLine("Batas kerja:")
        appendLine(orDefault(mission.boundaries, "Sesuai brief awal."))
        appendLine()
        appendLine("Bukti yang diminta:")
        appendLine(orDefault(mission.evidence, "Ringkasan hasil dan bukti yang bisa diverifikasi."))
        appendLine()
        appendLine("Hasil Worker yang dicatat pengguna:")
        appendLine(orDefault(assignment.resultSummary, "Belum ada ringkasan hasil. Minta Worker melengkapi bukti dulu."))
        appendLine()
        appendLine("Tugas reviewmu:")
        appendLine(
            "Periksa apakah hasil dan bukti benar benar memenuhi tujuan. Sebutkan yang terbukti, " +
                "yang kurang, dan risiko yang tersisa. Akhiri dengan satu keputusan jelas: " +
                "SELESAI atau PERLU PERBAIKAN, plus instruksi perbaikan yang spesifik bila perlu."
        )
        appendLine()
        appendLine(
            "Dilarang menyetujui aksi berisiko tanpa tiket eksplisit pengguna: submit, transaksi, " +
                "posting, hapus data, ubah akun, atau memakai kredensial."
        )
    }.trim()
}

/**
 * Aturan update menimpa. Android hanya mengizinkan update bila package sama,
 * sertifikat penandatangan sama, dan version code lebih tinggi. Fungsi ini
 * murni agar bisa diuji tanpa perangkat.
 */
object UpdateCompatibility {
    const val PACKAGE_NAME = "id.mikuduo.app"

    fun canUpdateOver(
        installedPackage: String,
        installedVersionCode: Long,
        installedCertSha256: String,
        candidatePackage: String,
        candidateVersionCode: Long,
        candidateCertSha256: String
    ): Boolean =
        installedPackage == PACKAGE_NAME &&
            candidatePackage == PACKAGE_NAME &&
            candidateVersionCode > installedVersionCode &&
            installedCertSha256.isNotBlank() &&
            installedCertSha256.equals(candidateCertSha256, ignoreCase = true)
}
