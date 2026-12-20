package id.mikuduo.app

import java.net.URI
import java.util.Locale

enum class NavigationDecision {
    ALLOW_IN_WEBVIEW,
    OPEN_EXTERNAL,
    BLOCK
}

/**
 * Navigation is deliberately narrow and separated by service. A Muse profile
 * cannot wander into Claude or Gemini, and the reverse is also true. The app
 * is not a general purpose browser.
 */
object UrlPolicy {
    // Kept for compatibility with older tests and callers. New code should
    // use the selected service start URL.
    const val START_URL = "https://muse.ai/"

    private val museRoots = setOf(
        "muse.ai",
        "meta.com",
        "meta.ai",
        "facebook.com",
        "instagram.com"
    )

    private val claudeRoots = setOf(
        "claude.ai",
        // Anthropic's official Claude sign in documentation names hCaptcha
        // as the browser check on claude.ai sign in and approval pages.
        "hcaptcha.com"
    )

    private val exactHostsByService = mapOf(
        ServiceKind.MUSE to setOf("accounts.google.com", "appleid.apple.com"),
        ServiceKind.CLAUDE to setOf("accounts.google.com", "appleid.apple.com"),
        ServiceKind.GEMINI to setOf("gemini.google.com", "accounts.google.com")
    )

    fun startUrl(service: ServiceKind): String = service.startUrl

    fun decide(rawUrl: String?, service: ServiceKind = ServiceKind.MUSE): NavigationDecision {
        if (rawUrl.isNullOrBlank()) return NavigationDecision.BLOCK
        val uri = runCatching { URI(rawUrl.trim()) }.getOrNull()
            ?: return NavigationDecision.BLOCK
        val scheme = uri.scheme?.lowercase(Locale.ROOT)
        if (scheme != "https") return NavigationDecision.BLOCK
        val host = uri.host?.lowercase(Locale.ROOT)?.removeSuffix(".")
            ?: return NavigationDecision.BLOCK
        if (host.contains('_')) return NavigationDecision.BLOCK

        val exactAllowed = host in exactHostsByService.getValue(service)
        val rootAllowed = when (service) {
            ServiceKind.MUSE -> museRoots.any { root -> host == root || host.endsWith(".$root") }
            ServiceKind.CLAUDE -> claudeRoots.any { root -> host == root || host.endsWith(".$root") }
            ServiceKind.GEMINI -> false
        }
        return if (exactAllowed || rootAllowed) {
            NavigationDecision.ALLOW_IN_WEBVIEW
        } else {
            NavigationDecision.OPEN_EXTERNAL
        }
    }

    fun displayHost(rawUrl: String?): String {
        if (rawUrl.isNullOrBlank()) return "belum dibuka"
        return runCatching { URI(rawUrl).host }.getOrNull() ?: "domain tidak dikenal"
    }
}
