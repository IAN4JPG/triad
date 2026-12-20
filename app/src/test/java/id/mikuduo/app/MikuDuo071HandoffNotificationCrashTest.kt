package id.mikuduo.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MikuDuo071HandoffNotificationCrashTest {
    @Test fun scheduleFailureNeverPersistsEnabled() {
        assertFalse(HandoffNotificationLogic.persistedEnabledAfterSchedule(false, true))
        assertFalse(HandoffNotificationLogic.persistedEnabledAfterSchedule(true, false))
        assertFalse(HandoffNotificationLogic.persistedEnabledAfterSchedule(false, false))
        assertTrue(HandoffNotificationLogic.persistedEnabledAfterSchedule(true, true))
    }

    @Test fun diagnosticCodesAreSafeAndStable() {
        assertEquals(
            "handoff-scheduler-IllegalArgumentException",
            HandoffNotificationLogic.diagnosticCode(IllegalArgumentException("secret detail"))
        )
        assertEquals(
            "handoff-scheduler-SecurityException",
            HandoffNotificationLogic.diagnosticCode(SecurityException("secret detail"))
        )
        assertEquals("handoff-scheduler-result-0", HandoffNotificationLogic.schedulerResultCode(0))
    }

    @Test fun oldOrEmptyCredentialsDefaultNotificationsOff() {
        val credentials = HandoffCredentials()
        assertFalse(credentials.loggedIn)
        assertFalse(credentials.notificationsEnabled)
        assertFalse(credentials.baselineReady)
        assertTrue(credentials.knownIds.isEmpty())
    }

    @Test fun baselineStillPreventsNotificationSpamAfterRecovery() {
        val file = HandoffFile(
            "1", "MSC-003", "Hasil", "Worker", "Hasil masuk", "",
            "a.zip", "application/zip", 1, "abc", "2026-12-19T03:00:00.000Z"
        )
        assertTrue(HandoffLogic.newFiles(listOf(file), emptySet(), baselineReady = false).isEmpty())
    }
}
