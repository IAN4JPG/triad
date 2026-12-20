package id.mikuduo.app

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.ContextCompat
import kotlin.concurrent.thread

data class HandoffScheduleResult(val success: Boolean, val diagnosticCode: String)

object HandoffNotificationLogic {
    fun persistedEnabledAfterSchedule(scheduleSuccess: Boolean, saveSuccess: Boolean): Boolean =
        scheduleSuccess && saveSuccess

    fun diagnosticCode(error: Throwable): String {
        val name = error.javaClass.simpleName
            .replace(Regex("[^A-Za-z0-9]"), "")
            .take(48)
            .ifBlank { "Unknown" }
        return "handoff-scheduler-$name"
    }

    fun schedulerResultCode(result: Int): String = "handoff-scheduler-result-$result"
}

object HandoffPolling {
    private const val JOB_ID = 7019
    private const val PERIOD_MS = 15L * 60L * 1000L
    private const val FLEX_MS = 5L * 60L * 1000L

    /**
     * Fail closed. A device/vendor JobScheduler failure must never crash the
     * toggle or MainActivity.onCreate. The caller persists notifications as
     * enabled only after this returns success.
     */
    fun schedule(
        context: Context,
        credentials: HandoffCredentials = HandoffStore(context).load()
    ): HandoffScheduleResult {
        if (!credentials.loggedIn || !credentials.notificationsEnabled) {
            cancel(context)
            return HandoffScheduleResult(false, "handoff-notifications-disabled")
        }
        return try {
            val scheduler = context.getSystemService(JobScheduler::class.java)
                ?: return HandoffScheduleResult(false, "handoff-scheduler-null")
            val job = JobInfo.Builder(
                JOB_ID,
                ComponentName(context, HandoffPollJobService::class.java)
            )
                .setPeriodic(PERIOD_MS, FLEX_MS)
                .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                .build()
            val result = scheduler.schedule(job)
            if (result == JobScheduler.RESULT_SUCCESS) {
                HandoffScheduleResult(true, "handoff-scheduler-ok")
            } else {
                HandoffScheduleResult(false, HandoffNotificationLogic.schedulerResultCode(result))
            }
        } catch (error: Throwable) {
            cancel(context)
            HandoffScheduleResult(false, HandoffNotificationLogic.diagnosticCode(error))
        }
    }

    fun enable(context: Context, credentials: HandoffCredentials): HandoffScheduleResult {
        val desired = credentials.copy(notificationsEnabled = true)
        val scheduled = schedule(context, desired)
        if (!scheduled.success) {
            credentials.notificationsEnabled = false
            HandoffStore(context).saveSafely(credentials)
            cancel(context)
            return scheduled
        }
        credentials.notificationsEnabled = true
        if (!HandoffStore(context).saveSafely(credentials)) {
            credentials.notificationsEnabled = false
            cancel(context)
            return HandoffScheduleResult(false, "handoff-store-save-failed")
        }
        return scheduled
    }

    fun disable(context: Context, credentials: HandoffCredentials): HandoffScheduleResult {
        credentials.notificationsEnabled = false
        val cancelled = cancel(context)
        val saved = HandoffStore(context).saveSafely(credentials)
        return when {
            !saved -> HandoffScheduleResult(false, "handoff-store-save-failed")
            !cancelled -> HandoffScheduleResult(false, "handoff-scheduler-cancel-failed")
            else -> HandoffScheduleResult(true, "handoff-notifications-disabled")
        }
    }

    fun cancel(context: Context): Boolean = try {
        context.getSystemService(JobScheduler::class.java)?.cancel(JOB_ID)
        true
    } catch (_: Throwable) {
        false
    }
}

class HandoffPollJobService : JobService() {
    @Volatile private var stopped = false

    override fun onStartJob(params: JobParameters?): Boolean {
        if (params == null) return false
        stopped = false
        return try {
            thread(name = "triad-handoff-poll", isDaemon = true) {
                var retry = false
                try {
                    poll()
                } catch (_: Throwable) {
                    // No credential, token, filename, or server body is logged.
                    retry = true
                } finally {
                    if (!stopped) {
                        try {
                            jobFinished(params, retry)
                        } catch (_: Throwable) {
                            // The system may already have stopped this job.
                        }
                    }
                }
            }
            true
        } catch (_: Throwable) {
            false
        }
    }

    override fun onStopJob(params: JobParameters?): Boolean {
        stopped = true
        return true
    }

    private fun poll() {
        val store = HandoffStore(this)
        val credentials = store.load()
        if (!credentials.loggedIn || !credentials.notificationsEnabled) return
        val api = HandoffApi()
        val files = try {
            api.files(credentials.token)
        } catch (error: HandoffException) {
            if (error.statusCode != 401) throw error
            credentials.token = api.login(credentials.passphrase)
            if (!store.saveSafely(credentials)) return
            api.files(credentials.token)
        }
        val fresh = HandoffLogic.newFiles(files, credentials.knownIds, credentials.baselineReady)
        credentials.knownIds = files.mapTo(mutableSetOf()) { it.id }
        credentials.baselineReady = true
        if (!store.saveSafely(credentials)) return
        fresh.take(5).forEach { file ->
            try {
                notifyFile(file)
            } catch (_: Throwable) {
                // One bad notification must not crash the polling service.
            }
        }
    }

    private fun notifyFile(file: HandoffFile) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return
        val manager = getSystemService(NotificationManager::class.java) ?: return
        if (manager.getNotificationChannel(CHANNEL_ID) == null) {
            manager.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, "File Triad Handoff", NotificationManager.IMPORTANCE_DEFAULT).apply {
                    description = "Notifikasi file baru yang masuk ke Triad Handoff."
                    enableVibration(false)
                    setShowBadge(true)
                }
            )
        }
        val intent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra(MainActivity.EXTRA_OPEN_TAB, MainActivity.TAB_COORDINATION)
        }
        val pending = PendingIntent.getActivity(
            this,
            file.id.hashCode(),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val body = "${file.code} · ${file.sender} · ${file.status} · ${file.title}"
        val notification = Notification.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_miku)
            .setContentTitle("File Handoff baru masuk")
            .setContentText(body)
            .setStyle(Notification.BigTextStyle().bigText(body))
            .setCategory(Notification.CATEGORY_STATUS)
            .setVisibility(Notification.VISIBILITY_PRIVATE)
            .setAutoCancel(true)
            .setContentIntent(pending)
            .build()
        manager.notify(file.id.hashCode(), notification)
    }

    private companion object {
        const val CHANNEL_ID = "triad_handoff_files"
    }
}
