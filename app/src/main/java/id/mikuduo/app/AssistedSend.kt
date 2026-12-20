package id.mikuduo.app

import java.net.URI
import java.util.Locale

/**
 * Kirim terbantu Mode Orkestra.
 *
 * Ini bukan jalur resmi layanan dan bukan auto kirim diam diam. Native hanya
 * menjalankan script sesudah pengguna melihat preview lengkap dan menekan
 * Kirim sekarang. Script hanya memeriksa composer kosong atau terisi persis
 * dengan pesan yang disetujui dan tombol kirim spesifik layanan. Script tidak
 * membaca riwayat chat, cookie, storage, token, atau teks halaman lain.
 *
 * Semua kegagalan bersifat fail closed: composer atau tombol ambigu, draf
 * lama, domain bukan halaman chat resmi, teks hasil isi tidak persis, atau
 * tombol tidak jelas berarti tidak ada klik kirim. Klik hanya dilakukan satu
 * kali oleh native. Status terkirim hanya dipakai bila composer terbukti
 * bersih sesudah klik.
 */
enum class AssistedSendKind {
    WORKER_BRIEF,
    LEADER_REVIEW
}

data class AssistedSendSelectors(
    val composer: List<String>,
    val sendButton: List<String>
)

object AssistedSendPolicy {
    const val MAX_MESSAGE_CHARS = 100_000

    fun canSendWorkerBrief(status: MissionStatus): Boolean = status in setOf(
        MissionStatus.DRAFT,
        MissionStatus.BRIEF_READY,
        MissionStatus.NEEDS_FIX
    )

    fun canSendLeaderReview(status: MissionStatus): Boolean =
        status == MissionStatus.RESULT_IN

    fun statusAfterVerified(kind: AssistedSendKind): MissionStatus = when (kind) {
        AssistedSendKind.WORKER_BRIEF -> MissionStatus.SENT_ASSISTED
        AssistedSendKind.LEADER_REVIEW -> MissionStatus.LEADER_REVIEW
    }

    /** Hasil tidak pasti tidak boleh menaikkan status misi. */
    fun statusAfterUncertain(
        @Suppress("UNUSED_PARAMETER") kind: AssistedSendKind,
        current: MissionStatus
    ): MissionStatus = current

    fun validateMessage(message: String): String? = when {
        message.isBlank() -> "Pesan kosong tidak bisa dikirim."
        message.length > MAX_MESSAGE_CHARS ->
            "Pesan terlalu panjang untuk kirim terbantu. Salin manual atau pecah briefnya."
        message.any { it == '\u0000' } -> "Pesan mengandung karakter tidak valid."
        else -> null
    }

    /**
     * Halaman chat resmi saja. Host login dan host pendukung yang diizinkan
     * untuk navigasi tidak cukup untuk otomasi kirim.
     */
    fun isOfficialChatUrl(service: ServiceKind, rawUrl: String?): Boolean {
        if (rawUrl.isNullOrBlank()) return false
        val uri = runCatching { URI(rawUrl.trim()) }.getOrNull() ?: return false
        if (uri.scheme?.lowercase(Locale.ROOT) != "https") return false
        val host = uri.host?.lowercase(Locale.ROOT)?.removeSuffix(".") ?: return false
        if (host.contains('_')) return false
        return when (service) {
            ServiceKind.MUSE ->
                host == "muse.ai" || host.endsWith(".muse.ai") ||
                    host == "meta.ai" || host.endsWith(".meta.ai")
            ServiceKind.CLAUDE -> host == "claude.ai" || host.endsWith(".claude.ai")
            ServiceKind.GEMINI -> host == "gemini.google.com"
        }
    }

    fun selectors(service: ServiceKind): AssistedSendSelectors = when (service) {
        ServiceKind.MUSE -> AssistedSendSelectors(
            composer = listOf(
                "textarea[placeholder*=\"Message Muse\" i]",
                "textarea[aria-label*=\"Message Muse\" i]",
                "[contenteditable=\"true\"][aria-label*=\"Message Muse\" i]",
                "[contenteditable=\"true\"][data-placeholder*=\"Message Muse\" i]",
                "[role=\"textbox\"][aria-label*=\"Message Muse\" i]",
                "textarea[placeholder*=\"Ask Muse\" i]",
                "[contenteditable=\"true\"][aria-label*=\"Ask Muse\" i]",
                "textarea[placeholder^=\"Message\" i]",
                "[contenteditable=\"true\"][aria-label^=\"Message\" i]"
            ),
            sendButton = listOf(
                "button[aria-label=\"Send message\" i]",
                "button[aria-label=\"Send\" i]",
                "button[data-testid=\"send-button\" i]",
                "button[data-testid*=\"send-message\" i]",
                "button[type=\"submit\"][aria-label*=\"Send\" i]"
            )
        )
        ServiceKind.CLAUDE -> AssistedSendSelectors(
            composer = listOf(
                "[contenteditable=\"true\"].ProseMirror[aria-label*=\"Claude\" i]",
                "[contenteditable=\"true\"].ProseMirror",
                "textarea[placeholder*=\"Claude\" i]",
                "[contenteditable=\"true\"][aria-label*=\"prompt\" i]",
                "textarea[aria-label*=\"prompt\" i]"
            ),
            sendButton = listOf(
                "button[aria-label=\"Send message\" i]",
                "button[aria-label=\"Send\" i]",
                "button[data-testid=\"send-button\" i]",
                "button[data-testid*=\"send-message\" i]",
                "button[type=\"submit\"][aria-label*=\"Send\" i]"
            )
        )
        ServiceKind.GEMINI -> AssistedSendSelectors(
            composer = listOf(
                "rich-textarea .ql-editor[contenteditable=\"true\"]",
                ".ql-editor[contenteditable=\"true\"][aria-label*=\"prompt\" i]",
                "[contenteditable=\"true\"][aria-label=\"Enter a prompt here\" i]",
                "textarea[aria-label*=\"prompt\" i]"
            ),
            sendButton = listOf(
                "button.send-button[aria-label*=\"Send\" i]",
                "button[aria-label=\"Send message\" i]",
                "button[aria-label=\"Send\" i]",
                "button[data-test-id=\"send-button\" i]",
                "button[data-testid=\"send-button\" i]"
            )
        )
    }

    fun inspectScript(service: ServiceKind): String = script(
        service = service,
        message = "",
        body = """
            const composers = uniqueVisible(composerSelectors);
            if (composers.length === 0) return 'composer-not-found';
            if (composers.length > 1) return 'composer-ambiguous';
            if (textOf(composers[0]) !== '') return 'composer-not-empty';
            const sends = uniqueVisible(sendSelectors);
            if (sends.length > 1) return 'send-ambiguous';
            return 'ready';
        """.trimIndent()
    )

    fun fillScript(service: ServiceKind, message: String): String = script(
        service = service,
        message = message,
        body = """
            const composers = uniqueVisible(composerSelectors);
            if (composers.length === 0) return 'composer-not-found';
            if (composers.length > 1) return 'composer-ambiguous';
            const composer = composers[0];
            if (textOf(composer) !== '') return 'composer-not-empty';
            const sends = uniqueVisible(sendSelectors);
            if (sends.length > 1) return 'send-ambiguous';
            composer.focus();
            if (('value' in composer) &&
                (composer.tagName === 'TEXTAREA' || composer.tagName === 'INPUT')) {
              const proto = composer.tagName === 'TEXTAREA'
                ? HTMLTextAreaElement.prototype
                : HTMLInputElement.prototype;
              const descriptor = Object.getOwnPropertyDescriptor(proto, 'value');
              if (descriptor && descriptor.set) descriptor.set.call(composer, expected);
              else composer.value = expected;
              composer.dispatchEvent(new InputEvent('input', {
                bubbles: true,
                inputType: 'insertText',
                data: expected
              }));
              composer.dispatchEvent(new Event('change', { bubbles: true }));
            } else {
              const selection = window.getSelection();
              if (selection) {
                selection.removeAllRanges();
                const range = document.createRange();
                range.selectNodeContents(composer);
                selection.addRange(range);
              }
              let inserted = false;
              try { inserted = document.execCommand('insertText', false, expected); }
              catch (error) { inserted = false; }
              if ((!inserted || textOf(composer) !== norm(expected)) &&
                  textOf(composer) === '') {
                composer.textContent = expected;
                composer.dispatchEvent(new InputEvent('beforeinput', {
                  bubbles: true,
                  cancelable: true,
                  inputType: 'insertText',
                  data: expected
                }));
                composer.dispatchEvent(new InputEvent('input', {
                  bubbles: true,
                  inputType: 'insertText',
                  data: expected
                }));
              }
            }
            return textOf(composer) === norm(expected) ? 'filled' : 'fill-unverified';
        """.trimIndent()
    )

    fun verifyAndClickScript(service: ServiceKind, message: String): String = script(
        service = service,
        message = message,
        body = """
            const composers = uniqueVisible(composerSelectors);
            if (composers.length === 0) return 'composer-not-found';
            if (composers.length > 1) return 'composer-ambiguous';
            if (textOf(composers[0]) !== norm(expected)) return 'composer-changed';
            const sends = uniqueVisible(sendSelectors);
            if (sends.length === 0) return 'send-not-found';
            if (sends.length > 1) return 'send-ambiguous';
            const send = sends[0];
            const style = getComputedStyle(send);
            if (send.disabled || send.getAttribute('aria-disabled') === 'true' ||
                style.pointerEvents === 'none') {
              return 'send-disabled';
            }
            send.click();
            return 'clicked';
        """.trimIndent()
    )

    fun verifyClearedScript(service: ServiceKind, message: String): String = script(
        service = service,
        message = message,
        body = """
            const composers = uniqueVisible(composerSelectors);
            if (composers.length === 0) return 'composer-missing';
            if (composers.length > 1) return 'composer-ambiguous';
            const current = textOf(composers[0]);
            if (current === '') return 'cleared';
            if (current === norm(expected)) return 'still-filled';
            return 'composer-changed';
        """.trimIndent()
    )

    /** evaluateJavascript mengembalikan string JSON, misalnya "\"filled\"". */
    fun parseResult(raw: String?): String {
        val clean = raw?.trim().orEmpty()
        if (clean.isBlank() || clean == "null") return "no-result"
        return clean.removeSurrounding("\"")
    }

    private fun script(service: ServiceKind, message: String, body: String): String {
        val selectors = selectors(service)
        val composerJson = selectors.composer.joinToString(",") { jsonQuote(it) }
        val sendJson = selectors.sendButton.joinToString(",") { jsonQuote(it) }
        return """
            (function() {
              const composerSelectors = [$composerJson];
              const sendSelectors = [$sendJson];
              const expected = ${jsonQuote(message)};
              const norm = value => String(value || '')
                .replace(/\u200b/g, '')
                .replace(/\r\n?/g, '\n')
                .replace(/[ \t]+\n/g, '\n')
                .trim();
              const visible = element => {
                if (!element || !element.isConnected) return false;
                const rect = element.getBoundingClientRect();
                const style = getComputedStyle(element);
                return rect.width > 0 && rect.height > 0 &&
                  style.display !== 'none' && style.visibility !== 'hidden' &&
                  Number(style.opacity) !== 0;
              };
              const uniqueVisible = selectorList => {
                const seen = new Set();
                const found = [];
                for (const selector of selectorList) {
                  let nodes = [];
                  try { nodes = document.querySelectorAll(selector); }
                  catch (error) { continue; }
                  for (const element of nodes) {
                    if (seen.has(element)) continue;
                    seen.add(element);
                    if (visible(element)) found.push(element);
                  }
                }
                return found;
              };
              const textOf = element => norm(
                ('value' in element)
                  ? element.value
                  : (element.innerText || element.textContent || '')
              );
              $body
            })()
        """.trimIndent()
    }

    private fun jsonQuote(value: String): String = buildString {
        append('"')
        value.forEach { char ->
            when (char) {
                '"' -> append("\\\"")
                '\\' -> append("\\\\")
                '\n' -> append("\\n")
                '\r' -> append("\\r")
                '\t' -> append("\\t")
                '\b' -> append("\\b")
                '\u000C' -> append("\\f")
                '<' -> append("\\u003c")
                '>' -> append("\\u003e")
                '&' -> append("\\u0026")
                else -> {
                    if (char.code < 0x20) {
                        append("\\u")
                        append(char.code.toString(16).padStart(4, '0'))
                    } else {
                        append(char)
                    }
                }
            }
        }
        append('"')
    }
}
