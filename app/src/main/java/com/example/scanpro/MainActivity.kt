package com.example.scanpro

import android.app.KeyguardManager
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.view.KeyEvent
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.flow.first
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import com.example.scanpro.core.security.ShortcutToken
import com.example.scanpro.core.util.MimeTypes
import com.example.scanpro.core.util.preferHighestRefreshRate
import com.example.scanpro.core.util.queryDisplayName
import com.example.scanpro.ui.EmphasizedDecelerate
import com.example.scanpro.ui.LaunchIntro
import com.example.scanpro.ui.LaunchIntroSchedule
import androidx.core.content.ContextCompat
import android.content.Context
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.core.view.WindowCompat
import androidx.fragment.app.FragmentActivity
import androidx.interpolator.view.animation.FastOutSlowInInterpolator
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.repeatOnLifecycle
import com.example.scanpro.core.crash.CrashReportPrompt
import com.example.scanpro.core.designsystem.ScanProTheme
import com.example.scanpro.core.ui.CoachHost
import com.example.scanpro.core.designsystem.ThemeTransition
import com.example.scanpro.core.notifications.AppNotifications
import com.example.scanpro.feature.document.DocumentEditor
import com.example.scanpro.core.ui.SupportTopic
import com.example.scanpro.core.ui.contactSupport
import com.example.scanpro.core.ui.launchOrExplain
import com.example.scanpro.core.ui.openPlayStoreListing
import com.example.scanpro.model.AccentPalette
import com.example.scanpro.model.ThemeMode
import com.example.scanpro.navigation.ScanProDestinations
import com.example.scanpro.core.operations.UiMessage
import com.example.scanpro.scanner.HardwareShutter
import com.example.scanpro.ui.ScanProApp
import com.example.scanpro.scanner.CompatScannerBackend
import com.example.scanpro.scanner.CompatScannerFlow
import com.example.scanpro.scanner.DownloadNotice
import com.example.scanpro.scanner.ModuleState
import com.example.scanpro.scanner.compatScannerSession
import com.example.scanpro.core.util.googlePlayServicesAvailable
import com.example.scanpro.scanner.COMPAT_SCANNER_PAGE_LIMIT
import com.example.scanpro.scanner.GoogleReviewRequest
import com.example.scanpro.scanner.GoogleReviewResult
import com.example.scanpro.scanner.handleScannerResult
import com.example.scanpro.scanner.compatScannerOptions
import com.google.mlkit.vision.documentscanner.GmsDocumentScanning
import com.google.mlkit.vision.documentscanner.GmsDocumentScanningResult
import dagger.hilt.android.AndroidEntryPoint
import dagger.hilt.android.migration.OptionalInject
import dagger.hilt.android.migration.OptionalInjectCheck
import java.util.Locale
import javax.inject.Inject
import kotlinx.coroutines.launch
import android.app.UiModeManager
import android.content.IntentSender
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.os.Looper
import com.example.scanpro.core.designsystem.readMotionEnabled
import android.util.Log
import android.view.View
import android.view.ViewTreeObserver
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.core.os.BundleCompat
import androidx.core.splashscreen.SplashScreen
import com.example.scanpro.core.designsystem.LocalMotionEnabled
import com.example.scanpro.core.designsystem.rememberLiveMotionEnabled
import com.example.scanpro.core.security.FolderLock
import com.example.scanpro.core.security.LocalDeviceUnlock
import com.example.scanpro.core.text.AppLocale
import com.example.scanpro.model.MAX_SHARED_IMPORTS
import com.example.scanpro.model.MAX_IMPORT_IMAGES
import com.example.scanpro.core.ui.isForeignContentUri
import com.example.scanpro.core.ui.sharedStream
import com.example.scanpro.core.ui.sharedStreams
import com.google.android.gms.common.moduleinstall.InstallStatusListener
import com.google.android.gms.common.moduleinstall.ModuleInstall
import com.google.android.gms.common.moduleinstall.ModuleInstallRequest
import com.google.android.gms.common.moduleinstall.ModuleInstallStatusUpdate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.android.awaitFrame
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.withTimeoutOrNull

// OptionalInject: without it, opening the app while Android backs it up or transfers it crashes (see onCreate).
@OptionalInject
@AndroidEntryPoint
class MainActivity : FragmentActivity() {

    private val viewModel: AppViewModel by viewModels()
    @Inject lateinit var notifications: AppNotifications
    @Inject lateinit var documentEditor: DocumentEditor
    @Inject lateinit var folderLock: FolderLock
    private val interpolator = FastOutSlowInInterpolator()

    /** Clients by page limit: a new scan takes up to the session limit, Add page the room left, Retake one page. */
    private val compatibilityClients = HashMap<Int, com.google.mlkit.vision.documentscanner.GmsDocumentScanner>()
    private var compatPageLimit = COMPAT_SCANNER_PAGE_LIMIT
    private val compatibilityScanner get() = compatibilityClients.getOrPut(compatPageLimit) { GmsDocumentScanning.getClient(compatScannerOptions(compatPageLimit)) }

    /** Set while Google's scanner was opened from the review of Google pages (Add page, Retake); null for a new scan. */
    private var googleReviewRequest: GoogleReviewRequest? = null

    /** The Files folder the Google AI scan was started from, for its pages (null: none); kept with the activity's state. */
    private var googleScanFolder: String? = null

    private val scannerLauncher = registerForActivityResult(
        ActivityResultContracts.StartIntentSenderForResult()
    ) { activityResult ->
        val folder = googleScanFolder.also { googleScanFolder = null }
        val review = googleReviewRequest.also { googleReviewRequest = null }
        val ok = activityResult.resultCode == RESULT_OK
        val scan = if (ok) GmsDocumentScanningResult.fromActivityResultIntent(activityResult.data) else null
        val pageUris = scan?.pages?.map { it.imageUri }.orEmpty()
        if (review != null) {
            // From the review: cancelling, or nothing coming back, leaves the review exactly as it was.
            if (pageUris.isNotEmpty()) viewModel.deliverGoogleReviewResult(GoogleReviewResult(review, pageUris))
            return@registerForActivityResult
        }
        // Through the same queue as every other outside import: with the app lock on, nothing is added until it is unlocked (T55-08).
        handleScannerResult(
            resultOk = ok,
            pages = pageUris,
            // Cancelled, closed by an error of its own, or empty: say so, with the way to try again (problem 11).
            noPages = {
                viewModel.showMessage(
                    UiMessage(
                        getString(R.string.main_compat_scanner_none_back),
                        actionLabel = getString(R.string.main_compat_scanner_scan_again),
                        onAction = { startCompatibilityScanner(folder) }
                    )
                )
            },
            submit = { it() },
            import = { pages -> viewModel.submitGoogleScan(pages, folder) }
        )
    }

    private val imageImportLauncher = registerForActivityResult(
        ActivityResultContracts.PickMultipleVisualMedia(MAX_IMPORT_IMAGES)
    ) { uris ->
        // Through the same queue as every other outside import, so with app lock on nothing is added to the library
        // until it is unlocked (F293: the widget's Import saved photos straight in).
        if (uris.isNotEmpty()) viewModel.submitPickedPhotos(uris)
    }

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(AppLocale.wrapForActivity(newBase))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        // The splash library needs its own Theme.SplashScreen on Android 11 and older and crashes without it;
        // the activity uses the app theme, so there the first frame is held back instead (same effect).
        val splash = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) installSplashScreen() else null
        super.onCreate(savedInstanceState)
        // While Android backs up the app or moves it to another phone, the process runs with a plain Application instead
        // of ScanProApplication, so nothing is injected. Say so and close before the view model or an injected field is
        // touched. The process is left alone: ending it would stop the transfer, and Android ends it itself afterwards.
        if (!OptionalInjectCheck.wasInjectedByHilt(this)) {
            Toast.makeText(this, R.string.main_backup_in_progress, Toast.LENGTH_LONG).show()
            finish()
            return
        }
        androidx.core.app.ActivityCompat.setPermissionCompatDelegate(OwnLaunchPermissionDelegate)
        // Screen off is a protected broadcast only the system sends. Below Android 13 ContextCompat guards a not-exported
        // receiver with a signature permission, which Robolectric's older SDKs refuse at registration; plain
        // registration is safe there, since no app can send this broadcast.
        val screenOff = android.content.IntentFilter(Intent.ACTION_SCREEN_OFF)
        if (android.os.Build.VERSION.SDK_INT >= 33) registerReceiver(screenOffReceiver, screenOff, RECEIVER_NOT_EXPORTED)
        else registerReceiver(screenOffReceiver, screenOff)
        // A recreation (rotation, language or theme change) has no launch screen to finish: its state is already
        // loaded, so it must not be held back for the launch animation either.
        // F140: a saved state does not always mean a recreation. When Android ends the process in the background (OnePlus
        // does this often) and the app is opened again from its icon, the activity comes back with its saved state in a new
        // process: a real cold start, with the system launch screen showing, that used to skip the launch animation and the
        // launch-screen hold. The first activity of a process is always a launch.
        val firstInProcess = !activityCreatedInProcess
        activityCreatedInProcess = true
        val freshLaunch = savedInstanceState == null || firstInProcess
        // The launch animation plays for a plain start from the launcher. Shortcuts, shares, notification taps and
        // reopening from Recents go straight to the app, and a recreation never replays it. App lock also skips it
        // (decided once the setting has loaded): the lock screen asks for a fingerprint straight away.
        // And only on the first such start after an install or update, or of the day (LaunchIntroSchedule, owner 2026-12-17).
        introWanted = freshLaunch && isLauncherIntent(intent) && !launchedFromHistory(intent) && animationsEnabled() &&
            LaunchIntroSchedule.consumeIfDue(this)
        if (freshLaunch) {
            if (splash != null) showLaunchScreenUntilReady(splash) else holdFirstFrameUntilReady()
        }
        // Edits that were still waiting when the app was last stopped run now, once per process.
        documentEditor.resumeInterrupted()
        // A recreated activity (rotation, theme change) still holds the original intent; only act on it once.
        // Reopening from Recents after backing out redelivers the intent the task started with (a shared PDF, a
        // shortcut); every action here is one-shot, so it is not replayed then.
        if (savedInstanceState == null && !launchedFromHistory(intent)) handleIntent(intent, freshStart = true)
        // A PDF from another app still waiting for unlock when Android closed the process: queue it again.
        // The folder a Google AI scan was started from, when Android closed the app while the scanner was open.
        savedInstanceState?.getString(STATE_GOOGLE_SCAN_FOLDER)?.let { googleScanFolder = it }
        GoogleReviewRequest.decode(savedInstanceState?.getString(STATE_GOOGLE_REVIEW_REQUEST))?.let { googleReviewRequest = it; compatPageLimit = it.pageLimit }
        lifecycleScope.launch { viewModel.googleReviewScanRequests.collect { startGoogleScanForReview(it) } }
        if (savedInstanceState != null && viewModel.pendingExternalPdfView == null) {
            BundleCompat.getParcelable(savedInstanceState, STATE_PENDING_PDF_VIEW, Uri::class.java)
                ?.takeIf(::isAllowedExternalUri)?.let { viewModel.queueExternalPdfView(it, closeAppOnBack = true) }
        }
        savedInstanceState?.let(::restoreWaitingShares)
        enableEdgeToEdge()
        // The app draws behind both system bars; screens pad their own content with the insets. The
        // bars themselves stay available (hiding them took three-button navigation away from people).
        WindowCompat.setDecorFitsSystemWindows(window, false)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            // No translucent scrim behind the gesture bar; the status bar never had one on these versions.
            window.isNavigationBarContrastEnforced = false
        }
        // Highest refresh rate the display offers at its current resolution (PLAN-perf-4).
        preferHighestRefreshRate()
        // Off the main thread at start-up: publishing reads this install's shortcut token from disk on first use and
        // makes a call to the system's shortcut service, neither of which the first frame should wait for.
        lifecycleScope.launch(Dispatchers.IO) { publishShortcuts() }
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                // With app lock on, keep documents out of screenshots and the recent-apps preview.
                // Also while a locked folder is open this session, so its documents stay out of screenshots too.
                combine(viewModel.appLockEnabled, folderLock.locked, folderLock.hidden) { appLocked, locked, hidden ->
                    appLocked != false || locked.any { it !in hidden }
                }.collect { secure ->
                    if (secure && !BuildConfig.DEBUG) window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
                    else window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
                }
            }
        }
        // CameraX's one-off start-up (its executors and camera list) runs now, off the main thread, so the first time the
        // camera opens does not pay for it while the screen is sliding in.
        // Once the main thread is first idle, after the first frame (audit 2026-12-11, P5): started before setContent
        // it competed with drawing the first screen on every launch, also when the camera is never opened.
        if (packageManager.hasSystemFeature(PackageManager.FEATURE_CAMERA_ANY)) {
            Looper.myQueue().addIdleHandler {
                runCatching { ProcessCameraProvider.getInstance(applicationContext) }
                false
            }
        }
        setContent {
          androidx.compose.runtime.CompositionLocalProvider(
            LocalDeviceUnlock provides { onSuccess -> authenticate(onSuccess = onSuccess) },
            LocalMotionEnabled provides rememberLiveMotionEnabled()
          ) {
            val themeMode by viewModel.themeMode.collectAsStateWithLifecycle()
            val dynamicColor by viewModel.dynamicColor.collectAsStateWithLifecycle()
            val savedPalette by viewModel.accentPalette.collectAsStateWithLifecycle()
            val sessionUnlocked by viewModel.sessionUnlocked.collectAsStateWithLifecycle()
            val appLock by viewModel.appLockEnabled.collectAsStateWithLifecycle()
            // True until this start's launch animation has played (or been ruled out). Not saveable: a restored false from
            // the process before would rule out this cold start's animation. A recreation within the process never replays
            // it, because introWanted is false then (freshLaunch above).
            var launchPending by remember { mutableStateOf(introWanted) }
            // The app settles from a slight zoom while the launch animation opens onto it.
            val settle = remember { Animatable(1f) }
            val launchScope = rememberCoroutineScope()
            // Nothing is drawn until the saved theme has loaded (see holdLaunchScreenUntilReady).
            val mode = themeMode ?: return@CompositionLocalProvider
            val palette = savedPalette ?: return@CompositionLocalProvider
            val lock = appLock ?: return@CompositionLocalProvider
            val playIntro = launchPending && introWanted && !lock
            if (launchPending && !playIntro) LaunchedEffect(Unit) { launchPending = false }
            val targetDark = when (mode) {
                ThemeMode.LIGHT -> false
                ThemeMode.DARK -> true
                ThemeMode.SYSTEM -> isSystemInDarkTheme()
            }
            // Android 12+ draws the launch screen before the app runs, in the mode it believes the app is in. Tell it
            // the app's choice (kept by the system), so from the next start the launch screen is light for a light
            // app on a dark phone, instead of a dark launch screen cutting to a light app. The resulting
            // configuration change is handled in place (manifest configChanges), so nothing restarts.
            LaunchedEffect(mode) { applyAppNightMode(mode) }
            // A change of light/dark, colour theme or wallpaper colours crossfades rather than snapping.
            ThemeTransition(AppTheme(targetDark, palette, dynamicColor)) { theme ->
                val dark = theme.dark
                // Status and navigation bar icons follow the app's theme, not the system's.
                DisposableEffect(dark) {
                    // Explicit light/dark styles: with SystemBarStyle.auto, enableEdgeToEdge turns the navigation-bar
                    // contrast scrim back on, which draws a near-white band under the app's bottom bar on
                    // three-button navigation.
                    val transparent = android.graphics.Color.TRANSPARENT
                    val style = if (dark) SystemBarStyle.dark(transparent) else SystemBarStyle.light(transparent, transparent)
                    enableEdgeToEdge(statusBarStyle = style, navigationBarStyle = style)
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) window.isNavigationBarContrastEnforced = false
                    onDispose { }
                }
                ScanProTheme(themeMode = if (dark) ThemeMode.DARK else ThemeMode.LIGHT, dynamicColor = theme.dynamicColor, palette = theme.palette) {
                    // The crash prompt is a dialog window, which would sit on top of the launch animation.
                    if (!playIntro) CrashReportPrompt()
                    Box(Modifier.fillMaxSize().graphicsLayer { scaleX = settle.value; scaleY = settle.value }) {
                    // The first-visit tours run inside this (one at a time, whichever screen they are on).
                    CoachHost {
                    ScanProApp(
                        viewModel = viewModel,
                        launchSettled = !playIntro,
                        sessionUnlocked = sessionUnlocked,
                        onFallbackScanner = ::startCompatibilityScanner,
                        onImportImages = {
                            imageImportLauncher.launchOrExplain(
                                this@MainActivity, PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                            )
                        },
                        onUnlock = {
                            authenticate(
                                // Said on the lock screen: ordinary messages wait behind it (F885).
                                onProblem = viewModel::showUnlockProblem,
                                // The screen lock was removed after app lock was turned on. Only the device
                                // owner can remove it, so let them in and switch app lock off rather than
                                // locking them out of their documents for good.
                                onNoScreenLock = {
                                    viewModel.setAppLock(false)
                                    viewModel.markUnlocked()
                                    viewModel.showMessage(getString(R.string.main_screen_lock_removed))
                                }
                            ) { viewModel.markUnlocked() }
                        },
                        onAppLockChange = { enabled ->
                            // Turning the lock off needs authentication too, or anyone holding the phone could disable it.
                            authenticate {
                                viewModel.setAppLock(enabled)
                                viewModel.markUnlocked()
                            }
                        }
                    )
                    }
                    }
                    if (playIntro) {
                        LaunchIntro(
                            dark = dark,
                            onReveal = {
                                launchScope.launch {
                                    settle.snapTo(1.04f)
                                    settle.animateTo(1f, tween(420, easing = EmphasizedDecelerate))
                                }
                            },
                            onFinished = { launchPending = false }
                        )
                    }
                }
            }
        }
      }
        }

    /** The system's per-app dark mode (Android 12+): what it draws the launch screen in. */
    private fun applyAppNightMode(mode: ThemeMode) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return
        val manager = getSystemService(UiModeManager::class.java) ?: return
        val night = when (mode) {
            ThemeMode.LIGHT -> UiModeManager.MODE_NIGHT_NO
            ThemeMode.DARK -> UiModeManager.MODE_NIGHT_YES
            ThemeMode.SYSTEM -> UiModeManager.MODE_NIGHT_AUTO
        }
        runCatching { manager.setApplicationNightMode(night) }
    }

    /**
     * Language and light/dark changes arrive here instead of restarting the activity (manifest configChanges): Compose
     * re-reads its configuration, so the screen that asked for the change stays up, with no blank frame between an
     * old and a new activity. Only the launcher shortcuts hold strings outside Compose, so they are published again.
     */
    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        // Only a language change alters the shortcuts' words; rotations and size changes (which also arrive here)
        // used to republish them each time, a call into the system's shortcut service on the main thread.
        if (resources.configuration.locales.toLanguageTags() != shortcutLocales) publishShortcuts()
    }

    /** The languages the launcher shortcuts were last published in. */
    private var shortcutLocales: String? = null

    /**
     * Keeps the launch screen up until the saved theme, lock and welcome settings have loaded (normally a few
     * milliseconds, never longer than [LAUNCH_SCREEN_MAX_HOLD_MS]), so nothing flashes in the wrong theme.
     * When the launch animation plays, it starts from the same picture, so the launch screen just steps aside, as it
     * does over a PDF opened from another app ([launchScreenCutsToPdf]); otherwise it fades instead of cutting to the app.
     */
    private fun showLaunchScreenUntilReady(splash: SplashScreen) {
        val startedAt = SystemClock.uptimeMillis()
        // Whether the launch picture is the dark one. Read now: once the app's own choice has been passed to the system
        // (applyAppNightMode) the configuration follows the app, whatever the picture already on screen looks like.
        val launchScreenDark =
            (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
        var logged = false
        splash.setKeepOnScreenCondition {
            val ready = viewModel.launchStateReady
            val keep = !ready && SystemClock.uptimeMillis() - startedAt < LAUNCH_SCREEN_MAX_HOLD_MS
            // Debug builds log how long the launch screen waited, and whether the settings or the time cap ended it.
            if (!keep && !logged && BuildConfig.DEBUG) {
                logged = true
                Log.d("ScanProLaunch", "launch screen released after ${SystemClock.uptimeMillis() - startedAt} ms, settings ready=$ready")
            }
            keep
        }
        splash.setOnExitAnimationListener { provider ->
            lifecycleScope.launch {
                // F140: the hold above has a time cap, and a cold start of a debug build (or a busy phone) reaches it before
                // the settings are read: 2 of 3 measured starts on the OnePlus. The launch screen then faded to an empty
                // window, the app drew nothing until the settings came, and the launch animation appeared late or seemed
                // not to play. Keep the launch screen's picture until the app can draw its first frame, within a second cap.
                if (!viewModel.launchStateReady) {
                    withTimeoutOrNull(LAUNCH_HANDOFF_MAX_WAIT_MS) {
                        combine(viewModel.themeMode, viewModel.accentPalette, viewModel.appLockEnabled) { theme, palette, lock ->
                            theme != null && palette != null && lock != null
                        }.first { it }
                    }
                    // Two frames, so Compose has drawn the launch animation (or the app) underneath before the picture goes.
                    repeat(2) { awaitFrame() }
                }
                val lock = viewModel.appLockEnabled.value
                val cutsToPdf = launchScreenCutsToPdf(viewModel.standalonePdf.value != null, lock, viewModel.themeMode.value, launchScreenDark)
                if ((introWanted && lock == false) || cutsToPdf) {
                    // When the launch animation plays, it starts from the exact same picture.
                    // Step aside immediately so LaunchIntro smoothly takes over without being obscured by the system overlay.
                    // The same for a PDF from another app: the viewer is already drawn underneath, and a fade only
                    // kept it behind the launch picture for another 220 ms.
                    provider.remove()
                } else {
                    provider.view.animate()
                        .alpha(0f)
                        .setDuration(220L)
                        .setInterpolator(interpolator)
                        .withEndAction { provider.remove() }
                        .start()
                    // Safety timeout: ensure the splash view is always removed even if the animator is dropped or stalled.
                    provider.view.postDelayed({ runCatching { provider.remove() } }, 350L)
                }
            }
        }
    }

    /** Android 11 and older: don't draw until the saved theme, lock and welcome settings are known (or the hold times out). */
    private fun holdFirstFrameUntilReady() {
        val startedAt = SystemClock.uptimeMillis()
        val content = findViewById<View>(android.R.id.content)
        content.viewTreeObserver.addOnPreDrawListener(object : ViewTreeObserver.OnPreDrawListener {
            override fun onPreDraw(): Boolean {
                val ready = viewModel.launchStateReady ||
                    SystemClock.uptimeMillis() - startedAt >= LAUNCH_SCREEN_MAX_HOLD_MS
                if (ready) {
                    content.viewTreeObserver.removeOnPreDrawListener(this)
                    val isDark = when (viewModel.themeMode.value) {
                        ThemeMode.DARK -> true
                        ThemeMode.LIGHT -> false
                        else -> (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
                            Configuration.UI_MODE_NIGHT_YES
                    }
                    val targetBg = if (isDark) {
                        ContextCompat.getColor(this@MainActivity, R.color.scanpro_window_dark)
                    } else {
                        ContextCompat.getColor(this@MainActivity, R.color.scanpro_window_light)
                    }
                    window.decorView.setBackgroundColor(targetBg)
                }
                return ready
            }
        })
    }

    /** Set in onCreate: whether this start should play the launch animation (still skipped with app lock on). */
    private var introWanted = false

    private fun isLauncherIntent(intent: Intent?): Boolean =
        intent?.action == Intent.ACTION_MAIN && intent.hasCategory(Intent.CATEGORY_LAUNCHER)

    /** False when animations are off in the system settings; then the launch animation does not play. */
    private fun animationsEnabled(): Boolean = readMotionEnabled(this)

    private fun launchedFromHistory(intent: Intent?): Boolean =
        intent != null && intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY != 0

    /**
     * Photos and several PDFs shared from another app that were still waiting (for the unlock, say) when Android closed
     * the process are queued again. After a rotation the view model still holds them, so nothing is added twice.
     */
    private fun restoreWaitingShares(state: Bundle) {
        if (viewModel.waitingSharedPdfs.isNotEmpty() || viewModel.waitingSharedPhotos.isNotEmpty()) return
        fun saved(key: String): List<Uri> =
            BundleCompat.getParcelableArrayList(state, key, Uri::class.java).orEmpty().filter(::isAllowedExternalUri)
        saved(STATE_WAITING_PDFS).takeIf { it.isNotEmpty() }?.let { viewModel.submitSharedPdfs(it) }
        saved(STATE_WAITING_PHOTOS).takeIf { it.isNotEmpty() }?.let { viewModel.submitSharedPhotos(it) }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        viewModel.pendingExternalPdfView?.let { outState.putParcelable(STATE_PENDING_PDF_VIEW, it) }
        // At most MAX_SHARED_IMPORTS of each: repeated shares behind the lock must not outgrow what a Bundle can carry.
        viewModel.waitingSharedPdfs.take(MAX_SHARED_IMPORTS).takeIf { it.isNotEmpty() }
            ?.let { outState.putParcelableArrayList(STATE_WAITING_PDFS, ArrayList(it)) }
        viewModel.waitingSharedPhotos.take(MAX_SHARED_IMPORTS).takeIf { it.isNotEmpty() }
            ?.let { outState.putParcelableArrayList(STATE_WAITING_PHOTOS, ArrayList(it)) }
        googleScanFolder?.let { outState.putString(STATE_GOOGLE_SCAN_FOLDER, it) }
        googleReviewRequest?.let { outState.putString(STATE_GOOGLE_REVIEW_REQUEST, it.encode()) }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIntent(intent)
    }

    /** Either volume key takes a photo while the scanner is up, for one-handed batch scanning. */
    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        val volume = keyCode == KeyEvent.KEYCODE_VOLUME_UP || keyCode == KeyEvent.KEYCODE_VOLUME_DOWN
        return (volume && event?.repeatCount == 0 && HardwareShutter.onVolumeKey()) || super.onKeyDown(keyCode, event)
    }

    override fun onKeyUp(keyCode: Int, event: KeyEvent?): Boolean {
        val volume = keyCode == KeyEvent.KEYCODE_VOLUME_UP || keyCode == KeyEvent.KEYCODE_VOLUME_DOWN
        return (volume && HardwareShutter.active) || super.onKeyUp(keyCode, event)
    }

    /**
     * Acts on a launch or share intent. MainActivity is exported, so any app can start it with extras ScanPro cannot read
     * (a class it doesn't have, a wrong type): reading them throws, and that used to close ScanPro on launch (T3). Such an
     * intent is ignored and the app opens normally.
     */
    private fun handleIntent(intent: Intent?, freshStart: Boolean = false) {
        try {
            dispatchIntent(intent, freshStart)
        } catch (unreadable: RuntimeException) {
            Log.w("ScanPro", "Ignored an intent whose extras could not be read", unreadable)
        }
    }

    /** [freshStart]: this activity was started for [intent] (not handed it while already open). */
    private fun dispatchIntent(intent: Intent?, freshStart: Boolean) {
        if (intent == null) return
        // Queued imports outlive this Activity (they wait in the ViewModel until unlock), so capture
        // the ViewModel itself rather than `this`, which would leak a rotated-away Activity.
        val appViewModel = viewModel
        val action = intent.action
        // Called off the main thread only (resolveTypesThen); the application's context, so no Activity is held meanwhile.
        val appContext = applicationContext
        val intentType = intent.type
        fun typeOf(uri: Uri): String = externalTypeOf(appContext, intentType, uri)
        // The ViewModel's scope: a rotation while the types are being asked for does not drop the shared files.
        val typesScope = appViewModel.viewModelScope

        when (action) {
            ACTION_OPEN_DOCUMENT -> intent.getStringExtra(EXTRA_DOCUMENT_ID)?.let(viewModel::requestOpenDocument)
            ACTION_OPEN_TRASH -> viewModel.requestDestination(ScanProDestinations.TRASH)
            ACTION_OPEN_SETTINGS -> viewModel.requestDestination(ScanProDestinations.SETTINGS)
            ACTION_OPEN_BACKUP -> viewModel.requestDestination(ScanProDestinations.SETTINGS_BACKUP)
            ACTION_OPEN_KEPT_SCANS -> viewModel.requestDestination(ScanProDestinations.KEPT_SCANS)
            ACTION_OPEN_TOOLS -> viewModel.requestDestination(ScanProDestinations.TOOLS)
            ACTION_OPEN_FILES -> viewModel.requestDestination(ScanProDestinations.FILES)
            ACTION_SCAN_NOW -> {
                // Launchers rank shortcuts by how often each is used.
                ShortcutManagerCompat.reportShortcutUsed(this, SHORTCUT_SCAN_NOW)
                viewModel.requestScan(intent.getStringExtra(EXTRA_SCAN_MODE).orEmpty())
            }
            ACTION_IMPORT_IMAGES -> imageImportLauncher.launchOrExplain(this, PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
            // The two support actions leave the app (an email draft, one with a diagnostics file), so they are
            // honoured only from the app's own shortcuts (F215); from anywhere else the app simply opens.
            ACTION_REPORT_ISSUE -> if (ShortcutToken.matches(this, intent)) {
                ShortcutManagerCompat.reportShortcutUsed(this, SHORTCUT_REPORT_ISSUE)
                lifecycleScope.launch { contactSupport(this@MainActivity, SupportTopic.ISSUE) }
            }
            ACTION_GIVE_FEEDBACK -> if (ShortcutToken.matches(this, intent)) {
                ShortcutManagerCompat.reportShortcutUsed(this, SHORTCUT_GIVE_FEEDBACK)
                lifecycleScope.launch { contactSupport(this@MainActivity, SupportTopic.FEEDBACK) }
            }
            // Shortcuts pinned from an earlier build still carry the old single support action.
            ACTION_SUPPORT -> openPlayStoreListing(this)
            Intent.ACTION_SEND -> {
                // Another app's extras: unreadable ones are ignored rather than closing ScanPro (T3).
                val uri = sharedStream(intent)
                // One shared file is handled as "Open with" is, as other PDF apps do: a PDF opens in the viewer (importing
                // it drew every page as a picture first, slow for a long file, and added a copy nobody asked for; the
                // viewer's "Add to library" imports it in one tap); a photo opens in the scan review (F482).
                if (uri != null && isAllowedExternalUri(uri)) {
                    typesScope.resolveTypesThen(listOf(uri), ::typeOf) { types ->
                        dispatchExternalViewIntent(
                            uri = uri,
                            isAllowed = { true },
                            typeOf = types,
                            onOpenPdf = { pdf -> appViewModel.queueExternalPdfView(pdf, closeAppOnBack = freshStart) },
                            onImportImages = appViewModel::submitSharedPhotos,
                            onUnsupported = { appViewModel.showSharedFilesLeftOut(1) }
                        )
                    }
                }
            }
            Intent.ACTION_SEND_MULTIPLE -> {
                val shared = sharedStreams(intent).filter(::isAllowedExternalUri)
                // Another app can share any number of files; only the first ones are queued, and the user is told.
                val uris = shared.take(MAX_SHARED_IMPORTS)
                val tooMany = if (shared.size > uris.size) {
                    resources.getQuantityString(R.plurals.err_share_too_many_files, uris.size, uris.size, shared.size)
                } else null
                tooMany?.let(appViewModel::showMessage)
                // Several PDFs arrive as one document each; images become the pages of one document. A sender that says
                // all are images (or all PDFs) is trusted; otherwise each file's type is asked of its provider once, off
                // the main thread, so sharing 100 photos makes no 200 calls into another app and holds no launch.
                val type = intent.type.orEmpty()
                fun dispatchShared(types: (Uri) -> String) {
                    val pdfs = uris.filter { types(it) == MimeTypes.PDF || it.toString().endsWith(".pdf", ignoreCase = true) }
                    val images = uris.filter { it !in pdfs && types(it).startsWith(MimeTypes.IMAGE_PREFIX) }
                    val leftOut = uris.size - pdfs.size - images.size
                    // With PDFs the import's last message says it too: said now, that message would replace it.
                    if (leftOut > 0 && pdfs.isEmpty()) appViewModel.showSharedFilesLeftOut(leftOut, tooMany)
                    if (pdfs.isNotEmpty()) appViewModel.submitSharedPdfs(pdfs, leftOut)
                    // The photos open in the scan review first (F482), as one document to crop, filter and order.
                    if (images.isNotEmpty()) appViewModel.submitSharedPhotos(images)
                }
                if (type.startsWith(MimeTypes.IMAGE_PREFIX) || type == MimeTypes.PDF) dispatchShared { type }
                else if (uris.isNotEmpty()) typesScope.resolveTypesThen(uris, ::typeOf, then = ::dispatchShared)
            }
            Intent.ACTION_VIEW -> {
                val uri = intent.data
                if (uri != null && isAllowedExternalUri(uri)) {
                    fun dispatch(types: (Uri) -> String) = dispatchExternalViewIntent(
                        uri = uri,
                        isAllowed = { true },
                        typeOf = types,
                        // Queued like an import, so a locked library is opened only after unlock.
                        onOpenPdf = { pdf -> appViewModel.queueExternalPdfView(pdf, closeAppOnBack = freshStart) },
                        onImportImages = appViewModel::submitSharedPhotos,
                        onUnsupported = { appViewModel.showSharedFilesLeftOut(1) }
                    )
                    // "Open with" from a file manager names the type (or the address ends in .pdf): the viewer is then
                    // queued at once, before the first frame, so the PDF is the first thing drawn. Only an intent that
                    // does not say what it is waits for the sender's provider, off the main thread.
                    val known = typeKnownWithoutProvider(intent.type, uri.toString())
                    if (known != null) dispatch { known } else typesScope.resolveTypesThen(listOf(uri), ::typeOf, then = ::dispatch)
                }
            }
        }
    }

    /**
     * Only content:// URIs from other apps are imported. file:// URIs and URIs served by ScanPro's own
     * providers are refused, so another app can't point the importer at ScanPro's private files.
     */
    private fun isAllowedExternalUri(uri: Uri): Boolean = isForeignContentUri(uri, packageName)

    /**
     * Launcher shortcuts, published at runtime: a static shortcuts.xml cannot name the package, which differs
     * between the debug and release builds, and each intent here is one this activity really handles.
     */
    private fun publishShortcuts() {
        shortcutLocales = resources.configuration.locales.toLanguageTags()
        runCatching {
            fun shortcut(id: String, short: Int, long: Int, action: String) = launcherShortcut(this, id, short, long, action)
            ShortcutManagerCompat.setDynamicShortcuts(
                this,
                listOf(
                    shortcut(SHORTCUT_SCAN_NOW, R.string.shortcut_scan_short, R.string.shortcut_scan_long, ACTION_SCAN_NOW),
                    shortcut(SHORTCUT_REPORT_ISSUE, R.string.shortcut_bugs_short, R.string.shortcut_bugs_long, ACTION_REPORT_ISSUE),
                    shortcut(SHORTCUT_GIVE_FEEDBACK, R.string.shortcut_dont_remove_short, R.string.shortcut_dont_remove_long, ACTION_GIVE_FEEDBACK)
                )
            )
            // An icon already on the home screen keeps the intent it was placed with until it is told otherwise.
            ShortcutManagerCompat.updateShortcuts(this, listOf(homeScanShortcut(this)))
        }
    }

    override fun onDestroy() {
        runCatching { unregisterReceiver(screenOffReceiver) }
        // This activity no longer receives the scanner download's news; a recreated one takes over (T55-12).
        compatibilityFlow.detach()
        super.onDestroy()
    }

    override fun onStop() {
        super.onStop()
        val now = SystemClock.elapsedRealtime()
        // L1: a recreation for a configuration change, or a trip to an activity this app just started (picker, share
        // sheet, settings, permission dialog), is not a leave; Home, Recents and screen off still are.
        // A screen turned off during a translucent launch (permission dialog, share sheet) can reach us before this stop;
        // a screen that is off now is never an own trip (review round 6, finding 1).
        val interactive = (getSystemService(POWER_SERVICE) as? android.os.PowerManager)?.isInteractive ?: true
        val ownTrip = ownLaunches.stopIsOwnTrip(now) && interactive
        if (isChangingConfigurations) viewModel.onStoppedForConfigurationChange()
        else viewModel.onAppStopped(now, ownLaunch = ownTrip)
        notifications.appVisible = false
    }

    override fun onResume() {
        // L1: back without having stopped (a dialog-style activity): the launch mark must not excuse a later leave.
        ownLaunches.resumed()
        super.onResume()
    }

    /** L1: launches this activity makes; see [OwnLaunchTracker]. */
    private val ownLaunches = OwnLaunchTracker()

    /** L1: the screen went off; a trip to an activity this app started then counts as a leave. */
    private val screenOffReceiver = object : android.content.BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action == Intent.ACTION_SCREEN_OFF) viewModel.onScreenOff()
        }
    }

    /** L1: every launch from this activity passes here: startActivity, the result launchers and the share sheet. */
    @Deprecated("Overridden only to note the launch for the app lock (L1); use the Activity Result API.")
    override fun startActivityForResult(intent: Intent, requestCode: Int, options: Bundle?) {
        ownLaunches.launched(SystemClock.elapsedRealtime())
        try {
            @Suppress("DEPRECATION")
            super.startActivityForResult(intent, requestCode, options)
        } catch (error: Throwable) {
            ownLaunches.launchFailed()
            throw error
        }
    }

    /** L1: the system document scanner and other IntentSender launches. */
    @Deprecated("Overridden only to note the launch for the app lock (L1); use the Activity Result API.")
    override fun startIntentSenderForResult(
        intent: IntentSender, requestCode: Int, fillInIntent: Intent?, flagsMask: Int, flagsValues: Int, extraFlags: Int, options: Bundle?
    ) {
        ownLaunches.launched(SystemClock.elapsedRealtime())
        try {
            @Suppress("DEPRECATION")
            super.startIntentSenderForResult(intent, requestCode, fillInIntent, flagsMask, flagsValues, extraFlags, options)
        } catch (error: Throwable) {
            ownLaunches.launchFailed()
            throw error
        }
    }

    /** L1: permission requests (Activity.requestPermissions cannot be overridden) note the launch through this. */
    private object OwnLaunchPermissionDelegate : androidx.core.app.ActivityCompat.PermissionCompatDelegate {
        override fun requestPermissions(activity: android.app.Activity, permissions: Array<String>, requestCode: Int): Boolean {
            (activity as? MainActivity)?.ownLaunches?.launched(SystemClock.elapsedRealtime())
            return false // the request goes on as usual
        }

        override fun onActivityResult(activity: android.app.Activity, requestCode: Int, resultCode: Int, data: Intent?): Boolean = false
    }

    override fun onStart() {
        super.onStart()
        // elapsedRealtime: changing the phone's clock cannot shorten or stretch the time away. The wait is the user's
        // "Lock after" choice (U21), 30 s unless they changed it.
        viewModel.onAppStarted(SystemClock.elapsedRealtime(), viewModel.appLockAfter.value.ms)
        // Back in the app: finished and failed jobs speak through the snackbar again, and old notices are stale.
        notifications.appVisible = true
        notifications.clearTaskNotices()
    }

    /**
     * The activity's flow, made with the activity so a recreated one takes over a running download at once (T55-12); the
     * download itself lives in the process-wide session, so a second tap, or a recreated activity, starts no second one.
     */
    private val compatibilityFlow: CompatScannerFlow = run {
        CompatScannerFlow(
            backend = object : CompatScannerBackend {
                override fun playServicesAvailable() = googlePlayServicesAvailable(this@MainActivity)

                override fun playServicesFixable() =
                    com.example.scanpro.core.util.googlePlayServicesState(this@MainActivity) != com.example.scanpro.core.util.PlayServicesState.MISSING

                override fun playServicesUpdating() =
                    com.example.scanpro.core.util.googlePlayServicesState(this@MainActivity) == com.example.scanpro.core.util.PlayServicesState.UPDATING

                override fun offerFix() = com.example.scanpro.core.util.offerPlayServicesFix(this@MainActivity)

                override fun checkModule(onResult: (Boolean?) -> Unit) {
                    ModuleInstall.getClient(applicationContext)
                        .areModulesAvailable(compatibilityScanner)
                        .addOnSuccessListener { onResult(it.areModulesAvailable()) }
                        .addOnFailureListener { onResult(null) }
                }

                override fun installModule(onState: (ModuleState) -> Unit) {
                    // The application context, so the install listener does not keep a recreated activity alive (T55-12).
                    val client = ModuleInstall.getClient(applicationContext)
                    lateinit var listener: InstallStatusListener
                    fun unregister() { runCatching { client.unregisterListener(listener) } }
                    // The request being accepted is not the component being installed (T54-03): the scanner opens only on
                    // "already installed" or when the listener reports it completed.
                    listener = InstallStatusListener { update ->
                        when (update.installState) {
                            ModuleInstallStatusUpdate.InstallState.STATE_COMPLETED -> { unregister(); onState(ModuleState.COMPLETED) }
                            ModuleInstallStatusUpdate.InstallState.STATE_FAILED -> { unregister(); onState(ModuleState.FAILED) }
                            ModuleInstallStatusUpdate.InstallState.STATE_CANCELED -> { unregister(); onState(ModuleState.CANCELED) }
                            else -> onState(ModuleState.DOWNLOADING)
                        }
                    }
                    val request = ModuleInstallRequest.newBuilder()
                        .addApi(compatibilityScanner).setListener(listener).build()
                    client.installModules(request)
                        .addOnSuccessListener { if (it.areModulesAlreadyInstalled()) { unregister(); onState(ModuleState.ALREADY_INSTALLED) } }
                        .addOnFailureListener { unregister(); onState(ModuleState.FAILED) }
                }

                override fun startIntent(onResult: (IntentSender?) -> Unit) {
                    compatibilityScanner.getStartScanIntent(this@MainActivity)
                        .addOnSuccessListener { onResult(it) }
                        .addOnFailureListener { onResult(null) }
                }
            },
            say = { viewModel.showMessage(getString(it)) },
            // "Unavailable… Use ScanAnyTime Scanner" with the way there: the camera, in the folder the scan started from.
            // The engine setting is left as it is.
            unavailable = { message ->
                val folder = googleScanFolder.orEmpty().also { googleScanFolder = null }
                viewModel.showMessage(
                    UiMessage(
                        getString(message),
                        actionLabel = getString(R.string.main_compat_scanner_open_native),
                        onAction = { viewModel.requestDestination(ScanProDestinations.cameraInFolder(folder)) }
                    )
                )
            },
            // The same way out while it is still coming, or could not be fetched. The folder is kept for Google's own pages.
            waiting = { message ->
                viewModel.showMessage(
                    if (googleReviewRequest != null) UiMessage(getString(message))
                    else UiMessage(
                        getString(message),
                        actionLabel = getString(R.string.main_compat_scanner_open_native),
                        onAction = { viewModel.requestDestination(ScanProDestinations.cameraInFolder(googleScanFolder.orEmpty())) }
                    )
                )
            },
            place = { viewModel.shownRoute },
            ready = { open ->
                viewModel.showMessage(UiMessage(getString(R.string.main_compat_scanner_ready), actionLabel = getString(R.string.msg_open), onAction = open))
            },
            // W6-C: Google's scanner already failed to open in this run of the app: a new scan goes straight to the
            // camera, with the same message and a Try Google again button. Add page or Retake on the review of
            // Google pages keeps the message with its button, since the camera would start a separate scan.
            openCameraInstead = { message ->
                if (googleReviewRequest != null) {
                    viewModel.showMessage(getString(message))
                } else {
                    val folder = googleScanFolder.orEmpty().also { googleScanFolder = null }
                    // "Try Google again" forgets the memory and asks Google's scanner at once (R3-m7); the engine setting is
                    // never changed.
                    viewModel.showMessage(
                        UiMessage(
                            getString(message),
                            actionLabel = getString(R.string.r3_google_try_again),
                            onAction = { compatScannerSession.forgetUnavailable(); startCompatibilityScanner(folder) }
                        )
                    )
                    viewModel.requestDestination(ScanProDestinations.cameraInFolder(folder))
                }
            },
            launch = { scannerLauncher.launch(IntentSenderRequest.Builder(it).build()) },
            session = compatScannerSession,
            notice = object : DownloadNotice {
                @Volatile private var finish: (() -> Unit)? = null
                override fun begin(onStopped: () -> Unit, onTimeout: () -> Unit) {
                    finish = viewModel.beginProgressNotice(getString(R.string.main_compat_scanner_progress_label), onStopped, onTimeout)
                }
                override fun end() { finish?.invoke(); finish = null }
            }
        )
    }

    private fun startCompatibilityScanner(folder: String?) {
        googleReviewRequest = null
        compatPageLimit = COMPAT_SCANNER_PAGE_LIMIT
        googleScanFolder = folder?.takeIf { it.isNotBlank() }
        compatibilityFlow.start()
    }

    /** Add page or Retake on the review of Google pages: Google's scanner again, its pages going back to the review. */
    private fun startGoogleScanForReview(request: GoogleReviewRequest) {
        googleReviewRequest = request
        compatPageLimit = request.pageLimit
        googleScanFolder = null
        compatibilityFlow.start()
    }

    /**
     * Shows the system prompt. The device PIN, pattern or password is always allowed as a fallback, so
     * removing a fingerprint can't lock anyone out. [onNoScreenLock] runs instead when the device has no
     * screen lock at all.
     */
    private fun authenticate(
        onNoScreenLock: (() -> Unit)? = null,
        onProblem: (String) -> Unit = viewModel::showMessage,
        onSuccess: () -> Unit
    ) {
        val authenticators = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            BiometricManager.Authenticators.BIOMETRIC_STRONG or
                BiometricManager.Authenticators.DEVICE_CREDENTIAL
        } else {
            // BIOMETRIC_WEAK | DEVICE_CREDENTIAL is the combination supported before Android 11.
            BiometricManager.Authenticators.BIOMETRIC_WEAK or
                BiometricManager.Authenticators.DEVICE_CREDENTIAL
        }

        when (unlockReadiness(BiometricManager.from(this).canAuthenticate(authenticators), hasScreenLock(this))) {
            UnlockReadiness.PROMPT -> Unit
            UnlockReadiness.NO_SCREEN_LOCK -> {
                if (onNoScreenLock != null) onNoScreenLock()
                else onProblem(getString(R.string.main_set_up_screen_lock))
                return
            }
            UnlockReadiness.UNAVAILABLE -> {
                onProblem(getString(R.string.main_device_auth_unavailable))
                return
            }
        }

        val prompt = BiometricPrompt(
            this,
            ContextCompat.getMainExecutor(this),
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    super.onAuthenticationSucceeded(result)
                    onSuccess()
                }

                override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                    super.onAuthenticationError(errorCode, errString)
                    // Closed by the person or, when they pressed Home, by the system: nothing went wrong, nothing to say.
                    if (errorCode != BiometricPrompt.ERROR_USER_CANCELED &&
                        errorCode != BiometricPrompt.ERROR_CANCELED &&
                        errorCode != BiometricPrompt.ERROR_NEGATIVE_BUTTON
                    ) onProblem(errString.toString())
                }
            }
        )

        val infoBuilder = BiometricPrompt.PromptInfo.Builder()
            .setTitle(getString(R.string.main_unlock_title))
            .setSubtitle(getString(R.string.main_unlock_subtitle))
            .setAllowedAuthenticators(authenticators)

        prompt.authenticate(infoBuilder.build())
    }

    companion object {
        private const val STATE_PENDING_PDF_VIEW = "pending_external_pdf_view"
        private const val STATE_WAITING_PDFS = "waiting_shared_pdfs"
        private const val STATE_WAITING_PHOTOS = "waiting_shared_photos"
        private const val STATE_GOOGLE_SCAN_FOLDER = "google_scan_folder"
        private const val STATE_GOOGLE_REVIEW_REQUEST = "google_review_request"
        private const val LAUNCH_SCREEN_MAX_HOLD_MS = 600L
        /** After the hold above: how much longer the launch screen's picture may wait for the settings (F140). */
        private const val LAUNCH_HANDOFF_MAX_WAIT_MS = 1_500L
        /** Set by the first activity created in this process; a later one is a recreation, not a launch (F140). */
        @Volatile private var activityCreatedInProcess = false
        const val ACTION_SCAN_NOW = "com.example.scanpro.action.SCAN_NOW"
        /** Widget and tile (R33): the camera mode to open in (a ScanMode name), and the image picker straight away. */
        const val EXTRA_SCAN_MODE = "scanMode"
        const val ACTION_IMPORT_IMAGES = "com.example.scanpro.action.IMPORT_IMAGES"
        /** From notifications: open a document ([EXTRA_DOCUMENT_ID]), the recycle bin or settings, after unlock. */
        const val ACTION_OPEN_DOCUMENT = "com.example.scanpro.action.OPEN_DOCUMENT"
        const val ACTION_OPEN_TRASH = "com.example.scanpro.action.OPEN_TRASH"
        const val ACTION_OPEN_SETTINGS = "com.example.scanpro.action.OPEN_SETTINGS"
        /** A scheduled backup that could not run: Settings, on the Backup page. */
        const val ACTION_OPEN_BACKUP = "com.example.scanpro.action.OPEN_BACKUP"
        const val ACTION_OPEN_KEPT_SCANS = "com.example.scanpro.action.OPEN_KEPT_SCANS"
        /** The widget's Tools and Files buttons (F197). */
        const val ACTION_OPEN_TOOLS = "com.example.scanpro.action.OPEN_TOOLS"
        const val ACTION_OPEN_FILES = "com.example.scanpro.action.OPEN_FILES"
        const val EXTRA_DOCUMENT_ID = "documentId"
        /**
         * Opens the app with [action] from outside it: the widget, the tile, a shortcut. SINGLE_TOP hands it to the activity that is
         * open already ([onNewIntent]). With CLEAR_TOP alone Android finished that one and started a new one, which stopped a
         * running tool and dropped pen marks and open edits; with neither, a pinned icon only brought the app forward, or put
         * a second copy of it on top (F885).
         */
        fun launchIntent(context: Context, action: String): Intent = Intent(context, MainActivity::class.java).setAction(action)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)

        /** One launcher shortcut that opens this activity with [action]. */
        private fun launcherShortcut(context: Context, id: String, short: Int, long: Int, action: String) =
            ShortcutInfoCompat.Builder(context, id)
                .setShortLabel(context.getString(short))
                .setLongLabel(context.getString(long))
                .setIcon(IconCompat.createWithResource(context, R.mipmap.ic_launcher))
                .setIntent(launchIntent(context, action).putExtra(ShortcutToken.EXTRA, ShortcutToken.of(context)))
                .build()

        /**
         * The icon Settings offers for the home screen: it carries the app's name (owner, 2026-12-25), so it reads as the app
         * and not as a command. An id of its own, because Android keeps one label per id and the long-press menu says "Scan now".
         */
        fun homeScanShortcut(context: Context): ShortcutInfoCompat =
            launcherShortcut(context, SHORTCUT_SCAN_HOME, R.string.app_name, R.string.app_name, ACTION_SCAN_NOW)

        /** The ids an icon that starts a scan may have on the home screen: the one above, and "Scan now" from before it. */
        val SCAN_SHORTCUT_IDS: Set<String> get() = setOf(SHORTCUT_SCAN_HOME, SHORTCUT_SCAN_NOW)

        // Shortcut ids are stored by launchers (pinned shortcuts); never rename them.
        private const val SHORTCUT_SCAN_NOW = "scan_now"
        private const val SHORTCUT_SCAN_HOME = "scan_home"
        private const val SHORTCUT_REPORT_ISSUE = "bugs_or_issues"
        private const val SHORTCUT_GIVE_FEEDBACK = "dont_remove_app"
        private const val ACTION_REPORT_ISSUE = "com.example.scanpro.action.REPORT_ISSUE"
        private const val ACTION_GIVE_FEEDBACK = "com.example.scanpro.action.GIVE_FEEDBACK"
        /** Superseded by the two actions above; still handled for shortcuts pinned before they existed. */
        private const val ACTION_SUPPORT = "com.example.scanpro.action.SUPPORT"
    }
}

/** Everything that decides the app's colours; a change to any of it crossfades the screen. */
private data class AppTheme(val dark: Boolean, val palette: AccentPalette, val dynamicColor: Boolean)

/** What the app can do when it needs the person to unlock it. */
internal enum class UnlockReadiness { PROMPT, NO_SCREEN_LOCK, UNAVAILABLE }

/**
 * Reads [canAuthenticate], the answer of BiometricManager for "biometric or screen lock". When the phone has no PIN,
 * pattern or password, Android 12 and later can report the sensor's own error (no hardware, unavailable) instead of
 * "none enrolled" if its only biometric is weaker than class 3, so [deviceSecure] decides whether a screen lock is
 * missing. With a screen lock set, any such error keeps the app locked.
 */
internal fun unlockReadiness(canAuthenticate: Int, deviceSecure: Boolean): UnlockReadiness = when {
    canAuthenticate == BiometricManager.BIOMETRIC_SUCCESS -> UnlockReadiness.PROMPT
    canAuthenticate == BiometricManager.BIOMETRIC_ERROR_NONE_ENROLLED || !deviceSecure -> UnlockReadiness.NO_SCREEN_LOCK
    else -> UnlockReadiness.UNAVAILABLE
}

/** Whether a PIN, pattern or password is set. If Android cannot say, it counts as set, so the app stays locked. */
internal fun hasScreenLock(context: Context): Boolean =
    context.getSystemService(KeyguardManager::class.java)?.isDeviceSecure ?: true

/**
 * Whether the launch screen steps aside at once instead of fading (performance audit 2026-12-22, finding 5): only when
 * this start is just to show another app's PDF ([openingPdf]), app lock is known to be off ([appLock] is null until the
 * setting has loaded), and the app is drawn in the same light or dark mode as the launch picture
 * ([launchScreenDark]). With app lock on, or from a dark launch picture to a light app (or the reverse), the fade
 * stays: a cut there is the flash the fade is for.
 */
internal fun launchScreenCutsToPdf(openingPdf: Boolean, appLock: Boolean?, themeMode: ThemeMode?, launchScreenDark: Boolean): Boolean {
    if (!openingPdf || appLock != false) return false
    return when (themeMode) {
        ThemeMode.SYSTEM -> true
        ThemeMode.DARK -> launchScreenDark
        ThemeMode.LIGHT -> !launchScreenDark
        null -> false
    }
}

/** The PDF or image type of an "Open with" intent when its own type or address already says so; null when the sender's provider must be asked. */
internal fun typeKnownWithoutProvider(intentType: String?, uriString: String?): String? =
    resolveExternalMimeType(intentType, null, uriString).takeIf { it == MimeTypes.PDF || it.startsWith(MimeTypes.IMAGE_PREFIX) }

/**
 * What [uri] from another app is: the type its provider or the intent gives, else, when that says nothing, what its file
 * name says. Both ask the sender's provider, so call it off the main thread.
 */
internal fun externalTypeOf(context: Context, intentType: String?, uri: Uri): String {
    val type = resolveExternalMimeType(intentType, runCatching { context.contentResolver.getType(uri) }.getOrNull(), uri.toString())
    return if (isVagueType(type)) typeFromFileName(queryDisplayName(context, uri) ?: uri.lastPathSegment) ?: type else type
}

/** A type that says only "a file": the sender did not know, or did not say, what it is. */
private fun isVagueType(type: String): Boolean = type.isBlank() || type.lowercase(Locale.ROOT) in VAGUE_TYPES

private val VAGUE_TYPES = setOf(
    "*/*", "application/*", "application/octet-stream", "binary/octet-stream", "application/download", "application/unknown", "application/x-pdf"
)

/** The type of a PDF or photo by its file name's ending; null for any other name. */
internal fun typeFromFileName(name: String?): String? = when (name?.trim()?.substringAfterLast('.', "")?.lowercase(Locale.ROOT)) {
    "pdf" -> MimeTypes.PDF
    "jpg", "jpeg" -> MimeTypes.JPEG
    "png" -> MimeTypes.PNG
    "webp" -> MimeTypes.WEBP
    "heic" -> "image/heic"
    "heif" -> "image/heif"
    else -> null
}

/**
 * Resolves the effective MIME type for an external share/view intent, checking the provider's own
 * `providerType` before falling back to `intentType` (senders frequently omit `intent.type` or pass
 * a wildcard or generic `"application/octet-stream"`).
 */
internal fun resolveExternalMimeType(
    intentType: String?,
    providerType: String?,
    uriString: String?
): String {
    val rawProvider = providerType?.trim().orEmpty()
    val rawIntent = intentType?.trim().orEmpty()
    val preferred = when {
        rawProvider.isNotEmpty() && rawProvider != "*/*" && rawProvider != "application/octet-stream" -> rawProvider
        rawIntent.isNotEmpty() && rawIntent != "*/*" && rawIntent != "application/octet-stream" -> rawIntent
        rawProvider.isNotEmpty() && rawProvider != "*/*" -> rawProvider
        else -> rawIntent
    }
    if (preferred == MimeTypes.PDF || preferred.startsWith(MimeTypes.IMAGE_PREFIX)) return preferred
    // An odd provider type ("application/x-pdf", "application/download") must not hide a PDF or image intent type (audit B1).
    if (rawIntent == MimeTypes.PDF || rawIntent.startsWith(MimeTypes.IMAGE_PREFIX)) return rawIntent
    val looksLikePdf = uriString != null &&
        uriString.substringBefore('?').substringBefore('#').endsWith(".pdf", ignoreCase = true)
    return if (looksLikePdf && (preferred.isEmpty() || preferred == "*/*" || preferred == "application/octet-stream")) {
        MimeTypes.PDF
    } else {
        preferred
    }
}
