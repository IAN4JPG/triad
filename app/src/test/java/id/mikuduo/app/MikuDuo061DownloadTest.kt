package id.mikuduo.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MikuDuo061DownloadTest {
    @Test
    fun fallbackFailureDoesNotKillPendingBeforeDeadline() {
        assertFalse(BlobDownloadSupport.isTerminalFailure("fetch-failed"))
        assertFalse(BlobDownloadSupport.isTerminalFailure("no-retained"))
        assertFalse(BlobDownloadSupport.isTerminalFailure("bridge-missing"))
        assertFalse(BlobDownloadSupport.isTerminalFailure("invalid-chunk"))
        assertTrue(BlobDownloadSupport.isTerminalFailure("too-large"))
    }

    @Test
    fun diagnosticCodesSeparateFrameRetainedFetchAndBridgeFailures() {
        assertEquals(
            "no-frame",
            BlobDownloadSupport.diagnosticCode(
                reasons = setOf("fetch-failed"),
                frameCount = 0,
                retainedAck = false,
                retainedMiss = false,
                bridgeSupported = true
            )
        )
        assertEquals(
            "fetch-failed",
            BlobDownloadSupport.diagnosticCode(
                reasons = setOf("no-retained", "fetch-failed"),
                frameCount = 2,
                retainedAck = false,
                retainedMiss = true,
                bridgeSupported = true
            )
        )
        assertEquals(
            "no-retained",
            BlobDownloadSupport.diagnosticCode(
                reasons = setOf("no-retained"),
                frameCount = 1,
                retainedAck = false,
                retainedMiss = true,
                bridgeSupported = true
            )
        )
        assertEquals(
            "bridge-missing",
            BlobDownloadSupport.diagnosticCode(
                reasons = setOf("bridge-missing"),
                frameCount = 0,
                retainedAck = false,
                retainedMiss = false,
                bridgeSupported = false
            )
        )
        assertEquals(
            "origin-blocked",
            BlobDownloadSupport.diagnosticCode(
                reasons = setOf("origin-blocked"),
                frameCount = 0,
                retainedAck = false,
                retainedMiss = false,
                bridgeSupported = true
            )
        )
        assertEquals(
            "save-failed",
            BlobDownloadSupport.diagnosticCode(
                reasons = setOf("save-failed"),
                frameCount = 1,
                retainedAck = true,
                retainedMiss = false,
                bridgeSupported = true
            )
        )
        assertEquals(
            "timeout",
            BlobDownloadSupport.diagnosticCode(
                reasons = setOf("timeout"),
                frameCount = 1,
                retainedAck = false,
                retainedMiss = false,
                bridgeSupported = true
            )
        )
    }

    @Test
    fun recentCandidateMustBeFreshBoundedAndMimeMatched() {
        val now = 100_000L
        val candidates = listOf(
            BlobDownloadSupport.RecentBlobCandidate(
                key = "old",
                createdAtMillis = now - 30_000L,
                sizeBytes = 100L,
                mimeType = "text/markdown",
                fileName = "old.md"
            ),
            BlobDownloadSupport.RecentBlobCandidate(
                key = "wrong",
                createdAtMillis = now - 1_000L,
                sizeBytes = 100L,
                mimeType = "application/zip",
                fileName = "wrong.zip"
            ),
            BlobDownloadSupport.RecentBlobCandidate(
                key = "unnamed",
                createdAtMillis = now - 500L,
                sizeBytes = 100L,
                mimeType = "text/markdown",
                fileName = ""
            ),
            BlobDownloadSupport.RecentBlobCandidate(
                key = "named",
                createdAtMillis = now - 2_000L,
                sizeBytes = 100L,
                mimeType = "",
                fileName = "fiserv-report.md"
            )
        )
        assertEquals(
            "named",
            BlobDownloadSupport.chooseRecentCandidate(
                candidates,
                now,
                "text/markdown"
            )?.key
        )
        assertNull(
            BlobDownloadSupport.chooseRecentCandidate(
                candidates,
                now,
                "application/pdf"
            )
        )
    }

    @Test
    fun scriptUsesPlainBridgeAssignmentHeartbeatAckMissAndNarrowFileRetention() {
        val script = BlobDownloadSupport.documentStartScript(
            "123e4567-e89b-12d3-a456-426614174000"
        )
        assertTrue(script.contains("target.onmessage = onNativeMessage"))
        assertFalse(script.contains("Object.defineProperty(target, 'onmessage'"))
        assertFalse(script.contains("Object.defineProperty(target, 'postMessage'"))
        assertTrue(script.contains("setInterval(() =>"))
        assertTrue(script.contains("message.type === 'ping'"))
        assertTrue(script.contains("type: 'ack'"))
        assertTrue(script.contains("type: 'miss'"))
        assertTrue(script.contains("window.fetch = function"))
        assertTrue(script.contains("XMLHttpRequest.prototype.send"))
        assertTrue(script.contains("content-disposition"))
        assertTrue(script.contains("data-filename"))
        assertFalse(script.contains("document.body"))
        assertFalse(script.contains("innerText"))
        assertFalse(script.contains("textContent"))
        assertFalse(script.contains("document.cookie"))
        assertFalse(script.contains("localStorage"))
        assertFalse(script.contains("sessionStorage"))
    }

    @Test
    fun lateInjectionOnlyTraversesReachableFrames() {
        val script = BlobDownloadSupport.lateInjectionScript(
            "123e4567-e89b-12d3-a456-426614174000"
        )
        assertTrue(script.contains("win.eval(source)"))
        assertTrue(script.contains("win.frames.length"))
        assertFalse(script.contains("document.cookie"))
    }
}
