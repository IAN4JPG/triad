package id.mikuduo.app

/**
 * Narrow Blob download support.
 *
 * The document-start script runs only in frames whose origin is already
 * allowed for the selected official service. It retains Blob objects created
 * by that frame so a page that immediately calls revokeObjectURL after an
 * anchor click cannot invalidate the exact download the user tapped. It does
 * not read page text, chat, cookies, storage, or arbitrary URLs. Native code
 * only requests a Blob after the WebView download listener reports that exact
 * blob URL, and only with a fresh one-time token.
 */
object BlobDownloadSupport {
    const val BRIDGE_NAME = "TriadBlobDownload"
    const val LEGACY_BRIDGE_NAME = "MikuDuoBlobDownload"
    const val MAX_CHUNK_BYTES = 131_072
    const val MAX_TOTAL_CHUNKS = 400
    const val MAX_BASE64_CHARS = 200_000
    const val MAX_RETAINED_BYTES = 64L * 1024L * 1024L
    const val MAX_RETAINED_ENTRIES = 24
    const val RETENTION_MILLIS = 5L * 60L * 1000L

    private val museRoots = listOf(
        "muse.ai",
        "meta.com",
        "meta.ai",
        "facebook.com",
        "instagram.com"
    )
    private val claudeRoots = listOf("claude.ai", "hcaptcha.com")

    /**
     * Origin rules for AndroidX document-start scripts and WebMessage
     * listeners. These mirror UrlPolicy exactly: root plus subdomains for
     * service roots, exact hosts only for login hosts, and no other service.
     */
    fun allowedOriginRules(service: ServiceKind): Set<String> {
        val rules = linkedSetOf<String>()
        val roots = when (service) {
            ServiceKind.MUSE -> museRoots
            ServiceKind.CLAUDE -> claudeRoots
            ServiceKind.GEMINI -> emptyList()
        }
        roots.forEach { root ->
            rules += "https://$root"
            rules += "https://*.$root"
        }
        when (service) {
            ServiceKind.MUSE, ServiceKind.CLAUDE -> {
                rules += "https://accounts.google.com"
                rules += "https://appleid.apple.com"
            }
            ServiceKind.GEMINI -> {
                rules += "https://gemini.google.com"
                rules += "https://accounts.google.com"
            }
        }
        return rules
    }

    fun isAllowedOrigin(origin: String?, service: ServiceKind): Boolean =
        UrlPolicy.decide(origin, service) == NavigationDecision.ALLOW_IN_WEBVIEW

    fun validFrameId(frameId: String?): Boolean =
        frameId != null && Regex("^[A-Za-z0-9-]{8,80}$").matches(frameId)

    fun validChunk(index: Int, total: Int, base64Length: Int): Boolean =
        total in 1..MAX_TOTAL_CHUNKS &&
            index in 0 until total &&
            base64Length in 0..MAX_BASE64_CHARS

    fun expectedTotalChunks(totalBytes: Long): Int = when {
        totalBytes < 0L -> -1
        totalBytes == 0L -> 1
        else -> ((totalBytes + MAX_CHUNK_BYTES - 1L) / MAX_CHUNK_BYTES).toInt()
    }

    fun downloadRequestJson(
        token: String,
        url: String,
        mimeType: String? = null,
        fileName: String? = null
    ): String =
        "{\"type\":\"download\",\"token\":${jsonQuote(token)},\"url\":${jsonQuote(url)}," +
            "\"mimeType\":${jsonQuote(mimeType.orEmpty())}," +
            "\"fileName\":${jsonQuote(fileName.orEmpty())}}"

    fun fetchRequestJson(token: String, url: String): String =
        "{\"type\":\"fetch\",\"token\":${jsonQuote(token)},\"url\":${jsonQuote(url)}}"

    fun pingRequestJson(): String = "{\"type\":\"ping\"}"

    data class RecentBlobCandidate(
        val key: String,
        val createdAtMillis: Long,
        val sizeBytes: Long,
        val mimeType: String,
        val fileName: String
    )

    /**
     * A recent candidate is only a fallback for a Blob created by fetch/XHR
     * or a worker-adjacent flow where the exact object URL was not retained.
     * It must be fresh, bounded, and match the download listener MIME type
     * when the listener supplied one. A named candidate wins over an unnamed
     * candidate; otherwise the newest fresh candidate wins.
     */
    fun chooseRecentCandidate(
        candidates: List<RecentBlobCandidate>,
        nowMillis: Long,
        mimeType: String?,
        maxAgeMillis: Long = 20_000L
    ): RecentBlobCandidate? {
        val wantedMime = DownloadLogic.normalizeMime(mimeType)
        return candidates
            .filter { candidate ->
                candidate.sizeBytes in 0..DownloadLogic.MAX_INLINE_BYTES &&
                    nowMillis - candidate.createdAtMillis in 0..maxAgeMillis &&
                    (wantedMime == null ||
                        DownloadLogic.normalizeMime(candidate.mimeType) == wantedMime ||
                        DownloadLogic.normalizeMime(
                            DownloadLogic.mimeType(candidate.fileName, null)
                        ) == wantedMime)
            }
            .sortedWith(
                compareByDescending<RecentBlobCandidate> { it.fileName.isNotBlank() }
                    .thenByDescending { it.createdAtMillis }
            )
            .firstOrNull()
    }

    /**
     * Non-terminal failures are evidence, not a verdict. A fallback fetch can
     * fail while a retained frame is still registering or sending chunks, so
     * only an explicit oversized file ends a pending download immediately.
     * Everything else waits for the single deadline.
     */
    fun isTerminalFailure(reason: String?): Boolean = reason == "too-large"

    fun diagnosticCode(
        reasons: Set<String>,
        frameCount: Int,
        retainedAck: Boolean,
        retainedMiss: Boolean,
        bridgeSupported: Boolean
    ): String = when {
        "too-large" in reasons -> "too-large"
        "save-failed" in reasons -> "save-failed"
        "origin-blocked" in reasons -> "origin-blocked"
        !bridgeSupported -> "bridge-missing"
        frameCount == 0 -> "no-frame"
        retainedAck && "retained-failed" in reasons -> "retained-failed"
        "fetch-failed" in reasons && retainedMiss -> "fetch-failed"
        retainedMiss -> "no-retained"
        "fetch-failed" in reasons -> "fetch-failed"
        "bridge-missing" in reasons -> "bridge-missing"
        else -> "timeout"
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
                else -> if (char.code < 0x20) {
                    append("\\u")
                    append(char.code.toString(16).padStart(4, '0'))
                } else {
                    append(char)
                }
            }
        }
        append('"')
    }

    /**
     * Last-resort main-frame fetch for a Blob that was not retained, for
     * example one created in a worker. Native code only injects this for the
     * exact pending blob URL after the retained-frame path produced no chunk.
     * The script still validates that the URL belongs to this frame origin.
     */
    fun fallbackFetchScript(token: String, url: String): String = """
        (() => {
          const token = ${jsonQuote(token)};
          const url = ${jsonQuote(url)};
          const bridge = window.$BRIDGE_NAME;
          const post = (value) => {
            try { bridge.postMessage(JSON.stringify(value)); } catch (_) {}
          };
          if (!bridge || typeof bridge.postMessage !== 'function' ||
              !url.startsWith('blob:' + window.location.origin + '/')) {
            post({type: 'fail', token: token, reason: 'bridge-missing'});
            return;
          }
          (async () => {
            try {
              const response = await fetch(url);
              if (!response.ok) throw new Error('fetch failed');
              const blob = await response.blob();
              if (blob.size > ${DownloadLogic.MAX_INLINE_BYTES}) {
                post({type: 'fail', token: token, reason: 'too-large'});
                return;
              }
              const bytes = new Uint8Array(await blob.arrayBuffer());
              const chunkSize = $MAX_CHUNK_BYTES;
              const total = Math.max(1, Math.ceil(bytes.length / chunkSize));
              for (let i = 0; i < total; i++) {
                const part = bytes.subarray(i * chunkSize, Math.min(bytes.length, (i + 1) * chunkSize));
                let binary = '';
                const step = 32768;
                for (let j = 0; j < part.length; j += step) {
                  binary += String.fromCharCode.apply(null, part.subarray(j, Math.min(part.length, j + step)));
                }
                post({type: 'chunk', token: token, index: i, total: total, data: btoa(binary)});
              }
              post({type: 'done', token: token, totalBytes: bytes.length, mimeType: blob.type || '', fileName: ''});
            } catch (_) {
              post({type: 'fail', token: token, reason: 'fetch-failed'});
            }
          })();
        })();
    """.trimIndent()

    /**
     * Late injection is a second chance for the main frame and same-origin
     * iframes if a document-start script was missed during an SPA transition.
     * Cross-origin and opaque sandbox frames remain unreachable by design;
     * native diagnostics report that instead of widening origins.
     */
    fun lateInjectionScript(registrationSecret: String): String = """
        (() => {
          const source = ${jsonQuote(documentStartScript(registrationSecret))};
          function visit(win, depth) {
            if (!win || depth > 4) return;
            try { win.eval(source); } catch (_) {}
            try {
              for (let i = 0; i < win.frames.length; i++) {
                visit(win.frames[i], depth + 1);
              }
            } catch (_) {}
          }
          visit(window, 0);
        })();
    """.trimIndent()

    fun documentStartScript(registrationSecret: String): String = """
        (() => {
          if (window.__triadBlobDownloadInstalled) {
            try {
              if (typeof window.__triadBlobDownloadHeartbeat === 'function') {
                window.__triadBlobDownloadHeartbeat();
              }
            } catch (_) {}
            return;
          }
          try {
            Object.defineProperty(window, '__triadBlobDownloadInstalled', {
              value: true,
              writable: false,
              configurable: false
            });
          } catch (_) {
            window.__triadBlobDownloadInstalled = true;
          }

          const bridgeName = '$BRIDGE_NAME';
          const registrationSecret = ${jsonQuote(registrationSecret)};
          const maxInlineBytes = ${DownloadLogic.MAX_INLINE_BYTES};
          const maxRetainedBytes = $MAX_RETAINED_BYTES;
          const maxRetainedEntries = $MAX_RETAINED_ENTRIES;
          const retentionMillis = $RETENTION_MILLIS;
          const chunkSize = $MAX_CHUNK_BYTES;
          const retained = new Map();
          const anchorNames = new Map();
          let retainedBytes = 0;
          let lastDownloadHint = {name: '', at: 0};
          const frameId = (() => {
            try {
              if (window.crypto && typeof window.crypto.randomUUID === 'function') {
                return window.crypto.randomUUID();
              }
            } catch (_) {}
            return 'frame-' + Date.now().toString(36) + '-' +
              Math.random().toString(36).slice(2, 14);
          })();

          function bridge() {
            try { return window[bridgeName]; } catch (_) { return null; }
          }

          function post(value) {
            try {
              const target = bridge();
              if (!target || typeof target.postMessage !== 'function') return false;
              target.postMessage(JSON.stringify(value));
              return true;
            } catch (_) {
              return false;
            }
          }

          function sendReady() {
            return post({
              type: 'ready',
              frameId: frameId,
              registrationSecret: registrationSecret
            });
          }

          try {
            Object.defineProperty(window, '__triadBlobDownloadHeartbeat', {
              value: sendReady,
              writable: false,
              configurable: false
            });
          } catch (_) {
            window.__triadBlobDownloadHeartbeat = sendReady;
          }

          function removeRetained(url) {
            const entry = retained.get(url);
            if (!entry) return;
            if (entry.blob) retainedBytes -= entry.size;
            retained.delete(url);
          }

          function prune(now) {
            for (const [url, entry] of Array.from(retained.entries())) {
              const reference = entry.revokedAt || entry.createdAt;
              if (now - reference > retentionMillis) removeRetained(url);
            }
            for (const [url, value] of Array.from(anchorNames.entries())) {
              if (now - value.at > retentionMillis) anchorNames.delete(url);
            }
            if (now - lastDownloadHint.at > retentionMillis) {
              lastDownloadHint = {name: '', at: 0};
            }
          }

          function evict(protectedUrl) {
            while (retained.size > maxRetainedEntries || retainedBytes > maxRetainedBytes) {
              const candidates = Array.from(retained.entries())
                .filter(([url]) => url !== protectedUrl)
                .sort((a, b) => {
                  const aNamed = a[1].fileName ? 1 : 0;
                  const bNamed = b[1].fileName ? 1 : 0;
                  if (aNamed !== bNamed) return aNamed - bNamed;
                  return a[1].createdAt - b[1].createdAt;
                });
              if (!candidates.length) break;
              removeRetained(candidates[0][0]);
            }
          }

          function cleanFileName(value) {
            if (!value) return '';
            const text = String(value).slice(0, 500);
            const match = text.match(/[^\\\/:*?"<>|\s][^\\\/:*?"<>|]{0,180}\.[A-Za-z0-9]{1,12}/);
            return match ? match[0].trim().slice(0, 300) : '';
          }

          function rememberHint(name) {
            const cleanName = cleanFileName(name);
            if (!cleanName) return;
            lastDownloadHint = {name: cleanName, at: Date.now()};
          }

          function rememberAnchor(anchor) {
            try {
              if (!anchor) return;
              const href = anchor.href || '';
              const name = anchor.getAttribute ? (anchor.getAttribute('download') || '') : '';
              if (name) rememberHint(name);
              if (!href.startsWith('blob:') || !name) return;
              const cleanName = cleanFileName(name) || String(name).slice(0, 300);
              anchorNames.set(href, {name: cleanName, at: Date.now()});
              const entry = retained.get(href);
              if (entry) entry.fileName = cleanName;
              prune(Date.now());
            } catch (_) {}
          }

          function rememberClick(event) {
            try {
              const target = event.target;
              const anchor = target && target.closest ? target.closest('a') : null;
              rememberAnchor(anchor);
              const control = target && target.closest
                ? target.closest('a,button,[role="button"]')
                : null;
              if (!control || !control.getAttribute) return;
              const attrs = ['download', 'data-filename', 'data-file-name',
                'data-name', 'aria-label', 'title'];
              for (const attr of attrs) {
                const value = control.getAttribute(attr);
                if (value) rememberHint(value);
              }
            } catch (_) {}
          }

          function retainBlob(key, blob, fileName, source) {
            try {
              if (!(blob instanceof Blob)) return;
              const now = Date.now();
              prune(now);
              removeRetained(key);
              const entry = {
                blob: blob.size <= maxInlineBytes ? blob : null,
                size: blob.size,
                type: blob.type || '',
                createdAt: now,
                revokedAt: 0,
                fileName: cleanFileName(fileName) ||
                  (anchorNames.get(key) || {}).name || '',
                source: source || 'object-url'
              };
              retained.set(key, entry);
              if (entry.blob) retainedBytes += entry.size;
              evict(key);
            } catch (_) {}
          }

          const originalCreateObjectURL = URL.createObjectURL.bind(URL);
          const originalRevokeObjectURL = URL.revokeObjectURL.bind(URL);

          URL.createObjectURL = function(object) {
            const url = originalCreateObjectURL(object);
            if (object instanceof Blob) retainBlob(url, object, '', 'object-url');
            return url;
          };

          URL.revokeObjectURL = function(url) {
            try {
              const entry = retained.get(url);
              if (entry && !entry.revokedAt) entry.revokedAt = Date.now();
            } catch (_) {}
            return originalRevokeObjectURL(url);
          };

          try {
            const originalAnchorClick = HTMLAnchorElement.prototype.click;
            HTMLAnchorElement.prototype.click = function() {
              rememberAnchor(this);
              return originalAnchorClick.call(this);
            };
          } catch (_) {}

          try {
            document.addEventListener('click', rememberClick, true);
          } catch (_) {}

          const downloadableTypes = new Set([
            'application/pdf', 'application/zip', 'application/x-zip-compressed',
            'text/markdown', 'text/csv',
            'application/vnd.android.package-archive',
            'application/vnd.openxmlformats-officedocument.wordprocessingml.document',
            'application/vnd.openxmlformats-officedocument.spreadsheetml.sheet',
            'application/vnd.openxmlformats-officedocument.presentationml.presentation'
          ]);

          function dispositionName(value) {
            if (!value) return '';
            const encoded = String(value).match(/filename\*\s*=\s*[^;]*''([^;]+)/i);
            if (encoded) {
              try { return cleanFileName(decodeURIComponent(encoded[1].trim().replace(/^"|"$/g, ''))); }
              catch (_) { return cleanFileName(encoded[1]); }
            }
            const plain = String(value).match(/filename\s*=\s*"?([^";]+)"?/i);
            return plain ? cleanFileName(plain[1]) : '';
          }

          function looksLikeFileResponse(url, disposition, contentType) {
            if (/attachment/i.test(disposition || '')) return true;
            const type = String(contentType || '').split(';')[0].trim().toLowerCase();
            if (downloadableTypes.has(type)) return true;
            try {
              const path = new URL(url, window.location.href).pathname.toLowerCase();
              return /\.(pdf|zip|md|csv|json|txt|docx|xlsx|pptx|apk|png|jpg|jpeg|webp|mp3|mp4)$/.test(path);
            } catch (_) {
              return false;
            }
          }

          // Narrow fetch/XHR retention: only responses that already look like
          // a file download are cloned. Chat JSON, page text, cookies, and
          // storage are not read. The original response is returned without
          // waiting for the clone.
          try {
            const originalFetch = window.fetch.bind(window);
            window.fetch = function(input, init) {
              const method = String(
                (init && init.method) || (input && input.method) || 'GET'
              ).toUpperCase();
              const requestUrl = String((input && input.url) || input || '');
              const promise = originalFetch(input, init);
              if (method === 'GET') {
                promise.then((response) => {
                  try {
                    const disposition = response.headers.get('content-disposition') || '';
                    const contentType = response.headers.get('content-type') || '';
                    if (!response.ok ||
                        !looksLikeFileResponse(requestUrl, disposition, contentType)) return;
                    const name = dispositionName(disposition);
                    response.clone().blob().then((blob) => {
                      const key = 'triad-recent:' + frameId + ':' + Date.now() + ':' +
                        Math.random().toString(36).slice(2, 10);
                      retainBlob(key, blob, name, 'fetch');
                      if (name) rememberHint(name);
                    }).catch(() => {});
                  } catch (_) {}
                }).catch(() => {});
              }
              return promise;
            };
          } catch (_) {}

          try {
            const originalOpen = XMLHttpRequest.prototype.open;
            const originalSend = XMLHttpRequest.prototype.send;
            XMLHttpRequest.prototype.open = function(method, url) {
              this.__triadDownloadMethod = String(method || 'GET').toUpperCase();
              this.__triadDownloadUrl = String(url || '');
              return originalOpen.apply(this, arguments);
            };
            XMLHttpRequest.prototype.send = function() {
              try {
                if (this.__triadDownloadMethod === 'GET') {
                  this.addEventListener('load', () => {
                    try {
                      const disposition = this.getResponseHeader('content-disposition') || '';
                      const contentType = this.getResponseHeader('content-type') || '';
                      if (this.status < 200 || this.status >= 300 ||
                          !looksLikeFileResponse(
                            this.__triadDownloadUrl, disposition, contentType)) return;
                      const name = dispositionName(disposition);
                      let blob = null;
                      if (this.response instanceof Blob) {
                        blob = this.response;
                      } else if (this.response instanceof ArrayBuffer) {
                        blob = new Blob([this.response], {type: contentType});
                      } else if (typeof this.response === 'string' &&
                          /attachment/i.test(disposition)) {
                        blob = new Blob([this.response], {type: contentType});
                      }
                      if (!blob) return;
                      const key = 'triad-recent:' + frameId + ':' + Date.now() + ':' +
                        Math.random().toString(36).slice(2, 10);
                      retainBlob(key, blob, name, 'xhr');
                      if (name) rememberHint(name);
                    } catch (_) {}
                  });
                }
              } catch (_) {}
              return originalSend.apply(this, arguments);
            };
          } catch (_) {}

          async function sendBlob(token, url, entry, source) {
            try {
              if (entry.size > maxInlineBytes) {
                post({type: 'fail', token: token, reason: 'too-large'});
                return;
              }
              if (!entry.blob) {
                post({type: 'fail', token: token, reason: 'retained-missing'});
                return;
              }
              const bytes = new Uint8Array(await entry.blob.arrayBuffer());
              if (bytes.length !== entry.size || bytes.length > maxInlineBytes) {
                post({type: 'fail', token: token, reason: 'retained-failed'});
                return;
              }
              const total = Math.max(1, Math.ceil(bytes.length / chunkSize));
              for (let i = 0; i < total; i++) {
                const part = bytes.subarray(i * chunkSize, Math.min(bytes.length, (i + 1) * chunkSize));
                let binary = '';
                const step = 32768;
                for (let j = 0; j < part.length; j += step) {
                  binary += String.fromCharCode.apply(null, part.subarray(j, Math.min(part.length, j + step)));
                }
                post({type: 'chunk', token: token, index: i, total: total, data: btoa(binary)});
              }
              post({
                type: 'done',
                token: token,
                totalBytes: bytes.length,
                mimeType: entry.type || entry.blob.type || '',
                fileName: entry.fileName || (anchorNames.get(url) || {}).name ||
                  lastDownloadHint.name || '',
                source: source || entry.source || 'retained'
              });
            } catch (_) {
              post({type: 'fail', token: token, reason: 'retained-failed'});
            }
          }

          function chooseRecent(message) {
            const now = Date.now();
            const wantedMime = String(message.mimeType || '').split(';')[0]
              .trim().toLowerCase();
            const candidates = Array.from(retained.entries())
              .filter(([key, entry]) => {
                const age = now - entry.createdAt;
                if (age < 0 || age > 20000 || entry.size > maxInlineBytes || !entry.blob) {
                  return false;
                }
                if (!wantedMime) return true;
                const entryMime = String(entry.type || '').split(';')[0]
                  .trim().toLowerCase();
                if (entryMime === wantedMime) return true;
                const name = entry.fileName || '';
                if (wantedMime === 'text/markdown') return /\.md$/i.test(name);
                if (wantedMime === 'application/zip') return /\.zip$/i.test(name);
                if (wantedMime === 'application/pdf') return /\.pdf$/i.test(name);
                if (wantedMime === 'text/csv') return /\.csv$/i.test(name);
                if (wantedMime === 'application/json') return /\.json$/i.test(name);
                return false;
              })
              .sort((a, b) => {
                const aNamed = a[1].fileName ? 1 : 0;
                const bNamed = b[1].fileName ? 1 : 0;
                if (aNamed !== bNamed) return bNamed - aNamed;
                return b[1].createdAt - a[1].createdAt;
              });
            return candidates.length ? candidates[0] : null;
          }

          async function fetchBlob(token, url) {
            if (window !== window.top ||
                !url.startsWith('blob:' + window.location.origin + '/')) {
              post({type: 'fail', token: token, reason: 'fetch-failed'});
              return;
            }
            try {
              const response = await fetch(url);
              if (!response.ok) throw new Error('fetch failed');
              const blob = await response.blob();
              if (blob.size > maxInlineBytes) {
                post({type: 'fail', token: token, reason: 'too-large'});
                return;
              }
              await sendBlob(token, url, {
                blob: blob,
                size: blob.size,
                type: blob.type || '',
                fileName: (anchorNames.get(url) || {}).name || lastDownloadHint.name || '',
                source: 'fetch-blob'
              }, 'fetch-blob');
            } catch (_) {
              post({type: 'fail', token: token, reason: 'fetch-failed'});
            }
          }

          function onNativeMessage(event) {
            try {
              const message = JSON.parse(event.data);
              if (!message) return;
              if (message.type === 'ping') {
                sendReady();
                return;
              }
              if (typeof message.token !== 'string' ||
                  typeof message.url !== 'string') return;
              prune(Date.now());
              if (message.type === 'download') {
                const entry = retained.get(message.url);
                if (entry) {
                  post({
                    type: 'ack',
                    token: message.token,
                    source: 'exact',
                    fileName: entry.fileName || lastDownloadHint.name || ''
                  });
                  sendBlob(message.token, message.url, entry, 'exact');
                  return;
                }
                const recent = chooseRecent(message);
                if (recent) {
                  post({
                    type: 'ack',
                    token: message.token,
                    source: 'recent',
                    fileName: recent[1].fileName || lastDownloadHint.name || ''
                  });
                  sendBlob(message.token, recent[0], recent[1], 'recent');
                  return;
                }
                post({
                  type: 'miss',
                  token: message.token,
                  reason: 'no-retained',
                  fileName: lastDownloadHint.name || ''
                });
              } else if (message.type === 'fetch') {
                const entry = retained.get(message.url);
                if (entry) {
                  post({
                    type: 'ack',
                    token: message.token,
                    source: 'exact',
                    fileName: entry.fileName || lastDownloadHint.name || ''
                  });
                  sendBlob(message.token, message.url, entry, 'exact');
                } else {
                  fetchBlob(message.token, message.url);
                }
              }
            } catch (_) {}
          }

          function installBridge() {
            const target = bridge();
            if (!target || typeof target.postMessage !== 'function') return false;
            try {
              // Plain assignment is the AndroidX WebMessageListener contract.
              // Freezing postMessage/onmessage with defineProperty can stop
              // the native reply proxy from delivering messages on some
              // WebView builds, which was a suspected 0.6.0 failure mode.
              target.onmessage = onNativeMessage;
            } catch (_) {
              return false;
            }
            return sendReady();
          }

          if (!installBridge()) {
            let attempts = 0;
            const timer = setInterval(() => {
              attempts += 1;
              if (installBridge() || attempts >= 50) clearInterval(timer);
            }, 100);
          }
          setInterval(() => {
            prune(Date.now());
            installBridge();
          }, 20000);
        })();
    """.trimIndent()
}
