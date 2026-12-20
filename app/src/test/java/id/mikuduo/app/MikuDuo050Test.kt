package id.mikuduo.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class MikuDuo050Test {

    private fun mission(): OrchestraMission = OrchestraLogic.createMission(
        title = "Audit login",
        goal = "Temukan akar masalah login dan buktikan perbaikannya.",
        boundaries = "Hanya modul login. Jangan sentuh data pengguna.",
        evidence = "Log tes dan ringkasan perubahan.",
        forbidden = "Jangan mengubah skema database.",
        priority = TaskPriority.HIGH,
        leader = AccountSlot.MUSE_LEADER,
        workers = listOf(AccountSlot.CLAUDE_WORKER, AccountSlot.GEMINI_WORKER)
    )

    @Test
    fun workerBriefContainsRoleGoalEvidenceAndRiskBan() {
        val mission = mission()
        val assignment = mission.assignments.first()
        val brief = OrchestraBriefs.workerBrief(
            mission,
            assignment,
            RoleTemplates.defaultRole(mission.leader),
            RoleTemplates.defaultRole(assignment.worker)
        )
        assertTrue(brief.contains("BRIEF MISI: Audit login"))
        assertTrue(brief.contains("Claude Worker"))
        assertTrue(brief.contains("coding dan review"))
        assertTrue(brief.contains("Temukan akar masalah login"))
        assertTrue(brief.contains("Log tes dan ringkasan perubahan"))
        assertTrue(brief.contains("Jangan mengubah skema database"))
        assertTrue(brief.contains("tanpa tiket eksplisit pengguna"))
        assertTrue(brief.contains("Format balasan"))
    }

    @Test
    fun reviewBriefContainsResultAndDecisionAsk() {
        val mission = mission()
        val assignment = mission.assignments.first().apply {
            resultSummary = "Tes login lulus 12 dari 12."
            status = MissionStatus.RESULT_IN
        }
        val brief = OrchestraBriefs.reviewBrief(
            mission,
            assignment,
            RoleTemplates.defaultRole(mission.leader)
        )
        assertTrue(brief.contains("REVIEW MISI: Audit login"))
        assertTrue(brief.contains("Tes login lulus 12 dari 12"))
        assertTrue(brief.contains("SELESAI atau PERLU PERBAIKAN"))
        assertTrue(brief.contains("tanpa tiket eksplisit pengguna"))
    }

    @Test
    fun missionValidationRejectsBadWorkerSets() {
        assertEquals(
            "Pilih minimal satu Worker.",
            OrchestraLogic.validateWorkers(AccountSlot.MUSE_LEADER, emptyList())
        )
        assertTrue(
            OrchestraLogic.validateWorkers(
                AccountSlot.MUSE_LEADER,
                listOf(
                    AccountSlot.MUSE_WORKER,
                    AccountSlot.CLAUDE_WORKER,
                    AccountSlot.GEMINI_WORKER
                )
            )!!.contains("Maksimal dua")
        )
        assertTrue(
            OrchestraLogic.validateWorkers(
                AccountSlot.MUSE_LEADER,
                listOf(AccountSlot.CLAUDE_LEADER)
            )!!.contains("ruang Worker")
        )
        try {
            OrchestraLogic.createMission(
                title = " ",
                goal = "Tujuan",
                boundaries = "",
                evidence = "",
                forbidden = "",
                priority = TaskPriority.NORMAL,
                leader = AccountSlot.MUSE_LEADER,
                workers = listOf(AccountSlot.CLAUDE_WORKER)
            )
            fail("Judul kosong harus ditolak")
        } catch (expected: IllegalArgumentException) {
            assertTrue(expected.message!!.contains("Judul"))
        }
    }

    @Test
    fun missionStatusDerivesFromAssignments() {
        val mission = mission()
        assertEquals(MissionStatus.BRIEF_READY, OrchestraLogic.deriveMissionStatus(mission))

        mission.assignments[0].status = MissionStatus.SENT_MANUAL
        assertEquals(MissionStatus.SENT_MANUAL, OrchestraLogic.deriveMissionStatus(mission))

        mission.assignments[0].status = MissionStatus.RESULT_IN
        mission.assignments[1].status = MissionStatus.WORKING
        assertEquals(MissionStatus.RESULT_IN, OrchestraLogic.deriveMissionStatus(mission))

        mission.assignments[0].status = MissionStatus.NEEDS_FIX
        assertEquals(MissionStatus.NEEDS_FIX, OrchestraLogic.deriveMissionStatus(mission))

        mission.assignments.forEach { it.status = MissionStatus.DONE }
        assertEquals(MissionStatus.DONE, OrchestraLogic.syncMissionStatus(mission))
        assertEquals(0, OrchestraLogic.activeCount(listOf(mission)))
    }

    @Test
    fun roleTemplatesAreEditableThroughStoredRole() {
        assertTrue(
            RoleTemplates.effectiveRole(AccountSlot.CLAUDE_WORKER, "Worker")
                .contains("coding dan review")
        )
        assertTrue(
            RoleTemplates.effectiveRole(AccountSlot.GEMINI_WORKER, "")
                .contains("riset dan ide")
        )
        assertEquals(
            "Spesialis keamanan",
            RoleTemplates.effectiveRole(AccountSlot.CLAUDE_WORKER, "Spesialis keamanan")
        )
        assertTrue(
            RoleTemplates.defaultRole(AccountSlot.MUSE_LEADER).contains("Koordinator")
        )
    }

    @Test
    fun notificationContentCoversOrchestraEvents() {
        assertEquals(
            "Hasil masuk",
            TaskNotificationLogic.content(TaskNotificationEvent.RESULT_IN, "Audit").title
        )
        assertEquals(
            "Perlu perbaikan",
            TaskNotificationLogic.content(TaskNotificationEvent.NEEDS_FIX, "Audit").title
        )
        assertEquals(
            "Misi selesai",
            TaskNotificationLogic.content(TaskNotificationEvent.MISSION_DONE, "Audit").title
        )
    }

    @Test
    fun updateOverRequiresSamePackageHigherCodeSameCertificate() {
        val cert = "c9f44930852b815e1e599a091aa1d11bf9753732e4b8ba9ed75b6ebc27280b8e"
        assertTrue(
            UpdateCompatibility.canUpdateOver(
                "id.mikuduo.app", 4, cert,
                "id.mikuduo.app", 5, cert.uppercase()
            )
        )
        assertFalse(
            UpdateCompatibility.canUpdateOver(
                "id.mikuduo.app", 4, cert,
                "id.mikuduo.app", 4, cert
            )
        )
        assertFalse(
            UpdateCompatibility.canUpdateOver(
                "id.mikuduo.app", 4, cert,
                "id.mikuduo.app", 5, "00".repeat(32)
            )
        )
        assertFalse(
            UpdateCompatibility.canUpdateOver(
                "id.mikuduo.app", 4, cert,
                "id.lain.app", 5, cert
            )
        )
    }

    @Test
    fun profileNamesStayStableForUpdateOver() {
        // Nama profil WebView tidak boleh berubah antar versi, karena sesi
        // login enam ruang terikat pada nama ini di data aplikasi.
        assertEquals("miku_duo_leader", AccountSlot.MUSE_LEADER.profileName)
        assertEquals("miku_duo_worker", AccountSlot.MUSE_WORKER.profileName)
        assertEquals("miku_duo_claude_leader", AccountSlot.CLAUDE_LEADER.profileName)
        assertEquals("miku_duo_claude_worker", AccountSlot.CLAUDE_WORKER.profileName)
        assertEquals("miku_duo_gemini_leader", AccountSlot.GEMINI_LEADER.profileName)
        assertEquals("miku_duo_gemini_worker", AccountSlot.GEMINI_WORKER.profileName)
        assertEquals(6, AccountSlot.entries.map { it.profileName }.distinct().size)
    }
}
