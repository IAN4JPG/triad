package id.mikuduo.app

import java.util.UUID

enum class ServiceKind(val label: String, val startUrl: String) {
    MUSE("Muse", "https://muse.ai/"),
    CLAUDE("Claude", "https://claude.ai/"),
    GEMINI("Gemini", "https://gemini.google.com/")
}

enum class AccountRole(val label: String) {
    LEADER("Leader"),
    WORKER("Worker")
}

enum class AccountSlot(
    val service: ServiceKind,
    val roleKind: AccountRole,
    val profileName: String,
    val defaultLabel: String,
    val defaultRole: String
) {
    MUSE_LEADER(ServiceKind.MUSE, AccountRole.LEADER, "miku_duo_leader", "Muse Leader", "Leader"),
    MUSE_WORKER(ServiceKind.MUSE, AccountRole.WORKER, "miku_duo_worker", "Muse Worker", "Worker"),
    CLAUDE_LEADER(ServiceKind.CLAUDE, AccountRole.LEADER, "miku_duo_claude_leader", "Claude Leader", "Leader"),
    CLAUDE_WORKER(ServiceKind.CLAUDE, AccountRole.WORKER, "miku_duo_claude_worker", "Claude Worker", "Worker"),
    GEMINI_LEADER(ServiceKind.GEMINI, AccountRole.LEADER, "miku_duo_gemini_leader", "Gemini Leader", "Leader"),
    GEMINI_WORKER(ServiceKind.GEMINI, AccountRole.WORKER, "miku_duo_gemini_worker", "Gemini Worker", "Worker");

    val displayName: String get() = "${service.label} ${roleKind.label}"

    companion object {
        fun of(service: ServiceKind, role: AccountRole): AccountSlot =
            entries.first { it.service == service && it.roleKind == role }

        fun fromStoredName(name: String?): AccountSlot? = when (name) {
            "LEADER" -> MUSE_LEADER
            "WORKER" -> MUSE_WORKER
            else -> entries.firstOrNull { it.name == name }
        }
    }
}
enum class TaskStatus(val label: String) {
    DRAFT("Draf"),
    SENT("Diteruskan"),
    REVIEW("Perlu review"),
    DONE("Selesai");

    fun next(): TaskStatus = when (this) {
        DRAFT -> SENT
        SENT -> REVIEW
        REVIEW -> DONE
        DONE -> DONE
    }
}

enum class TaskPriority(val label: String, val rank: Int) {
    LOW("Santai", 0),
    NORMAL("Normal", 1),
    HIGH("Penting", 2)
}

data class AccountSettings(
    var label: String,
    var role: String,
    var manualStatus: String = "Belum dicek"
)

data class CoordinationTask(
    val id: String = UUID.randomUUID().toString(),
    var title: String,
    var target: AccountSlot,
    var message: String,
    var status: TaskStatus = TaskStatus.DRAFT,
    var priority: TaskPriority = TaskPriority.NORMAL,
    var reviewResult: String = "",
    val createdAtMillis: Long = System.currentTimeMillis()
)

data class DuoState(
    val accounts: MutableMap<AccountSlot, AccountSettings> = AccountSlot.entries.associateWith { slot ->
        AccountSettings(slot.defaultLabel, slot.defaultRole)
    }.toMutableMap(),
    val tasks: MutableList<CoordinationTask> = mutableListOf(),
    val missions: MutableList<OrchestraMission> = mutableListOf(),
    var coordinationNote: String = "",
    var notificationsEnabled: Boolean = false,
    // Pengguna eksplisit meminta kirim terbantu pada 19 Des 2026, jadi
    // sakelar mulai aktif. Setiap kirim tetap wajib preview lengkap dan satu
    // ketuk Kirim sekarang, dan sakelar bisa dimatikan kapan saja.
    var assistedSendEnabled: Boolean = true
)

object TaskBoard {
    fun visible(tasks: List<CoordinationTask>, filter: TaskStatus?): List<CoordinationTask> =
        tasks.asSequence()
            .filter { filter == null || it.status == filter }
            .sortedWith(
                compareBy<CoordinationTask> { it.status == TaskStatus.DONE }
                    .thenByDescending { it.priority.rank }
                    .thenByDescending { it.createdAtMillis }
            )
            .toList()

    fun activeCount(tasks: List<CoordinationTask>): Int =
        tasks.count { it.status != TaskStatus.DONE }

    fun reviewCount(tasks: List<CoordinationTask>): Int =
        tasks.count { it.status == TaskStatus.REVIEW }

    fun doneCount(tasks: List<CoordinationTask>): Int =
        tasks.count { it.status == TaskStatus.DONE }
}


enum class WorkGroup(val label: String) {
    WAITING("Menunggu"),
    PROCESSING("Sedang diproses"),
    DONE("Selesai")
}

object WorkGrouping {
    fun mission(status: MissionStatus): WorkGroup = when (status) {
        MissionStatus.DRAFT, MissionStatus.BRIEF_READY -> WorkGroup.WAITING
        MissionStatus.DONE -> WorkGroup.DONE
        else -> WorkGroup.PROCESSING
    }

    fun task(status: TaskStatus): WorkGroup = when (status) {
        TaskStatus.DRAFT -> WorkGroup.WAITING
        TaskStatus.DONE -> WorkGroup.DONE
        else -> WorkGroup.PROCESSING
    }

    fun handoff(status: String): WorkGroup = when (status) {
        "Selesai" -> WorkGroup.DONE
        "Dikerjakan", "Direview", "Perlu revisi" -> WorkGroup.PROCESSING
        else -> WorkGroup.WAITING
    }
}

object KeyboardInsetSpec {
    /**
     * Absolute bottom padding for the content container in edge-to-edge
     * mode. The IME inset already includes the navigation-bar area, so
     * the correct value is max(system, ime), never system + ime. Setting
     * this absolute value on every animation frame is idempotent: the
     * same inset always produces the same padding and cannot accumulate
     * into a second resize.
     */
    fun contentBottomPaddingPx(
        systemBottomPx: Int,
        imeBottomPx: Int,
        imeVisible: Boolean
    ): Int = maxOf(
        systemBottomPx.coerceAtLeast(0),
        if (imeVisible) imeBottomPx.coerceAtLeast(0) else 0
    )
}

object AccountLayoutSpec {
    // Minimal one-row top bar: two separated selector groups plus the
    // coordination and info icons. Group meaning stays in accessible
    // labels and tooltips instead of visible Model/Peran captions.
    const val topBarHeightDp: Int = 56
    const val selectorHeightDp: Int = 48
    const val selectorLabelHeightDp: Int = 0
    const val selectorAvatarDp: Int = 0
    const val chromeHeightDp: Int = topBarHeightDp

    fun totalChromeWithInsetDp(statusBarInsetDp: Int): Int =
        chromeHeightDp + statusBarInsetDp.coerceAtLeast(0)

    data class TopBarMetrics(
        val iconButtonDp: Int,
        val outerPaddingDp: Int,
        val gapDp: Int,
        val serviceShellDp: Int,
        val roleShellDp: Int,
        val itemDp: Float,
        val labelMaxSp: Float
    )

    /**
     * Top bar budget with three real gaps: coordination to Model, Model to
     * Peran, and Peran to info. At 320dp icon targets are 40dp and each
     * selector item remains about 43dp wide by 48dp high. Wider phones get
     * 44 to 48dp icons and selector items above 48dp where space allows.
     */
    fun topBarMetrics(widthDp: Int, fontScale: Float = 1f): TopBarMetrics {
        val width = widthDp.coerceAtLeast(280)
        val icon = when {
            width < 350 -> 40
            width < 390 -> 44
            else -> 48
        }
        val outer = if (width < 350) 4 else 6
        val gap = if (width < 350) 6 else 8
        val available = (width - outer * 2 - icon * 2 - gap * 3).coerceAtLeast(180)
        val service = available * 3 / 5
        val role = available - service
        val item = minOf(service / 3f, role / 2f)
        val baseLabel = when {
            item >= 54f -> 12.5f
            item >= 49f -> 12f
            item >= 45f -> 11.5f
            else -> 11f
        }
        val label = if (fontScale > 1.15f) {
            (baseLabel / kotlin.math.sqrt(fontScale)).coerceAtLeast(9f)
        } else {
            baseLabel
        }
        return TopBarMetrics(icon, outer, gap, service, role, item, label)
    }

    fun transitionDirection(previousOrdinal: Int?, nextOrdinal: Int): Int =
        if (previousOrdinal == null || nextOrdinal >= previousOrdinal) 1 else -1
}

enum class TaskNotificationEvent {
    TASK_DONE,
    REVIEW_DONE,
    RESULT_IN,
    NEEDS_FIX,
    MISSION_DONE
}

data class TaskNotificationContent(val title: String, val body: String)

object TaskNotificationLogic {
    fun shouldNotify(enabled: Boolean, permissionGranted: Boolean): Boolean =
        enabled && permissionGranted

    fun eventForTransition(before: TaskStatus, after: TaskStatus): TaskNotificationEvent? =
        if (before != TaskStatus.DONE && after == TaskStatus.DONE) {
            TaskNotificationEvent.TASK_DONE
        } else {
            null
        }

    fun eventForReview(
        beforeStatus: TaskStatus,
        afterStatus: TaskStatus,
        beforeReview: String,
        afterReview: String
    ): TaskNotificationEvent? = when {
        eventForTransition(beforeStatus, afterStatus) != null -> TaskNotificationEvent.TASK_DONE
        afterReview.isNotBlank() && afterReview.trim() != beforeReview.trim() ->
            TaskNotificationEvent.REVIEW_DONE
        else -> null
    }

    fun content(event: TaskNotificationEvent, taskTitle: String): TaskNotificationContent {
        val cleanTitle = taskTitle.trim().ifBlank { "Tugas tanpa judul" }
        return when (event) {
            TaskNotificationEvent.TASK_DONE -> TaskNotificationContent(
                "Kerja selesai",
                "$cleanTitle sudah ditandai selesai di papan lokal."
            )
            TaskNotificationEvent.REVIEW_DONE -> TaskNotificationContent(
                "Review selesai",
                "Hasil review $cleanTitle sudah dicatat di papan lokal."
            )
            TaskNotificationEvent.RESULT_IN -> TaskNotificationContent(
                "Hasil masuk",
                "Hasil $cleanTitle sudah ditandai masuk dan menunggu review Leader."
            )
            TaskNotificationEvent.NEEDS_FIX -> TaskNotificationContent(
                "Perlu perbaikan",
                "$cleanTitle ditandai perlu perbaikan di papan lokal."
            )
            TaskNotificationEvent.MISSION_DONE -> TaskNotificationContent(
                "Misi selesai",
                "Misi $cleanTitle sudah ditandai selesai di papan lokal."
            )
        }
    }

    fun notificationId(taskId: String, event: TaskNotificationEvent): Int {
        val hash = (taskId + ":" + event.name).hashCode()
        return if (hash == Int.MIN_VALUE) 1 else kotlin.math.abs(hash).coerceAtLeast(1)
    }
}
