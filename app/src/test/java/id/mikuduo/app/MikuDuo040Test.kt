package id.mikuduo.app

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MikuDuo040Test {
    @Test
    fun fileChooserNormalizesExtensionsAndMimeTypes() {
        val plan = WebUploadLogic.plan(
            acceptTypes = arrayOf(".jpg,.png", "application/pdf", "bukan mime"),
            allowMultiple = true,
            captureEnabled = false
        )
        assertEquals(
            listOf("image/jpeg", "image/png", "application/pdf"),
            plan.mimeTypes
        )
        assertEquals("*/*", plan.intentType)
        assertTrue(plan.allowMultiple)
        assertEquals(CaptureKind.NONE, plan.captureKind)
    }

    @Test
    fun fileChooserKeepsSpecificIntentType() {
        val images = WebUploadLogic.plan(arrayOf("image/*"), false, false)
        assertEquals("image/*", images.intentType)

        val documents = WebUploadLogic.plan(
            arrayOf("application/pdf", "text/plain"),
            false,
            false
        )
        assertEquals("*/*", documents.intentType)
        assertFalse(documents.allowMultiple)

        val anything = WebUploadLogic.plan(emptyArray(), false, false)
        assertEquals(listOf("*/*"), anything.mimeTypes)
        assertEquals("*/*", anything.intentType)
    }

    @Test
    fun captureOnlyWhenPageAsksForIt() {
        assertEquals(
            CaptureKind.IMAGE,
            WebUploadLogic.plan(arrayOf("image/*"), false, true).captureKind
        )
        assertEquals(
            CaptureKind.VIDEO,
            WebUploadLogic.plan(arrayOf("video/mp4"), false, true).captureKind
        )
        assertEquals(
            CaptureKind.AUDIO,
            WebUploadLogic.plan(arrayOf("audio/*"), false, true).captureKind
        )
        assertEquals(
            CaptureKind.NONE,
            WebUploadLogic.plan(arrayOf("application/pdf"), false, true).captureKind
        )
        assertEquals(
            CaptureKind.NONE,
            WebUploadLogic.plan(arrayOf("image/*"), false, false).captureKind
        )
    }

    @Test
    fun mediaPermissionsMapOnlyCameraAndMicrophone() {
        val requested = arrayOf(
            "android.webkit.resource.VIDEO_CAPTURE",
            "android.webkit.resource.AUDIO_CAPTURE",
            "android.webkit.resource.PROTECTED_MEDIA_ID",
            "android.webkit.resource.MIDI_SYSEX"
        )
        assertEquals(
            setOf(
                "android.permission.CAMERA",
                "android.permission.RECORD_AUDIO"
            ),
            WebUploadLogic.androidPermissionsFor(requested)
        )
        assertArrayEquals(
            arrayOf("android.webkit.resource.VIDEO_CAPTURE"),
            WebUploadLogic.webViewResourcesFor(
                requested,
                setOf("android.permission.CAMERA")
            )
        )
        assertArrayEquals(
            emptyArray<String>(),
            WebUploadLogic.webViewResourcesFor(requested, emptySet())
        )
    }

    @Test
    fun downloadsStayOnOfficialHttpsAndNamesAreSafe() {
        assertTrue(WebUploadLogic.downloadAllowed("https://muse.ai/files/a.pdf"))
        assertTrue(WebUploadLogic.downloadAllowed("https://www.meta.com/file"))
        assertFalse(WebUploadLogic.downloadAllowed("https://muse.ai.evil.example/a.pdf"))
        assertFalse(WebUploadLogic.downloadAllowed("http://muse.ai/a.pdf"))
        assertEquals(DownloadDecision.BLOB, DownloadLogic.classify("blob:https://muse.ai/id", ServiceKind.MUSE))
        assertTrue(WebUploadLogic.downloadAllowed("https://claude.ai/files/a.pdf", ServiceKind.CLAUDE))
        assertFalse(WebUploadLogic.downloadAllowed("https://claude.ai/files/a.pdf", ServiceKind.GEMINI))
        assertTrue(WebUploadLogic.downloadAllowed("https://gemini.google.com/files/a.pdf", ServiceKind.GEMINI))
        assertFalse(WebUploadLogic.downloadAllowed("https://www.google.com/file", ServiceKind.GEMINI))
        assertEquals("laporan_final.pdf", WebUploadLogic.safeFileName("../laporan:final.pdf"))
        assertEquals("miku-duo-download", WebUploadLogic.safeFileName("../../"))
    }
}
