package id.mikuduo.app

import android.animation.ObjectAnimator
import android.animation.PropertyValuesHolder
import android.annotation.SuppressLint
import android.app.Activity
import android.app.DownloadManager
import android.content.BroadcastReceiver
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.graphics.Outline
import android.graphics.Typeface
import android.net.Uri
import android.net.http.SslError
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.Environment
import android.os.Message
import android.util.TypedValue
import android.content.ContentValues
import android.provider.MediaStore
import android.provider.OpenableColumns
import android.text.InputType
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import android.webkit.GeolocationPermissions
import android.webkit.JavascriptInterface
import android.webkit.PermissionRequest
import android.webkit.SslErrorHandler
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.URLUtil
import android.webkit.WebViewClient
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.graphics.Insets
import androidx.core.view.WindowInsetsAnimationCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.widget.TextViewCompat
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AppCompatActivity
import androidx.webkit.JavaScriptReplyProxy
import androidx.webkit.ProfileStore
import androidx.webkit.WebMessageCompat
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.materialswitch.MaterialSwitch
import com.google.android.material.snackbar.Snackbar
import com.google.android.material.textfield.TextInputEditText
import com.google.android.material.textfield.TextInputLayout
import java.io.File
import java.util.Base64
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import org.json.JSONObject

class MainActivity : AppCompatActivity() {

    private data class SelectorItem(
        val root: ViewGroup,
        val label: TextView
    )

    private data class AccountChrome(
        val progress: ProgressBar,
        val loading: View,
        val loadingText: TextView,
        val error: View,
        val errorText: TextView,
        val webShell: FrameLayout,
        var lastProgressBucket: Int = -1
    )

    private lateinit var store: SecureStore
    private lateinit var state: DuoState
    private lateinit var taskNotifications: TaskNotifications
    private lateinit var handoffStore: HandoffStore
    private lateinit var handoffCredentials: HandoffCredentials
    private val handoffApi = HandoffApi()
    private var handoffFiles: List<HandoffFile> = emptyList()
    private var handoffStatusText: String = "Belum terhubung"
    private var handoffSetupRequired: Boolean = false
    private var handoffLoading: Boolean = false
    private var handoffLastRefreshMillis: Long = 0L
    private var handoffSenderFilter: String? = null
    private var handoffStatusFilter: String? = null
    private var pendingHandoffUpload: HandoffUploadDraft? = null
    private var dashboardGroupFilter: WorkGroup? = null
    private var handoffOperationText: String? = null
    private var handoffPendingUploads: Int = 0
    private var handoffLastSyncMillis: Long = 0L
    private var pendingHandoffNotificationEnable: Boolean = false
    private lateinit var rootView: FrameLayout
    private lateinit var rootColumn: LinearLayout
    private lateinit var content: FrameLayout
    private lateinit var modelSelectorChip: LinearLayout
    private lateinit var roleSelectorChip: LinearLayout
    private lateinit var modelSelectorValue: TextView
    private lateinit var roleSelectorValue: TextView
    private lateinit var modelSelectorChevron: TextView
    private lateinit var roleSelectorChevron: TextView
    private lateinit var roleSelectorDot: View
    private var selectorPopup: android.widget.PopupWindow? = null
    private var selectorPopupKind: String? = null
    private lateinit var coordinationButton: FrameLayout
    private var imeAnimationRunning = false
    private val serviceSelectorItems = mutableMapOf<ServiceKind, SelectorItem>()
    private val roleSelectorItems = mutableMapOf<AccountRole, SelectorItem>()
    private val accountViews = mutableMapOf<AccountSlot, View>()
    private val webViews = mutableMapOf<AccountSlot, WebView>()
    private val accountChrome = mutableMapOf<AccountSlot, AccountChrome>()
    private val popupViews = mutableMapOf<AccountSlot, MutableList<WebView>>()
    private val mainHandler = Handler(Looper.getMainLooper())
    private var pendingNotificationEnable = false
    private var pendingFileCallback: ValueCallback<Array<Uri>>? = null
    private var pendingCaptureUri: Uri? = null
    private var pendingCaptureFile: File? = null
    private var pendingPermissionRequest: PermissionRequest? = null
    private val pendingDownloads = ConcurrentHashMap<Long, String>()
    private val pendingBlobDownloads = ConcurrentHashMap<String, PendingBlobDownload>()
    private val blobFrameRegistrations = ConcurrentHashMap<String, BlobFrameRegistration>()
    private val blobRegistrationSecrets = ConcurrentHashMap<WebView, String>()
    private var downloadReceiverRegistered = false
    private var pendingAssistedSend: PendingAssistedSend? = null

    private data class PendingBlobDownload(
        val slot: AccountSlot,
        val sourceWebView: WebView,
        val url: String,
        val fileName: String,
        val mimeType: String?,
        val createdAtMillis: Long = System.currentTimeMillis(),
        val chunks: MutableMap<Int, ByteArray> = mutableMapOf(),
        var totalChunks: Int = -1,
        var totalBytes: Long = 0L,
        var started: Boolean = false,
        var fallbackSent: Boolean = false,
        var finishing: Boolean = false,
        var retainedAck: Boolean = false,
        var retainedMiss: Boolean = false,
        var frameCountAtStart: Int = 0,
        var suggestedFileName: String = "",
        val diagnosticReasons: MutableSet<String> = mutableSetOf()
    )

    private data class PendingAssistedSend(
        val mission: OrchestraMission,
        val assignment: WorkerAssignment,
        val target: AccountSlot,
        val kind: AssistedSendKind,
        val message: String,
        val startedAtMillis: Long = System.currentTimeMillis(),
        var clickAttempted: Boolean = false,
        var clickDeadlineMillis: Long = 0L,
        var verifyDeadlineMillis: Long = 0L
    )

    private data class BlobFrameRegistration(
        val slot: AccountSlot,
        val webView: WebView,
        val frameId: String,
        val origin: String,
        val isMainFrame: Boolean,
        val replyProxy: JavaScriptReplyProxy,
        var lastSeenMillis: Long = System.currentTimeMillis()
    )

    private val downloadCompleteReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            val id = intent?.getLongExtra(DownloadManager.EXTRA_DOWNLOAD_ID, -1L) ?: -1L
            val fileName = pendingDownloads.remove(id) ?: return
            val manager = getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
            val status = runCatching {
                manager.query(DownloadManager.Query().setFilterById(id)).use { cursor ->
                    if (cursor.moveToFirst()) {
                        cursor.getInt(cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS))
                    } else {
                        DownloadManager.STATUS_FAILED
                    }
                }
            }.getOrDefault(DownloadManager.STATUS_FAILED)
            if (status == DownloadManager.STATUS_SUCCESSFUL) {
                snackWithDownloadsAction("Unduhan $fileName selesai di folder Download.")
            } else {
                snack("Unduhan $fileName gagal. Periksa koneksi, ruang penyimpanan, lalu coba lagi dari halaman resmi.")
            }
        }
    }

    private val notificationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (pendingHandoffNotificationEnable) {
            if (granted) {
                val result = HandoffPolling.enable(this, handoffCredentials)
                if (result.success) {
                    snack("Notifikasi file Handoff aktif tiap sekitar 15 menit.")
                } else {
                    handoffStatusText = "Notifikasi Handoff tidak aktif. Kode diagnostik: ${result.diagnosticCode}"
                    snack(handoffStatusText)
                }
            } else {
                HandoffPolling.disable(this, handoffCredentials)
                snack("Izin notifikasi belum diberikan. Toggle Handoff tetap mati. Kode diagnostik: handoff-permission-denied")
            }
        } else if (granted && pendingNotificationEnable) {
            state.notificationsEnabled = true
            saveState("Notifikasi kerja selesai aktif.")
        } else if (pendingNotificationEnable) {
            state.notificationsEnabled = false
            saveState("Izin notifikasi belum diberikan. Toggle tetap mati.")
        }
        pendingNotificationEnable = false
        pendingHandoffNotificationEnable = false
        if (coordinationOpen) showCoordination(animate = false)
    }
    private val handoffFileLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        val draft = pendingHandoffUpload
        pendingHandoffUpload = null
        if (uri != null && draft != null) uploadHandoffFile(uri, draft)
    }
    private val fileChooserLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val callback = pendingFileCallback
        pendingFileCallback = null
        val captureUri = pendingCaptureUri
        val captureFile = pendingCaptureFile
        pendingCaptureUri = null
        pendingCaptureFile = null
        if (callback == null) return@registerForActivityResult

        val uris = mutableListOf<Uri>()
        if (result.resultCode == Activity.RESULT_OK) {
            val data = result.data
            val clipData = data?.clipData
            if (clipData != null) {
                for (index in 0 until clipData.itemCount) {
                    clipData.getItemAt(index).uri?.let { uris += it }
                }
            }
            data?.data?.let { uri -> if (uri !in uris) uris += uri }
            if (uris.isEmpty() && captureUri != null &&
                captureFile != null && captureFile.exists() && captureFile.length() > 0L
            ) {
                uris += captureUri
            }
        }
        if (uris.isEmpty()) {
            captureFile?.delete()
            callback.onReceiveValue(null)
        } else {
            uris.forEach { uri ->
                runCatching {
                    contentResolver.takePersistableUriPermission(
                        uri,
                        Intent.FLAG_GRANT_READ_URI_PERMISSION
                    )
                }
            }
            callback.onReceiveValue(uris.toTypedArray())
        }
    }

    private val mediaPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { grants ->
        val request = pendingPermissionRequest
        pendingPermissionRequest = null
        if (request == null) return@registerForActivityResult
        val granted = grants.filterValues { it }.keys
        val resources = WebUploadLogic.webViewResourcesFor(request.resources, granted)
        if (resources.isEmpty()) {
            request.deny()
            snack("Izin kamera atau mikrofon belum diberikan.")
        } else {
            request.grant(resources)
        }
    }

    private var selectedService: ServiceKind = ServiceKind.MUSE
    private var selectedRole: AccountRole = AccountRole.LEADER
    private var coordinationOpen: Boolean = false
    private var multiProfileSupported: Boolean = false
    private var taskFilter: TaskStatus? = null
    private var highlightedTaskId: String? = null

    companion object {
        const val EXTRA_OPEN_TAB = "id.mikuduo.app.OPEN_TAB"
        const val EXTRA_TASK_ID = "id.mikuduo.app.TASK_ID"
        const val TAB_COORDINATION = "coordination"
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        store = SecureStore(this)
        state = store.load()
        taskNotifications = TaskNotifications(this)
        handoffStore = HandoffStore(this)
        handoffCredentials = handoffStore.load()
        if (handoffCredentials.loggedIn) handoffStatusText = "Terhubung, siap refresh"
        if (handoffCredentials.loggedIn && handoffCredentials.notificationsEnabled) {
            val result = HandoffPolling.schedule(this, handoffCredentials)
            if (!result.success) {
                // Break the 0.7.0 crash loop: an old persisted enabled flag
                // must not make every launch retry an unguarded schedule.
                HandoffPolling.disable(this, handoffCredentials)
                handoffStatusText = "Notifikasi Handoff dimatikan aman. Kode diagnostik: ${result.diagnosticCode}"
            }
        } else {
            HandoffPolling.cancel(this)
        }
        multiProfileSupported = WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE)
        configureSystemBars()
        setContentView(buildRoot())
        registerDownloadReceiver()
        showCurrentAccount(animate = false)
        handleOpenIntent(intent)

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                val webView = activeSlot()?.let { webViews[it] }
                if (webView != null && webView.canGoBack()) {
                    webView.goBack()
                } else {
                    isEnabled = false
                    onBackPressedDispatcher.onBackPressed()
                }
            }
        })
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleOpenIntent(intent)
    }

    private fun handleOpenIntent(intent: Intent?) {
        if (intent?.getStringExtra(EXTRA_OPEN_TAB) != TAB_COORDINATION) return
        highlightedTaskId = intent.getStringExtra(EXTRA_TASK_ID)
        showCoordination(animate = false)
    }

    private fun configureSystemBars() {
        WindowCompat.setDecorFitsSystemWindows(window, false)
        val night = (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
            Configuration.UI_MODE_NIGHT_YES
        window.statusBarColor = android.graphics.Color.TRANSPARENT
        window.navigationBarColor = android.graphics.Color.TRANSPARENT
        WindowCompat.getInsetsController(window, window.decorView).apply {
            isAppearanceLightStatusBars = !night
            isAppearanceLightNavigationBars = !night
        }
    }

    override fun onPause() {
        webViews.values.forEach { it.onPause() }
        super.onPause()
    }

    override fun onResume() {
        super.onResume()
        activeSlot()?.let { webViews[it]?.onResume() }
    }

    override fun onDestroy() {
        if (downloadReceiverRegistered) {
            runCatching { unregisterReceiver(downloadCompleteReceiver) }
            downloadReceiverRegistered = false
        }
        pendingBlobDownloads.clear()
        blobFrameRegistrations.clear()
        blobRegistrationSecrets.clear()
        pendingFileCallback?.onReceiveValue(null)
        pendingFileCallback = null
        pendingCaptureFile?.delete()
        pendingCaptureFile = null
        pendingCaptureUri = null
        pendingPermissionRequest?.deny()
        pendingPermissionRequest = null
        webViews.values.forEach { webView ->
            (webView.parent as? ViewGroup)?.removeView(webView)
            webView.stopLoading()
            webView.destroy()
        }
        webViews.clear()
        popupViews.values.flatten().forEach { popup ->
            (popup.parent as? ViewGroup)?.removeView(popup)
            popup.stopLoading()
            popup.destroy()
        }
        popupViews.clear()
        mainHandler.removeCallbacksAndMessages(null)
        super.onDestroy()
    }

    private fun buildRoot(): View {
        rootView = FrameLayout(this).apply {
            setBackgroundColor(duoColor(R.color.duo_background))
        }
        rootColumn = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }
        rootView.addView(
            rootColumn,
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        )
        rootColumn.addView(buildTopBar())
        content = FrameLayout(this)
        rootColumn.addView(
            content,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
        )
        installKeyboardInsets(rootColumn)
        return rootView
    }

    /**
     * Edge-to-edge keyboard handling, applied exactly once.
     *
     * Root cause of the Muse composer hiding behind the keyboard:
     * decorFitsSystemWindows is false, so the window itself is not
     * resized by adjustResize on modern Android. The IME inset was
     * ignored, leaving the WebView full height behind the keyboard.
     * Claude and Gemini pages adapt to the visual viewport themselves,
     * which is why only Muse looked broken.
     *
     * The fix sets one absolute bottom padding on the content container
     * only, so the top bar never moves and the WebView viewport ends
     * above the keyboard. Padding is max(system, ime), never their sum,
     * and is re-set to the same absolute value on every animation frame,
     * so it cannot accumulate. The IME inset is stripped before it is
     * dispatched to children, so pages that already adapt to the visual
     * viewport do not receive a second keyboard signal and rise twice.
     * WindowInsetsAnimationCompat keeps the padding in sync with the
     * keyboard motion instead of jumping, and nothing here touches
     * focus, so the composer keeps focus and the keyboard stays open.
     * This replaces the old double resize (adjustResize plus root IME
     * padding with the inset still forwarded to the WebView) that made
     * Gemini lose focus and Android close the keyboard.
     */
    private fun installKeyboardInsets(root: View) {
        ViewCompat.setOnApplyWindowInsetsListener(root) { view, insets ->
            val bars = insets.getInsets(
                WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout()
            )
            view.setPadding(bars.left, bars.top, bars.right, 0)
            if (!imeAnimationRunning) {
                applyContentBottomInset(insets)
            }
            stripImeInset(insets)
        }
        ViewCompat.setWindowInsetsAnimationCallback(
            root,
            object : WindowInsetsAnimationCompat.Callback(
                DISPATCH_MODE_STOP
            ) {
                override fun onPrepare(animation: WindowInsetsAnimationCompat) {
                    imeAnimationRunning = true
                }

                override fun onProgress(
                    insets: WindowInsetsCompat,
                    runningAnimations: MutableList<WindowInsetsAnimationCompat>
                ): WindowInsetsCompat {
                    applyContentBottomInset(insets)
                    return stripImeInset(insets)
                }

                override fun onEnd(animation: WindowInsetsAnimationCompat) {
                    imeAnimationRunning = false
                    // Settle on the final reported inset (rotation, IME
                    // height change, or a cancelled animation).
                    ViewCompat.requestApplyInsets(root)
                }
            }
        )
    }

    private fun applyContentBottomInset(insets: WindowInsetsCompat) {
        val bars = insets.getInsets(
            WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout()
        )
        val ime = insets.getInsets(WindowInsetsCompat.Type.ime())
        val bottom = KeyboardInsetSpec.contentBottomPaddingPx(
            systemBottomPx = bars.bottom,
            imeBottomPx = ime.bottom,
            imeVisible = insets.isVisible(WindowInsetsCompat.Type.ime())
        )
        if (content.paddingBottom != bottom) {
            content.setPadding(0, 0, 0, bottom)
        }
    }

    private fun stripImeInset(insets: WindowInsetsCompat): WindowInsetsCompat =
        WindowInsetsCompat.Builder(insets)
            .setInsets(WindowInsetsCompat.Type.ime(), Insets.NONE)
            .build()

    /**
     * One minimal row: coordination icon, two separated selector groups,
     * and info icon share the 48dp control row. Group meaning stays in
     * accessible labels and tooltips, with no visible captions and no
     * underline marker, so the bar stays short.
     */
    private fun buildTopBar(): View {
        val metrics = AccountLayoutSpec.topBarMetrics(
            resources.configuration.screenWidthDp,
            resources.configuration.fontScale
        )
        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(
                dp(metrics.outerPaddingDp),
                dp(4),
                dp(metrics.outerPaddingDp),
                dp(4)
            )
            setBackgroundColor(duoColor(R.color.duo_background))
            clipChildren = false
            clipToPadding = false
        }

        coordinationButton = iconButton(
            DuoIcon.BOARD,
            "Buka Koordinasi. Berisi papan kerja, Triad Handoff, Mode Orkestra, dan panduan.",
            R.color.duo_surface_variant,
            R.color.duo_text
        ) {
            if (coordinationOpen) showCurrentAccount() else showCoordination()
        }
        setTooltip(coordinationButton, "Koordinasi")
        bar.addView(
            coordinationButton,
            LinearLayout.LayoutParams(dp(metrics.iconButtonDp), dp(48))
        )

        modelSelectorChip = selectorChip("Model") { showModelSelector() }
        bar.addView(
            modelSelectorChip,
            LinearLayout.LayoutParams(0, dp(48), 1.15f).apply {
                marginStart = dp(metrics.gapDp)
                marginEnd = dp(metrics.gapDp)
            }
        )
        roleSelectorChip = selectorChip("Peran") { showRoleSelector() }
        bar.addView(
            roleSelectorChip,
            LinearLayout.LayoutParams(0, dp(48), 1f).apply {
                marginEnd = dp(metrics.gapDp)
            }
        )

        val infoButton = iconButton(
            DuoIcon.INFO,
            "Penjelasan peran Leader dan Worker serta aksi akun",
            R.color.duo_surface_variant,
            R.color.duo_text
        ) { showRoleInfo() }
        setTooltip(infoButton, "Leader dan Worker")
        bar.addView(
            infoButton,
            LinearLayout.LayoutParams(dp(metrics.iconButtonDp), dp(48))
        )
        bar.post { updateSelector(animate = false) }
        return bar.apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                dp(AccountLayoutSpec.topBarHeightDp)
            )
        }
    }


    private fun selectorChip(caption: String, onClick: () -> Unit): LinearLayout {
        val value = duoText("", 15f, R.color.duo_text, bold = true).apply {
            maxLines = 1
            includeFontPadding = false
        }
        val chevron = duoText("⌄", 18f, R.color.duo_text_tertiary, bold = false).apply {
            gravity = Gravity.CENTER
            includeFontPadding = false
        }
        val texts = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_VERTICAL
            addView(duoText(caption, 10f, R.color.duo_text_tertiary, bold = false).apply {
                maxLines = 1
                includeFontPadding = false
            })
            if (caption == "Peran") {
                val row = LinearLayout(context).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                }
                roleSelectorDot = View(context).apply {
                    background = rounded(R.color.duo_primary, 999)
                    importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
                }
                row.addView(roleSelectorDot, LinearLayout.LayoutParams(dp(7), dp(7)).apply { marginEnd = dp(6) })
                row.addView(value)
                addView(row)
            } else {
                addView(value)
            }
        }
        if (caption == "Model") {
            modelSelectorValue = value
            modelSelectorChevron = chevron
        } else {
            roleSelectorValue = value
            roleSelectorChevron = chevron
        }
        return LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            isClickable = true
            isFocusable = true
            minimumHeight = dp(48)
            setPadding(dp(14), dp(4), dp(10), dp(4))
            background = rounded(R.color.duo_surface_variant, 999, R.color.duo_outline)
            addView(texts, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            addView(chevron, LinearLayout.LayoutParams(dp(24), dp(32)))
            setOnClickListener { onClick() }
            DuoMotion.pressable(this)
        }
    }

    private fun showModelSelector() {
        showSelectorPopup(
            kind = "model",
            anchor = modelSelectorChip,
            options = ServiceKind.entries.map { it.label to (it == selectedService) },
            dots = ServiceKind.entries.map { null }
        ) { index ->
            selectedService = ServiceKind.entries[index]
            showCurrentAccount()
        }
    }

    private fun showRoleSelector() {
        showSelectorPopup(
            kind = "role",
            anchor = roleSelectorChip,
            options = AccountRole.entries.map { it.label to (it == selectedRole) },
            dots = AccountRole.entries.map {
                if (it == AccountRole.LEADER) R.color.duo_primary else R.color.duo_secondary
            }
        ) { index ->
            selectedRole = AccountRole.entries[index]
            showCurrentAccount()
        }
    }

    private fun showSelectorPopup(
        kind: String,
        anchor: View,
        options: List<Pair<String, Boolean>>,
        dots: List<Int?>,
        onSelect: (Int) -> Unit
    ) {
        if (selectorPopup?.isShowing == true && selectorPopupKind == kind) {
            selectorPopup?.dismiss()
            return
        }
        selectorPopup?.dismiss()
        val list = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(6), dp(6), dp(6), dp(6))
            background = rounded(R.color.duo_surface, 20, R.color.duo_outline)
            elevation = dp(12).toFloat()
        }
        lateinit var popup: android.widget.PopupWindow
        options.forEachIndexed { index, option ->
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                isClickable = true
                isFocusable = true
                minimumHeight = dp(48)
                setPadding(dp(14), 0, dp(12), 0)
                background = if (option.second) {
                    rounded(R.color.duo_surface_high, 14)
                } else {
                    rounded(R.color.duo_surface, 14)
                }
                contentDescription = if (option.second) "${option.first}, dipilih" else "Pilih ${option.first}"
                dots[index]?.let { dotRes ->
                    addView(View(context).apply {
                        background = rounded(dotRes, 999)
                        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
                    }, LinearLayout.LayoutParams(dp(8), dp(8)).apply { marginEnd = dp(10) })
                }
                addView(
                    duoText(option.first, 15f, R.color.duo_text, bold = option.second),
                    LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                )
                if (option.second) {
                    addView(duoText("✓", 17f, R.color.duo_primary, bold = true))
                }
                setOnClickListener {
                    popup.dismiss()
                    onSelect(index)
                }
                DuoMotion.pressable(this)
            }
            list.addView(row, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(48)))
        }
        popup = android.widget.PopupWindow(
            list,
            dp(220),
            ViewGroup.LayoutParams.WRAP_CONTENT,
            true
        ).apply {
            isOutsideTouchable = true
            elevation = dp(12).toFloat()
            setBackgroundDrawable(android.graphics.drawable.ColorDrawable(android.graphics.Color.TRANSPARENT))
            setOnDismissListener {
                if (selectorPopup === this) {
                    selectorPopup = null
                    selectorPopupKind = null
                    updateSelector(animate = false)
                }
            }
        }
        selectorPopup = popup
        selectorPopupKind = kind
        updateSelector(animate = false)
        popup.showAsDropDown(anchor, 0, dp(6))
        if (!DuoMotion.reduced(this)) {
            list.alpha = 0f
            list.translationY = dp(-6).toFloat()
            list.animate().alpha(1f).translationY(0f).setDuration(160)
                .setInterpolator(DuoMotion.ease).start()
        }
    }

    private fun selectorShell(description: String): FrameLayout = FrameLayout(this).apply {
        background = rounded(R.color.duo_surface_variant, 999, R.color.duo_outline)
        contentDescription = description
        clipChildren = true
        clipToPadding = true
    }

    private fun selectorIndicator(fillRes: Int, strokeRes: Int): View = View(this).apply {
        background = rounded(fillRes, 999, strokeRes)
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    private fun selectorRow(): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER
        setPadding(dp(2), 0, dp(2), 0)
    }

    private fun selectorLabel(text: String, maxSp: Float): TextView = duoText(
        text,
        maxSp,
        R.color.duo_selector_inactive,
        bold = false
    ).apply {
        maxLines = 1
        ellipsize = null
        gravity = Gravity.CENTER
        includeFontPadding = false
        setPadding(dp(2), 0, dp(2), 0)
        TextViewCompat.setAutoSizeTextTypeUniformWithConfiguration(
            this,
            10,
            maxSp.toInt().coerceAtLeast(11),
            1,
            TypedValue.COMPLEX_UNIT_SP
        )
    }

    private fun selectorItem(
        label: TextView,
        dotRes: Int? = null,
        onClick: () -> Unit
    ): FrameLayout {
        val item = FrameLayout(this).apply {
            isClickable = true
            isFocusable = true
            minimumHeight = dp(AccountLayoutSpec.selectorHeightDp)
            clipChildren = false
            clipToPadding = false
            addView(
                label,
                FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    Gravity.CENTER
                ).apply {
                    marginStart = dp(if (dotRes != null) 10 else 2)
                    marginEnd = dp(2)
                }
            )
            if (dotRes != null) {
                addView(View(context).apply {
                    background = rounded(dotRes, 999)
                    importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
                }, FrameLayout.LayoutParams(dp(6), dp(6), Gravity.START or Gravity.CENTER_VERTICAL).apply {
                    marginStart = dp(5)
                })
            }
            setOnClickListener { onClick() }
        }
        DuoMotion.pressable(item)
        return item
    }

    private fun setTooltip(view: View, text: String) {
        // minSdk is 26, the first Android version with View.tooltipText.
        view.tooltipText = text
    }

    private fun showRoleInfo() {
        MaterialAlertDialogBuilder(this)
            .setTitle("Leader dan Worker")
            .setMessage(
                "Leader memberi misi, memeriksa hasil, membuat keputusan, dan menentukan kerja berikutnya.\n\n" +
                    "Worker mengerjakan misi, membuat bukti atau laporan, lalu mengirim hasilnya untuk direview Leader.\n\n" +
                    "Model memilih layanan Muse, Claude, atau Gemini. Peran memilih ruang Leader atau Worker pada model itu. Tiap kombinasi punya sesi login terpisah."
            )
            .setPositiveButton("Aksi akun") { _, _ -> showAccountActions() }
            .setNegativeButton("Tutup", null)
            .show()
    }

    private fun matchParent(): FrameLayout.LayoutParams = FrameLayout.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT,
        ViewGroup.LayoutParams.MATCH_PARENT
    )

    private fun updateSelector(animate: Boolean = true) {
        if (::modelSelectorValue.isInitialized) {
            modelSelectorValue.text = selectedService.label
            roleSelectorValue.text = selectedRole.label
            roleSelectorDot.background = rounded(
                if (selectedRole == AccountRole.LEADER) R.color.duo_primary else R.color.duo_secondary,
                999
            )
            val modelOpen = selectorPopupKind == "model" && selectorPopup?.isShowing == true
            val roleOpen = selectorPopupKind == "role" && selectorPopup?.isShowing == true
            modelSelectorChevron.text = if (modelOpen) "⌃" else "⌄"
            roleSelectorChevron.text = if (roleOpen) "⌃" else "⌄"
            modelSelectorChip.background = rounded(
                R.color.duo_surface_variant,
                999,
                if (modelOpen) R.color.duo_primary else R.color.duo_outline
            )
            roleSelectorChip.background = rounded(
                R.color.duo_surface_variant,
                999,
                if (roleOpen) R.color.duo_primary else R.color.duo_outline
            )
            modelSelectorChip.contentDescription =
                "Model ${selectedService.label}, ${if (modelOpen) "daftar terbuka" else "ketuk untuk memilih model"}"
            roleSelectorChip.contentDescription =
                "Peran ${selectedRole.label}, ${if (roleOpen) "daftar terbuka" else "ketuk untuk memilih peran"}"
            modelSelectorChip.isSelected = modelOpen
            roleSelectorChip.isSelected = roleOpen
        }
        coordinationButton.background = rounded(
            if (coordinationOpen) R.color.duo_surface_high else R.color.duo_surface_variant,
            999,
            R.color.duo_outline
        )
        coordinationButton.isSelected = coordinationOpen
        (coordinationButton.getChildAt(0) as? DuoIconView)?.setTint(R.color.duo_text)
        coordinationButton.contentDescription = if (coordinationOpen) {
            "Koordinasi aktif. Ketuk untuk kembali ke ${AccountSlot.of(selectedService, selectedRole).displayName}"
        } else {
            "Buka Koordinasi. Berisi papan kerja, Triad Handoff, Mode Orkestra, dan panduan."
        }
        setTooltip(
            coordinationButton,
            if (coordinationOpen) "Kembali ke ruang akun" else "Koordinasi"
        )
    }

    private fun moveSelectorIndicator(indicator: View, item: View?, animate: Boolean) {
        if (item == null) {
            if (animate && !DuoMotion.reduced(this)) {
                indicator.animate().alpha(0f).setDuration(160).start()
            } else {
                indicator.animate().cancel()
                indicator.alpha = 0f
            }
            return
        }
        indicator.animate().cancel()
        indicator.alpha = 1f
        if (item.width == 0) {
            item.post { updateSelector(animate = false) }
            return
        }
        val inset = dp(2)
        val targetX = (item.left + inset).toFloat()
        val targetWidth = (item.width - inset * 2).coerceAtLeast(dp(36))
        animateIndicator(indicator, targetX, targetWidth, animate)
    }

    private fun showCurrentAccount(animate: Boolean = true) {
        showAccount(AccountSlot.of(selectedService, selectedRole), animate)
    }

    private fun showAccount(slot: AccountSlot, animate: Boolean = true) {
        val previousSlot = activeSlot()
        val wasCoordination = coordinationOpen
        selectedService = slot.service
        selectedRole = slot.roleKind
        coordinationOpen = false
        if (animate && (wasCoordination || previousSlot != slot)) {
            rootView.performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK)
        }
        updateSelector(animate)
        showContent(
            accountView(slot),
            animate = animate && (wasCoordination || previousSlot != slot),
            direction = AccountLayoutSpec.transitionDirection(previousSlot?.ordinal, slot.ordinal)
        )
        webViews[slot]?.onResume()
    }

    private fun showCoordination(animate: Boolean = true) {
        val wasCoordination = coordinationOpen
        coordinationOpen = true
        if (animate && !wasCoordination) {
            rootView.performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK)
        }
        if (handoffCredentials.loggedIn && !handoffLoading && System.currentTimeMillis() - handoffLastRefreshMillis > 60_000L) refreshHandoff(showMessage = false)
        updateSelector(animate)
        showContent(
            coordinationView(),
            animate = animate && !wasCoordination,
            direction = 1
        )
    }

    private fun showContent(view: View, animate: Boolean, direction: Int) {
        val oldViews = (0 until content.childCount)
            .map { content.getChildAt(it) }
            .filter { it !== view }
        oldViews.forEach { it.animate().cancel() }
        view.animate().cancel()
        (view.parent as? ViewGroup)?.removeView(view)
        content.addView(view, matchParent())
        if (animate && !DuoMotion.reduced(this)) {
            view.alpha = 0f
            view.translationX = dp(14 * direction).toFloat()
            view.scaleX = 0.995f
            view.scaleY = 0.995f
            view.animate().alpha(1f).translationX(0f).scaleX(1f).scaleY(1f)
                .setDuration(300)
                .setInterpolator(DuoMotion.ease)
                .start()
            oldViews.forEach { old ->
                old.isClickable = false
                old.animate()
                    .alpha(0f)
                    .translationX(dp(-8 * direction).toFloat())
                    .setDuration(220)
                    .withEndAction {
                        (old.parent as? ViewGroup)?.removeView(old)
                        old.alpha = 1f
                        old.translationX = 0f
                        old.isClickable = true
                    }
                    .start()
            }
        } else {
            oldViews.forEach { old ->
                (old.parent as? ViewGroup)?.removeView(old)
                old.alpha = 1f
                old.translationX = 0f
            }
            view.alpha = 1f
            view.translationX = 0f
            view.scaleX = 1f
            view.scaleY = 1f
        }
    }

    private fun activeSlot(): AccountSlot? =
        if (coordinationOpen) null else AccountSlot.of(selectedService, selectedRole)

    private fun slotAccent(slot: AccountSlot): Int =
        if (slot.roleKind == AccountRole.LEADER) R.color.duo_primary else R.color.duo_secondary

    private fun slotSoft(slot: AccountSlot): Int =
        if (slot.roleKind == AccountRole.LEADER) R.color.duo_primary_soft else R.color.duo_secondary_soft

    private fun accountView(slot: AccountSlot): View {
        accountViews[slot]?.let { existing ->
            (existing.parent as? ViewGroup)?.removeView(existing)
            return existing
        }
        val account = state.accounts.getValue(slot)
        if (!multiProfileSupported) {
            val container = FrameLayout(this).apply {
                setBackgroundColor(duoColor(R.color.duo_background))
                addView(
                    unsupportedView(slot),
                    FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT
                    )
                )
            }
            accountViews[slot] = container
            return container
        }

        val webShell = FrameLayout(this).apply {
            setBackgroundColor(duoColor(R.color.duo_background))
        }
        val webView = createWebView(slot)
        webViews[slot] = webView
        webShell.addView(
            webView,
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        )

        val progress = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = 100
            progress = 0
            progressTintList = android.content.res.ColorStateList.valueOf(
                duoColor(slotAccent(slot))
            )
            progressBackgroundTintList = android.content.res.ColorStateList.valueOf(
                duoColor(R.color.duo_surface_variant)
            )
            visibility = View.INVISIBLE
            contentDescription = "Progres memuat halaman ${slot.displayName}"
        }
        webShell.addView(
            progress,
            FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(4), Gravity.TOP)
        )

        val loadingText = duoText(
            "Membuka ${slot.displayName}",
            16f,
            R.color.duo_text,
            bold = true
        ).apply { gravity = Gravity.CENTER }
        val loading = loadingOverlay(slot, loadingText)
        webShell.addView(
            loading,
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        )

        val errorText = duoText(
            "Halaman belum bisa dimuat. Periksa koneksi, lalu coba lagi.",
            15f,
            R.color.duo_muted
        ).apply { gravity = Gravity.CENTER }
        lateinit var error: View
        error = errorOverlay(slot, errorText) { rebuildAccount(slot) }
        error.visibility = View.GONE
        webShell.addView(
            error,
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        )

        accountChrome[slot] = AccountChrome(
            progress,
            loading,
            loadingText,
            error,
            errorText,
            webShell
        )
        accountViews[slot] = webShell
        loadStartWhenLaidOut(slot, webView)
        return webShell
    }

    private fun loadStartWhenLaidOut(slot: AccountSlot, webView: WebView) {
        fun loadIfReady() {
            if (webView.width > 0 && webView.height > 0 && webView.url == null) {
                webView.loadUrl(UrlPolicy.startUrl(slot.service))
            }
        }
        webView.post { loadIfReady() }
        webView.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> loadIfReady() }
    }

    private fun roundedOutline(radiusDp: Int): ViewOutlineProvider =
        object : ViewOutlineProvider() {
            override fun getOutline(view: View, outline: Outline) {
                outline.setRoundRect(0, 0, view.width, view.height, dp(radiusDp).toFloat())
            }
        }

    private fun brandLogo(sizeDp: Int): FrameLayout = FrameLayout(this).apply {
        background = rounded(R.color.duo_brand_black, 24)
        contentDescription = "Logo Triad"
        clipToOutline = true
        outlineProvider = roundedOutline(24)
        addView(
            ImageView(context).apply {
                setImageResource(R.drawable.ic_launcher_foreground)
                scaleType = ImageView.ScaleType.CENTER_INSIDE
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            },
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        )
        layoutParams = LinearLayout.LayoutParams(dp(sizeDp), dp(sizeDp))
    }

    private fun loadingOverlay(slot: AccountSlot, loadingText: TextView): View {
        val overlay = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setBackgroundColor(duoColor(R.color.duo_background))
            setPadding(dp(28), dp(24), dp(28), dp(24))
        }
        val mark = brandLogo(72)
        overlay.addView(mark)
        overlay.addView(loadingText.apply { setPadding(0, dp(14), 0, 0) })
        overlay.addView(duoText(
            "Login resmi ${slot.service.label}. Sesi ruang ini terpisah.",
            12f, R.color.duo_text_tertiary
        ).apply {
            gravity = Gravity.CENTER
            setPadding(0, dp(7), 0, 0)
        })
        listOf(220, 180, 200).forEachIndexed { index, width ->
            overlay.addView(View(this).apply {
                background = rounded(R.color.duo_surface_variant, 999)
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            }, LinearLayout.LayoutParams(dp(width), dp(10)).apply {
                topMargin = dp(if (index == 0) 24 else 10)
            })
        }
        return overlay
    }

    private fun errorOverlay(slot: AccountSlot, errorText: TextView, retry: () -> Unit): View {
        val overlay = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setBackgroundColor(duoColor(R.color.duo_background))
            setPadding(dp(28), dp(24), dp(28), dp(24))
        }
        overlay.addView(
            DuoIconView(this, DuoIcon.ALERT, R.color.duo_warning),
            LinearLayout.LayoutParams(dp(48), dp(48))
        )
        overlay.addView(duoText("Ruang belum terbuka", 18f, R.color.duo_text, bold = true).apply {
            gravity = Gravity.CENTER
            setPadding(0, dp(14), 0, dp(7))
        })
        overlay.addView(errorText)
        overlay.addView(duoButton("Coba lagi", primary = true) { retry() }.apply {
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(52)).apply { topMargin = dp(16) }
        })
        return overlay
    }

    private fun unsupportedView(slot: AccountSlot): View {
        val scroll = ScrollView(this).apply { isFillViewport = true }
        val column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(8), dp(28), dp(8), dp(28))
        }
        val card = duoCard(R.color.duo_warning_surface, R.color.duo_warning, 28)
        val body = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(24), dp(26), dp(24), dp(24))
        }
        body.addView(DuoIconView(this, DuoIcon.SHIELD, R.color.duo_warning),
            LinearLayout.LayoutParams(dp(56), dp(56)))
        body.addView(duoText("Isolasi belum tersedia", 23f, R.color.duo_text, bold = true).apply {
            gravity = Gravity.CENTER
            setPadding(0, dp(16), 0, dp(8))
        })
        body.addView(duoText(
            "WebView perangkat ini tidak mendukung profil terpisah. Demi keamanan, " +
                "Triad tidak membuka enam akun yang sesinya bisa tercampur.",
            15f, R.color.duo_muted, lineSpacing = 1.25f
        ).apply { gravity = Gravity.CENTER })
        body.addView(duoText(
            "Perbarui Android System WebView, lalu buka lagi aplikasi. Papan Koordinasi tetap aman dipakai.",
            14f, R.color.duo_text, lineSpacing = 1.25f
        ).apply {
            gravity = Gravity.CENTER
            setPadding(0, dp(14), 0, 0)
        })
        body.addView(duoButton("Buka Koordinasi", primary = true) {
            showCoordination()
        }.apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(52)
            ).apply { topMargin = dp(20) }
        })
        card.addView(body)
        column.addView(card)
        scroll.addView(column)
        DuoMotion.enter(card)
        return scroll
    }

    private fun forgetBlobStateFor(webView: WebView?) {
        if (webView == null) return
        blobFrameRegistrations.entries.removeIf { it.value.webView === webView }
        blobRegistrationSecrets.remove(webView)
        pendingBlobDownloads.entries.removeIf { it.value.sourceWebView === webView }
    }

    private fun rebuildAccount(slot: AccountSlot) {
        val oldView = accountViews.remove(slot)
        (oldView?.parent as? ViewGroup)?.removeView(oldView)
        webViews.remove(slot)?.let { webView ->
            forgetBlobStateFor(webView)
            (webView.parent as? ViewGroup)?.removeView(webView)
            webView.stopLoading()
            webView.destroy()
        }
        popupViews.remove(slot)?.forEach { popup ->
            forgetBlobStateFor(popup)
            (popup.parent as? ViewGroup)?.removeView(popup)
            popup.stopLoading()
            popup.destroy()
        }
        accountChrome.remove(slot)
        showAccount(slot, animate = false)
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun createWebView(slot: AccountSlot, popupOverlay: FrameLayout? = null): WebView {
        val profileStore = ProfileStore.getInstance()
        val profile = profileStore.getOrCreateProfile(slot.profileName)
        val webView = WebView(this).apply {
            isFocusable = true
            isFocusableInTouchMode = true
        }
        WebViewCompat.setProfile(webView, slot.profileName)
        webView.setBackgroundColor(duoColor(R.color.duo_background))

        // WebView mengelola sesi di profil terisolasi. Aplikasi tidak membaca,
        // mengekspor, mencatat, atau menyinkronkan cookie. Cookie pihak ketiga
        // hanya diizinkan di profil ini agar redirect login resmi layanan bekerja.
        profile.cookieManager.setAcceptCookie(true)
        profile.cookieManager.setAcceptThirdPartyCookies(webView, true)

        webView.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            databaseEnabled = false
            allowFileAccess = false
            allowContentAccess = true
            allowFileAccessFromFileURLs = false
            allowUniversalAccessFromFileURLs = false
            mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
            mediaPlaybackRequiresUserGesture = true
            setSupportMultipleWindows(true)
            javaScriptCanOpenWindowsAutomatically = true
            loadsImagesAutomatically = true
            cacheMode = WebSettings.LOAD_DEFAULT
            safeBrowsingEnabled = true
            setGeolocationEnabled(false)
            builtInZoomControls = true
            displayZoomControls = false
            useWideViewPort = false
            loadWithOverviewMode = false
            textZoom = 100
            layoutAlgorithm = WebSettings.LayoutAlgorithm.NORMAL
        }
        webView.setDownloadListener { url, userAgent, contentDisposition, mimeType, _ ->
            handleDownload(slot, webView, url, userAgent, contentDisposition, mimeType)
        }
        installBlobDownloadSupport(slot, webView)
        webView.webChromeClient = object : WebChromeClient() {
            override fun onProgressChanged(view: WebView?, newProgress: Int) {
                if (popupOverlay != null) return
                val chrome = accountChrome[slot] ?: return
                val bucket = newProgress / 5
                if (bucket != chrome.lastProgressBucket || newProgress >= 100) {
                    chrome.lastProgressBucket = bucket
                    chrome.progress.progress = newProgress
                    chrome.progress.visibility =
                        if (newProgress in 1..99) View.VISIBLE else View.INVISIBLE
                }
                if (newProgress in 1..69) {
                    if (chrome.loading.visibility != View.VISIBLE) {
                        chrome.loading.animate().cancel()
                        chrome.loading.alpha = 1f
                        chrome.loading.visibility = View.VISIBLE
                    }
                    val label = "Membuka ${slot.displayName} • ${bucket * 5}%"
                    if (chrome.loadingText.text != label) chrome.loadingText.text = label
                } else if (newProgress >= 70 && chrome.loading.visibility == View.VISIBLE) {
                    chrome.loading.animate().alpha(0f).setDuration(220).withEndAction {
                        chrome.loading.visibility = View.GONE
                        chrome.loading.alpha = 1f
                    }.start()
                }
            }

            override fun onCreateWindow(
                view: WebView?,
                isDialog: Boolean,
                isUserGesture: Boolean,
                resultMsg: Message?
            ): Boolean {
                if (popupOverlay != null || resultMsg == null) return false
                val chrome = accountChrome[slot] ?: return false
                val overlay = FrameLayout(this@MainActivity).apply {
                    setBackgroundColor(duoColor(R.color.duo_background))
                    isClickable = true
                    isFocusable = true
                }
                val column = LinearLayout(this@MainActivity).apply {
                    orientation = LinearLayout.VERTICAL
                }
                val bar = LinearLayout(this@MainActivity).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    setPadding(dp(16), dp(2), dp(6), dp(2))
                    background = rounded(R.color.duo_surface, 0, R.color.duo_outline)
                }
                bar.addView(
                    duoText("Login resmi", 16f, R.color.duo_text, bold = true),
                    LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                )
                lateinit var popup: WebView
                bar.addView(
                    iconButton(DuoIcon.CLOSE, "Tutup jendela login") {
                        closePopup(slot, overlay, popup)
                    },
                    LinearLayout.LayoutParams(dp(48), dp(48))
                )
                column.addView(bar)
                popup = createWebView(slot, overlay)
                popupViews.getOrPut(slot) { mutableListOf() } += popup
                column.addView(
                    popup,
                    LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        0,
                        1f
                    )
                )
                overlay.addView(
                    column,
                    FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT
                    )
                )
                chrome.webShell.addView(
                    overlay,
                    FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT
                    )
                )
                DuoMotion.enter(overlay, distanceDp = 10)
                val transport = resultMsg.obj as? WebView.WebViewTransport ?: return false
                transport.webView = popup
                resultMsg.sendToTarget()
                return true
            }

            override fun onCloseWindow(window: WebView?) {
                if (popupOverlay != null && window != null) {
                    closePopup(slot, popupOverlay, window)
                }
            }

            override fun onPermissionRequest(request: PermissionRequest?) {
                handleWebPermissionRequest(slot, webView, request)
            }

            override fun onGeolocationPermissionsShowPrompt(
                origin: String?,
                callback: GeolocationPermissions.Callback?
            ) {
                callback?.invoke(origin, false, false)
            }

            override fun onShowFileChooser(
                webView: WebView?,
                filePathCallback: ValueCallback<Array<Uri>>?,
                fileChooserParams: FileChooserParams?
            ): Boolean = showFileChooser(slot, webView, filePathCallback, fileChooserParams)
        }
        webView.webViewClient = object : WebViewClient() {
            private var httpErrorText: String? = null
            private var visualGeneration = 0L

            override fun shouldOverrideUrlLoading(
                view: WebView?,
                request: WebResourceRequest?
            ): Boolean {
                val url = request?.url?.toString()
                if (url == "about:blank") return false
                return when (UrlPolicy.decide(url, slot.service)) {
                    NavigationDecision.ALLOW_IN_WEBVIEW -> false
                    NavigationDecision.OPEN_EXTERNAL -> {
                        if (request?.isForMainFrame == true && url != null) {
                            if (DownloadLogic.looksLikeDownloadableFile(url)) {
                                handleDownload(slot, view, url, view?.settings?.userAgentString, null, null)
                            } else {
                                confirmExternal(url)
                            }
                        }
                        true
                    }
                    NavigationDecision.BLOCK -> {
                        if (request?.isForMainFrame == true) {
                            snack("Navigasi diblokir karena bukan HTTPS resmi yang diizinkan.")
                        }
                        true
                    }
                }
            }

            override fun onPageStarted(view: WebView?, url: String?, favicon: android.graphics.Bitmap?) {
                httpErrorText = null
                visualGeneration++
                if (popupOverlay != null) return
                val chrome = accountChrome[slot] ?: return
                chrome.error.visibility = View.GONE
                chrome.loading.visibility = View.VISIBLE
                chrome.loading.alpha = 1f
            }

            override fun onPageFinished(view: WebView?, url: String?) {
                if (view != null &&
                    UrlPolicy.decide(url, slot.service) == NavigationDecision.ALLOW_IN_WEBVIEW
                ) {
                    injectLateBlobDownloadSupport(slot, view)
                }
                if (popupOverlay != null) return
                val chrome = accountChrome[slot] ?: return
                chrome.progress.visibility = View.INVISIBLE
                val httpError = httpErrorText
                if (httpError != null) {
                    chrome.loading.visibility = View.GONE
                    chrome.errorText.text = httpError
                    chrome.error.visibility = View.VISIBLE
                    return
                }
                chrome.loading.visibility = View.GONE
                val generation = ++visualGeneration
                var rendered = false
                view?.postVisualStateCallback(
                    generation,
                    object : WebView.VisualStateCallback() {
                        override fun onComplete(requestId: Long) {
                            rendered = true
                        }
                    }
                )
                mainHandler.postDelayed({
                    if (generation == visualGeneration && !rendered &&
                        accountChrome[slot] === chrome &&
                        chrome.error.visibility != View.VISIBLE
                    ) {
                        chrome.errorText.text =
                            "Halaman resmi selesai dimuat tetapi belum tampil. Ketuk Coba lagi untuk membangun ulang ruang ini."
                        chrome.error.visibility = View.VISIBLE
                    }
                }, 7000)
            }

            override fun onReceivedHttpError(
                view: WebView?,
                request: WebResourceRequest?,
                errorResponse: WebResourceResponse?
            ) {
                if (request?.isForMainFrame != true) return
                val code = errorResponse?.statusCode ?: return
                if (code == 401 || code == 403 || code >= 500) {
                    httpErrorText =
                        "Halaman resmi menjawab HTTP $code. Login belum bisa dilanjutkan di WebView ini. Coba lagi nanti atau buka aplikasi resmi ${slot.service.label}."
                }
            }

            override fun onReceivedSslError(
                view: WebView?,
                handler: SslErrorHandler?,
                error: SslError?
            ) {
                handler?.cancel()
                if (popupOverlay != null) {
                    snack("Jendela login dihentikan karena sertifikat TLS tidak valid.")
                    return
                }
                val chrome = accountChrome[slot]
                chrome?.loading?.visibility = View.GONE
                chrome?.errorText?.text =
                    "Koneksi dihentikan karena sertifikat TLS tidak valid. Jangan lanjutkan login di halaman ini."
                chrome?.error?.visibility = View.VISIBLE
                snack("Koneksi dihentikan karena sertifikat TLS tidak valid.")
            }

            override fun onReceivedError(
                view: WebView?,
                request: WebResourceRequest?,
                error: WebResourceError?
            ) {
                if (request?.isForMainFrame == true) {
                    if (popupOverlay != null) {
                        snack("Jendela login resmi belum bisa dimuat. Periksa koneksi, lalu coba lagi.")
                        return
                    }
                    val chrome = accountChrome[slot] ?: return
                    chrome.loading.visibility = View.GONE
                    chrome.errorText.text =
                        "Halaman resmi belum bisa dimuat. Periksa koneksi, lalu coba lagi."
                    chrome.error.visibility = View.VISIBLE
                }
            }

            override fun onRenderProcessGone(
                view: WebView?,
                detail: android.webkit.RenderProcessGoneDetail?
            ): Boolean {
                if (popupOverlay != null) {
                    snack("Jendela login berhenti. Tutup lalu coba lagi.")
                    return true
                }
                val chrome = accountChrome[slot]
                chrome?.loading?.visibility = View.GONE
                chrome?.errorText?.text =
                    "Mesin WebView berhenti. Ketuk Coba lagi untuk membangun ulang ruang ini tanpa mencampur sesi."
                chrome?.error?.visibility = View.VISIBLE
                return true
            }
        }
        webView.contentDescription =
            "Halaman resmi ${slot.service.label} untuk ${state.accounts.getValue(slot).label}"
        return webView
    }

    private fun showFileChooser(
        slot: AccountSlot,
        webView: WebView?,
        callback: ValueCallback<Array<Uri>>?,
        params: WebChromeClient.FileChooserParams?
    ): Boolean {
        if (callback == null) return false
        if (UrlPolicy.decide(webView?.url, slot.service) != NavigationDecision.ALLOW_IN_WEBVIEW) {
            callback.onReceiveValue(null)
            snack("Upload hanya diizinkan dari halaman resmi ${slot.service.label}.")
            return true
        }
        if (params?.mode == WebChromeClient.FileChooserParams.MODE_SAVE) {
            callback.onReceiveValue(null)
            snack("Mode simpan file dari halaman ini belum didukung.")
            return true
        }

        pendingFileCallback?.onReceiveValue(null)
        pendingCaptureFile?.delete()
        pendingFileCallback = callback
        pendingCaptureUri = null
        pendingCaptureFile = null

        val plan = WebUploadLogic.plan(
            acceptTypes = params?.acceptTypes,
            allowMultiple = params?.mode ==
                WebChromeClient.FileChooserParams.MODE_OPEN_MULTIPLE,
            captureEnabled = params?.isCaptureEnabled == true
        )
        val openIntent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = plan.intentType
            if (plan.mimeTypes != listOf("*/*")) {
                putExtra(Intent.EXTRA_MIME_TYPES, plan.mimeTypes.toTypedArray())
            }
            putExtra(Intent.EXTRA_ALLOW_MULTIPLE, plan.allowMultiple)
            addFlags(
                Intent.FLAG_GRANT_READ_URI_PERMISSION or
                    Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION
            )
        }

        val captureIntent = captureIntent(plan.captureKind)
        val chooser = Intent.createChooser(
            openIntent,
            if (plan.allowMultiple) "Pilih file untuk diupload" else "Pilih file untuk diupload"
        ).apply {
            if (captureIntent != null) {
                putExtra(Intent.EXTRA_INITIAL_INTENTS, arrayOf(captureIntent))
            }
        }

        return runCatching {
            fileChooserLauncher.launch(chooser)
            true
        }.getOrElse {
            pendingFileCallback = null
            pendingCaptureUri = null
            pendingCaptureFile?.delete()
            pendingCaptureFile = null
            callback.onReceiveValue(null)
            snack("Pemilih file sistem tidak tersedia di perangkat ini.")
            true
        }
    }

    private fun captureIntent(kind: CaptureKind): Intent? {
        if (kind == CaptureKind.NONE) return null
        val extension = when (kind) {
            CaptureKind.IMAGE -> "jpg"
            CaptureKind.VIDEO -> "mp4"
            CaptureKind.AUDIO -> "m4a"
            CaptureKind.NONE -> return null
        }
        val directory = File(cacheDir, "captures").apply { mkdirs() }
        val file = File(directory, "miku-duo-${System.currentTimeMillis()}.$extension")
        val uri = runCatching {
            FileProvider.getUriForFile(this, "$packageName.fileprovider", file)
        }.getOrNull() ?: return null
        pendingCaptureFile = file
        pendingCaptureUri = uri

        val action = when (kind) {
            CaptureKind.IMAGE -> MediaStore.ACTION_IMAGE_CAPTURE
            CaptureKind.VIDEO -> MediaStore.ACTION_VIDEO_CAPTURE
            CaptureKind.AUDIO -> MediaStore.Audio.Media.RECORD_SOUND_ACTION
            CaptureKind.NONE -> return null
        }
        return Intent(action).apply {
            putExtra(MediaStore.EXTRA_OUTPUT, uri)
            clipData = ClipData.newRawUri("Hasil tangkapan Triad", uri)
            addFlags(
                Intent.FLAG_GRANT_READ_URI_PERMISSION or
                    Intent.FLAG_GRANT_WRITE_URI_PERMISSION
            )
        }
    }

    private fun handleWebPermissionRequest(
        slot: AccountSlot,
        webView: WebView,
        request: PermissionRequest?
    ) {
        if (request == null) return
        val originAllowed =
            UrlPolicy.decide(request.origin?.toString(), slot.service) ==
                NavigationDecision.ALLOW_IN_WEBVIEW &&
                UrlPolicy.decide(webView.url, slot.service) == NavigationDecision.ALLOW_IN_WEBVIEW
        val androidPermissions = WebUploadLogic.androidPermissionsFor(request.resources)
        if (!originAllowed || androidPermissions.isEmpty()) {
            request.deny()
            snack("Izin kamera atau mikrofon hanya untuk halaman resmi ${slot.service.label}.")
            return
        }

        val missing = androidPermissions.filter { permission ->
            ContextCompat.checkSelfPermission(this, permission) !=
                PackageManager.PERMISSION_GRANTED
        }
        if (missing.isEmpty()) {
            val resources = WebUploadLogic.webViewResourcesFor(
                request.resources,
                androidPermissions
            )
            if (resources.isEmpty()) request.deny() else request.grant(resources)
            return
        }

        pendingPermissionRequest?.deny()
        pendingPermissionRequest = request
        val names = missing.joinToString(" dan ") { permission ->
            if (permission == android.Manifest.permission.CAMERA) "kamera" else "mikrofon"
        }
        MaterialAlertDialogBuilder(this)
            .setTitle("Izinkan $names?")
            .setMessage(
                 "Halaman resmi ${slot.displayName} meminta $names. " +
                    "Izin Android hanya dipakai untuk permintaan ini dan bisa dicabut " +
                    "di Pengaturan. Triad tidak merekam diam diam."
            )
            .setNegativeButton("Tolak") { _, _ ->
                if (pendingPermissionRequest === request) pendingPermissionRequest = null
                request.deny()
            }
            .setPositiveButton("Lanjut") { _, _ ->
                mediaPermissionLauncher.launch(missing.toTypedArray())
            }
            .setOnCancelListener {
                if (pendingPermissionRequest === request) pendingPermissionRequest = null
                request.deny()
            }
            .show()
    }

    private fun registerDownloadReceiver() {
        if (downloadReceiverRegistered) return
        val filter = IntentFilter(DownloadManager.ACTION_DOWNLOAD_COMPLETE)
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                registerReceiver(downloadCompleteReceiver, filter, Context.RECEIVER_EXPORTED)
            } else {
                @Suppress("UnspecifiedRegisterReceiverFlag")
                registerReceiver(downloadCompleteReceiver, filter)
            }
            downloadReceiverRegistered = true
        }
    }

    private fun snackWithDownloadsAction(message: String) {
        if (!::rootView.isInitialized) {
            snack(message)
            return
        }
        Snackbar.make(rootView, message, Snackbar.LENGTH_LONG)
            .setBackgroundTint(duoColor(R.color.duo_surface_high))
            .setTextColor(duoColor(R.color.duo_text))
            .setActionTextColor(duoColor(R.color.duo_primary))
            .setAction("Buka Download") {
                runCatching {
                    startActivity(Intent(DownloadManager.ACTION_VIEW_DOWNLOADS))
                }.onFailure {
                    snack("Folder Download tidak bisa dibuka dari perangkat ini.")
                }
            }
            .show()
    }

    private fun handleDownload(
        slot: AccountSlot,
        sourceWebView: WebView?,
        url: String?,
        userAgent: String?,
        contentDisposition: String?,
        mimeType: String?
    ) {
        if (url.isNullOrBlank()) {
            snack("Tautan unduhan tidak tersedia.")
            return
        }
        val fileName = DownloadLogic.fileName(url, contentDisposition, mimeType)
        when (DownloadLogic.classify(url, slot.service)) {
            DownloadDecision.OFFICIAL_HTTPS ->
                enqueueHttpsDownload(slot, sourceWebView, url, userAgent, fileName, mimeType, attachSession = true)
            DownloadDecision.EXTERNAL_HTTPS -> confirmExternalDownload(
                slot, sourceWebView, url, userAgent, fileName, mimeType
            )
            DownloadDecision.BLOB -> startBlobDownload(slot, sourceWebView, url, fileName, mimeType)
            DownloadDecision.DATA -> saveDataUrlDownload(url, fileName)
            DownloadDecision.BLOCK -> snack(
                if (url.startsWith("blob:", ignoreCase = true)) {
                    "Unduhan diblokir dari frame yang tidak terjangkau aman. " +
                        "Kode diagnostik: origin-blocked."
                } else {
                    "Unduhan diblokir karena bukan HTTPS resmi, blob resmi, atau data file yang aman. " +
                        "Kode diagnostik: origin-blocked."
                }
            )
        }
    }

    private fun confirmExternalDownload(
        slot: AccountSlot,
        sourceWebView: WebView?,
        url: String,
        userAgent: String?,
        fileName: String,
        mimeType: String?
    ) {
        MaterialAlertDialogBuilder(this)
            .setTitle("Download file eksternal?")
            .setMessage(
                "$fileName berasal dari ${UrlPolicy.displayHost(url)}, di luar domain resmi " +
                    "${slot.service.label}. File hanya disimpan ke folder Download dan tidak " +
                    "dijalankan otomatis. APK pun harus kamu pasang manual lewat pemasang sistem."
            )
            .setNegativeButton("Batal", null)
            .setNeutralButton("Buka browser") { _, _ ->
                runCatching { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
                    .onFailure { snack("Tidak ada browser sistem yang bisa membuka tautan itu.") }
            }
            .setPositiveButton("Download") { _, _ ->
                enqueueHttpsDownload(
                    slot, sourceWebView, url, userAgent, fileName, mimeType, attachSession = false
                )
            }
            .show()
    }

    private fun enqueueHttpsDownload(
        slot: AccountSlot,
        sourceWebView: WebView?,
        url: String,
        userAgent: String?,
        fileName: String,
        mimeType: String?,
        attachSession: Boolean
    ) {
        val resolvedMime = DownloadLogic.mimeType(fileName, mimeType)
        val request = DownloadManager.Request(Uri.parse(url)).apply {
            setTitle(fileName)
            setDescription("Unduhan dari ${slot.service.label} lewat Triad")
            setMimeType(resolvedMime)
            if (!userAgent.isNullOrBlank()) addRequestHeader("User-Agent", userAgent)
            val referer = sourceWebView?.url
            if (!referer.isNullOrBlank() &&
                UrlPolicy.decide(referer, slot.service) == NavigationDecision.ALLOW_IN_WEBVIEW
            ) {
                addRequestHeader("Referer", referer)
            }
            if (attachSession && DownloadLogic.mayAttachSessionCookie(url, slot.service)) {
                // Authenticated generated files often fail in DownloadManager
                // because it does not share the WebView session. Only for a
                // download the user tapped on the selected official service,
                // pass that profile's cookies for this exact URL back to the
                // same official host. The value is never stored, logged,
                // shown, synced, or sent to an external download host.
                val cookie = runCatching {
                    ProfileStore.getInstance()
                        .getOrCreateProfile(slot.profileName)
                        .cookieManager
                        .getCookie(url)
                }.getOrNull()
                if (!cookie.isNullOrBlank()) addRequestHeader("Cookie", cookie)
            }
            setNotificationVisibility(
                DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED
            )
            setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, fileName)
            setAllowedOverMetered(true)
            setAllowedOverRoaming(true)
        }
        runCatching {
            val manager = getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
            manager.enqueue(request)
        }.onSuccess { id ->
            pendingDownloads[id] = fileName
            snackWithDownloadsAction("Unduhan $fileName dimulai ke folder Download.")
        }.onFailure {
            snack("Unduhan belum bisa dimulai. Periksa ruang penyimpanan dan koneksi.")
        }
    }

    private fun saveDataUrlDownload(url: String, suggestedFileName: String) {
        val payload = DownloadLogic.parseDataUrl(url)
        if (payload == null) {
            snack("File data terlalu besar atau tidak valid. Batas aman 50 MB.")
            return
        }
        Thread {
            val result = runCatching {
                val bytes = if (payload.isBase64) {
                    Base64.getMimeDecoder().decode(payload.encodedBody)
                } else {
                    android.net.Uri.decode(payload.encodedBody).toByteArray(Charsets.UTF_8)
                }
                require(bytes.size.toLong() <= DownloadLogic.MAX_INLINE_BYTES) { "too large" }
                val fileName = DownloadLogic.ensureExtension(suggestedFileName, payload.mimeType)
                saveBytesToDownloads(bytes, fileName, payload.mimeType)
                fileName
            }
            mainHandler.post {
                result.onSuccess { fileName ->
                    snackWithDownloadsAction("Unduhan $fileName selesai di folder Download.")
                }.onFailure {
                    snack("File data belum bisa disimpan. Periksa ruang penyimpanan.")
                }
            }
        }.start()
        snack("Menyimpan ${DownloadLogic.sanitize(suggestedFileName)} ke folder Download.")
    }

    private fun blobDownloadFeaturesSupported(): Boolean =
        WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT) &&
            WebViewFeature.isFeatureSupported(WebViewFeature.WEB_MESSAGE_LISTENER)

    private fun injectLateBlobDownloadSupport(slot: AccountSlot, webView: WebView) {
        if (!blobDownloadFeaturesSupported()) return
        val secret = blobRegistrationSecrets[webView] ?: return
        runCatching {
            webView.evaluateJavascript(
                BlobDownloadSupport.lateInjectionScript(secret),
                null
            )
        }
    }

    private fun installBlobDownloadSupport(slot: AccountSlot, webView: WebView) {
        if (!blobDownloadFeaturesSupported()) {
            // Older WebView fallback. The bridge still does nothing without
            // the one-time token injected after the user taps a blob download.
            webView.addJavascriptInterface(
                BlobDownloadBridge(),
                BlobDownloadSupport.LEGACY_BRIDGE_NAME
            )
            return
        }
        val allowedOrigins = BlobDownloadSupport.allowedOriginRules(slot.service)
        runCatching {
            WebViewCompat.addWebMessageListener(
                webView,
                BlobDownloadSupport.BRIDGE_NAME,
                allowedOrigins
            ) { view, message, sourceOrigin, isMainFrame, replyProxy ->
                handleBlobWebMessage(
                    slot,
                    view,
                    message,
                    sourceOrigin?.toString(),
                    isMainFrame,
                    replyProxy
                )
            }
            val registrationSecret = UUID.randomUUID().toString()
            blobRegistrationSecrets[webView] = registrationSecret
            WebViewCompat.addDocumentStartJavaScript(
                webView,
                BlobDownloadSupport.documentStartScript(registrationSecret),
                allowedOrigins
            )
        }.onFailure {
            // If AndroidX rejects installation on this WebView build, keep the
            // narrower legacy fetch path instead of breaking the account room.
            runCatching {
                webView.addJavascriptInterface(
                    BlobDownloadBridge(),
                    BlobDownloadSupport.LEGACY_BRIDGE_NAME
                )
            }
        }
    }

    private fun handleBlobWebMessage(
        slot: AccountSlot,
        view: WebView,
        message: WebMessageCompat,
        sourceOrigin: String?,
        isMainFrame: Boolean,
        replyProxy: JavaScriptReplyProxy
    ) {
        if (!BlobDownloadSupport.isAllowedOrigin(sourceOrigin, slot.service)) return
        if (message.type != WebMessageCompat.TYPE_STRING) return
        val data = message.data ?: return
        if (data.length > BlobDownloadSupport.MAX_BASE64_CHARS + 4096) return
        val json = runCatching { JSONObject(data) }.getOrNull() ?: return
        when (json.optString("type")) {
            "ready" -> {
                val frameId = json.optString("frameId")
                if (!BlobDownloadSupport.validFrameId(frameId)) return
                if (json.optString("registrationSecret") != blobRegistrationSecrets[view]) return
                val now = System.currentTimeMillis()
                blobFrameRegistrations.entries.removeIf {
                    now - it.value.lastSeenMillis > 10 * 60_000L
                }
                val key = "${System.identityHashCode(view)}:$frameId"
                blobFrameRegistrations[key] = BlobFrameRegistration(
                    slot = slot,
                    webView = view,
                    frameId = frameId,
                    origin = sourceOrigin.orEmpty(),
                    isMainFrame = isMainFrame,
                    replyProxy = replyProxy,
                    lastSeenMillis = now
                )
                // A frame can register after the download listener fires.
                // Offer only still-pending exact downloads for this WebView.
                pendingBlobDownloads.entries
                    .filter { (_, pending) ->
                        pending.slot == slot &&
                            pending.sourceWebView === view &&
                            !pending.started &&
                            now - pending.createdAtMillis <= 120_000L
                    }
                    .forEach { (token, pending) ->
                        runCatching {
                            replyProxy.postMessage(
                                BlobDownloadSupport.downloadRequestJson(
                                    token,
                                    pending.url,
                                    pending.mimeType,
                                    pending.fileName
                                )
                            )
                        }
                    }
            }
            "ack" -> {
                val token = json.optString("token")
                val pending = pendingBlobDownloads[token] ?: return
                if (!blobMessageMatchesPending(slot, view, pending)) return
                synchronized(pending) {
                    pending.retainedAck = true
                    val suggested = json.optString("fileName")
                    if (suggested.isNotBlank()) pending.suggestedFileName = suggested
                }
            }
            "miss" -> {
                val token = json.optString("token")
                val pending = pendingBlobDownloads[token] ?: return
                if (!blobMessageMatchesPending(slot, view, pending)) return
                synchronized(pending) {
                    pending.retainedMiss = true
                    pending.diagnosticReasons += "no-retained"
                    val suggested = json.optString("fileName")
                    if (suggested.isNotBlank()) pending.suggestedFileName = suggested
                }
            }
            "chunk" -> {
                val token = json.optString("token")
                val pending = pendingBlobDownloads[token] ?: return
                if (!blobMessageMatchesPending(slot, view, pending)) return
                receiveBlobChunk(
                    token,
                    json.optInt("index", -1),
                    json.optInt("total", -1),
                    json.optString("data")
                )
            }
            "done" -> {
                val token = json.optString("token")
                val pending = pendingBlobDownloads[token] ?: return
                if (!blobMessageMatchesPending(slot, view, pending)) return
                finishBlobDownload(
                    token,
                    json.optLong("totalBytes", -1L),
                    json.optString("mimeType"),
                    json.optString("fileName")
                )
            }
            "fail" -> {
                val token = json.optString("token")
                val pending = pendingBlobDownloads[token] ?: return
                if (!blobMessageMatchesPending(slot, view, pending)) return
                recordBlobFailure(token, json.optString("reason"))
            }
        }
    }

    private fun blobMessageMatchesPending(
        slot: AccountSlot,
        view: WebView,
        pending: PendingBlobDownload
    ): Boolean = pending.slot == slot && pending.sourceWebView === view

    private fun startBlobDownload(
        slot: AccountSlot,
        sourceWebView: WebView?,
        url: String,
        fileName: String,
        mimeType: String?
    ) {
        if (sourceWebView == null) {
            snack("Unduhan blob belum bisa dimulai dari ruang ini. Coba lagi dari halaman resmi.")
            return
        }
        // Expire abandoned captures so a page cannot keep a token alive.
        val now = System.currentTimeMillis()
        pendingBlobDownloads.entries.removeIf { now - it.value.createdAtMillis > 120_000L }
        blobFrameRegistrations.entries.removeIf {
            now - it.value.lastSeenMillis > 10 * 60_000L
        }
        val token = UUID.randomUUID().toString()
        val pending = PendingBlobDownload(slot, sourceWebView, url, fileName, mimeType)
        pendingBlobDownloads[token] = pending

        if (blobDownloadFeaturesSupported()) {
            // Refresh every known frame and give a late SPA frame one more
            // chance to register. Ready replies also re-offer this pending
            // exact download, so registration after the tap is not lost.
            injectLateBlobDownloadSupport(slot, sourceWebView)
            val registrations = blobFrameRegistrations.values.filter {
                it.slot == slot && it.webView === sourceWebView
            }
            synchronized(pending) { pending.frameCountAtStart = registrations.size }
            registrations.forEach { registration ->
                runCatching {
                    registration.replyProxy.postMessage(BlobDownloadSupport.pingRequestJson())
                }
                runCatching {
                    registration.replyProxy.postMessage(
                        BlobDownloadSupport.downloadRequestJson(token, url, mimeType, fileName)
                    )
                }
            }
            // Retained/recent Blob is primary. Fetch is only a fallback for a
            // Blob that was not retained, and only in the main frame for this
            // exact pending URL. A fetch failure is recorded as evidence; it
            // must not kill the pending token before the deadline because a
            // frame may still register or send retained chunks afterwards.
            mainHandler.postDelayed({
                val current = pendingBlobDownloads[token] ?: return@postDelayed
                synchronized(current) {
                    if (current.started || current.fallbackSent) return@postDelayed
                    current.fallbackSent = true
                }
                val mainRegistrations = blobFrameRegistrations.values.filter {
                    it.slot == slot && it.webView === sourceWebView && it.isMainFrame
                }
                if (mainRegistrations.isNotEmpty()) {
                    mainRegistrations.forEach { registration ->
                        runCatching {
                            registration.replyProxy.postMessage(
                                BlobDownloadSupport.fetchRequestJson(token, url)
                            )
                        }
                    }
                } else {
                    sourceWebView.evaluateJavascript(
                        BlobDownloadSupport.fallbackFetchScript(token, url),
                        null
                    )
                }
            }, 2_500L)
            mainHandler.postDelayed({
                val current = pendingBlobDownloads[token] ?: return@postDelayed
                if (!current.started) {
                    // Re-ping and re-offer once. This is not a second file
                    // download; chunk validation and the finishing claim
                    // prevent duplicate saves for the same token.
                    injectLateBlobDownloadSupport(slot, sourceWebView)
                    blobFrameRegistrations.values
                        .filter { it.slot == slot && it.webView === sourceWebView }
                        .forEach { registration ->
                            runCatching {
                                registration.replyProxy.postMessage(
                                    BlobDownloadSupport.pingRequestJson()
                                )
                            }
                            runCatching {
                                registration.replyProxy.postMessage(
                                    BlobDownloadSupport.downloadRequestJson(
                                        token,
                                        url,
                                        mimeType,
                                        fileName
                                    )
                                )
                            }
                        }
                    sourceWebView.evaluateJavascript(
                        BlobDownloadSupport.fallbackFetchScript(token, url),
                        null
                    )
                }
            }, 6_000L)
            mainHandler.postDelayed({
                finalizeBlobFailure(token, "timeout")
            }, 14_000L)
        } else {
            synchronized(pending) { pending.diagnosticReasons += "bridge-missing" }
            startLegacyBlobFetch(token, sourceWebView, url)
            mainHandler.postDelayed({
                finalizeBlobFailure(token, "bridge-missing")
            }, 14_000L)
        }
        snack("Menyiapkan unduhan $fileName dari ${slot.service.label}.")
    }

    private fun startLegacyBlobFetch(token: String, sourceWebView: WebView, url: String) {
        val script = """
            (async () => {
              const token = ${JSONObject.quote(token)};
              try {
                const response = await fetch(${JSONObject.quote(url)});
                if (!response.ok) throw new Error('fetch failed');
                const blob = await response.blob();
                if (blob.size > ${DownloadLogic.MAX_INLINE_BYTES}) {
                  ${BlobDownloadSupport.LEGACY_BRIDGE_NAME}.fail(token, 'too-large');
                  return;
                }
                const bytes = new Uint8Array(await blob.arrayBuffer());
                const chunkSize = ${BlobDownloadSupport.MAX_CHUNK_BYTES};
                const total = Math.max(1, Math.ceil(bytes.length / chunkSize));
                for (let i = 0; i < total; i++) {
                  const part = bytes.subarray(i * chunkSize, Math.min(bytes.length, (i + 1) * chunkSize));
                  let binary = '';
                  const step = 32768;
                  for (let j = 0; j < part.length; j += step) {
                    binary += String.fromCharCode.apply(null, part.subarray(j, Math.min(part.length, j + step)));
                  }
                  ${BlobDownloadSupport.LEGACY_BRIDGE_NAME}.chunk(token, i, total, btoa(binary));
                }
                ${BlobDownloadSupport.LEGACY_BRIDGE_NAME}.done(token, bytes.length, blob.type || '');
              } catch (_) {
                ${BlobDownloadSupport.LEGACY_BRIDGE_NAME}.fail(token, 'fetch-failed');
              }
            })();
        """.trimIndent()
        sourceWebView.evaluateJavascript(script, null)
    }

    private fun receiveBlobChunk(token: String, index: Int, total: Int, base64: String) {
        val pending = pendingBlobDownloads[token] ?: return
        if (!BlobDownloadSupport.validChunk(index, total, base64.length)) {
            recordBlobFailure(token, "invalid-chunk")
            return
        }
        val bytes = runCatching { Base64.getDecoder().decode(base64) }.getOrNull() ?: run {
            recordBlobFailure(token, "invalid-chunk")
            return
        }
        if (bytes.size > BlobDownloadSupport.MAX_CHUNK_BYTES) {
            recordBlobFailure(token, "invalid-chunk")
            return
        }
        synchronized(pending) {
            if (pending.totalChunks == -1) pending.totalChunks = total
            if (pending.totalChunks != total || pending.chunks.containsKey(index)) return
            pending.started = true
            pending.totalBytes += bytes.size.toLong()
            if (pending.totalBytes > DownloadLogic.MAX_INLINE_BYTES) {
                pendingBlobDownloads.remove(token)
                mainHandler.post { snack("File blob terlalu besar. Batas aman 50 MB.") }
                return
            }
            pending.chunks[index] = bytes
        }
    }

    private fun finishBlobDownload(
        token: String,
        totalBytes: Long,
        blobMimeType: String,
        suggestedFileName: String = ""
    ) {
        val pending = pendingBlobDownloads[token] ?: return
        synchronized(pending) {
            if (pending.finishing) return
            pending.finishing = true
            if (suggestedFileName.isNotBlank()) {
                pending.suggestedFileName = suggestedFileName
            }
        }
        Thread {
            val result = runCatching {
                val ordered = synchronized(pending) {
                    require(pending.totalChunks > 0) { "missing chunks" }
                    require(pending.chunks.size == pending.totalChunks) { "missing chunks" }
                    require(
                        pending.totalChunks == BlobDownloadSupport.expectedTotalChunks(totalBytes)
                    ) { "chunk count mismatch" }
                    (0 until pending.totalChunks).map { pending.chunks.getValue(it) }
                }
                val bytes = ByteArray(ordered.sumOf { it.size })
                var offset = 0
                ordered.forEach { part ->
                    part.copyInto(bytes, offset)
                    offset += part.size
                }
                require(bytes.size.toLong() == totalBytes) { "size mismatch" }
                require(bytes.size.toLong() <= DownloadLogic.MAX_INLINE_BYTES) { "too large" }
                val mime = DownloadLogic.normalizeMime(blobMimeType) ?: pending.mimeType
                val named = if (DownloadLogic.isGenericFileName(pending.fileName)) {
                    DownloadLogic.fileName(pending.url, null, mime, suggestedFileName)
                } else {
                    pending.fileName
                }
                val fileName = DownloadLogic.ensureExtension(named, mime)
                saveBytesToDownloads(bytes, fileName, DownloadLogic.mimeType(fileName, mime))
                fileName
            }
            mainHandler.post {
                result.onSuccess { fileName ->
                    pendingBlobDownloads.remove(token)
                    appendDownloadDiagnostic(pending, "ok")
                    snackWithDownloadsAction("Unduhan $fileName selesai di folder Download.")
                }.onFailure {
                    synchronized(pending) {
                        pending.finishing = false
                        pending.diagnosticReasons += "save-failed"
                    }
                    finalizeBlobFailure(token, "save-failed")
                }
            }
        }.start()
    }

    private fun recordBlobFailure(token: String, reason: String) {
        val pending = pendingBlobDownloads[token] ?: return
        val cleanReason = reason.trim().lowercase().ifBlank { "timeout" }
        synchronized(pending) {
            pending.diagnosticReasons += cleanReason
            if (cleanReason == "no-retained") pending.retainedMiss = true
        }
        if (BlobDownloadSupport.isTerminalFailure(cleanReason)) {
            finalizeBlobFailure(token, cleanReason)
        }
    }

    private fun finalizeBlobFailure(token: String, reason: String) {
        val pending = pendingBlobDownloads[token] ?: return
        val code: String
        synchronized(pending) {
            if (pending.finishing && reason != "save-failed") return
            pending.diagnosticReasons += reason
            val frameCount = blobFrameRegistrations.values.count {
                it.slot == pending.slot && it.webView === pending.sourceWebView
            }
            code = BlobDownloadSupport.diagnosticCode(
                reasons = pending.diagnosticReasons.toSet(),
                frameCount = maxOf(frameCount, pending.frameCountAtStart),
                retainedAck = pending.retainedAck,
                retainedMiss = pending.retainedMiss,
                bridgeSupported = blobDownloadFeaturesSupported()
            )
        }
        if (pendingBlobDownloads.remove(token) == null) return
        appendDownloadDiagnostic(pending, code)
        mainHandler.post {
            snack(
                when (code) {
                    "too-large" ->
                        "File ${pending.fileName} terlalu besar. Batas aman blob 50 MB. " +
                            "Kode diagnostik: too-large."
                    "save-failed" ->
                        "Unduhan ${pending.fileName} belum bisa disimpan. " +
                            "Kode diagnostik: save-failed."
                    "no-frame" ->
                        "Unduhan ${pending.fileName} belum bisa diambil karena frame file " +
                            "tidak terjangkau. Kode diagnostik: no-frame."
                    "no-retained" ->
                        "Unduhan ${pending.fileName} belum bisa diambil karena Blob tidak " +
                            "tertahan. Kode diagnostik: no-retained."
                    "bridge-missing" ->
                        "Unduhan ${pending.fileName} belum bisa diambil karena bridge " +
                            "download tidak tersedia. Kode diagnostik: bridge-missing."
                    else ->
                        "Unduhan ${pending.fileName} belum bisa diambil dari halaman resmi. " +
                            "Kode diagnostik: $code."
                }
            )
        }
    }

    private fun appendDownloadDiagnostic(pending: PendingBlobDownload, code: String) {
        // Local diagnostic only: no URL, token, cookie, file name, or content.
        runCatching {
            val file = File(filesDir, "download-diagnostics.log")
            val extension = pending.fileName.substringAfterLast('.', "")
                .lowercase().take(12)
            val line = listOf(
                System.currentTimeMillis().toString(),
                pending.slot.service.name,
                pending.slot.roleKind.name,
                code,
                "frames=${pending.frameCountAtStart}",
                "ack=${pending.retainedAck}",
                "miss=${pending.retainedMiss}",
                "ext=$extension",
                "generic=${DownloadLogic.isGenericFileName(pending.fileName)}"
            ).joinToString(" ") + "\n"
            val previous = if (file.isFile) file.readLines().takeLast(79) else emptyList()
            file.writeText((previous + line.trim()).joinToString("\n") + "\n")
        }
    }

    private inner class BlobDownloadBridge {
        @JavascriptInterface
        fun chunk(token: String, index: Int, total: Int, base64: String) {
            receiveBlobChunk(token, index, total, base64)
        }

        @JavascriptInterface
        fun done(token: String, totalBytes: Long, blobMimeType: String) {
            finishBlobDownload(token, totalBytes, blobMimeType)
        }

        @JavascriptInterface
        fun fail(token: String, reason: String) {
            recordBlobFailure(token, reason)
        }
    }

    private fun saveBytesToDownloads(bytes: ByteArray, fileName: String, mimeType: String) {
        val safeName = DownloadLogic.sanitize(fileName)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val resolver = contentResolver
            val existing = mutableSetOf<String>()
            runCatching {
                resolver.query(
                    MediaStore.Downloads.EXTERNAL_CONTENT_URI,
                    arrayOf(MediaStore.Downloads.DISPLAY_NAME),
                    null,
                    null,
                    null
                )?.use { cursor ->
                    val column = cursor.getColumnIndexOrThrow(MediaStore.Downloads.DISPLAY_NAME)
                    while (cursor.moveToNext()) cursor.getString(column)?.let(existing::add)
                }
            }
            val finalName = DownloadLogic.uniqueFileName(safeName, existing)
            val values = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, finalName)
                put(MediaStore.Downloads.MIME_TYPE, mimeType)
                put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
                put(MediaStore.Downloads.IS_PENDING, 1)
            }
            val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                ?: error("MediaStore insert failed")
            try {
                resolver.openOutputStream(uri)?.use { it.write(bytes) }
                    ?: error("MediaStore stream failed")
                values.clear()
                values.put(MediaStore.Downloads.IS_PENDING, 0)
                resolver.update(uri, values, null, null)
            } catch (error: Throwable) {
                runCatching { resolver.delete(uri, null, null) }
                throw error
            }
        } else {
            val directory = getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS)
                ?: error("Download directory unavailable")
            directory.mkdirs()
            val existing = directory.list()?.toSet().orEmpty()
            val finalName = DownloadLogic.uniqueFileName(safeName, existing)
            File(directory, finalName).writeBytes(bytes)
        }
    }

    private fun closePopup(slot: AccountSlot, overlay: FrameLayout, popup: WebView) {
        forgetBlobStateFor(popup)
        (overlay.parent as? ViewGroup)?.removeView(overlay)
        popupViews[slot]?.remove(popup)
        popup.stopLoading()
        popup.destroy()
    }

    private fun confirmExternal(url: String) {
        MaterialAlertDialogBuilder(this)
            .setTitle("Keluar dari ruang aman?")
            .setMessage(
                "Tautan menuju ${UrlPolicy.displayHost(url)} berada di luar domain resmi " +
                    "yang boleh dibuka di dalam Triad. Browser sistem akan menanganinya."
            )
            .setNegativeButton("Tetap di sini", null)
            .setPositiveButton("Buka browser") { _, _ ->
                runCatching { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
                    .onFailure { snack("Tidak ada browser sistem yang bisa membuka tautan itu.") }
            }
            .show()
    }

    private fun confirmDeleteProfile(slot: AccountSlot) {
        val account = state.accounts.getValue(slot)
        MaterialAlertDialogBuilder(this)
            .setTitle("Hapus data ${account.label}?")
            .setMessage(
                "Cookie, storage, cache, dan sesi login ${slot.displayName} akan dihapus " +
                    "dari perangkat. Akun ${slot.service.label} tidak dihapus. Kamu harus login lagi manual " +
                    "di halaman resmi."
            )
            .setNegativeButton("Batal", null)
            .setPositiveButton("Hapus data profil") { _, _ -> deleteProfile(slot) }
            .show()
    }

    private fun deleteProfile(slot: AccountSlot) {
        if (!multiProfileSupported) return
        val oldView = accountViews.remove(slot)
        (oldView?.parent as? ViewGroup)?.removeView(oldView)
        webViews.remove(slot)?.let { webView ->
            forgetBlobStateFor(webView)
            (webView.parent as? ViewGroup)?.removeView(webView)
            webView.stopLoading()
            webView.clearHistory()
            webView.destroy()
        }
        accountChrome.remove(slot)
        popupViews.remove(slot)?.forEach { popup ->
            forgetBlobStateFor(popup)
            (popup.parent as? ViewGroup)?.removeView(popup)
            popup.stopLoading()
            popup.destroy()
        }
        val deleted = runCatching {
            ProfileStore.getInstance().deleteProfile(slot.profileName)
        }.getOrDefault(false)
        snack(
            if (deleted) "Data profil dihapus. Login ulang hanya lewat halaman resmi ${slot.service.label}."
            else "Profil belum ada atau tidak bisa dihapus. Tidak ada data yang dibagikan."
        )
        showAccount(slot)
    }

    private fun showAccountActions() {
        val slot = activeSlot()
        val actions = mutableListOf<Pair<String, () -> Unit>>()
        if (slot != null) {
            val account = state.accounts.getValue(slot)
            actions += "Muat ulang ${slot.displayName}" to {
                val current = webViews[slot]
                if (current?.url == null) {
                    current?.loadUrl(UrlPolicy.startUrl(slot.service))
                } else {
                    current.reload()
                }
                snack("Memuat ulang ${slot.displayName}.")
            }
            actions += "Ubah label dan status ${slot.displayName}" to { editAccount(slot) }
            actions += "Hapus data profil ${slot.displayName}" to { confirmDeleteProfile(slot) }
        } else {
            actions += "Kembali ke ${AccountSlot.of(selectedService, AccountRole.LEADER).displayName}" to {
                selectedRole = AccountRole.LEADER
                showCurrentAccount()
            }
            actions += "Kembali ke ${AccountSlot.of(selectedService, AccountRole.WORKER).displayName}" to {
                selectedRole = AccountRole.WORKER
                showCurrentAccount()
            }
        }
        actions += "Cara Mode Orkestra" to { showCoordinationGuide() }
        actions += "Update tanpa login ulang" to { showUpdateGuide() }
        actions += "Batas keamanan" to { showSecurityInfo() }

        MaterialAlertDialogBuilder(this)
            .setTitle(if (slot == null) "Koordinasi" else slot.displayName)
            .setItems(actions.map { it.first }.toTypedArray()) { _, which ->
                actions[which].second()
            }
            .setNegativeButton("Tutup", null)
            .show()
    }

    private fun showCoordinationGuide() {
        val scroll = ScrollView(this)
        val body = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(24), dp(8), dp(24), dp(8))
        }
        scroll.addView(body)
        body.addView(duoText(
            "Mode Orkestra tidak butuh API key. Ia memakai akun Muse, Claude, dan " +
                "Gemini yang sudah kamu login. Aplikasi membuat brief dan mencatat status. " +
                "Kirim terbantu hanya berjalan sesudah preview lengkap dan ketuk Kirim sekarang.",
            15f,
            R.color.duo_text,
            lineSpacing = 1.3f
        ))
        val steps = listOf(
            "Login enam ruang" to
                "Pilih Muse, Claude, atau Gemini di atas, lalu Leader atau Worker. " +
                "Login tiap ruang hanya di halaman resmi layanannya.",
            "Buat misi sekali" to
                "Di Koordinasi, ketuk Buat misi. Isi judul, tujuan, batas kerja, bukti hasil, " +
                "hal dilarang, prioritas, Leader, dan satu atau dua Worker.",
            "Brief dibuat otomatis" to
                "Aplikasi menyusun brief rapi untuk tiap Worker sesuai peran template: " +
                "Muse Leader koordinator, Claude Worker coding dan review, Gemini Worker riset dan ide. " +
                "Peran bisa diubah lewat Ubah label dan status akun.",
            "Kirim terbantu satu konfirmasi" to
                "Ketuk Kirim ke Worker, periksa preview lengkap, lalu Kirim sekarang. Triad membuka " +
                "ruangan exact, hanya mengisi composer kosong, dan menekan tombol kirim spesifik satu kali. " +
                "Bila tidak jelas, berhenti dan sediakan salin manual. Lampiran file tetap manual.",
            "Tandai hasil masuk" to
                "Setelah Worker membalas, kembali ke Koordinasi, ketuk Hasil masuk, dan tempel " +
                "ringkasan hasil atau bukti secara manual.",
            "Leader mereview" to
                "Ketuk Kirim ke Leader dan konfirmasi preview, atau salin manual. Sesudah keputusan " +
                "Leader, tandai Perlu perbaikan atau Selesai.",
            "Aksi berisiko berhenti" to
                "Submit, transaksi, posting, hapus data, ubah akun, dan pemakaian kredensial " +
                "tetap menunggu tiket eksplisit dari kamu.",
            "Notifikasi lokal" to
                "Aktifkan toggle notifikasi. Hasil masuk, perlu perbaikan, review selesai, " +
                "dan misi selesai memberi notifikasi dari status papan lokal."
        )
        steps.forEachIndexed { index, (title, text) ->
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.TOP
                setPadding(0, dp(12), 0, 0)
            }
            val number = FrameLayout(this).apply {
                background = rounded(R.color.duo_primary_soft, 999)
                addView(
                    duoText((index + 1).toString(), 13f, R.color.duo_primary, bold = true).apply {
                        gravity = Gravity.CENTER
                    },
                    FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT
                    )
                )
            }
            row.addView(number, LinearLayout.LayoutParams(dp(32), dp(32)).apply {
                marginEnd = dp(12)
            })
            val texts = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            texts.addView(duoText(title, 15f, R.color.duo_text, bold = true))
            texts.addView(duoText(text, 14f, R.color.duo_muted, lineSpacing = 1.28f).apply {
                setPadding(0, dp(3), 0, 0)
            })
            row.addView(texts, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            body.addView(row)
        }
        body.addView(duoText(
            "Batas jujur: kirim terbantu adalah otomasi WebView, bukan jalur resmi layanan. " +
                "Triad tidak membaca riwayat chat, cookie, atau storage, tidak mengirim diam diam, " +
                "dan tidak tahu sendiri bila kerja di dalam layanan selesai. Perubahan UI layanan " +
                "bisa membuat kirim terbantu berhenti; fallback salin manual tetap tersedia.",
            13f,
            R.color.duo_warning,
            bold = true,
            lineSpacing = 1.28f
        ).apply {
            background = rounded(R.color.duo_warning_surface, 16)
            setPadding(dp(14), dp(12), dp(14), dp(12))
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(16) }
        })
        MaterialAlertDialogBuilder(this)
            .setTitle("Mode Orkestra tanpa API key")
            .setView(scroll)
            .setPositiveButton("Mengerti", null)
            .setNeutralButton("Buka Koordinasi") { _, _ -> showCoordination() }
            .show()
    }

    private fun showSecurityInfo() {
        val body = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(24), dp(8), dp(24), dp(4))
        }
        listOf(
            DuoIcon.LOCK to "Enam sesi terpisah untuk Muse, Claude, dan Gemini Leader Worker. Bila profil WebView tidak didukung, mode multi akun ditolak.",
            DuoIcon.SHIELD to "Login hanya di domain resmi tiap layanan lewat HTTPS. Domain layanan lain keluar dari WebView. Error TLS menghentikan koneksi.",
            DuoIcon.PLUS to "Upload foto dan file memakai pemilih sistem. Aplikasi tidak meminta akses penyimpanan luas.",
            DuoIcon.REVIEW to "Kamera dan mikrofon hanya diminta saat halaman resmi membutuhkannya dan kamu menyetujui.",
            DuoIcon.BOARD to "Kirim terbantu hanya sesudah preview dan konfirmasi. Pemeriksaan DOM dibatasi composer dan tombol kirim spesifik, tanpa membaca riwayat chat.",
            DuoIcon.BELL to "Notifikasi hanya dari status tugas lokal, bukan dari membaca halaman Muse, Claude, atau Gemini.",
            DuoIcon.CHECK to "Tanpa cookie import, proxy, polling kuota, telemetri, atau cloud sync. Otomasi WebView kirim terbantu bisa dimatikan di Koordinasi."
        ).forEach { (icon, text) ->
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.TOP
                setPadding(0, dp(9), 0, dp(9))
            }
            row.addView(DuoIconView(this, icon, R.color.duo_primary),
                LinearLayout.LayoutParams(dp(24), dp(24)).apply { marginEnd = dp(12) })
            row.addView(duoText(text, 15f, R.color.duo_text, lineSpacing = 1.25f),
                LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            body.addView(row)
        }
        body.addView(duoText(
            "Tidak ada aplikasi pihak ketiga yang bisa menjamin bebas ban. Triad mengurangi risiko teknis, bukan menghapusnya.",
            13f, R.color.duo_warning, bold = true, lineSpacing = 1.25f
        ).apply {
            background = rounded(R.color.duo_warning_surface, 16)
            setPadding(dp(14), dp(12), dp(14), dp(12))
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(8) }
        })
        MaterialAlertDialogBuilder(this)
            .setTitle("Batas keamanan")
            .setView(body)
            .setPositiveButton("Mengerti", null)
            .show()
    }

    private fun coordinationView(): View {
        val scroll = ScrollView(this).apply {
            isFillViewport = true
            clipToPadding = false
        }
        val wide = resources.configuration.screenWidthDp >= 600
        val sidePadding = if (wide) 36 else 18
        val column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(sidePadding), dp(18), dp(sidePadding), dp(36))
        }
        scroll.addView(column)
        var delay = 0L
        fun addAnimated(view: View) {
            column.addView(view)
            DuoMotion.enter(view, delay)
            delay += 38
        }

        val heading = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val headingText = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        headingText.addView(duoText("Koordinasi", 26f, R.color.duo_text, bold = true))
        headingText.addView(duoText(
            "${OrchestraLogic.activeCount(state.missions)} misi aktif • " +
                "${TaskBoard.activeCount(state.tasks)} tugas aktif • " +
                "${TaskBoard.doneCount(state.tasks)} tugas selesai",
            13f,
            R.color.duo_muted
        ).apply { setPadding(0, dp(3), 0, 0) })
        heading.addView(brandLogo(54).apply {
            layoutParams = LinearLayout.LayoutParams(dp(54), dp(54)).apply { marginEnd = dp(14) }
        })
        heading.addView(
            headingText,
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        )
        addAnimated(heading)
        addAnimated(workDashboardView())
        addAnimated(handoffCard())
        orchestraViews().forEach { addAnimated(it) }

        val taskHeader = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(20), 0, dp(4))
        }
        val taskTitles = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        taskTitles.addView(duoText("Papan tugas", 21f, R.color.duo_text, bold = true))
        taskTitles.addView(duoText(
            "Prioritas tinggi tampil lebih dulu",
            13f, R.color.duo_muted
        ).apply { setPadding(0, dp(2), 0, 0) })
        taskHeader.addView(taskTitles, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        taskHeader.addView(duoButton("Tambah", primary = true) { taskDialog(null) }.apply {
            layoutParams = LinearLayout.LayoutParams(dp(116), dp(50))
        })
        addAnimated(taskHeader)
        addAnimated(filterRow())

        val visible = TaskBoard.visible(state.tasks, taskFilter)
        if (visible.isEmpty()) {
            addAnimated(emptyTasksView())
        } else {
            WorkGroup.entries.forEach { group ->
                val grouped = visible.filter { WorkGrouping.task(it.status) == group }
                if (grouped.isNotEmpty()) {
                    addAnimated(workGroupHeader(group, grouped.size, dark = false))
                    grouped.forEach { task -> addAnimated(taskCard(task)) }
                }
            }
        }

        addAnimated(sectionHeader("Catatan duet", "Tersimpan lokal dan terenkripsi"))
        val noteCard = duoCard()
        val noteBody = cardBody(noteCard)
        val noteInput = input(
            "Catatan koordinasi",
            state.coordinationNote,
            multiLine = true,
            helper = "Keputusan, bukti, atau konteks yang perlu diingat enam ruang."
        )
        noteBody.addView(noteInput.first)
        noteBody.addView(duoButton("Simpan catatan") {
            state.coordinationNote = noteInput.second.text?.toString().orEmpty()
            saveState("Catatan tersimpan lokal terenkripsi.")
        }.apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(50)
            ).apply { topMargin = dp(10) }
        })
        addAnimated(noteCard)

        val safetyRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = rounded(R.color.duo_primary_soft, 28)
            setPadding(dp(13), dp(8), dp(10), dp(8))
            isClickable = true
            isFocusable = true
            contentDescription = "Buka penjelasan batas keamanan"
            setOnClickListener { showSecurityInfo() }
        }
        safetyRow.addView(DuoIconView(this, DuoIcon.SHIELD, R.color.duo_primary),
            LinearLayout.LayoutParams(dp(26), dp(26)).apply { marginEnd = dp(12) })
        val safetyText = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        safetyText.addView(duoText("Kirim terbantu tetap terkendali", 15f, R.color.duo_text, bold = true))
        safetyText.addView(duoText(
            "Preview dan konfirmasi wajib. Salin manual tetap tersedia.",
            13f, R.color.duo_muted
        ).apply { setPadding(0, dp(2), 0, 0) })
        safetyRow.addView(safetyText, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        safetyRow.addView(DuoIconView(this, DuoIcon.ARROW, R.color.duo_primary),
            LinearLayout.LayoutParams(dp(22), dp(22)))
        addAnimated(compactCoordinationSettings())
        addAnimated(safetyRow.apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(16) }
        })
        return scroll
    }

    private data class DashboardItem(
        val group: WorkGroup,
        val title: String,
        val meta: String,
        val status: String,
        val action: () -> Unit
    )

    private fun workGroupHeader(group: WorkGroup, count: Int, dark: Boolean): View {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(16), 0, dp(5))
        }
        row.addView(duoText(
            group.label,
            13f,
            if (dark) R.color.duo_dashboard_muted else R.color.duo_muted,
            bold = true
        ), LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        row.addView(duoText(
            count.toString(),
            12f,
            if (dark) R.color.duo_dashboard_muted else R.color.duo_muted,
            bold = true
        ))
        return row
    }

    private fun dashboardPill(label: String, selected: Boolean, action: () -> Unit): TextView =
        duoText(label, 12f, if (selected) R.color.duo_background else R.color.duo_text, bold = false).apply {
            gravity = Gravity.CENTER
            background = rounded(
                if (selected) R.color.duo_text else R.color.duo_surface_variant,
                999,
                R.color.duo_outline
            )
            setPadding(dp(16), dp(8), dp(16), dp(8))
            minHeight = dp(48)
            isClickable = true
            isFocusable = true
            contentDescription = if (selected) "Filter $label aktif" else "Filter kerja $label"
            setOnClickListener { action() }
            DuoMotion.pressable(this)
        }

    private fun dashboardRow(item: DashboardItem): View {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(2), dp(10), dp(2), dp(10))
            isClickable = true
            isFocusable = true
            contentDescription = "${item.title}, ${item.meta}, ${item.status}"
            setOnClickListener { item.action() }
            DuoMotion.pressable(this)
        }
        val indicatorColor = when (item.group) {
            WorkGroup.WAITING -> R.color.duo_text_tertiary
            WorkGroup.PROCESSING -> R.color.duo_warning
            WorkGroup.DONE -> R.color.duo_success
        }
        row.addView(View(this).apply {
            background = rounded(indicatorColor, 999)
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }, LinearLayout.LayoutParams(dp(8), dp(8)).apply { marginEnd = dp(12) })
        val texts = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        texts.addView(duoText(item.title, 14f, R.color.duo_text, bold = false).apply {
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        })
        texts.addView(duoText(item.meta, 12f, R.color.duo_text_tertiary).apply {
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            setPadding(0, dp(3), 0, 0)
        })
        row.addView(texts, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        val statusColors = when (item.group) {
            WorkGroup.WAITING -> R.color.duo_surface_variant to R.color.duo_text_tertiary
            WorkGroup.PROCESSING -> R.color.duo_warning_surface to R.color.duo_warning
            WorkGroup.DONE -> R.color.duo_success_soft to R.color.duo_success
        }
        row.addView(chip(item.status, statusColors.first, statusColors.second))
        return row
    }

    private fun workDashboardView(): View {
        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = rounded(R.color.duo_surface, 20, R.color.duo_outline)
            setPadding(dp(16), dp(16), dp(16), dp(16))
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { setMargins(0, dp(14), 0, dp(8)) }
        }
        val titleRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val titles = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        titles.addView(duoText("Kerja", 22f, R.color.duo_text, bold = false))
        titles.addView(duoText(
            "Ringkasan misi, Handoff, dan tugas",
            12f, R.color.duo_text_tertiary
        ).apply { setPadding(0, dp(3), 0, 0) })
        titleRow.addView(titles, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        titleRow.addView(brandLogo(42), LinearLayout.LayoutParams(dp(42), dp(42)))
        panel.addView(titleRow)

        val filters = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(14), 0, dp(2))
        }
        val options = listOf<Pair<String, WorkGroup?>>(
            "Semua" to null,
            "Menunggu" to WorkGroup.WAITING,
            "Diproses" to WorkGroup.PROCESSING,
            "Selesai" to WorkGroup.DONE
        )
        options.forEachIndexed { index, (label, group) ->
            filters.addView(dashboardPill(label, dashboardGroupFilter == group) {
                dashboardGroupFilter = group
                showCoordination(animate = false)
            }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(48)).apply {
                if (index > 0) marginStart = dp(7)
            })
        }
        panel.addView(HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            clipToPadding = false
            addView(filters)
        })

        val items = buildList {
            state.missions.forEach { mission ->
                add(DashboardItem(
                    WorkGrouping.mission(mission.status),
                    mission.title,
                    "Misi · Leader ${mission.leader.displayName}",
                    mission.status.label
                ) { showMissionDetail(mission) })
            }
            handoffFiles.forEach { file ->
                add(DashboardItem(
                    WorkGrouping.handoff(file.status),
                    file.title.ifBlank { file.code },
                    "${file.sender} · ${file.code} · ${HandoffLogic.formatTime(file.createdAt)}",
                    file.status
                ) { showHandoffDetail(file) })
            }
            state.tasks.forEach { task ->
                add(DashboardItem(
                    WorkGrouping.task(task.status),
                    task.title,
                    "Tugas · ${task.target.displayName}",
                    task.status.label
                ) { taskDialog(task) })
            }
        }
        val groups = dashboardGroupFilter?.let(::listOf) ?: WorkGroup.entries
        groups.forEach { group ->
            val grouped = items.filter { it.group == group }
            panel.addView(workGroupHeader(group, grouped.size, dark = true))
            if (grouped.isEmpty()) {
                panel.addView(duoText(
                    "Tidak ada item ${group.label.lowercase()}.",
                    13f, R.color.duo_dashboard_muted
                ).apply { setPadding(dp(30), dp(5), 0, dp(7)) })
            } else {
                grouped.take(6).forEach { panel.addView(dashboardRow(it)) }
                if (grouped.size > 6) {
                    panel.addView(duoText(
                        "+${grouped.size - 6} item lain di bagian bawah.",
                        12f, R.color.duo_dashboard_muted
                    ).apply { setPadding(dp(30), dp(4), 0, dp(4)) })
                }
            }
        }
        return panel
    }

    private fun compactSettingRow(
        title: String,
        subtitle: String,
        checked: Boolean? = null,
        onChecked: ((Boolean) -> Unit)? = null,
        action: (() -> Unit)? = null
    ): View {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(11), 0, dp(11))
            if (action != null) {
                isClickable = true
                isFocusable = true
                contentDescription = title
                setOnClickListener { action() }
                DuoMotion.pressable(this)
            }
        }
        val texts = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        texts.addView(duoText(title, 15f, R.color.duo_text, bold = true))
        texts.addView(duoText(subtitle, 12.5f, R.color.duo_muted, lineSpacing = 1.22f).apply {
            setPadding(0, dp(3), 0, 0)
        })
        row.addView(texts, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        if (checked != null && onChecked != null) {
            row.addView(MaterialSwitch(this).apply {
                isChecked = checked
                contentDescription = title
                setOnCheckedChangeListener { _, value -> onChecked(value) }
            }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(48)))
        } else {
            row.addView(DuoIconView(this, DuoIcon.ARROW, R.color.duo_muted),
                LinearLayout.LayoutParams(dp(22), dp(22)))
        }
        return row
    }

    private fun compactCoordinationSettings(): View {
        val wrap = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        wrap.addView(sectionHeader("Pengaturan koordinasi", "Akses penting tanpa tumpukan kartu"))
        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(duoColor(R.color.duo_background))
            setPadding(dp(18), dp(6), dp(18), dp(6))
        }
        panel.addView(compactSettingRow(
            "Mode Orkestra tanpa API key",
            "Lihat langkah Leader, Worker, review, dan kirim terbantu."
        ) { showCoordinationGuide() })
        panel.addView(compactSettingRow(
            "Kirim terbantu",
            "Preview lengkap dan satu konfirmasi tetap wajib.",
            checked = state.assistedSendEnabled,
            onChecked = { checked ->
                state.assistedSendEnabled = checked
                saveState(
                    if (checked) "Kirim terbantu aktif. Preview dan konfirmasi tetap wajib."
                    else "Kirim terbantu mati. Salin manual tetap tersedia."
                )
            }
        ))
        panel.addView(compactSettingRow(
            "Notifikasi kerja selesai",
            "Hanya dari status lokal yang kamu tandai.",
            checked = state.notificationsEnabled && taskNotifications.permissionGranted(),
            onChecked = { checked ->
                if (checked) enableNotifications() else {
                    state.notificationsEnabled = false
                    saveState("Notifikasi kerja selesai mati.")
                }
            }
        ))
        panel.addView(compactSettingRow(
            "Update tanpa login ulang",
            currentVersionText()
        ) { showUpdateGuide() })
        wrap.addView(panel)
        return wrap
    }

    private fun showMissionDetail(mission: OrchestraMission) {
        val body = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(24), dp(8), dp(24), dp(8))
        }
        fun detail(label: String, value: String) {
            if (value.isBlank()) return
            body.addView(duoText(label, 12.5f, R.color.duo_muted, bold = true).apply {
                setPadding(0, dp(14), 0, dp(4))
            })
            body.addView(duoText(value, 14.5f, R.color.duo_text, lineSpacing = 1.3f).apply {
                setTextIsSelectable(true)
            })
        }
        detail("Status", "${mission.status.label} · Prioritas ${mission.priority.label}")
        detail("Leader", mission.leader.displayName)
        detail("Tujuan", mission.goal)
        detail("Batas kerja", mission.boundaries)
        detail("Bukti diminta", mission.evidence)
        detail("Hal dilarang", mission.forbidden)
        mission.assignments.forEach { assignment ->
            detail(
                assignment.worker.displayName,
                buildString {
                    append("Status: ${assignment.status.label}")
                    append("\nPeran: ")
                    append(RoleTemplates.effectiveRole(
                        assignment.worker,
                        state.accounts.getValue(assignment.worker).role
                    ))
                    if (assignment.resultSummary.isNotBlank()) {
                        append("\n\nHasil:\n${assignment.resultSummary}")
                    }
                    if (assignment.reviewNote.isNotBlank()) {
                        append("\n\nReview:\n${assignment.reviewNote}")
                    }
                }
            )
        }
        MaterialAlertDialogBuilder(this)
            .setTitle(mission.title)
            .setView(ScrollView(this).apply { addView(body) })
            .setPositiveButton("Tutup", null)
            .show()
    }

    private fun handoffCard(): View {
        val wrap = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { setMargins(0, dp(12), 0, dp(4)) }
        }
        val heading = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val titles = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        titles.addView(duoText("Triad Handoff", 21f, R.color.duo_text, bold = true))
        val syncText = if (handoffLastSyncMillis > 0L) {
            " · sinkron ${HandoffLogic.formatTime(java.time.Instant.ofEpochMilli(handoffLastSyncMillis).toString())}"
        } else ""
        val connectionText = when {
            handoffOperationText != null -> handoffOperationText.orEmpty()
            handoffCredentials.loggedIn -> "Terhubung$syncText"
            handoffSetupRequired -> "Setup passphrase belum dibuat"
            else -> "Belum terhubung"
        }
        titles.addView(duoText(connectionText, 12.5f, R.color.duo_muted).apply {
            maxLines = 2
            ellipsize = TextUtils.TruncateAt.END
            setPadding(0, dp(3), 0, 0)
        })
        heading.addView(titles, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        heading.addView(View(this).apply {
            background = rounded(
                if (handoffCredentials.loggedIn) R.color.duo_success else R.color.duo_muted,
                999
            )
            contentDescription = connectionText
        }, LinearLayout.LayoutParams(dp(10), dp(10)))
        wrap.addView(heading)

        if (!handoffCredentials.loggedIn) {
            wrap.addView(duoText(
                "Login sekali dengan passphrase Handoff. Sesi disimpan terenkripsi lokal dan tidak ditulis ke log.",
                13f, R.color.duo_muted, lineSpacing = 1.25f
            ).apply { setPadding(0, dp(10), 0, 0) })
            wrap.addView(duoButton(
                if (handoffSetupRequired) "Buat passphrase" else "Login Handoff",
                primary = true
            ) { showHandoffAuthDialog() }.apply {
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, dp(56)
                ).apply { topMargin = dp(12) }
            })
            wrap.addView(duoButton("Buka Handoff") { openHandoffWeb() }.apply {
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, dp(48)
                ).apply { topMargin = dp(8) }
            })
            return wrap
        }

        wrap.addView(duoButton("Upload paket", primary = true) {
            showHandoffUploadDialog()
        }.apply {
            isEnabled = !handoffLoading
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(58)
            ).apply { topMargin = dp(14) }
        })
        val pendingCount = handoffPendingUploads + if (pendingHandoffUpload != null) 1 else 0
        val progressText = when {
            handoffOperationText != null ->
                "${handoffOperationText} · $pendingCount file tertunda"
            pendingCount > 0 -> "$pendingCount file tertunda"
            else -> "Tidak ada unggahan tertunda"
        }
        wrap.addView(duoText(progressText, 12.5f, R.color.duo_muted).apply {
            setPadding(0, dp(8), 0, 0)
        })
        if (handoffLoading) {
            wrap.addView(ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
                isIndeterminate = true
                contentDescription = progressText
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, dp(8)
                ).apply { topMargin = dp(6) }
            })
        }
        val secondary = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(8), 0, 0)
        }
        secondary.addView(duoButton("Refresh") { refreshHandoff(showMessage = true) }.apply {
            isEnabled = !handoffLoading
        }, LinearLayout.LayoutParams(0, dp(48), 1f).apply { marginEnd = dp(7) })
        secondary.addView(duoButton("Buka Handoff") { openHandoffWeb() },
            LinearLayout.LayoutParams(0, dp(48), 1.25f).apply { marginEnd = dp(7) })
        secondary.addView(duoButton("Logout", danger = true) { logoutHandoff() }.apply {
            isEnabled = !handoffLoading
        }, LinearLayout.LayoutParams(0, dp(48), 0.8f))
        wrap.addView(secondary)

        val notifyRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(10), 0, dp(2))
        }
        val notifyText = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        notifyText.addView(duoText("Notifikasi file baru", 14f, R.color.duo_text, bold = true))
        notifyText.addView(duoText(
            "Cek sekitar tiap 15 menit. Refresh manual tetap tersedia.",
            12f, R.color.duo_muted
        ).apply { setPadding(0, dp(2), 0, 0) })
        notifyRow.addView(notifyText, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        notifyRow.addView(MaterialSwitch(this).apply {
            isChecked = handoffCredentials.notificationsEnabled && taskNotifications.permissionGranted()
            contentDescription = "Aktifkan notifikasi file baru Triad Handoff"
            setOnCheckedChangeListener { _, checked -> setHandoffNotifications(checked) }
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(48)))
        wrap.addView(notifyRow)

        wrap.addView(duoText("Aktivitas", 16f, R.color.duo_text, bold = true).apply {
            setPadding(0, dp(14), 0, dp(2))
        })
        wrap.addView(handoffFilterRow(
            listOf(null to "Semua", "Leader" to "Leader", "Worker" to "Worker", "User" to "User"),
            handoffSenderFilter
        ) { selected ->
            handoffSenderFilter = selected
            if (coordinationOpen) showCoordination(animate = false)
        })
        wrap.addView(handoffFilterRow(
            listOf<Pair<String?, String>>(null to "Semua status") + HandoffLogic.statuses.map { it to it },
            handoffStatusFilter
        ) { selected ->
            handoffStatusFilter = selected
            if (coordinationOpen) showCoordination(animate = false)
        })

        val visibleHandoffFiles = HandoffLogic.filterFiles(
            handoffFiles, handoffSenderFilter, handoffStatusFilter
        )
        if (visibleHandoffFiles.isEmpty()) {
            wrap.addView(duoText(
                when {
                    handoffLoading -> "Mengambil aktivitas terbaru..."
                    handoffFiles.isEmpty() -> "Belum ada aktivitas. Upload paket atau ketuk Refresh."
                    else -> "Tidak ada aktivitas yang cocok dengan filter ini."
                },
                13f, R.color.duo_muted, lineSpacing = 1.25f
            ).apply { setPadding(0, dp(12), 0, dp(8)) })
        } else {
            visibleHandoffFiles.take(12).forEach { file -> wrap.addView(handoffFileRow(file)) }
            if (visibleHandoffFiles.size > 12) {
                wrap.addView(duoText(
                    "Menampilkan 12 aktivitas terbaru dari ${visibleHandoffFiles.size}. Buka Handoff untuk daftar lengkap.",
                    12f, R.color.duo_muted
                ).apply { setPadding(0, dp(8), 0, 0) })
            }
        }
        return wrap
    }

    private fun handoffFilterRow(
        options: List<Pair<String?, String>>,
        selected: String?,
        onSelected: (String?) -> Unit
    ): View {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(8), 0, 0)
        }
        options.forEach { (value, label) ->
            val active = value == selected
            row.addView(duoButton(label, primary = active) { onSelected(value) }.apply {
                minHeight = dp(42)
                textSize = 12.5f
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(42)).apply {
                    marginEnd = dp(7)
                }
            })
        }
        return HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            clipToPadding = false
            addView(row)
        }
    }

    private fun handoffFileRow(file: HandoffFile): View {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(11), 0, dp(11))
            isClickable = true
            isFocusable = true
            contentDescription = "Detail ${file.code}, ${file.sender}, ${file.status}"
            setOnClickListener { showHandoffDetail(file) }
            DuoMotion.pressable(this)
        }
        val initial = when (file.sender) {
            "Leader" -> "L"
            "Worker" -> "W"
            else -> "U"
        }
        val avatarColors = when (file.sender) {
            "Leader" -> R.color.duo_primary_soft to R.color.duo_primary
            "Worker" -> R.color.duo_secondary_soft to R.color.duo_secondary
            else -> R.color.duo_blue_soft to R.color.duo_primary
        }
        row.addView(duoText(initial, 15f, avatarColors.second, bold = true).apply {
            gravity = Gravity.CENTER
            background = rounded(avatarColors.first, 999)
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }, LinearLayout.LayoutParams(dp(42), dp(42)).apply { marginEnd = dp(12) })
        val action = when (file.status) {
            "Hasil masuk" -> "mengunggah hasil"
            "Brief" -> "mengirim brief"
            "Dikerjakan" -> "mengerjakan paket"
            "Direview" -> "mereview paket"
            "Perlu revisi" -> "meminta revisi"
            "Selesai" -> "menyelesaikan paket"
            else -> "memperbarui paket"
        }
        val texts = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        texts.addView(duoText(
            "${file.sender} $action ${file.code}",
            14.5f, R.color.duo_text, bold = true
        ).apply {
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        })
        texts.addView(duoText(
            file.title.ifBlank { file.filename },
            13f, R.color.duo_muted
        ).apply {
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            setPadding(0, dp(3), 0, 0)
        })
        row.addView(texts, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        val meta = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.END
        }
        meta.addView(duoText(
            HandoffLogic.formatTime(file.createdAt),
            11.5f, R.color.duo_muted
        ).apply { gravity = Gravity.END })
        meta.addView(duoText(file.status, 11.5f, R.color.duo_primary, bold = true).apply {
            gravity = Gravity.END
            setPadding(0, dp(3), 0, 0)
        })
        row.addView(meta)
        return row
    }

    private fun showHandoffDetail(file: HandoffFile) {
        val body = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(24), dp(8), dp(24), dp(8))
        }
        fun detail(label: String, value: String) {
            if (value.isBlank()) return
            body.addView(duoText(label, 12.5f, R.color.duo_muted, bold = true).apply {
                setPadding(0, dp(14), 0, dp(4))
            })
            body.addView(duoText(value, 14.5f, R.color.duo_text, lineSpacing = 1.3f).apply {
                setTextIsSelectable(true)
            })
        }
        detail("Kode misi", file.code)
        detail("Judul", file.title)
        detail("Pengirim dan status", "${file.sender} · ${file.status}")
        detail("Waktu", HandoffLogic.formatTime(file.createdAt))
        detail("Nama file", file.filename)
        detail("Ukuran", HandoffLogic.formatSize(file.size))
        detail("SHA256", file.sha256)
        detail("Catatan", file.note)
        MaterialAlertDialogBuilder(this)
            .setTitle(file.code.ifBlank { "Detail Handoff" })
            .setView(ScrollView(this).apply { addView(body) })
            .setPositiveButton("Download") { _, _ -> downloadHandoffFile(file) }
            .setNegativeButton("Tutup", null)
            .show()
    }

    private fun openHandoffWeb() {
        runCatching {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(HandoffLogic.BASE_URL + "/")))
        }.onFailure { snack("Browser untuk membuka Triad Handoff tidak ditemukan.") }
    }

    private fun setHandoffNotifications(enabled: Boolean) {
        if (!enabled) {
            val result = HandoffPolling.disable(this, handoffCredentials)
            snack(
                if (result.success) "Notifikasi file Handoff mati."
                else "Notifikasi file Handoff mati. Kode diagnostik: ${result.diagnosticCode}"
            )
            if (coordinationOpen) showCoordination(animate = false)
            return
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !taskNotifications.permissionGranted()) {
            pendingHandoffNotificationEnable = true
            try {
                notificationPermissionLauncher.launch(android.Manifest.permission.POST_NOTIFICATIONS)
            } catch (_: Throwable) {
                pendingHandoffNotificationEnable = false
                HandoffPolling.disable(this, handoffCredentials)
                handoffStatusText = "Izin notifikasi tidak bisa dibuka. Kode diagnostik: handoff-permission-launch-failed"
                snack(handoffStatusText)
                if (coordinationOpen) showCoordination(animate = false)
            }
            return
        }
        val result = HandoffPolling.enable(this, handoffCredentials)
        if (result.success) {
            snack("Notifikasi file Handoff aktif tiap sekitar 15 menit.")
        } else {
            handoffStatusText = "Notifikasi Handoff tidak aktif. Kode diagnostik: ${result.diagnosticCode}"
            snack(handoffStatusText)
        }
        if (coordinationOpen) showCoordination(animate = false)
    }

    private fun showHandoffAuthDialog() {
        handoffLoading = true
        handoffOperationText = "Memeriksa status Handoff"
        handoffStatusText = "Memeriksa status Triad Handoff..."
        if (coordinationOpen) showCoordination(animate = false)
        Thread {
            val result = runCatching { handoffApi.status("") }
            runOnUiThread {
                handoffLoading = false
                handoffOperationText = null
                result.onSuccess { (setupRequired, _) ->
                    handoffSetupRequired = setupRequired
                    handoffStatusText = if (setupRequired) "Setup passphrase pertama belum dibuat." else "Belum login."
                    showHandoffPassphraseDialog(setupRequired)
                }.onFailure {
                    handoffStatusText = "Triad Handoff tidak terjangkau. Periksa koneksi lalu coba lagi."
                    snack(handoffStatusText)
                    if (coordinationOpen) showCoordination(animate = false)
                }
            }
        }.start()
    }

    private fun showHandoffPassphraseDialog(setupRequired: Boolean) {
        val form = formColumn()
        val passphrase = input(
            "Passphrase Handoff", "",
            helper = "Minimal 12 karakter. Disimpan terenkripsi lokal, tidak dilog."
        )
        passphrase.second.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
        form.addView(passphrase.first)
        val confirm = if (setupRequired) {
            input("Ulangi passphrase", "").also {
                it.second.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
                form.addView(it.first)
            }
        } else null
        MaterialAlertDialogBuilder(this)
            .setTitle(if (setupRequired) "Buat passphrase Handoff" else "Login Triad Handoff")
            .setMessage(if (setupRequired) "Passphrase ini mengunci semua paket. Simpan di password manager, tidak ada pemulihan otomatis." else "Masukkan passphrase yang sama dengan tempat serah terima.")
            .setView(form)
            .setNegativeButton("Batal", null)
            .setPositiveButton(if (setupRequired) "Buat dan masuk" else "Masuk") { _, _ ->
                val value = passphrase.second.text?.toString().orEmpty()
                if (!HandoffLogic.validPassphrase(value)) {
                    snack("Passphrase harus 12 sampai 256 karakter.")
                    return@setPositiveButton
                }
                if (setupRequired && value != confirm?.second?.text?.toString().orEmpty()) {
                    snack("Passphrase tidak sama.")
                    return@setPositiveButton
                }
                authenticateHandoff(value, setupRequired)
            }
            .show()
    }

    private fun authenticateHandoff(passphrase: String, setupRequired: Boolean) {
        handoffLoading = true
        handoffOperationText = if (setupRequired) "Membuat sesi Handoff" else "Login Handoff"
        handoffStatusText = if (setupRequired) "Membuat passphrase dan sesi..." else "Login ke Triad Handoff..."
        if (coordinationOpen) showCoordination(animate = false)
        Thread {
            val result = runCatching {
                if (setupRequired) handoffApi.setup(passphrase) else handoffApi.login(passphrase)
            }
            runOnUiThread {
                handoffLoading = false
                handoffOperationText = null
                result.onSuccess { token ->
                    handoffCredentials = handoffCredentials.copy(
                        passphrase = passphrase,
                        token = token,
                        baselineReady = false,
                        knownIds = mutableSetOf()
                    )
                    handoffStore.save(handoffCredentials)
                    handoffSetupRequired = false
                    handoffStatusText = "Terhubung. Mengambil file terbaru..."
                    if (handoffCredentials.notificationsEnabled) {
                        val result = HandoffPolling.schedule(this, handoffCredentials)
                        if (!result.success) {
                            HandoffPolling.disable(this, handoffCredentials)
                            handoffStatusText = "Terhubung. Notifikasi Handoff dimatikan aman. Kode diagnostik: ${result.diagnosticCode}"
                        }
                    }
                    refreshHandoff(showMessage = true, force = true)
                }.onFailure { error ->
                    handoffStatusText = error.message ?: "Login Triad Handoff gagal."
                    snack(handoffStatusText)
                    if (coordinationOpen) showCoordination(animate = false)
                }
            }
        }.start()
    }

    private fun refreshHandoff(showMessage: Boolean, force: Boolean = false) {
        if (!handoffCredentials.loggedIn || (handoffLoading && !force)) return
        handoffLoading = true
        handoffOperationText = "Menyinkronkan aktivitas"
        handoffLastRefreshMillis = System.currentTimeMillis()
        handoffStatusText = "Mengambil file masuk dan keluar terbaru..."
        Thread {
            val result = runCatching {
                try {
                    handoffApi.files(handoffCredentials.token)
                } catch (error: HandoffException) {
                    if (error.statusCode != 401) throw error
                    val token = handoffApi.login(handoffCredentials.passphrase)
                    handoffCredentials.token = token
                    handoffStore.save(handoffCredentials)
                    handoffApi.files(token)
                }
            }
            runOnUiThread {
                handoffLoading = false
                handoffOperationText = null
                result.onSuccess { files ->
                    handoffFiles = files
                    handoffCredentials.knownIds = files.mapTo(mutableSetOf()) { it.id }
                    handoffCredentials.baselineReady = true
                    handoffStore.save(handoffCredentials)
                    handoffLastSyncMillis = System.currentTimeMillis()
                    handoffStatusText = "Terhubung · ${files.size} file · diperbarui ${HandoffLogic.formatTime(java.time.Instant.now().toString())}"
                    if (showMessage) snack("Daftar Triad Handoff diperbarui.")
                }.onFailure { error ->
                    handoffStatusText = error.message ?: "Refresh Triad Handoff gagal."
                    if (showMessage) snack(handoffStatusText)
                }
                if (coordinationOpen) showCoordination(animate = false)
            }
        }.start()
    }

    private fun showHandoffUploadDialog() {
        val form = formColumn()
        val code = input("Kode misi", "", helper = "Contoh MSC-003")
        val title = input("Judul paket", "")
        val sender = input("Pengirim", "Worker", helper = "Worker, Leader, atau User")
        val status = input("Status", "Hasil masuk", helper = HandoffLogic.statuses.joinToString(", "))
        val note = input("Catatan", "", multiLine = true)
        listOf(code, title, sender, status, note).forEach { form.addView(it.first) }
        MaterialAlertDialogBuilder(this)
            .setTitle("Upload ke Triad Handoff")
            .setMessage("Pilih file maksimal 20 MB. Jangan unggah password, cookie, token, atau private key.")
            .setView(form)
            .setNegativeButton("Batal", null)
            .setPositiveButton("Pilih file") { _, _ ->
                val draft = HandoffUploadDraft(
                    code = HandoffLogic.normalizeCode(code.second.text?.toString().orEmpty()),
                    title = title.second.text?.toString().orEmpty().trim(),
                    sender = sender.second.text?.toString().orEmpty().trim()
                        .replaceFirstChar { if (it.isLowerCase()) it.titlecase() else it.toString() },
                    status = status.second.text?.toString().orEmpty().trim(),
                    note = note.second.text?.toString().orEmpty().trim()
                )
                if (!HandoffLogic.validDraft(draft)) {
                    snack("Kode, judul, pengirim, atau status belum valid.")
                    return@setPositiveButton
                }
                pendingHandoffUpload = draft
                handoffFileLauncher.launch(arrayOf("*/*"))
            }
            .show()
    }

    private fun uploadHandoffFile(uri: Uri, draft: HandoffUploadDraft) {
        var filename = "berkas-handoff"
        var size = -1L
        contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) {
                val nameIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                val sizeIndex = cursor.getColumnIndex(OpenableColumns.SIZE)
                if (nameIndex >= 0) filename = cursor.getString(nameIndex) ?: filename
                if (sizeIndex >= 0 && !cursor.isNull(sizeIndex)) size = cursor.getLong(sizeIndex)
            }
        }
        if (size > HandoffLogic.MAX_FILE_BYTES) {
            snack("File melewati 20 MB.")
            return
        }
        val mime = contentResolver.getType(uri) ?: "application/octet-stream"
        handoffLoading = true
        handoffPendingUploads += 1
        handoffOperationText = "Mengunggah $filename"
        handoffStatusText = "Mengunggah $filename..."
        if (coordinationOpen) showCoordination(animate = false)
        Thread {
            val result = runCatching {
                val input = contentResolver.openInputStream(uri) ?: throw HandoffException("File tidak bisa dibaca.")
                handoffApi.upload(handoffCredentials.token, draft, filename, mime, size, input)
            }
            runOnUiThread {
                handoffLoading = false
                handoffOperationText = null
                handoffPendingUploads = (handoffPendingUploads - 1).coerceAtLeast(0)
                result.onSuccess { file ->
                    handoffFiles = listOf(file) + handoffFiles.filterNot { it.id == file.id }
                    handoffCredentials.knownIds += file.id
                    handoffCredentials.baselineReady = true
                    handoffStore.save(handoffCredentials)
                    handoffLastSyncMillis = System.currentTimeMillis()
                    handoffStatusText = "Terhubung · upload ${file.code} selesai"
                    snack("Paket ${file.code} tersimpan di Triad Handoff.")
                }.onFailure { error ->
                    handoffStatusText = error.message ?: "Upload Triad Handoff gagal."
                    snack(handoffStatusText)
                }
                if (coordinationOpen) showCoordination(animate = false)
            }
        }.start()
    }

    private fun downloadHandoffFile(file: HandoffFile) {
        handoffLoading = true
        handoffOperationText = "Mengunduh ${file.code}"
        handoffStatusText = "Mengunduh ${file.filename}..."
        if (coordinationOpen) showCoordination(animate = false)
        Thread {
            val result = runCatching {
                val safeName = HandoffLogic.safeDownloadName(file.filename)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    val values = ContentValues().apply {
                        put(MediaStore.Downloads.DISPLAY_NAME, safeName)
                        put(MediaStore.Downloads.MIME_TYPE, file.contentType.ifBlank { "application/octet-stream" })
                        put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
                        put(MediaStore.Downloads.IS_PENDING, 1)
                    }
                    val uri = contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                        ?: throw HandoffException("Folder Download tidak bisa dibuka.")
                    try {
                        val output = contentResolver.openOutputStream(uri) ?: throw HandoffException("File Download tidak bisa dibuat.")
                        output.use { handoffApi.download(handoffCredentials.token, file, it) }
                        values.clear()
                        values.put(MediaStore.Downloads.IS_PENDING, 0)
                        contentResolver.update(uri, values, null, null)
                    } catch (error: Exception) {
                        contentResolver.delete(uri, null, null)
                        throw error
                    }
                } else {
                    val dir = getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS)
                        ?: throw HandoffException("Folder Download aplikasi tidak tersedia.")
                    dir.mkdirs()
                    var target = File(dir, safeName)
                    var suffix = 1
                    while (target.exists()) {
                        val dot = safeName.lastIndexOf('.')
                        val base = if (dot > 0) safeName.substring(0, dot) else safeName
                        val ext = if (dot > 0) safeName.substring(dot) else ""
                        target = File(dir, "$base (${suffix++})$ext")
                    }
                    target.outputStream().use { handoffApi.download(handoffCredentials.token, file, it) }
                }
                safeName
            }
            runOnUiThread {
                handoffLoading = false
                handoffOperationText = null
                result.onSuccess { name ->
                    handoffStatusText = "Terhubung · $name selesai di folder Download"
                    snackWithDownloadsAction("Unduhan $name selesai di folder Download.")
                }.onFailure { error ->
                    handoffStatusText = error.message ?: "Download Triad Handoff gagal."
                    snack(handoffStatusText)
                }
                if (coordinationOpen) showCoordination(animate = false)
            }
        }.start()
    }

    private fun logoutHandoff() {
        val token = handoffCredentials.token
        handoffLoading = true
        handoffOperationText = "Logout Handoff"
        handoffStatusText = "Logout dan menghapus sesi lokal..."
        if (coordinationOpen) showCoordination(animate = false)
        Thread {
            if (token.isNotBlank()) runCatching { handoffApi.logout(token) }
            runOnUiThread {
                handoffLoading = false
                handoffOperationText = null
                handoffStore.clearSession()
                handoffCredentials = handoffStore.load()
                handoffFiles = emptyList()
                handoffLastSyncMillis = 0L
                handoffStatusText = "Belum login. Sesi lokal sudah dihapus."
                HandoffPolling.cancel(this)
                snack("Logout Triad Handoff selesai.")
                if (coordinationOpen) showCoordination(animate = false)
            }
        }.start()
    }

    private fun coordinationGuideCard(): View {
        val card = duoCard()
        val body = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(15), dp(16), dp(15))
        }
        val top = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        top.addView(
            DuoIconView(this, DuoIcon.SEND, R.color.duo_primary),
            LinearLayout.LayoutParams(dp(26), dp(26)).apply { marginEnd = dp(12) }
        )
        val titles = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        titles.addView(duoText("Mode Orkestra tanpa API key", 16f, R.color.duo_text, bold = true))
        titles.addView(duoText(
            "Buat misi sekali, brief Worker dibuat otomatis, kirim terbantu satu konfirmasi, Leader mereview.",
            13f,
            R.color.duo_muted,
            lineSpacing = 1.25f
        ).apply { setPadding(0, dp(3), 0, 0) })
        top.addView(titles, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        body.addView(top)
        body.addView(duoButton("Lihat langkahnya", primary = true) {
            showCoordinationGuide()
        }.apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                dp(50)
            ).apply { topMargin = dp(13) }
        })
        card.addView(body)
        return card
    }

    private fun assistedSendCard(): View {
        val card = duoCard()
        val body = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(14), dp(16), dp(14))
        }
        val top = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        top.addView(
            DuoIconView(this, DuoIcon.SEND, R.color.duo_primary),
            LinearLayout.LayoutParams(dp(26), dp(26)).apply { marginEnd = dp(12) }
        )
        val titles = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        titles.addView(duoText("Kirim terbantu", 16f, R.color.duo_text, bold = true))
        titles.addView(duoText(
            "Preview lengkap lalu satu ketuk Kirim sekarang. Bukan kirim diam diam.",
            13f, R.color.duo_muted, lineSpacing = 1.25f
        ).apply { setPadding(0, dp(3), 0, 0) })
        top.addView(titles, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        val toggle = MaterialSwitch(this).apply {
            isChecked = state.assistedSendEnabled
            contentDescription = "Aktifkan kirim terbantu Mode Orkestra"
            setOnCheckedChangeListener { _, checked ->
                state.assistedSendEnabled = checked
                saveState(
                    if (checked) "Kirim terbantu aktif. Preview dan konfirmasi tetap wajib."
                    else "Kirim terbantu mati. Salin manual tetap tersedia."
                )
            }
        }
        top.addView(toggle, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(48)))
        body.addView(top)
        body.addView(duoText(
            "Triad hanya mengisi composer kosong di ruangan exact dan menekan tombol kirim " +
                "spesifik satu kali. Bila composer berisi draf, tombol ambigu, atau UI berubah, " +
                "proses berhenti tanpa retry. Lampiran file tidak ikut terkirim.",
            12.5f, R.color.duo_muted, lineSpacing = 1.25f
        ).apply { setPadding(0, dp(10), 0, 0) })
        card.addView(body)
        return card
    }

    private fun notificationCard(): View {
        val card = duoCard()
        val body = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(14), dp(16), dp(14))
        }
        val top = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        top.addView(
            DuoIconView(this, DuoIcon.BELL, R.color.duo_primary),
            LinearLayout.LayoutParams(dp(26), dp(26)).apply { marginEnd = dp(12) }
        )
        val titles = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        titles.addView(duoText("Notifikasi kerja selesai", 16f, R.color.duo_text, bold = true))
        titles.addView(duoText(
            "Hanya dari status tugas lokal yang kamu tandai selesai atau review.",
            13f, R.color.duo_muted, lineSpacing = 1.25f
        ).apply { setPadding(0, dp(3), 0, 0) })
        top.addView(titles, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        val toggle = MaterialSwitch(this).apply {
            isChecked = state.notificationsEnabled && taskNotifications.permissionGranted()
            contentDescription = "Aktifkan notifikasi kerja selesai"
            setOnCheckedChangeListener { _, checked ->
                if (checked) {
                    enableNotifications()
                } else {
                    state.notificationsEnabled = false
                    saveState("Notifikasi kerja selesai mati.")
                }
            }
        }
        top.addView(toggle, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(48)))
        body.addView(top)
        body.addView(duoText(
             "Triad tidak membaca riwayat chat Muse, Claude, atau Gemini dan tidak tahu sendiri bila kerja di dalam layanan selesai. " +
                "Notifikasi muncul saat status di papan lokal berubah.",
            12.5f, R.color.duo_muted, lineSpacing = 1.25f
        ).apply { setPadding(0, dp(10), 0, 0) })
        card.addView(body)
        return card
    }

    private fun enableNotifications() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            !taskNotifications.permissionGranted()
        ) {
            pendingNotificationEnable = true
            notificationPermissionLauncher.launch(android.Manifest.permission.POST_NOTIFICATIONS)
        } else {
            state.notificationsEnabled = true
            saveState("Notifikasi kerja selesai aktif.")
            showCoordination(animate = false)
        }
    }

    private fun notifyTaskEvent(event: TaskNotificationEvent?, task: CoordinationTask) {
        if (event == null) return
        taskNotifications.notifyTask(state.notificationsEnabled, event, task)
    }

    private fun orchestraViews(): List<View> {
        val views = mutableListOf<View>()
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(20), 0, dp(4))
        }
        val titles = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        titles.addView(duoText("Mode Orkestra", 21f, R.color.duo_text, bold = true))
        titles.addView(duoText(
            "Tanpa API key. Brief otomatis, kirim terbantu satu konfirmasi.",
            13f, R.color.duo_muted, lineSpacing = 1.25f
        ).apply { setPadding(0, dp(2), 0, 0) })
        header.addView(titles, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        header.addView(duoButton("Buat misi", primary = true) { missionDialog() }.apply {
            layoutParams = LinearLayout.LayoutParams(dp(124), dp(50))
        })
        views += header
        val missions = OrchestraLogic.sorted(state.missions)
        if (missions.isEmpty()) {
            val card = duoCard()
            val body = cardBody(card)
            body.addView(duoText("Belum ada misi", 17f, R.color.duo_text, bold = true))
            body.addView(duoText(
                "Contoh: Muse Leader memimpin, Claude Worker mengerjakan coding, " +
                    "Gemini Worker riset. Buat misi sekali, brief tiap Worker langsung siap disalin.",
                14f, R.color.duo_muted, lineSpacing = 1.28f
            ).apply { setPadding(0, dp(6), 0, 0) })
            views += card
        } else {
            WorkGroup.entries.forEach { group ->
                val grouped = missions.filter { WorkGrouping.mission(it.status) == group }
                if (grouped.isNotEmpty()) {
                    views += workGroupHeader(group, grouped.size, dark = false)
                    grouped.forEach { views += missionCard(it) }
                }
            }
        }
        return views
    }

    private fun missionCard(mission: OrchestraMission): View {
        val card = duoCard()
        val body = cardBody(card)
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.TOP
        }
        header.addView(
            duoText(mission.title, 18f, R.color.duo_text, bold = true, lineSpacing = 1.15f),
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginEnd = dp(10)
            }
        )
        header.addView(chip(
            mission.status.label,
            if (mission.status == MissionStatus.DONE) R.color.duo_success_soft
            else R.color.duo_surface_variant,
            if (mission.status == MissionStatus.DONE) R.color.duo_success else R.color.duo_text
        ))
        body.addView(header)
        body.addView(duoText(
            "Leader ${mission.leader.displayName} • Prioritas ${mission.priority.label}",
            13f, R.color.duo_muted
        ).apply { setPadding(0, dp(7), 0, 0) })
        body.addView(duoButton("Detail misi") { showMissionDetail(mission) }.apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(46)
            ).apply { topMargin = dp(10) }
        })
        mission.assignments.forEach { assignment ->
            body.addView(assignmentView(mission, assignment))
        }
        body.addView(duoButton("Hapus misi") { confirmDeleteMission(mission) }.apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(50)
            ).apply { topMargin = dp(12) }
        })
        if (highlightedTaskId == mission.id) {
            card.post { DuoMotion.pop(card) }
            highlightedTaskId = null
        }
        return card
    }

    private fun assignmentView(mission: OrchestraMission, assignment: WorkerAssignment): View {
        val wrap = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = rounded(R.color.duo_surface_variant, 18)
            setPadding(dp(13), dp(12), dp(13), dp(12))
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(12) }
        }
        val top = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        top.addView(
            duoText(assignment.worker.displayName, 15f, R.color.duo_text, bold = true),
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        )
        top.addView(chip(assignment.status.label, slotSoft(assignment.worker), slotAccent(assignment.worker)))
        wrap.addView(top)
        fun actionRow(vararg actions: Pair<String, () -> Unit>) {
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                setPadding(0, dp(9), 0, 0)
            }
            actions.forEachIndexed { index, (label, action) ->
                row.addView(duoButton(label, primary = index == 0) { action() }.apply {
                    layoutParams = LinearLayout.LayoutParams(0, dp(50), 1f).apply {
                        if (index > 0) marginStart = dp(8)
                    }
                })
            }
            wrap.addView(row)
        }

        if (AssistedSendPolicy.canSendWorkerBrief(assignment.status)) {
            actionRow(
                "Kirim ke Worker" to {
                    showAssistedSendPreview(mission, assignment, AssistedSendKind.WORKER_BRIEF)
                },
                "Salin brief" to {
                    copyText(mission.title, workerBriefText(mission, assignment), "Brief ${assignment.worker.displayName} disalin. Tempel dan kirim manual di halaman resmi.")
                    if (assignment.status == MissionStatus.DRAFT) {
                        setAssignmentStatus(mission, assignment, MissionStatus.BRIEF_READY, refresh = true)
                    }
                },
                "Buka ruang" to { showAccount(assignment.worker) }
            )
        } else {
            actionRow(
                "Salin brief" to {
                    copyText(mission.title, workerBriefText(mission, assignment), "Brief ${assignment.worker.displayName} disalin. Tempel dan kirim manual di halaman resmi.")
                },
                "Bagikan" to { shareText(mission.title, workerBriefText(mission, assignment)) },
                "Buka ruang" to { showAccount(assignment.worker) }
            )
        }
        when (assignment.status) {
            MissionStatus.DRAFT, MissionStatus.BRIEF_READY -> actionRow(
                "Bagikan" to { shareText(mission.title, workerBriefText(mission, assignment)) },
                "Sudah kukirim manual" to {
                    setAssignmentStatus(mission, assignment, MissionStatus.SENT_MANUAL)
                }
            )
            MissionStatus.SENT_MANUAL, MissionStatus.SENT_ASSISTED -> actionRow(
                "Mulai dikerjakan" to {
                    setAssignmentStatus(mission, assignment, MissionStatus.WORKING)
                },
                "Hasil masuk" to { resultDialog(mission, assignment) }
            )
            MissionStatus.WORKING -> actionRow(
                "Hasil masuk" to { resultDialog(mission, assignment) }
            )
            MissionStatus.NEEDS_FIX -> actionRow(
                "Bagikan" to { shareText(mission.title, workerBriefText(mission, assignment)) },
                "Hasil masuk" to { resultDialog(mission, assignment) }
            )
            MissionStatus.RESULT_IN -> {
                actionRow(
                    "Kirim ke Leader" to {
                        showAssistedSendPreview(mission, assignment, AssistedSendKind.LEADER_REVIEW)
                    },
                    "Salin brief review" to {
                        copyText(
                            mission.title,
                            reviewBriefText(mission, assignment),
                            "Brief review disalin. Tempel dan kirim manual ke Leader."
                        )
                        setAssignmentStatus(mission, assignment, MissionStatus.LEADER_REVIEW, refresh = true)
                    },
                    "Buka Leader" to { showAccount(mission.leader) }
                )
                actionRow(
                    "Perlu perbaikan" to { reviewDecisionDialog(mission, assignment, needsFix = true) },
                    "Selesai" to { reviewDecisionDialog(mission, assignment, needsFix = false) }
                )
            }
            MissionStatus.LEADER_REVIEW -> {
                actionRow(
                    "Salin brief review" to {
                        copyText(
                            mission.title,
                            reviewBriefText(mission, assignment),
                            "Brief review disalin. Tempel dan kirim manual ke Leader."
                        )
                    },
                    "Buka Leader" to { showAccount(mission.leader) }
                )
                actionRow(
                    "Perlu perbaikan" to { reviewDecisionDialog(mission, assignment, needsFix = true) },
                    "Selesai" to { reviewDecisionDialog(mission, assignment, needsFix = false) }
                )
            }
            MissionStatus.DONE -> Unit
        }
        return wrap
    }

    private fun workerBriefText(mission: OrchestraMission, assignment: WorkerAssignment): String =
        OrchestraBriefs.workerBrief(
            mission,
            assignment,
            RoleTemplates.effectiveRole(mission.leader, state.accounts.getValue(mission.leader).role),
            RoleTemplates.effectiveRole(assignment.worker, state.accounts.getValue(assignment.worker).role)
        )

    private fun reviewBriefText(mission: OrchestraMission, assignment: WorkerAssignment): String =
        OrchestraBriefs.reviewBrief(
            mission,
            assignment,
            RoleTemplates.effectiveRole(mission.leader, state.accounts.getValue(mission.leader).role)
        )

    private fun showAssistedSendPreview(
        mission: OrchestraMission,
        assignment: WorkerAssignment,
        kind: AssistedSendKind
    ) {
        if (pendingAssistedSend != null) {
            snack("Kirim terbantu lain masih berjalan. Tunggu hasilnya dulu.")
            return
        }
        val target = when (kind) {
            AssistedSendKind.WORKER_BRIEF -> assignment.worker
            AssistedSendKind.LEADER_REVIEW -> mission.leader
        }
        val message = when (kind) {
            AssistedSendKind.WORKER_BRIEF -> workerBriefText(mission, assignment)
            AssistedSendKind.LEADER_REVIEW -> reviewBriefText(mission, assignment)
        }
        AssistedSendPolicy.validateMessage(message)?.let { problem ->
            MaterialAlertDialogBuilder(this)
                .setTitle("Kirim terbantu tidak bisa jalan")
                .setMessage("$problem\n\nStatus misi tidak berubah.")
                .setPositiveButton("Salin manual") { _, _ ->
                    copyText(mission.title, message, "Pesan disalin untuk kirim manual.")
                }
                .setNegativeButton("Tutup", null)
                .show()
            return
        }
        if (!state.assistedSendEnabled) {
            MaterialAlertDialogBuilder(this)
                .setTitle("Kirim terbantu mati")
                .setMessage(
                    "Aktifkan dulu bila kamu mau Triad mengisi composer kosong dan menekan " +
                        "tombol kirim satu kali sesudah preview. Salin manual tetap tersedia."
                )
                .setPositiveButton("Aktifkan") { _, _ ->
                    state.assistedSendEnabled = true
                    saveState("Kirim terbantu aktif. Preview dan konfirmasi tetap wajib.")
                    showAssistedSendPreview(mission, assignment, kind)
                }
                .setNeutralButton("Salin manual") { _, _ ->
                    copyText(mission.title, message, "Pesan disalin untuk kirim manual.")
                }
                .setNegativeButton("Batal", null)
                .show()
            return
        }

        val scroll = ScrollView(this)
        val body = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(24), dp(8), dp(24), dp(8))
        }
        scroll.addView(body)
        body.addView(duoText(
            "Layanan: ${target.service.label}\n" +
                "Ruangan: ${target.displayName}\n" +
                "Misi: ${mission.title}",
            15f,
            R.color.duo_text,
            bold = true,
            lineSpacing = 1.3f
        ))
        body.addView(duoText(
            "Sesudah Kirim sekarang, Triad membuka ruangan ini dan hanya mengisi composer " +
                "kosong. Bila ada draf lama, tombol tidak jelas, atau halaman berubah, proses " +
                "berhenti tanpa retry. Lampiran file tidak ikut terkirim; unggah manual bila perlu.",
            13.5f,
            R.color.duo_warning,
            lineSpacing = 1.28f
        ).apply {
            background = rounded(R.color.duo_warning_surface, 16)
            setPadding(dp(14), dp(12), dp(14), dp(12))
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(14) }
        })
        body.addView(duoText("Isi pesan lengkap", 14f, R.color.duo_muted, bold = true).apply {
            setPadding(0, dp(16), 0, dp(7))
        })
        body.addView(duoText(message, 14.5f, R.color.duo_text, lineSpacing = 1.32f).apply {
            setTextIsSelectable(true)
            background = rounded(R.color.duo_surface_variant, 16)
            setPadding(dp(14), dp(13), dp(14), dp(13))
        })

        MaterialAlertDialogBuilder(this)
            .setTitle(
                if (kind == AssistedSendKind.WORKER_BRIEF) {
                    "Kirim ke ${target.displayName}?"
                } else {
                    "Kirim review ke ${target.displayName}?"
                }
            )
            .setView(scroll)
            .setPositiveButton("Kirim sekarang") { _, _ ->
                startAssistedSend(mission, assignment, target, kind, message)
            }
            .setNeutralButton("Salin manual") { _, _ ->
                copyText(mission.title, message, "Pesan disalin untuk kirim manual.")
            }
            .setNegativeButton("Batal", null)
            .show()
    }

    private fun startAssistedSend(
        mission: OrchestraMission,
        assignment: WorkerAssignment,
        target: AccountSlot,
        kind: AssistedSendKind,
        message: String
    ) {
        if (pendingAssistedSend != null) {
            snack("Kirim terbantu lain masih berjalan. Tunggu hasilnya dulu.")
            return
        }
        val allowed = when (kind) {
            AssistedSendKind.WORKER_BRIEF ->
                AssistedSendPolicy.canSendWorkerBrief(assignment.status)
            AssistedSendKind.LEADER_REVIEW ->
                AssistedSendPolicy.canSendLeaderReview(assignment.status)
        }
        if (!state.assistedSendEnabled || !allowed) {
            snack("Status misi sudah berubah. Periksa Koordinasi sebelum mengirim lagi.")
            return
        }
        val pending = PendingAssistedSend(mission, assignment, target, kind, message)
        pendingAssistedSend = pending
        showAccount(target)
        snack("Membuka ${target.displayName} untuk kirim terbantu.")
        mainHandler.postDelayed({ inspectAssistedSend(pending) }, 600L)
    }

    private fun assistedSendPageProblem(pending: PendingAssistedSend): String? {
        if (activeSlot() != pending.target) {
            return "Ruangan berubah sebelum pesan dikirim. Proses dihentikan agar tidak salah tujuan."
        }
        val webView = webViews[pending.target]
            ?: return "Ruangan ${pending.target.displayName} belum bisa dibuka di perangkat ini."
        val url = webView.url
        if (url.isNullOrBlank() || url == "about:blank") return "page-not-ready"
        if (!AssistedSendPolicy.isOfficialChatUrl(pending.target.service, url)) {
            return "Halaman ${pending.target.displayName} belum berada di halaman chat resmi. " +
                "Login atau selesaikan halaman itu manual, lalu coba lagi dari Koordinasi."
        }
        return null
    }

    private fun inspectAssistedSend(pending: PendingAssistedSend) {
        if (pendingAssistedSend !== pending) return
        val problem = assistedSendPageProblem(pending)
        if (problem == "page-not-ready") {
            if (System.currentTimeMillis() - pending.startedAtMillis < 20_000L) {
                mainHandler.postDelayed({ inspectAssistedSend(pending) }, 750L)
            } else {
                finishAssistedSendFailure(
                    pending,
                    "Halaman ${pending.target.displayName} belum siap. Tidak ada pesan yang diisi atau dikirim."
                )
            }
            return
        }
        if (problem != null) {
            finishAssistedSendFailure(pending, problem)
            return
        }
        val webView = webViews.getValue(pending.target)
        webView.evaluateJavascript(
            AssistedSendPolicy.inspectScript(pending.target.service)
        ) { raw ->
            if (pendingAssistedSend !== pending) return@evaluateJavascript
            when (val code = AssistedSendPolicy.parseResult(raw)) {
                "ready" -> fillAssistedSend(pending)
                "composer-not-found", "no-result" -> {
                    if (System.currentTimeMillis() - pending.startedAtMillis < 20_000L) {
                        mainHandler.postDelayed({ inspectAssistedSend(pending) }, 750L)
                    } else {
                        finishAssistedSendFailure(
                            pending,
                            "Composer ${pending.target.service.label} tidak ditemukan. " +
                                "Mungkin halaman belum login, UI berubah, atau chat belum siap. " +
                                "Tidak ada pesan yang diisi atau dikirim."
                        )
                    }
                }
                else -> finishAssistedSendFailure(
                    pending,
                    assistedSendFailureReason(code, pending.target)
                )
            }
        }
    }

    private fun fillAssistedSend(pending: PendingAssistedSend) {
        if (pendingAssistedSend !== pending) return
        assistedSendPageProblem(pending)?.let { problem ->
            finishAssistedSendFailure(
                pending,
                if (problem == "page-not-ready") {
                    "Halaman berubah sebelum pesan diisi. Tidak ada pesan yang dikirim."
                } else {
                    problem
                }
            )
            return
        }
        val webView = webViews.getValue(pending.target)
        webView.evaluateJavascript(
            AssistedSendPolicy.fillScript(pending.target.service, pending.message)
        ) { raw ->
            if (pendingAssistedSend !== pending) return@evaluateJavascript
            when (val code = AssistedSendPolicy.parseResult(raw)) {
                "filled" -> {
                    pending.clickDeadlineMillis = System.currentTimeMillis() + 5_000L
                    mainHandler.postDelayed({ clickAssistedSend(pending) }, 600L)
                }
                "fill-unverified" -> finishAssistedSendFailure(
                    pending,
                    "Pesan mungkin sudah masuk composer, tetapi isinya tidak bisa diverifikasi persis. " +
                        "Triad tidak menekan tombol kirim. Periksa composer di ruangan ini sebelum mengirim manual.",
                    draftMayExist = true
                )
                else -> finishAssistedSendFailure(
                    pending,
                    assistedSendFailureReason(code, pending.target),
                    draftMayExist = code == "no-result"
                )
            }
        }
    }

    private fun clickAssistedSend(pending: PendingAssistedSend) {
        if (pendingAssistedSend !== pending || pending.clickAttempted) return
        assistedSendPageProblem(pending)?.let { problem ->
            finishAssistedSendFailure(
                pending,
                if (problem == "page-not-ready") {
                    "Halaman berubah sesudah pesan diisi. Triad tidak menekan tombol kirim."
                } else {
                    problem
                },
                draftMayExist = true
            )
            return
        }
        val webView = webViews.getValue(pending.target)
        webView.evaluateJavascript(
            AssistedSendPolicy.verifyAndClickScript(pending.target.service, pending.message)
        ) { raw ->
            if (pendingAssistedSend !== pending) return@evaluateJavascript
            when (val code = AssistedSendPolicy.parseResult(raw)) {
                "clicked" -> {
                    pending.clickAttempted = true
                    pending.verifyDeadlineMillis = System.currentTimeMillis() + 8_000L
                    mainHandler.postDelayed({ verifyAssistedSend(pending) }, 500L)
                }
                "no-result" -> finishAssistedSendFailure(
                    pending,
                    "Hasil klik kirim tidak kembali dari halaman. Triad tidak mencoba klik lagi. " +
                        "Periksa ruangan ${pending.target.displayName} sebelum mengirim lagi agar tidak dobel.",
                    uncertain = true
                )
                "send-not-found", "send-disabled" -> {
                    if (System.currentTimeMillis() < pending.clickDeadlineMillis) {
                        mainHandler.postDelayed({ clickAssistedSend(pending) }, 400L)
                    } else {
                        finishAssistedSendFailure(
                            pending,
                            "Tombol kirim ${pending.target.service.label} tidak siap atau tidak ditemukan. " +
                                "Pesan masih di composer dan Triad tidak menekan tombol apa pun.",
                            draftMayExist = true
                        )
                    }
                }
                else -> finishAssistedSendFailure(
                    pending,
                    assistedSendFailureReason(code, pending.target),
                    draftMayExist = true
                )
            }
        }
    }

    private fun verifyAssistedSend(pending: PendingAssistedSend) {
        if (pendingAssistedSend !== pending) return
        assistedSendPageProblem(pending)?.let { problem ->
            finishAssistedSendFailure(
                pending,
                if (problem == "page-not-ready") {
                    "Tombol kirim sudah ditekan satu kali, tetapi halaman berubah sebelum hasil bisa diverifikasi."
                } else {
                    "$problem Tombol kirim sudah ditekan satu kali, jadi hasil belum bisa dipastikan."
                },
                uncertain = true
            )
            return
        }
        val webView = webViews.getValue(pending.target)
        webView.evaluateJavascript(
            AssistedSendPolicy.verifyClearedScript(pending.target.service, pending.message)
        ) { raw ->
            if (pendingAssistedSend !== pending) return@evaluateJavascript
            when (val code = AssistedSendPolicy.parseResult(raw)) {
                "cleared" -> finishAssistedSendSuccess(pending)
                "still-filled", "composer-missing", "composer-changed",
                "composer-ambiguous", "no-result" -> {
                    if (System.currentTimeMillis() < pending.verifyDeadlineMillis) {
                        mainHandler.postDelayed({ verifyAssistedSend(pending) }, 500L)
                    } else {
                        finishAssistedSendFailure(
                            pending,
                            "Tombol kirim sudah ditekan tepat satu kali, tetapi composer tidak terbukti bersih. " +
                                "Periksa ruangan ${pending.target.displayName} sebelum mengirim lagi agar tidak dobel.",
                            uncertain = true
                        )
                    }
                }
                else -> finishAssistedSendFailure(
                    pending,
                    "Tombol kirim sudah ditekan tepat satu kali, tetapi verifikasi composer gagal. " +
                        "Periksa ruangan ${pending.target.displayName} sebelum mengirim lagi agar tidak dobel.",
                    uncertain = true
                )
            }
        }
    }

    private fun finishAssistedSendSuccess(pending: PendingAssistedSend) {
        if (pendingAssistedSend !== pending) return
        pendingAssistedSend = null
        val status = AssistedSendPolicy.statusAfterVerified(pending.kind)
        setAssignmentStatus(pending.mission, pending.assignment, status, refresh = false)
        snack(
            "Pesan terbukti terkirim ke ${pending.target.displayName}. " +
                "Composer bersih dan status misi diperbarui."
        )
    }

    private fun finishAssistedSendFailure(
        pending: PendingAssistedSend,
        reason: String,
        uncertain: Boolean = false,
        draftMayExist: Boolean = false
    ) {
        if (pendingAssistedSend !== pending) return
        pendingAssistedSend = null
        pending.assignment.status = AssistedSendPolicy.statusAfterUncertain(
            pending.kind,
            pending.assignment.status
        )
        val extra = when {
            uncertain ->
                "\n\nStatus misi tidak dinaikkan karena hasil belum pasti."
            draftMayExist ->
                "\n\nStatus misi tidak berubah. Periksa composer sebelum mengirim manual."
            else ->
                "\n\nStatus misi tidak berubah."
        }
        MaterialAlertDialogBuilder(this)
            .setTitle(if (uncertain) "Periksa ruangan dulu" else "Kirim terbantu berhenti")
            .setMessage(reason + extra)
            .setPositiveButton("Salin manual") { _, _ ->
                copyText(
                    pending.mission.title,
                    pending.message,
                    if (uncertain) {
                        "Pesan disalin. Periksa ruangan dulu agar tidak dobel."
                    } else {
                        "Pesan disalin untuk kirim manual."
                    }
                )
            }
            .setNeutralButton("Buka ruangan") { _, _ -> showAccount(pending.target) }
            .setNegativeButton("Tutup", null)
            .show()
    }

    private fun assistedSendFailureReason(code: String, target: AccountSlot): String =
        when (code) {
            "composer-not-empty" ->
                "Composer ${target.displayName} sudah berisi draf. Triad tidak menimpa draf itu dan tidak mengirim apa pun."
            "composer-ambiguous" ->
                "Ada lebih dari satu composer ${target.service.label} yang terlihat. Triad berhenti agar tidak salah isi."
            "send-ambiguous" ->
                "Ada lebih dari satu tombol kirim ${target.service.label} yang cocok. Triad berhenti agar tidak salah tekan."
            "composer-not-found" ->
                "Composer ${target.service.label} tidak ditemukan. Tidak ada pesan yang diisi atau dikirim."
            "composer-changed" ->
                "Isi composer berubah sebelum tombol kirim ditekan. Triad berhenti dan tidak mengirim pesan."
            else ->
                "Kirim terbantu tidak bisa memverifikasi halaman ${target.displayName}. Tidak ada retry otomatis."
        }

    private fun setAssignmentStatus(
        mission: OrchestraMission,
        assignment: WorkerAssignment,
        status: MissionStatus,
        refresh: Boolean = true
    ) {
        val beforeMission = mission.status
        assignment.status = status
        OrchestraLogic.syncMissionStatus(mission)
        highlightedTaskId = mission.id
        saveState("Status ${assignment.worker.displayName}: ${status.label}.")
        val event = when {
            beforeMission != MissionStatus.DONE && mission.status == MissionStatus.DONE ->
                TaskNotificationEvent.MISSION_DONE
            status == MissionStatus.RESULT_IN -> TaskNotificationEvent.RESULT_IN
            status == MissionStatus.NEEDS_FIX -> TaskNotificationEvent.NEEDS_FIX
            status == MissionStatus.DONE -> TaskNotificationEvent.REVIEW_DONE
            else -> null
        }
        if (event != null) {
            taskNotifications.notifyMission(state.notificationsEnabled, event, mission)
        }
        if (refresh) showCoordination(animate = false)
    }

    private fun resultDialog(mission: OrchestraMission, assignment: WorkerAssignment) {
        val form = formColumn()
        val result = input(
            "Ringkasan hasil atau bukti",
            assignment.resultSummary,
            multiLine = true,
            helper = "Tempel ringkasan balasan Worker secara manual. Aplikasi tidak membaca halaman layanan."
        )
        form.addView(result.first)
        MaterialAlertDialogBuilder(this)
            .setTitle("Hasil ${assignment.worker.displayName} masuk")
            .setView(ScrollView(this).apply { addView(form) })
            .setNegativeButton("Batal", null)
            .setPositiveButton("Tandai hasil masuk") { _, _ ->
                assignment.resultSummary = result.second.text?.toString()?.trim().orEmpty()
                setAssignmentStatus(mission, assignment, MissionStatus.RESULT_IN)
            }
            .show()
    }

    private fun reviewDecisionDialog(
        mission: OrchestraMission,
        assignment: WorkerAssignment,
        needsFix: Boolean
    ) {
        val form = formColumn()
        val note = input(
            if (needsFix) "Instruksi perbaikan" else "Catatan review selesai",
            assignment.reviewNote,
            multiLine = true,
            helper = "Keputusan Leader yang kamu catat manual."
        )
        form.addView(note.first)
        MaterialAlertDialogBuilder(this)
            .setTitle(if (needsFix) "Perlu perbaikan" else "Tandai selesai")
            .setView(ScrollView(this).apply { addView(form) })
            .setNegativeButton("Batal", null)
            .setPositiveButton("Simpan") { _, _ ->
                assignment.reviewNote = note.second.text?.toString()?.trim().orEmpty()
                setAssignmentStatus(
                    mission,
                    assignment,
                    if (needsFix) MissionStatus.NEEDS_FIX else MissionStatus.DONE
                )
            }
            .show()
    }

    private fun missionDialog() {
        val form = formColumn()
        val title = input("Judul misi", "", helper = "Contoh: Audit halaman login.")
        val goal = input("Tujuan", "", multiLine = true, helper = "Hasil akhir yang harus dicapai.")
        val boundaries = input("Batas kerja", "", multiLine = true, helper = "Ruang lingkup, waktu, dan hal yang tidak boleh disentuh.")
        val evidence = input("Bukti hasil", "", multiLine = true, helper = "Bukti yang wajib dikembalikan Worker.")
        val forbidden = input("Hal dilarang", "", multiLine = true, helper = "Di luar larangan aksi berisiko bawaan brief.")
        form.addView(title.first)
        form.addView(goal.first)
        var leader = AccountSlot.MUSE_LEADER
        form.addView(choiceRow(
            "Leader",
            listOf(AccountSlot.MUSE_LEADER, AccountSlot.CLAUDE_LEADER, AccountSlot.GEMINI_LEADER)
                .map { it.displayName to it },
            leader
        ) { leader = it })

        val selectedWorkers = mutableSetOf<AccountSlot>(
            AccountSlot.CLAUDE_WORKER,
            AccountSlot.GEMINI_WORKER
        )
        form.addView(duoText("Worker, pilih satu atau dua", 13f, R.color.duo_muted, bold = true).apply {
            setPadding(0, dp(12), 0, dp(7))
        })
        val workerButtons = mutableListOf<Pair<AccountSlot, com.google.android.material.button.MaterialButton>>()
        fun refreshWorkers() {
            workerButtons.forEach { (slot, button) ->
                val active = slot in selectedWorkers
                button.setBackgroundColor(duoColor(
                    if (active) R.color.duo_primary else R.color.duo_surface_variant
                ))
                button.setTextColor(duoColor(
                    if (active) R.color.duo_on_primary else R.color.duo_text
                ))
                button.contentDescription = if (active) {
                    "${slot.displayName} dipilih sebagai Worker"
                } else {
                    "Pilih ${slot.displayName} sebagai Worker"
                }
            }
        }
        val workerRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        listOf(AccountSlot.MUSE_WORKER, AccountSlot.CLAUDE_WORKER, AccountSlot.GEMINI_WORKER)
            .forEachIndexed { index, slot ->
                val button = duoButton(slot.service.label) {
                    if (slot in selectedWorkers) {
                        selectedWorkers.remove(slot)
                    } else if (selectedWorkers.size < OrchestraLogic.MAX_WORKERS) {
                        selectedWorkers += slot
                    } else {
                        snack("Maksimal dua Worker. Lepas satu dulu.")
                    }
                    refreshWorkers()
                }
                workerButtons += slot to button
                workerRow.addView(button, LinearLayout.LayoutParams(0, dp(50), 1f).apply {
                    if (index > 0) marginStart = dp(7)
                })
            }
        form.addView(workerRow)
        refreshWorkers()
        form.addView(duoText(
            "Template peran: Muse Leader koordinator, Claude Worker coding dan review, " +
                "Gemini Worker riset dan ide. Peran bisa diubah lewat aksi akun.",
            12.5f, R.color.duo_muted, lineSpacing = 1.25f
        ).apply { setPadding(0, dp(8), 0, 0) })

        var priority = TaskPriority.NORMAL
        form.addView(choiceRow(
            "Prioritas",
            TaskPriority.entries.map { it.label to it },
            priority
        ) { priority = it })
        form.addView(boundaries.first)
        form.addView(evidence.first)
        form.addView(forbidden.first)
        val error = duoText("", 13f, R.color.duo_danger, bold = true).apply {
            visibility = View.GONE
            setPadding(0, dp(8), 0, 0)
        }
        form.addView(error)

        val dialog = MaterialAlertDialogBuilder(this)
            .setTitle("Buat misi Orkestra")
            .setView(ScrollView(this).apply { addView(form) })
            .setNegativeButton("Batal", null)
            .setPositiveButton("Buat misi", null)
            .create()
        dialog.setOnShowListener {
            dialog.getButton(android.app.AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val mission = runCatching {
                    OrchestraLogic.createMission(
                        title = title.second.text?.toString().orEmpty(),
                        goal = goal.second.text?.toString().orEmpty(),
                        boundaries = boundaries.second.text?.toString().orEmpty(),
                        evidence = evidence.second.text?.toString().orEmpty(),
                        forbidden = forbidden.second.text?.toString().orEmpty(),
                        priority = priority,
                        leader = leader,
                        workers = selectedWorkers.toList()
                    )
                }.getOrElse { failure ->
                    error.text = failure.message ?: "Misi belum lengkap."
                    error.visibility = View.VISIBLE
                    shake(form)
                    return@setOnClickListener
                }
                state.missions += mission
                highlightedTaskId = mission.id
                saveState("Misi dibuat. Brief Worker siap disalin.")
                dialog.dismiss()
                showCoordination(animate = false)
            }
        }
        dialog.show()
    }

    private fun confirmDeleteMission(mission: OrchestraMission) {
        MaterialAlertDialogBuilder(this)
            .setTitle("Hapus misi ini?")
            .setMessage("“${mission.title}” dan catatan hasilnya akan dihapus dari perangkat. Sesi login tidak disentuh.")
            .setNegativeButton("Batal", null)
            .setPositiveButton("Hapus misi") { _, _ ->
                state.missions.removeAll { it.id == mission.id }
                saveState("Misi dihapus. Sesi login tetap utuh.")
                showCoordination(animate = false)
            }
            .show()
    }

    private fun copyText(label: String, text: String, message: String) {
        val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText(label, text))
        snack(message)
    }

    private fun shareText(label: String, text: String) {
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, label)
            putExtra(Intent.EXTRA_TEXT, text)
        }
        runCatching {
            startActivity(Intent.createChooser(intent, "Bagikan brief"))
        }.onFailure {
            snack("Tidak ada aplikasi yang bisa menerima brief ini.")
        }
    }

    private fun currentVersionText(): String {
        val info = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                packageManager.getPackageInfo(
                    packageName,
                    PackageManager.PackageInfoFlags.of(0)
                )
            } else {
                @Suppress("DEPRECATION")
                packageManager.getPackageInfo(packageName, 0)
            }
        }.getOrNull()
        val name = info?.versionName ?: "tidak diketahui"
        val code = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            info?.longVersionCode ?: 0L
        } else {
            @Suppress("DEPRECATION")
            (info?.versionCode ?: 0).toLong()
        }
        return "Versi terpasang: $name (kode $code)"
    }

    private fun updateGuideCard(): View {
        val card = duoCard()
        val body = cardBody(card)
        body.addView(duoText("Update tanpa login ulang", 16f, R.color.duo_text, bold = true))
        body.addView(duoText(
            "${currentVersionText()}. Unduh APK baru, ketuk file APK, lalu pilih Update " +
                "atau Install menimpa. Jangan uninstall dan jangan hapus data, supaya enam " +
                "sesi login tetap utuh.",
            13.5f, R.color.duo_muted, lineSpacing = 1.28f
        ).apply { setPadding(0, dp(7), 0, 0) })
        body.addView(duoButton("Lihat langkah update") { showUpdateGuide() }.apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(50)
            ).apply { topMargin = dp(12) }
        })
        return card
    }

    private fun showUpdateGuide() {
        val body = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(24), dp(8), dp(24), dp(8))
        }
        body.addView(duoText(currentVersionText(), 15f, R.color.duo_text, bold = true))
        listOf(
            "1. Unduh APK Triad versi baru dari sumber yang sama seperti sebelumnya.",
            "2. Ketuk file APK itu di file manager atau notifikasi unduhan.",
            "3. Pilih Update atau Install. Android memasangnya menimpa versi lama.",
            "4. Jangan uninstall versi lama. Jangan pilih Hapus data.",
            "5. Buka Triad. Enam ruang Muse, Claude, dan Gemini Leader Worker tetap memakai sesi yang sama."
        ).forEach { step ->
            body.addView(duoText(step, 14.5f, R.color.duo_text, lineSpacing = 1.3f).apply {
                setPadding(0, dp(10), 0, 0)
            })
        }
        body.addView(duoText(
            "Android hanya mengizinkan update menimpa bila package sama, tanda tangan sama, " +
                "dan version code lebih tinggi. Triad menjaga package id.mikuduo.app dan " +
                "tanda tangan yang sama antar versi, jadi update tidak menghapus data atau sesi login. " +
                "Bila Android menolak karena tanda tangan berbeda, berhenti dan jangan uninstall dulu.",
            13f, R.color.duo_warning, bold = true, lineSpacing = 1.28f
        ).apply {
            background = rounded(R.color.duo_warning_surface, 16)
            setPadding(dp(14), dp(12), dp(14), dp(12))
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(16) }
        })
        MaterialAlertDialogBuilder(this)
            .setTitle("Update tanpa login ulang")
            .setView(ScrollView(this).apply { addView(body) })
            .setPositiveButton("Mengerti", null)
            .show()
    }

    private fun filterRow(): View {
        val scroll = HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            clipToPadding = false
            setPadding(0, dp(6), 0, dp(4))
        }
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val options = listOf<Pair<String, TaskStatus?>>(
            "Semua" to null,
            "Draf" to TaskStatus.DRAFT,
            "Diteruskan" to TaskStatus.SENT,
            "Review" to TaskStatus.REVIEW,
            "Selesai" to TaskStatus.DONE
        )
        options.forEach { (label, status) ->
            val selected = taskFilter == status
            val button = duoButton(label, primary = selected) {
                taskFilter = status
                showCoordination()
            }.apply {
                minWidth = dp(92)
                contentDescription = if (selected) "Filter $label aktif" else "Filter tugas $label"
            }
            row.addView(button, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, dp(48)
            ).apply { marginEnd = dp(8) })
        }
        scroll.addView(row)
        return scroll
    }

    private fun emptyTasksView(): View {
        val card = duoCard(R.color.duo_surface, R.color.duo_outline, 28)
        val body = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(24), dp(26), dp(24), dp(24))
        }
        body.addView(brandLogo(72))
        body.addView(duoText(
            if (taskFilter == null) "Papan masih tenang" else "Tidak ada tugas di filter ini",
            20f, R.color.duo_text, bold = true
        ).apply {
            gravity = Gravity.CENTER
            setPadding(0, dp(14), 0, dp(7))
        })
        body.addView(duoText(
            if (taskFilter == null) {
"Tambahkan tugas pertama dan catat status serta buktinya di sini."
            } else {
                "Pilih Semua untuk melihat seluruh papan, atau tambahkan tugas baru."
            },
            14f, R.color.duo_muted, lineSpacing = 1.25f
        ).apply { gravity = Gravity.CENTER })
        body.addView(duoButton("Tambah tugas", primary = true) { taskDialog(null) }.apply {
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(52)).apply { topMargin = dp(16) }
        })
        card.addView(body)
        return card
    }

    private fun taskCard(task: CoordinationTask): View {
        val target = state.accounts.getValue(task.target)
        val card = duoCard()
        val shell = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val body = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(16), dp(16), dp(14))
        }
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.TOP
        }
        header.addView(
            duoText(task.title, 18f, R.color.duo_text, bold = true, lineSpacing = 1.15f),
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginEnd = dp(10)
            }
        )
        val priorityColors = when (task.priority) {
            TaskPriority.HIGH -> R.color.duo_danger_soft to R.color.duo_danger
            TaskPriority.NORMAL -> R.color.duo_gold_soft to R.color.duo_gold
            TaskPriority.LOW -> R.color.duo_primary_soft to R.color.duo_primary
        }
        header.addView(chip(task.priority.label, priorityColors.first, priorityColors.second))
        body.addView(header)

        body.addView(duoText(
            "${task.target.displayName} · ${target.label} · ${task.status.label}",
            13f, R.color.duo_muted
        ).apply {
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            setPadding(0, dp(7), 0, 0)
        })
        val actions = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(14), 0, 0)
        }
        val iconActions = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(9), 0, 0)
        }
        val nextLabel = when (task.status) {
            TaskStatus.DRAFT -> "Tandai diteruskan"
            TaskStatus.SENT -> "Masuk review"
            TaskStatus.REVIEW -> "Selesaikan"
            TaskStatus.DONE -> "Selesai"
        }
        actions.addView(duoButton(nextLabel, primary = task.status != TaskStatus.DONE) {
            if (task.status != TaskStatus.DONE) {
                val before = task.status
                task.status = task.status.next()
                highlightedTaskId = task.id
                saveState(
                    if (task.status == TaskStatus.DONE) "Tugas selesai. Kerja bagus."
                    else "Status tugas diperbarui."
                )
                notifyTaskEvent(
                    TaskNotificationLogic.eventForTransition(before, task.status),
                    task
                )
                showCoordination()
            }
        }.apply { isEnabled = task.status != TaskStatus.DONE },
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(50)))
        iconActions.addView(iconButton(DuoIcon.INFO, "Detail tugas ${task.title}") {
            showTaskDetail(task)
        }, LinearLayout.LayoutParams(0, dp(50), 1f).apply { marginEnd = dp(8) })
        iconActions.addView(iconButton(DuoIcon.REVIEW, "Review tugas ${task.title}") {
            reviewTask(task)
        }, LinearLayout.LayoutParams(0, dp(50), 1f).apply { marginEnd = dp(8) })
        iconActions.addView(iconButton(DuoIcon.EDIT, "Ubah tugas ${task.title}") {
            taskDialog(task)
        }, LinearLayout.LayoutParams(0, dp(50), 1f).apply { marginEnd = dp(8) })
        iconActions.addView(iconButton(DuoIcon.COPY, "Salin isi tugas sebagai utilitas opsional") {
            copyTask(task)
        }, LinearLayout.LayoutParams(0, dp(50), 1f).apply { marginEnd = dp(8) })
        iconActions.addView(iconButton(
            DuoIcon.TRASH, "Hapus tugas ${task.title}",
            R.color.duo_danger_soft, R.color.duo_danger
        ) { confirmDeleteTask(task) }, LinearLayout.LayoutParams(0, dp(50), 1f))
        actions.addView(iconActions)
        body.addView(actions)
        shell.addView(body, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        card.addView(shell)
        if (highlightedTaskId == task.id) {
            card.post { DuoMotion.pop(card) }
            highlightedTaskId = null
        }
        return card
    }

    private fun showTaskDetail(task: CoordinationTask) {
        val body = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(24), dp(8), dp(24), dp(8))
        }
        fun detail(label: String, value: String) {
            if (value.isBlank()) return
            body.addView(duoText(label, 12.5f, R.color.duo_muted, bold = true).apply {
                setPadding(0, dp(14), 0, dp(4))
            })
            body.addView(duoText(value, 14.5f, R.color.duo_text, lineSpacing = 1.3f).apply {
                setTextIsSelectable(true)
            })
        }
        detail("Target dan status", "${task.target.displayName} · ${task.status.label} · Prioritas ${task.priority.label}")
        detail("Isi tugas", task.message)
        detail("Hasil review", task.reviewResult)
        MaterialAlertDialogBuilder(this)
            .setTitle(task.title)
            .setView(ScrollView(this).apply { addView(body) })
            .setPositiveButton("Tutup", null)
            .show()
    }

    private fun statusProgress(status: TaskStatus): View {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            contentDescription = "Progres tugas ${status.ordinal + 1} dari 4, ${status.label}"
        }
        TaskStatus.entries.forEachIndexed { index, item ->
            val reached = index <= status.ordinal
            val dot = FrameLayout(this).apply {
                background = rounded(
                    if (reached) R.color.duo_primary else R.color.duo_surface_variant, 999
                )
                if (reached && item == TaskStatus.DONE) {
                    addView(DuoIconView(context, DuoIcon.CHECK, R.color.duo_on_primary),
                        FrameLayout.LayoutParams(dp(13), dp(13), Gravity.CENTER))
                }
            }
            row.addView(dot, LinearLayout.LayoutParams(dp(22), dp(22)))
            if (index < TaskStatus.entries.lastIndex) {
                val line = View(this).apply {
                    setBackgroundColor(duoColor(
                        if (index < status.ordinal) R.color.duo_primary else R.color.duo_outline
                    ))
                }
                row.addView(line, LinearLayout.LayoutParams(0, dp(3), 1f).apply {
                    marginStart = dp(5)
                    marginEnd = dp(5)
                })
            }
        }
        return row
    }

    private fun copyTask(task: CoordinationTask) {
        val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText(task.title, task.message))
        snack("Isi tugas disalin sebagai utilitas opsional.")
    }

    private fun <T> choiceRow(
        title: String,
        options: List<Pair<String, T>>,
        initial: T,
        onSelect: (T) -> Unit
    ): View {
        var selected = initial
        val wrap = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        wrap.addView(duoText(title, 13f, R.color.duo_muted, bold = true).apply {
            setPadding(0, dp(10), 0, dp(7))
        })
        val row = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val buttons = mutableListOf<Pair<T, com.google.android.material.button.MaterialButton>>()
        fun refresh() {
            buttons.forEach { (value, button) ->
                val active = value == selected
                button.setBackgroundColor(duoColor(
                    if (active) R.color.duo_primary else R.color.duo_surface_variant
                ))
                button.setTextColor(duoColor(
                    if (active) R.color.duo_on_primary else R.color.duo_text
                ))
                button.contentDescription = if (active) "${button.text}, dipilih" else "Pilih ${button.text}"
            }
        }
        val columns = if (options.size > 3) 2 else options.size.coerceAtLeast(1)
        options.chunked(columns).forEachIndexed { rowIndex, chunk ->
            val line = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            chunk.forEachIndexed { index, (label, value) ->
                val button = duoButton(label) {
                    selected = value
                    onSelect(value)
                    refresh()
                }
                buttons += value to button
                line.addView(button, LinearLayout.LayoutParams(0, dp(50), 1f).apply {
                    if (index > 0) marginStart = dp(7)
                })
            }
            if (chunk.size < columns) {
                line.addView(View(this), LinearLayout.LayoutParams(0, dp(50), 1f).apply {
                    marginStart = dp(7)
                })
            }
            row.addView(line, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { if (rowIndex > 0) topMargin = dp(7) })
        }
        refresh()
        wrap.addView(row)
        return wrap
    }

    private fun taskDialog(existing: CoordinationTask?) {
        val form = formColumn()
        val title = input("Judul tugas", existing?.title.orEmpty(), helper = "Singkat dan jelas.")
        val message = input(
            "Isi tugas atau bukti",
            existing?.message.orEmpty(),
            multiLine = true,
            helper = "Tulis hasil yang diharapkan dan bukti yang perlu dicatat."
        )
        var target = existing?.target ?: AccountSlot.of(selectedService, AccountRole.WORKER)
        var priority = existing?.priority ?: TaskPriority.NORMAL
        form.addView(title.first)
        form.addView(choiceRow(
            "Tujuan",
            AccountSlot.entries.map { it.displayName to it },
            target
        ) { target = it })
        form.addView(choiceRow(
            "Prioritas",
            TaskPriority.entries.map { it.label to it },
            priority
        ) { priority = it })
        form.addView(message.first)
        val error = duoText("", 13f, R.color.duo_danger, bold = true).apply {
            visibility = View.GONE
            setPadding(0, dp(8), 0, 0)
        }
        form.addView(error)

        val dialog = MaterialAlertDialogBuilder(this)
            .setTitle(if (existing == null) "Tugas baru" else "Ubah tugas")
            .setView(ScrollView(this).apply { addView(form) })
            .setNegativeButton("Batal", null)
            .setPositiveButton(if (existing == null) "Tambah tugas" else "Simpan", null)
            .create()
        dialog.setOnShowListener {
            dialog.getButton(android.app.AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val titleText = title.second.text?.toString()?.trim().orEmpty()
                val messageText = message.second.text?.toString()?.trim().orEmpty()
                if (titleText.isBlank() || messageText.isBlank()) {
                    error.text = "Judul dan isi tugas wajib diisi."
                    error.visibility = View.VISIBLE
                    shake(form)
                    return@setOnClickListener
                }
                if (existing == null) {
                    val task = CoordinationTask(
                        title = titleText,
                        target = target,
                        message = messageText,
                        priority = priority
                    )
                    state.tasks += task
                    highlightedTaskId = task.id
                    saveState("Tugas ditambahkan ke papan lokal.")
                } else {
                    existing.title = titleText
                    existing.target = target
                    existing.priority = priority
                    existing.message = messageText
                    highlightedTaskId = existing.id
                    saveState("Tugas diperbarui.")
                }
                dialog.dismiss()
                showCoordination()
            }
        }
        dialog.show()
    }

    private fun reviewTask(task: CoordinationTask) {
        val form = formColumn()
        val result = input(
            "Hasil review",
            task.reviewResult,
            multiLine = true,
            helper = "Apa yang terbukti, apa yang kurang, dan keputusan berikutnya."
        )
        var status = task.status
        form.addView(result.first)
        form.addView(choiceRow(
            "Status",
            TaskStatus.entries.map { it.label to it },
            status
        ) { status = it })
        MaterialAlertDialogBuilder(this)
            .setTitle("Review tugas")
            .setView(ScrollView(this).apply { addView(form) })
            .setNegativeButton("Batal", null)
            .setPositiveButton("Simpan review") { _, _ ->
                val beforeStatus = task.status
                val beforeReview = task.reviewResult
                task.reviewResult = result.second.text?.toString()?.trim().orEmpty()
                task.status = status
                highlightedTaskId = task.id
                saveState("Hasil review tersimpan lokal terenkripsi.")
                notifyTaskEvent(
                    TaskNotificationLogic.eventForReview(
                        beforeStatus,
                        task.status,
                        beforeReview,
                        task.reviewResult
                    ),
                    task
                )
                showCoordination()
            }
            .show()
    }

    private fun confirmDeleteTask(task: CoordinationTask) {
        MaterialAlertDialogBuilder(this)
            .setTitle("Hapus tugas ini?")
            .setMessage("“${task.title}” akan dihapus dari catatan lokal. Tindakan ini tidak bisa dibatalkan.")
            .setNegativeButton("Batal", null)
            .setPositiveButton("Hapus tugas") { _, _ ->
                state.tasks.removeAll { it.id == task.id }
                saveState("Tugas dihapus.")
                showCoordination()
            }
            .show()
    }

    private fun editAccount(slot: AccountSlot) {
        val account = state.accounts.getValue(slot)
        val form = formColumn()
        val label = input("Label akun", account.label, helper = "Nama yang kamu kenali di papan.")
        val role = input("Peran", account.role, helper = "Contoh Leader atau Worker.")
        val status = input("Status manual", account.manualStatus, helper = "Contoh Siap, Menunggu review, atau Istirahat.")
        form.addView(label.first)
        form.addView(role.first)
        form.addView(status.first)
        MaterialAlertDialogBuilder(this)
            .setTitle("Ubah ${account.label}")
            .setView(ScrollView(this).apply { addView(form) })
            .setNegativeButton("Batal", null)
            .setPositiveButton("Simpan") { _, _ ->
                account.label = label.second.text?.toString()?.trim()
                    ?.ifBlank { slot.defaultLabel } ?: slot.defaultLabel
                account.role = role.second.text?.toString()?.trim()
                    ?.ifBlank { slot.defaultRole } ?: slot.defaultRole
                account.manualStatus = status.second.text?.toString()?.trim()
                    ?.ifBlank { "Belum dicek" } ?: "Belum dicek"
                saveState("Label akun tersimpan lokal terenkripsi.")
                updateSelector(animate = false)
                if (coordinationOpen) {
                    showCoordination(animate = false)
                }
            }
            .show()
    }

    private fun shake(view: View) {
        if (DuoMotion.reduced(this)) return
        ObjectAnimator.ofFloat(view, View.TRANSLATION_X, 0f, -10f, 10f, -6f, 6f, 0f).apply {
            duration = 320
            start()
        }
    }

    private fun saveState(message: String) {
        runCatching { store.save(state) }
            .onSuccess { snack(message) }
            .onFailure { snack("Gagal menyimpan catatan lokal terenkripsi.") }
    }

    private fun sectionHeader(title: String, subtitleText: String): View {
        val wrap = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(20), 0, dp(4))
        }
        wrap.addView(duoText(title, 23f, R.color.duo_text, bold = true))
        wrap.addView(duoText(subtitleText, 13f, R.color.duo_muted).apply {
            setPadding(0, dp(2), 0, 0)
        })
        return wrap
    }

    private fun cardBody(card: com.google.android.material.card.MaterialCardView): LinearLayout {
        val body = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(18), dp(20), dp(20))
        }
        card.addView(body)
        return body
    }

    private fun input(
        hint: String,
        value: String,
        multiLine: Boolean = false,
        helper: String? = null
    ): Pair<TextInputLayout, TextInputEditText> {
        val edit = TextInputEditText(this).apply {
            setText(value)
            minLines = if (multiLine) 4 else 1
            maxLines = if (multiLine) 10 else 1
            isSingleLine = !multiLine
            textSize = 16f
            setTextColor(duoColor(R.color.duo_text))
            setHintTextColor(duoColor(R.color.duo_muted))
            setPadding(dp(16), dp(14), dp(16), dp(14))
        }
        val layout = TextInputLayout(this).apply {
            this.hint = hint
            helperText = helper
            boxBackgroundMode = TextInputLayout.BOX_BACKGROUND_OUTLINE
            setBoxCornerRadii(dp(24).toFloat(), dp(24).toFloat(), dp(24).toFloat(), dp(24).toFloat())
            boxStrokeColor = duoColor(R.color.duo_outline_strong)
            boxBackgroundColor = duoColor(R.color.duo_surface_variant)
            hintTextColor = android.content.res.ColorStateList.valueOf(duoColor(R.color.duo_primary))
            setPadding(0, dp(7), 0, dp(7))
            addView(edit)
        }
        return layout to edit
    }

    private fun formColumn(): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(16), dp(12), dp(16), dp(12))
    }

    private fun snack(message: String) {
        if (::rootView.isInitialized) {
            Snackbar.make(rootView, message, Snackbar.LENGTH_SHORT)
                .setBackgroundTint(duoColor(R.color.duo_surface_high))
                .setTextColor(duoColor(R.color.duo_text))
                .setActionTextColor(duoColor(R.color.duo_primary))
                .show()
        } else {
            Toast.makeText(this, message, Toast.LENGTH_LONG).show()
        }
    }
}
