package id.mikuduo.app

import org.junit.Assert.assertEquals
import org.junit.Test

class UrlPolicyTest {
    @Test
    fun officialMuseAndMetaDomainsStayInside() {
        assertEquals(
            NavigationDecision.ALLOW_IN_WEBVIEW,
            UrlPolicy.decide("https://muse.ai/")
        )
        assertEquals(
            NavigationDecision.ALLOW_IN_WEBVIEW,
            UrlPolicy.decide("https://auth.muse.ai/login")
        )
        assertEquals(
            NavigationDecision.ALLOW_IN_WEBVIEW,
            UrlPolicy.decide("https://accountscenter.facebook.com/")
        )
        assertEquals(
            NavigationDecision.ALLOW_IN_WEBVIEW,
            UrlPolicy.decide("https://www.meta.com/")
        )
    }

    @Test
    fun lookalikeDomainsDoNotStayInside() {
        assertEquals(
            NavigationDecision.OPEN_EXTERNAL,
            UrlPolicy.decide("https://muse.ai.evil.example/")
        )
        assertEquals(
            NavigationDecision.OPEN_EXTERNAL,
            UrlPolicy.decide("https://notmuse.ai/")
        )
        assertEquals(
            NavigationDecision.OPEN_EXTERNAL,
            UrlPolicy.decide("https://facebook.com.evil.example/")
        )
    }

    @Test
    fun unsafeSchemesAreBlocked() {
        assertEquals(NavigationDecision.BLOCK, UrlPolicy.decide("http://muse.ai/"))
        assertEquals(NavigationDecision.BLOCK, UrlPolicy.decide("javascript:alert(1)"))
        assertEquals(NavigationDecision.BLOCK, UrlPolicy.decide("file:///etc/passwd"))
        assertEquals(NavigationDecision.BLOCK, UrlPolicy.decide(null))
    }

    @Test
    fun taskStatusMovesForwardOnly() {
        assertEquals(TaskStatus.SENT, TaskStatus.DRAFT.next())
        assertEquals(TaskStatus.REVIEW, TaskStatus.SENT.next())
        assertEquals(TaskStatus.DONE, TaskStatus.REVIEW.next())
        assertEquals(TaskStatus.DONE, TaskStatus.DONE.next())
    }

    @Test
    fun claudeDomainsAreNarrowAndServiceBound() {
        assertEquals(
            NavigationDecision.ALLOW_IN_WEBVIEW,
            UrlPolicy.decide("https://claude.ai/login", ServiceKind.CLAUDE)
        )
        assertEquals(
            NavigationDecision.ALLOW_IN_WEBVIEW,
            UrlPolicy.decide("https://accounts.google.com/signin", ServiceKind.CLAUDE)
        )
        assertEquals(
            NavigationDecision.ALLOW_IN_WEBVIEW,
            UrlPolicy.decide("https://appleid.apple.com/auth/authorize", ServiceKind.CLAUDE)
        )
        assertEquals(
            NavigationDecision.OPEN_EXTERNAL,
            UrlPolicy.decide("https://claude.ai.evil.example/", ServiceKind.CLAUDE)
        )
        assertEquals(
            NavigationDecision.OPEN_EXTERNAL,
            UrlPolicy.decide("https://console.anthropic.com/", ServiceKind.CLAUDE)
        )
        assertEquals(
            NavigationDecision.OPEN_EXTERNAL,
            UrlPolicy.decide("https://claude.ai/", ServiceKind.MUSE)
        )
        assertEquals(
            NavigationDecision.OPEN_EXTERNAL,
            UrlPolicy.decide("https://muse.ai/", ServiceKind.CLAUDE)
        )
    }

    @Test
    fun geminiDomainsAreExactAndServiceBound() {
        assertEquals(
            NavigationDecision.ALLOW_IN_WEBVIEW,
            UrlPolicy.decide("https://gemini.google.com/", ServiceKind.GEMINI)
        )
        assertEquals(
            NavigationDecision.ALLOW_IN_WEBVIEW,
            UrlPolicy.decide("https://accounts.google.com/signin", ServiceKind.GEMINI)
        )
        assertEquals(
            NavigationDecision.OPEN_EXTERNAL,
            UrlPolicy.decide("https://www.google.com/", ServiceKind.GEMINI)
        )
        assertEquals(
            NavigationDecision.OPEN_EXTERNAL,
            UrlPolicy.decide("https://gemini.google.com.evil.example/", ServiceKind.GEMINI)
        )
        assertEquals(
            NavigationDecision.OPEN_EXTERNAL,
            UrlPolicy.decide("https://gemini.google.com/", ServiceKind.CLAUDE)
        )
    }

    @Test
    fun sixProfilesAreUniqueAndLegacyNamesMigrateToMuse() {
        assertEquals(6, AccountSlot.entries.size)
        assertEquals(6, AccountSlot.entries.map { it.profileName }.distinct().size)
        assertEquals(
            setOf(
                "Muse Leader", "Muse Worker",
                "Claude Leader", "Claude Worker",
                "Gemini Leader", "Gemini Worker"
            ),
            AccountSlot.entries.map { it.displayName }.toSet()
        )
        assertEquals(AccountSlot.MUSE_LEADER, AccountSlot.fromStoredName("LEADER"))
        assertEquals(AccountSlot.MUSE_WORKER, AccountSlot.fromStoredName("WORKER"))
        assertEquals("https://claude.ai/", UrlPolicy.startUrl(ServiceKind.CLAUDE))
        assertEquals("https://gemini.google.com/", UrlPolicy.startUrl(ServiceKind.GEMINI))
    }
}
