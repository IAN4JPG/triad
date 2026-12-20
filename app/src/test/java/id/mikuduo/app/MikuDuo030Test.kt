package id.mikuduo.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MikuDuo030Test {
    @Test
    fun exactIdentityHostsStayInsideButLookalikesLeave() {
        assertEquals(
            NavigationDecision.ALLOW_IN_WEBVIEW,
            UrlPolicy.decide("https://accounts.google.com/signin")
        )
        assertEquals(
            NavigationDecision.ALLOW_IN_WEBVIEW,
            UrlPolicy.decide("https://appleid.apple.com/auth/authorize")
        )
        assertEquals(
            NavigationDecision.ALLOW_IN_WEBVIEW,
            UrlPolicy.decide("https://auth.meta.com/login")
        )
        assertEquals(
            NavigationDecision.OPEN_EXTERNAL,
            UrlPolicy.decide("https://accounts.google.com.evil.example/")
        )
        assertEquals(
            NavigationDecision.OPEN_EXTERNAL,
            UrlPolicy.decide("https://sub.accounts.google.com/")
        )
        assertEquals(
            NavigationDecision.OPEN_EXTERNAL,
            UrlPolicy.decide("https://appleid.apple.com.evil.example/")
        )
    }

    @Test
    fun topChromeStaysCompactWithInset() {
        assertEquals(56, AccountLayoutSpec.topBarHeightDp)
        assertEquals(48, AccountLayoutSpec.selectorHeightDp)
        assertEquals(0, AccountLayoutSpec.selectorAvatarDp)
        assertEquals(80, AccountLayoutSpec.totalChromeWithInsetDp(24))
        assertTrue(AccountLayoutSpec.totalChromeWithInsetDp(36) <= 92)
    }
    @Test
    fun notificationRequiresToggleAndPermission() {
        assertTrue(TaskNotificationLogic.shouldNotify(enabled = true, permissionGranted = true))
        assertFalse(TaskNotificationLogic.shouldNotify(enabled = false, permissionGranted = true))
        assertFalse(TaskNotificationLogic.shouldNotify(enabled = true, permissionGranted = false))
    }

    @Test
    fun onlyLocalDoneAndReviewChangesNotify() {
        assertEquals(
            TaskNotificationEvent.TASK_DONE,
            TaskNotificationLogic.eventForTransition(TaskStatus.REVIEW, TaskStatus.DONE)
        )
        assertNull(TaskNotificationLogic.eventForTransition(TaskStatus.DONE, TaskStatus.DONE))
        assertNull(TaskNotificationLogic.eventForTransition(TaskStatus.DRAFT, TaskStatus.SENT))
        assertEquals(
            TaskNotificationEvent.REVIEW_DONE,
            TaskNotificationLogic.eventForReview(
                TaskStatus.SENT,
                TaskStatus.REVIEW,
                "",
                "Bukti cukup"
            )
        )
        assertNull(
            TaskNotificationLogic.eventForReview(
                TaskStatus.REVIEW,
                TaskStatus.REVIEW,
                "Bukti cukup",
                "Bukti cukup"
            )
        )
    }

    @Test
    fun notificationContentIsHonestAboutLocalBoard() {
        val done = TaskNotificationLogic.content(TaskNotificationEvent.TASK_DONE, "Audit login")
        assertEquals("Kerja selesai", done.title)
        assertTrue(done.body.contains("papan lokal"))
        val review = TaskNotificationLogic.content(TaskNotificationEvent.REVIEW_DONE, "Audit login")
        assertEquals("Review selesai", review.title)
        assertTrue(review.body.contains("papan lokal"))
        assertTrue(
            TaskNotificationLogic.notificationId("task-1", TaskNotificationEvent.TASK_DONE) > 0
        )
    }
}
