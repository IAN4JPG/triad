package id.mikuduo.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MikuDuo051DownloadTest {
    @Test
    fun officialExternalBlobDataAndDangerousSchemesAreClassified() {
        assertEquals(
            DownloadDecision.OFFICIAL_HTTPS,
            DownloadLogic.classify("https://claude.ai/api/files/report.pdf", ServiceKind.CLAUDE)
        )
        assertEquals(
            DownloadDecision.EXTERNAL_HTTPS,
            DownloadLogic.classify("https://storage.example.com/report.pdf?sig=abc", ServiceKind.CLAUDE)
        )
        assertEquals(
            DownloadDecision.BLOB,
            DownloadLogic.classify("blob:https://gemini.google.com/1234", ServiceKind.GEMINI)
        )
        assertEquals(
            DownloadDecision.BLOCK,
            DownloadLogic.classify("blob:https://evil.example/1234", ServiceKind.GEMINI)
        )
        assertEquals(
            DownloadDecision.DATA,
            DownloadLogic.classify("data:text/plain;base64,aGVsbG8=", ServiceKind.MUSE)
        )
        assertEquals(
            DownloadDecision.BLOCK,
            DownloadLogic.classify("javascript:alert(1)", ServiceKind.MUSE)
        )
        assertEquals(
            DownloadDecision.BLOCK,
            DownloadLogic.classify("http://claude.ai/file.pdf", ServiceKind.CLAUDE)
        )
        assertEquals(
            DownloadDecision.BLOCK,
            DownloadLogic.classify("file:///sdcard/secret.txt", ServiceKind.MUSE)
        )
    }

    @Test
    fun sessionCookieOnlyReturnsToSelectedOfficialService() {
        assertTrue(DownloadLogic.mayAttachSessionCookie("https://muse.ai/files/a.pdf", ServiceKind.MUSE))
        assertFalse(DownloadLogic.mayAttachSessionCookie("https://claude.ai/files/a.pdf", ServiceKind.MUSE))
        assertFalse(
            DownloadLogic.mayAttachSessionCookie(
                "https://storage.example.com/a.pdf",
                ServiceKind.CLAUDE
            )
        )
        assertFalse(
            DownloadLogic.mayAttachSessionCookie(
                "blob:https://claude.ai/id",
                ServiceKind.CLAUDE
            )
        )
    }

    @Test
    fun fileNamesUseContentDispositionAndAreSanitized() {
        assertEquals(
            "laporan akhir.pdf",
            DownloadLogic.fileName(
                "https://claude.ai/download?id=1",
                "attachment; filename*=UTF-8''laporan%20akhir.pdf",
                "application/pdf"
            )
        )
        assertEquals(
            "evil.apk",
            DownloadLogic.fileName(
                "https://example.com/../../evil.apk",
                "attachment; filename=\"../../evil.apk\"",
                "application/vnd.android.package-archive"
            )
        )
        assertEquals(
            "miku-duo-download.pdf",
            DownloadLogic.fileName("https://claude.ai/download", null, "application/pdf")
        )
        assertEquals(
            "data.csv",
            DownloadLogic.fileName("https://claude.ai/files/data.bin", null, "text/csv")
        )
        assertEquals(
            "archive.zip",
            DownloadLogic.fileName("https://claude.ai/files/archive", null, "application/zip")
        )
    }

    @Test
    fun mimeAndExtensionCoverDocumentsAppsAndMedia() {
        assertEquals(
            "application/vnd.android.package-archive",
            DownloadLogic.mimeType("app.apk", "application/octet-stream")
        )
        assertEquals("application/pdf", DownloadLogic.mimeType("a.pdf", null))
        assertEquals("image/png", DownloadLogic.mimeType("a.png", "application/octet-stream"))
        assertEquals("video/mp4", DownloadLogic.mimeType("a.mp4", null))
        assertTrue(DownloadLogic.looksLikeDownloadableFile("https://example.com/app.apk?x=1"))
        assertTrue(DownloadLogic.looksLikeDownloadableFile("https://example.com/report.docx"))
        assertFalse(DownloadLogic.looksLikeDownloadableFile("https://example.com/page.html"))
    }

    @Test
    fun duplicateNamesAreNumbered() {
        assertEquals(
            "report (2).pdf",
            DownloadLogic.uniqueFileName("report.pdf", setOf("report.pdf", "report (1).pdf"))
        )
        assertEquals("new.pdf", DownloadLogic.uniqueFileName("new.pdf", setOf("old.pdf")))
    }

    @Test
    fun dataUrlParsingIsBounded() {
        val payload = DownloadLogic.parseDataUrl("data:application/json;base64,eyJhIjoxfQ==")
        assertNotNull(payload)
        assertEquals("application/json", payload!!.mimeType)
        assertTrue(payload.isBase64)
        assertNull(DownloadLogic.parseDataUrl("data:text/plain,"))
        assertNull(DownloadLogic.parseDataUrl("https://claude.ai/file.txt"))
    }

    @Test
    fun updateProfilesStayStable() {
        assertEquals(
            listOf(
                "miku_duo_leader",
                "miku_duo_worker",
                "miku_duo_claude_leader",
                "miku_duo_claude_worker",
                "miku_duo_gemini_leader",
                "miku_duo_gemini_worker"
            ),
            AccountSlot.entries.map { it.profileName }
        )
    }
}
