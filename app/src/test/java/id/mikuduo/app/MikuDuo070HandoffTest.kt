package id.mikuduo.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MikuDuo070HandoffTest {
    @Test fun parsesAndSortsHandoffFiles() {
        val files = HandoffLogic.parseFiles(
            """{"files":[
              {"id":"old","code":"AMP-001","title":"Lama","sender":"Worker","status":"Hasil masuk","filename":"a.zip","size":10,"sha256":"abc","createdAt":"2026-12-19T01:00:00.000Z"},
              {"id":"new","code":"MSC-003","title":"Baru","sender":"Leader","status":"Direview","filename":"b.md","size":2048,"sha256":"1234567890abcdef","createdAt":"2026-12-19T02:00:00.000Z"}
            ]}"""
        )
        assertEquals(listOf("new", "old"), files.map { it.id })
        assertEquals("1234567890ab", HandoffLogic.shortHash(files.first().sha256))
        assertEquals("2.0 KB", HandoffLogic.formatSize(files.first().size))
    }

    @Test fun baselineFirstDoesNotNotify() {
        val file = HandoffFile("1", "AMP-001", "Judul", "Worker", "Hasil masuk", "", "a.zip", "application/zip", 1, "abc", "2026-12-19T01:00:00.000Z")
        assertTrue(HandoffLogic.newFiles(listOf(file), emptySet(), baselineReady = false).isEmpty())
        assertEquals(listOf(file), HandoffLogic.newFiles(listOf(file), emptySet(), baselineReady = true))
        assertTrue(HandoffLogic.newFiles(listOf(file), setOf("1"), baselineReady = true).isEmpty())
    }

    @Test fun validatesDraftAndPassphrase() {
        assertTrue(HandoffLogic.validCode("msc-003"))
        assertFalse(HandoffLogic.validCode("kode misi"))
        assertTrue(HandoffLogic.validPassphrase("123456789012"))
        assertFalse(HandoffLogic.validPassphrase("pendek"))
        assertTrue(HandoffLogic.validDraft(HandoffUploadDraft("MSC-003", "Hasil", "Worker", "Hasil masuk", "")))
        assertFalse(HandoffLogic.validDraft(HandoffUploadDraft("MSC-003", "Hasil", "Robot", "Hasil masuk", "")))
    }

    @Test fun filtersSenderAndStatus() {
        val files = listOf(
            HandoffFile("1", "A-1", "Satu", "Leader", "Direview", "", "a.zip", "application/zip", 1, "a", "2026-12-19T01:00:00.000Z"),
            HandoffFile("2", "A-2", "Dua", "Worker", "Hasil masuk", "", "b.zip", "application/zip", 1, "b", "2026-12-19T02:00:00.000Z"),
            HandoffFile("3", "A-3", "Tiga", "User", "Hasil masuk", "", "c.zip", "application/zip", 1, "c", "2026-12-19T03:00:00.000Z")
        )
        assertEquals(3, HandoffLogic.filterFiles(files, null, null).size)
        assertEquals(listOf("2"), HandoffLogic.filterFiles(files, "Worker", null).map { it.id })
        assertEquals(listOf("2", "3"), HandoffLogic.filterFiles(files, null, "Hasil masuk").map { it.id })
        assertTrue(HandoffLogic.filterFiles(files, "Leader", "Hasil masuk").isEmpty())
    }

    @Test fun sanitizesDownloadName() {
        assertEquals(".._rahasia_.zip", HandoffLogic.safeDownloadName("../rahasia?.zip"))
    }
}
