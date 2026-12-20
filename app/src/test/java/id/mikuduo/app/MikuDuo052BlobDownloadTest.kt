package id.mikuduo.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MikuDuo052BlobDownloadTest {
    @Test
    fun originRulesMirrorSelectedServiceOnly() {
        val muse = BlobDownloadSupport.allowedOriginRules(ServiceKind.MUSE)
        assertTrue("https://muse.ai" in muse)
        assertTrue("https://*.muse.ai" in muse)
        assertTrue("https://accounts.google.com" in muse)
        assertFalse("https://claude.ai" in muse)
        assertFalse("https://*.google.com" in muse)

        val claude = BlobDownloadSupport.allowedOriginRules(ServiceKind.CLAUDE)
        assertTrue("https://claude.ai" in claude)
        assertTrue("https://*.claude.ai" in claude)
        assertTrue("https://hcaptcha.com" in claude)
        assertFalse("https://muse.ai" in claude)

        val gemini = BlobDownloadSupport.allowedOriginRules(ServiceKind.GEMINI)
        assertEquals(
            setOf("https://gemini.google.com", "https://accounts.google.com"),
            gemini
        )
    }

    @Test
    fun allowedOriginRejectsLookalikesAndOtherServices() {
        assertTrue(BlobDownloadSupport.isAllowedOrigin("https://muse.ai", ServiceKind.MUSE))
        assertTrue(BlobDownloadSupport.isAllowedOrigin("https://files.muse.ai", ServiceKind.MUSE))
        assertFalse(
            BlobDownloadSupport.isAllowedOrigin("https://muse.ai.evil.example", ServiceKind.MUSE)
        )
        assertFalse(BlobDownloadSupport.isAllowedOrigin("https://claude.ai", ServiceKind.MUSE))
        assertFalse(
            BlobDownloadSupport.isAllowedOrigin("https://evilgemini.google.com", ServiceKind.GEMINI)
        )
        assertFalse(BlobDownloadSupport.isAllowedOrigin("http://muse.ai", ServiceKind.MUSE))
    }

    @Test
    fun anchorSuggestedNameWinsOverGenericBlobName() {
        assertEquals(
            "paket-awal-worker-hunting.zip",
            DownloadLogic.fileName(
                "blob:https://muse.ai/1234",
                null,
                "application/zip",
                "paket-awal-worker-hunting.zip"
            )
        )
        assertEquals(
            "evil.zip",
            DownloadLogic.fileName(
                "blob:https://muse.ai/1234",
                null,
                "application/zip",
                "../../evil.zip"
            )
        )
        assertEquals(
            "miku-duo-download.zip",
            DownloadLogic.fileName(
                "blob:https://muse.ai/1234",
                null,
                "application/zip",
                "download"
            )
        )
        assertTrue(DownloadLogic.isGenericFileName("miku-duo-download.zip"))
        assertFalse(DownloadLogic.isGenericFileName("paket-awal-worker-hunting.zip"))
    }

    @Test
    fun chunkValidationIsBounded() {
        assertTrue(BlobDownloadSupport.validChunk(0, 1, 0))
        assertTrue(
            BlobDownloadSupport.validChunk(
                399,
                400,
                BlobDownloadSupport.MAX_BASE64_CHARS
            )
        )
        assertFalse(BlobDownloadSupport.validChunk(400, 400, 10))
        assertFalse(BlobDownloadSupport.validChunk(0, 401, 10))
        assertFalse(
            BlobDownloadSupport.validChunk(
                0,
                1,
                BlobDownloadSupport.MAX_BASE64_CHARS + 1
            )
        )
        assertEquals(1, BlobDownloadSupport.expectedTotalChunks(0))
        assertEquals(1, BlobDownloadSupport.expectedTotalChunks(131_072))
        assertEquals(2, BlobDownloadSupport.expectedTotalChunks(131_073))
        assertEquals(400, BlobDownloadSupport.expectedTotalChunks(DownloadLogic.MAX_INLINE_BYTES))
    }

    @Test
    fun documentStartScriptRetainsBlobAndAnchorNameWithoutReadingPageData() {
        val script = BlobDownloadSupport.documentStartScript(
            "123e4567-e89b-12d3-a456-426614174000"
        )
        assertTrue(script.contains("URL.createObjectURL = function(object)"))
        assertTrue(script.contains("URL.revokeObjectURL = function(url)"))
        assertTrue(script.contains("retained.set(key, entry)"))
        assertTrue(script.contains("HTMLAnchorElement.prototype.click"))
        assertTrue(script.contains("anchor.getAttribute('download')"))
        assertTrue(script.contains("registrationSecret"))
        assertTrue(script.contains("message.type === 'download'"))
        assertTrue(script.contains("message.type === 'fetch'"))

        // The narrow script must not become a page reader.
        assertFalse(script.contains("document.body"))
        assertFalse(script.contains("innerText"))
        assertFalse(script.contains("textContent"))
        assertFalse(script.contains("document.cookie"))
        assertFalse(script.contains("localStorage"))
        assertFalse(script.contains("sessionStorage"))
    }

    @Test
    fun fallbackFetchOnlyAcceptsExactFrameOriginBlob() {
        val script = BlobDownloadSupport.fallbackFetchScript(
            "token-123",
            "blob:https://muse.ai/abc"
        )
        assertTrue(script.contains("blob:' + window.location.origin + '/'"))
        assertTrue(script.contains("fetch(url)"))
        assertFalse(script.contains("document.cookie"))
    }

    @Test
    fun requestJsonEscapesTokenAndUrl() {
        assertEquals(
            "{\"type\":\"download\",\"token\":\"a\\\"b\",\"url\":\"blob:https://muse.ai/x\",\"mimeType\":\"\",\"fileName\":\"\"}",
            BlobDownloadSupport.downloadRequestJson("a\"b", "blob:https://muse.ai/x")
        )
    }
}
