# Triad Android

Triad is an Android workspace for working with Muse, Claude, and Gemini in separate Leader and Worker rooms. It keeps six isolated WebView profiles in one calm, dark interface, with a coordination board, file handoff, and a semi-automated Orchestra mode for assigning and reviewing work.

This is my first Android application project. The current release is **Triad 0.8.7**.

> **PERSONAL USE AND TEST PURPOSES ONLY.** Triad is a personal learning and testing project. It is not a commercial product, is not offered as a service, and should not be used to bypass any provider's terms, limits, security controls, or account restrictions. Use it only with accounts you own and at your own risk.

> Triad is an independent project. It is not an official Meta, Anthropic, or Google application and is not affiliated with those companies.

## Screenshots

| Selector | Model menu | Role menu |
| --- | --- | --- |
| ![Triad selector closed](docs/images/selector-closed.png) | ![Triad model selector open](docs/images/model-selector-open.png) | ![Triad role selector open](docs/images/role-selector-open.png) |

| Coordination | Dialog and snackbar |
| --- | --- |
| ![Triad coordination board](docs/images/coordination.png) | ![Triad dialog and snackbar](docs/images/dialog-snackbar.png) |

The screenshots use sample mission names and codes. They do not contain account data.

## Highlights

- Six isolated WebView profiles: Muse Leader, Muse Worker, Claude Leader, Claude Worker, Gemini Leader, and Gemini Worker.
- Compact Model and Role dropdown chips with 48dp rows, selected checkmarks, role dots, a 160ms opening animation, and reduced-motion support.
- Obsidian Mono visual system: deep black background, layered dark surfaces, warm cream text, violet Leader accents, and a small coral Worker dot.
- Coordination board with waiting, processing, and done states.
- Triad Handoff panel for uploading, downloading, and monitoring Leader and Worker packages.
- Orchestra mode for creating a mission, generating Worker briefs, preparing Leader review briefs, and tracking progress.
- Assisted send with a full native preview and one explicit confirmation before anything is sent.
- File upload through the Android system picker.
- Document, archive, image, PDF, text, and Blob downloads up to 50 MB.
- Local encrypted storage for account labels, notes, tasks, and Handoff session data.
- Optional local notifications for task and Handoff events.
- Light haptics when switching rooms and a calm skeleton while a WebView loads.

## How to use

1. Install the latest APK from the [Releases page](https://github.com/IAN4JPG/triad/releases).
2. Open Triad and choose a model from the **Model** chip.
3. Choose **Leader** or **Worker** from the **Role** chip.
4. Sign in on the official service page inside that room. Each of the six rooms keeps its own WebView profile and session.
5. Use the board icon to open **Coordination** for tasks, Triad Handoff, Orchestra mode, and guidance.
6. In Orchestra mode, create a mission, review the generated brief, and confirm before assisted send fills and submits the exact message once.
7. Upload result packages through Triad Handoff, then let the Leader download, review, and assign the next mission.

### Updating without signing in again

Install a newer APK over the existing app. Do not uninstall Triad and do not clear its data. The package name remains `id.mikuduo.app`, the version code increases, and releases use the same signing certificate, so Android preserves the six WebView profiles, sessions, coordination data, and notification preferences.

## Security model

- AndroidX WebKit `MULTI_PROFILE` separates cookies and WebView storage by room. If a device does not support multi-profile WebView, Triad refuses multi-account mode instead of silently sharing cookies.
- Sign-in happens only on the official pages of the selected service.
- Triad does not import, read, export, log, or sync cookies. It does not store service passwords.
- Navigation is restricted by service-specific host allowlists. TLS errors cancel the connection.
- Account labels, roles, manual status, notes, and tasks are stored locally with AES-GCM encryption backed by Android Keystore.
- Assisted send is narrow and explicit: it opens the exact room, fills only an empty composer, verifies the exact text, taps the service-specific send button once, and stops without retrying if anything is ambiguous.
- Blob download support retains only file objects created by the official page frame after a user action. It does not read chat history, cookies, or storage.
- Android permissions are limited to internet, optional notifications, and camera or microphone only when an official page requests them and the user approves.
- No proxy, IP rotation, quota polling, telemetry, analytics, cloud sync, browser extension, shell access, or broad file access.

No third-party WebView client can guarantee that an account will never be restricted. Triad reduces technical risk, but using Muse, Claude, or Gemini in a third-party WebView remains outside each service's official app. Use accounts whose risk you understand.

## Build from source

Requirements:

- JDK 17 or newer
- Android SDK with platform 35
- Gradle wrapper included in the repository

Build and test:

```bash
./gradlew testDebugUnitTest lintDebug assembleDebug
```

The debug APK is generated at:

```text
app/build/outputs/apk/debug/app-debug.apk
```

Release signing material is intentionally excluded from this repository. Never commit a keystore, signing properties, tokens, cookies, or session data.

## Project progress

- **0.8.7:** Obsidian Mono design, Model and Role dropdown selectors, themed dialogs and snackbars, dashboard status chips, haptics, and WebView skeleton loading.
- **0.8.3:** First user-approved ready release with six isolated rooms, Coordination, Handoff, Orchestra, assisted send, Blob downloads, uploads, and notifications.
- **0.7.0:** Triad Handoff added to the Coordination board.
- **0.6.0:** Blob download retention and preview-first assisted send.
- **0.5.0:** Semi-automated Orchestra mode with Worker and Leader briefs.
- **0.4.0:** Interface reduced to one compact top bar with a full-screen WebView.
- **0.1.0:** First Android MVP with isolated WebView profiles and a local coordination board.

See [CHANGELOG.md](CHANGELOG.md) for the release history.

## Documentation

- [Build notes](docs/BUILD.md)
- [Design notes](docs/DESIGN.md)
- [Permissions](docs/PERMISSIONS.md)
- [Threat model](docs/THREAT-MODEL.md)

## License

Triad is released under the [MIT License](LICENSE).
