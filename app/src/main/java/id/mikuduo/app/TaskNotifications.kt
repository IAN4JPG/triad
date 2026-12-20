package id.mikuduo.app

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.ContextCompat

/**
 * Local notifications only.
 *
 * Events come from explicit local task-board actions. This class never polls
 * Muse, reads a WebView, or claims that work inside Muse finished by itself.
 */
class TaskNotifications(private val context: Context) {

    fun permissionGranted(): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED

    fun notifyTask(
        enabled: Boolean,
        event: TaskNotificationEvent,
        task: CoordinationTask
    ): Boolean = notifyLocal(enabled, event, task.id, task.title)

    fun notifyMission(
        enabled: Boolean,
        event: TaskNotificationEvent,
        mission: OrchestraMission
    ): Boolean = notifyLocal(enabled, event, mission.id, mission.title)

    private fun notifyLocal(
        enabled: Boolean,
        event: TaskNotificationEvent,
        itemId: String,
        itemTitle: String
    ): Boolean {
        if (!TaskNotificationLogic.shouldNotify(enabled, permissionGranted())) return false
        ensureChannel()
        val content = TaskNotificationLogic.content(event, itemTitle)
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra(MainActivity.EXTRA_OPEN_TAB, MainActivity.TAB_COORDINATION)
            putExtra(MainActivity.EXTRA_TASK_ID, itemId)
        }
        val pendingIntent = PendingIntent.getActivity(
            context,
            TaskNotificationLogic.notificationId(itemId, event),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notification = Notification.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_miku)
            .setContentTitle(content.title)
            .setContentText(content.body)
            .setStyle(Notification.BigTextStyle().bigText(content.body))
            .setCategory(Notification.CATEGORY_STATUS)
            .setVisibility(Notification.VISIBILITY_PRIVATE)
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)
            .build()
        val manager = context.getSystemService(NotificationManager::class.java)
        manager.notify(
            TaskNotificationLogic.notificationId(itemId, event),
            notification
        )
        return true
    }

    private fun ensureChannel() {
        val manager = context.getSystemService(NotificationManager::class.java)
        if (manager.getNotificationChannel(CHANNEL_ID) != null) return
        val channel = NotificationChannel(
            CHANNEL_ID,
            "Kerja selesai",
            NotificationManager.IMPORTANCE_DEFAULT
        ).apply {
            description = "Notifikasi lokal saat hasil, review, perbaikan, atau misi ditandai di papan Triad."
            enableVibration(false)
            setShowBadge(true)
        }
        manager.createNotificationChannel(channel)
    }

    private companion object {
        const val CHANNEL_ID = "miku_duo_work_done"
    }
}
