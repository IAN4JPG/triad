package id.mikuduo.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MikuDuo060AssistedSendTest {

    @Test
    fun assistedSendOnlyStartsFromSafeMissionStatuses() {
        assertTrue(AssistedSendPolicy.canSendWorkerBrief(MissionStatus.DRAFT))
        assertTrue(AssistedSendPolicy.canSendWorkerBrief(MissionStatus.BRIEF_READY))
        assertTrue(AssistedSendPolicy.canSendWorkerBrief(MissionStatus.NEEDS_FIX))
        assertFalse(AssistedSendPolicy.canSendWorkerBrief(MissionStatus.SENT_MANUAL))
        assertFalse(AssistedSendPolicy.canSendWorkerBrief(MissionStatus.SENT_ASSISTED))
        assertFalse(AssistedSendPolicy.canSendWorkerBrief(MissionStatus.WORKING))
        assertFalse(AssistedSendPolicy.canSendWorkerBrief(MissionStatus.DONE))

        assertTrue(AssistedSendPolicy.canSendLeaderReview(MissionStatus.RESULT_IN))
        assertFalse(AssistedSendPolicy.canSendLeaderReview(MissionStatus.BRIEF_READY))
        assertFalse(AssistedSendPolicy.canSendLeaderReview(MissionStatus.LEADER_REVIEW))
        assertFalse(AssistedSendPolicy.canSendLeaderReview(MissionStatus.DONE))
    }

    @Test
    fun verifiedAndUncertainStatusesAreHonest() {
        assertEquals(
            MissionStatus.SENT_ASSISTED,
            AssistedSendPolicy.statusAfterVerified(AssistedSendKind.WORKER_BRIEF)
        )
        assertEquals(
            MissionStatus.LEADER_REVIEW,
            AssistedSendPolicy.statusAfterVerified(AssistedSendKind.LEADER_REVIEW)
        )
        assertEquals(
            MissionStatus.BRIEF_READY,
            AssistedSendPolicy.statusAfterUncertain(
                AssistedSendKind.WORKER_BRIEF,
                MissionStatus.BRIEF_READY
            )
        )
        assertEquals(
            MissionStatus.RESULT_IN,
            AssistedSendPolicy.statusAfterUncertain(
                AssistedSendKind.LEADER_REVIEW,
                MissionStatus.RESULT_IN
            )
        )
    }

    @Test
    fun missionStatusDerivesAssistedSend() {
        val mission = OrchestraLogic.createMission(
            title = "Uji kirim",
            goal = "Buktikan status.",
            boundaries = "",
            evidence = "",
            forbidden = "",
            priority = TaskPriority.NORMAL,
            leader = AccountSlot.MUSE_LEADER,
            workers = listOf(AccountSlot.CLAUDE_WORKER)
        )
        mission.assignments[0].status = MissionStatus.SENT_ASSISTED
        assertEquals(MissionStatus.SENT_ASSISTED, OrchestraLogic.deriveMissionStatus(mission))
        assertEquals(MissionStatus.WORKING, MissionStatus.SENT_ASSISTED.next())
    }

    @Test
    fun officialChatUrlRejectsLoginLookalikeAndCrossServiceHosts() {
        assertTrue(
            AssistedSendPolicy.isOfficialChatUrl(ServiceKind.MUSE, "https://muse.ai/chat/1")
        )
        assertTrue(
            AssistedSendPolicy.isOfficialChatUrl(ServiceKind.MUSE, "https://www.meta.ai/")
        )
        assertTrue(
            AssistedSendPolicy.isOfficialChatUrl(ServiceKind.CLAUDE, "https://claude.ai/chat/1")
        )
        assertTrue(
            AssistedSendPolicy.isOfficialChatUrl(
                ServiceKind.GEMINI,
                "https://gemini.google.com/app"
            )
        )

        assertFalse(
            AssistedSendPolicy.isOfficialChatUrl(
                ServiceKind.MUSE,
                "https://accounts.google.com/"
            )
        )
        assertFalse(
            AssistedSendPolicy.isOfficialChatUrl(
                ServiceKind.CLAUDE,
                "https://claude.ai.evil.example/"
            )
        )
        assertFalse(
            AssistedSendPolicy.isOfficialChatUrl(
                ServiceKind.CLAUDE,
                "https://gemini.google.com/app"
            )
        )
        assertFalse(
            AssistedSendPolicy.isOfficialChatUrl(
                ServiceKind.GEMINI,
                "https://accounts.google.com/"
            )
        )
        assertFalse(
            AssistedSendPolicy.isOfficialChatUrl(ServiceKind.MUSE, "http://muse.ai/")
        )
    }

    @Test
    fun selectorsAreServiceSpecificAndNotGenericButtons() {
        val muse = AssistedSendPolicy.selectors(ServiceKind.MUSE)
        val claude = AssistedSendPolicy.selectors(ServiceKind.CLAUDE)
        val gemini = AssistedSendPolicy.selectors(ServiceKind.GEMINI)

        assertTrue(muse.composer.any { it.contains("Message Muse") })
        assertTrue(claude.composer.any { it.contains("ProseMirror") })
        assertTrue(gemini.composer.any { it.contains("rich-textarea .ql-editor") })
        assertTrue(gemini.sendButton.any { it.contains("button.send-button") })

        listOf(muse, claude, gemini).forEach { selectors ->
            assertTrue(selectors.composer.isNotEmpty())
            assertTrue(selectors.sendButton.isNotEmpty())
            assertFalse(selectors.composer.contains("[contenteditable=\"true\"]"))
            assertFalse(selectors.sendButton.contains("button"))
            assertTrue(selectors.sendButton.all { it.contains("Send") || it.contains("send") })
        }
    }

    @Test
    fun scriptsOnlyTouchComposerAndSendButton() {
        val message = "Halo \"Worker\"\nBaris kedua </script>"
        val scripts = listOf(
            AssistedSendPolicy.inspectScript(ServiceKind.CLAUDE),
            AssistedSendPolicy.fillScript(ServiceKind.CLAUDE, message),
            AssistedSendPolicy.verifyAndClickScript(ServiceKind.CLAUDE, message),
            AssistedSendPolicy.verifyClearedScript(ServiceKind.CLAUDE, message)
        )
        scripts.forEach { script ->
            assertFalse(script.contains("document.cookie"))
            assertFalse(script.contains("localStorage"))
            assertFalse(script.contains("sessionStorage"))
            assertFalse(script.contains("innerHTML"))
            assertFalse(script.contains("fetch("))
            assertFalse(script.contains("XMLHttpRequest"))
        }
        assertTrue(scripts[1].contains("composer-not-empty"))
        assertTrue(scripts[1].contains("fill-unverified"))
        assertTrue(scripts[1].contains("\\u003c/script\\u003e"))
        assertTrue(scripts[2].contains("composer-changed"))
        assertTrue(scripts[2].contains("send-ambiguous"))
        assertEquals(1, scripts[2].split("send.click()").size - 1)
        assertTrue(scripts[3].contains("still-filled"))
        assertTrue(scripts[3].contains("cleared"))
    }

    @Test
    fun messageValidationAndResultParsingFailClosed() {
        assertNull(AssistedSendPolicy.validateMessage("Brief siap"))
        assertTrue(AssistedSendPolicy.validateMessage(" ")!!.contains("kosong"))
        assertTrue(
            AssistedSendPolicy.validateMessage(
                "x".repeat(AssistedSendPolicy.MAX_MESSAGE_CHARS + 1)
            )!!.contains("terlalu panjang")
        )
        assertEquals("filled", AssistedSendPolicy.parseResult("\"filled\""))
        assertEquals("no-result", AssistedSendPolicy.parseResult(null))
        assertEquals("no-result", AssistedSendPolicy.parseResult("null"))
    }

    @Test
    fun assistedSendDefaultsOnButCanBeStoredOff() {
        assertTrue(DuoState().assistedSendEnabled)
        val state = DuoState(assistedSendEnabled = false)
        assertFalse(state.assistedSendEnabled)
    }
}
