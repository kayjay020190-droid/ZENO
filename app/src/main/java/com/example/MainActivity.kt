package com.example

import android.Manifest
import android.app.PendingIntent
import android.app.PictureInPictureParams
import android.app.RemoteAction
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.graphics.drawable.Icon
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import android.provider.Settings
import android.util.Log
import android.util.Rational
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Widgets
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.credentials.CredentialManager
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import com.example.auth.attemptAutoSignIn
import com.example.ui.NoraUiState
import com.example.ui.NoraViewModel
import com.example.ui.components.FloatingCornerDock
import com.example.ui.components.SystemPipContent
import com.example.ui.screens.CapabilitiesScreen
import com.example.ui.screens.HistoryScreen
import com.example.ui.screens.NoraHomeScreen
import com.example.ui.screens.OnboardingWizardScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.screens.SubscriptionScreen
import com.example.ui.theme.IceCyan
import com.example.ui.theme.NoraTheme
import com.example.ui.theme.ObsidianBase
import com.example.ui.theme.ObsidianSurfaceHigh
import com.example.ui.theme.ObsidianVoid
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

private const val TAG = "MainActivity"
private const val ACTION_PIP_LISTEN = "com.example.nora.PIP_LISTEN"
private const val ACTION_PIP_TOGGLE_MUTE = "com.example.nora.PIP_TOGGLE_MUTE"
private const val ACTION_PIP_STOP = "com.example.nora.PIP_STOP"

enum class NoraTab(val label: String, val icon: ImageVector, val testTag: String) {
    HOME("Zeno", Icons.Rounded.AutoAwesome, "tab_home"),
    CONTROLS("Controls", Icons.Rounded.Widgets, "tab_controls"),
    LOG("Log", Icons.Rounded.History, "tab_log"),
    VOICE("Voice", Icons.Rounded.Tune, "tab_voice")
}

class MainActivity : ComponentActivity() {

    private val viewModel: NoraViewModel by viewModels()
    private var inPipModeState = mutableStateOf(false)

    private val pipActionReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            when (intent?.action) {
                ACTION_PIP_LISTEN -> viewModel.interruptAndListen()
                ACTION_PIP_TOGGLE_MUTE -> viewModel.toggleVoiceOutput()
                ACTION_PIP_STOP -> viewModel.emergencyStop()
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // STEP 1: Configure Firebase App Check with launch intent before any UI or AI operations
        configureAppCheck(this, intent)

        // STEP 2: Enable Edge-to-Edge display
        enableEdgeToEdge()

        val micGranted = ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
        viewModel.setMicPermissionGranted(micGranted)

        registerPipReceiver()

        // Keep Android 12+ auto-PiP params synced with assistant running state
        lifecycleScope.launch {
            viewModel.uiState.collectLatest { state ->
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
                    packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE)
                ) {
                    runCatching {
                        setPictureInPictureParams(buildPipParams(state))
                    }
                }
            }
        }

        // Trigger native PiP immediately whenever requested by user or external handoff
        lifecycleScope.launch {
            viewModel.enterPipEvents.collect {
                enterNoraPipMode()
            }
        }

        setContent {
            NoraTheme {
                val state by viewModel.uiState.collectAsStateWithLifecycle()
                val inPip by inPipModeState

                val micPermissionLauncher = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.RequestPermission()
                ) { granted ->
                    viewModel.setMicPermissionGranted(granted)
                    if (granted) {
                        viewModel.interruptAndListen()
                    }
                }

                val context = LocalContext.current
                val photoPickerLauncher = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.PickVisualMedia()
                ) { uri: Uri? ->
                    if (uri != null) {
                        val bmp = decodeBitmapFromUri(context, uri)
                        if (bmp != null) {
                            viewModel.analyzeScreenBitmap(
                                bitmap = bmp,
                                question = "Highlight the most useful controls on this screen with numbered step-by-step annotations."
                            )
                        }
                    }
                }

                if (inPip) {
                    SystemPipContent(
                        phase = state.phase,
                        isRunning = state.isRunning,
                        audioLevel = state.audioLevel,
                        caption = state.liveCaption,
                        workflowSteps = state.workflowSteps
                    )
                } else {
                    var showPlansOverlay by rememberSaveable { mutableStateOf(false) }
                    val scope = rememberCoroutineScope()
                    val credentialManager = remember(context) { CredentialManager.create(context) }

                    // Sync optional Google account changes cleanly across sessions
                    DisposableEffect(Unit) {
                        val listener = FirebaseAuth.AuthStateListener {
                            viewModel.syncAuthUserFromFirebase()
                        }
                        val auth = runCatching { Firebase.auth }.getOrNull()
                        auth?.addAuthStateListener(listener)
                        onDispose { auth?.removeAuthStateListener(listener) }
                    }

                    // Silent auto sign-in for returning Google accounts (separate request, 1 option)
                    LaunchedEffect(Unit) {
                        attemptAutoSignIn(
                            context = context,
                            credentialManager = credentialManager,
                            scope = scope,
                            onAuthSuccess = { viewModel.syncAuthUserFromFirebase() },
                            onUnauthenticated = {}
                        )
                    }

                    val openA11ySettings: () -> Unit = {
                        runCatching {
                            context.startActivity(
                                Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)
                                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            )
                        }.onFailure {
                            Log.w(TAG, "Could not open Accessibility Settings", it)
                        }
                    }

                    val showOnboarding = state.settingsLoaded &&
                        (!state.settings.onboardingCompleted || state.forceShowOnboarding)

                    when {
                        showPlansOverlay -> SubscriptionScreen(
                            billingState = state.billingState,
                            isProActive = state.isProSubscriber,
                            activeProductId = state.activeSubscriptionProductId,
                            onPurchasePlan = { activity, plan -> viewModel.launchPlanPurchase(activity, plan) },
                            onRestorePurchases = { viewModel.refreshBilling() },
                            onBack = { showPlansOverlay = false }
                        )

                        showOnboarding -> OnboardingWizardScreen(
                            state = state,
                            onSignedIn = { viewModel.syncAuthUserFromFirebase() },
                            onSelectProvider = { viewModel.setAiProvider(it) },
                            onSaveProviderConfig = { p, key, model, base ->
                                viewModel.saveProviderConfig(p, key, model, base)
                            },
                            onRequestMicPermission = {
                                micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                            },
                            onOpenAccessibilitySettings = openA11ySettings,
                            onOpenPlans = {
                                viewModel.refreshBilling()
                                showPlansOverlay = true
                            },
                            onFinish = { viewModel.completeOnboarding() }
                        )

                        else -> NoraAppShell(
                            state = state,
                            onRequestMicPermission = {
                                micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                            },
                            onPickScreenshot = {
                                photoPickerLauncher.launch(
                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                )
                            },
                            onEnterPip = { enterNoraPipMode() },
                            onOpenPlans = {
                                viewModel.refreshBilling()
                                showPlansOverlay = true
                            },
                            onOpenAccessibilitySettings = openA11ySettings,
                            viewModel = viewModel
                        )
                    }
                }
            }
        }
    }

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        val state = viewModel.uiState.value
        if (state.settings.autoPipWhenRunning && state.isRunning) {
            enterNoraPipMode()
        }
    }

    override fun onPictureInPictureModeChanged(
        isInPictureInPictureMode: Boolean,
        newConfig: Configuration
    ) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        inPipModeState.value = isInPictureInPictureMode
    }

    private fun enterNoraPipMode() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        if (!packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE)) return
        if (isInPictureInPictureMode) return
        runCatching {
            enterPictureInPictureMode(buildPipParams(viewModel.uiState.value))
        }.onFailure { e ->
            Log.w(TAG, "Unable to enter Picture-in-Picture mode", e)
        }
    }

    private fun buildPipParams(state: NoraUiState): PictureInPictureParams {
        val builder = PictureInPictureParams.Builder()
            .setAspectRatio(Rational(16, 9))

        val actions = ArrayList<RemoteAction>()
        val listenIntent = PendingIntent.getBroadcast(
            this,
            101,
            Intent(ACTION_PIP_LISTEN).setPackage(packageName),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        actions.add(
            RemoteAction(
                Icon.createWithResource(this, android.R.drawable.ic_btn_speak_now),
                getString(R.string.pip_action_listen),
                getString(R.string.pip_action_listen),
                listenIntent
            )
        )

        val muteIntent = PendingIntent.getBroadcast(
            this,
            102,
            Intent(ACTION_PIP_TOGGLE_MUTE).setPackage(packageName),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val muteLabel = if (state.settings.voiceOutputEnabled) {
            getString(R.string.pip_action_mute)
        } else {
            getString(R.string.pip_action_unmute)
        }
        val muteIconRes = if (state.settings.voiceOutputEnabled) {
            android.R.drawable.ic_lock_silent_mode_off
        } else {
            android.R.drawable.ic_lock_silent_mode
        }
        actions.add(
            RemoteAction(
                Icon.createWithResource(this, muteIconRes),
                muteLabel,
                muteLabel,
                muteIntent
            )
        )

        val stopIntent = PendingIntent.getBroadcast(
            this,
            103,
            Intent(ACTION_PIP_STOP).setPackage(packageName),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        actions.add(
            RemoteAction(
                Icon.createWithResource(this, android.R.drawable.ic_menu_close_clear_cancel),
                getString(R.string.pip_action_stop),
                getString(R.string.pip_action_stop),
                stopIntent
            )
        )

        builder.setActions(actions)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            builder.setAutoEnterEnabled(state.settings.autoPipWhenRunning && state.isRunning)
            builder.setSeamlessResizeEnabled(true)
        }
        return builder.build()
    }

    private fun registerPipReceiver() {
        val filter = IntentFilter().apply {
            addAction(ACTION_PIP_LISTEN)
            addAction(ACTION_PIP_TOGGLE_MUTE)
            addAction(ACTION_PIP_STOP)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(pipActionReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            @Suppress("UnspecifiedRegisterReceiverFlag")
            registerReceiver(pipActionReceiver, filter)
        }
    }

    override fun onResume() {
        super.onResume()
        val granted = ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
        viewModel.setMicPermissionGranted(granted)
        viewModel.refreshScreenControlStatus()
        viewModel.refreshTelemetry()
        viewModel.refreshBilling()
    }

    override fun onDestroy() {
        super.onDestroy()
        runCatching { unregisterReceiver(pipActionReceiver) }
    }
}

@Suppress("DEPRECATION")
private fun decodeBitmapFromUri(context: Context, uri: Uri): Bitmap? = runCatching {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
        val source = ImageDecoder.createSource(context.contentResolver, uri)
        ImageDecoder.decodeBitmap(source) { decoder, _, _ ->
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        }
    } else {
        MediaStore.Images.Media.getBitmap(context.contentResolver, uri)
    }
}.onFailure { Log.e(TAG, "Failed to decode screenshot bitmap", it) }.getOrNull()

@Composable
private fun NoraAppShell(
    state: NoraUiState,
    onRequestMicPermission: () -> Unit,
    onPickScreenshot: () -> Unit,
    onEnterPip: () -> Unit,
    onOpenPlans: () -> Unit,
    onOpenAccessibilitySettings: () -> Unit,
    viewModel: NoraViewModel
) {
    var currentTab by rememberSaveable { mutableStateOf(NoraTab.HOME) }

    BackHandler(enabled = currentTab != NoraTab.HOME) {
        currentTab = NoraTab.HOME
    }

    LaunchedEffect(state.screenGuideBitmap) {
        if (state.screenGuideBitmap != null) {
            currentTab = NoraTab.HOME
        }
    }

    val navItemColors = NavigationBarItemDefaults.colors(
        selectedIconColor = IceCyan,
        selectedTextColor = IceCyan,
        indicatorColor = ObsidianSurfaceHigh,
        unselectedIconColor = TextMuted,
        unselectedTextColor = TextMuted
    )

    val railItemColors = NavigationRailItemDefaults.colors(
        selectedIconColor = IceCyan,
        selectedTextColor = IceCyan,
        indicatorColor = ObsidianSurfaceHigh,
        unselectedIconColor = TextMuted,
        unselectedTextColor = TextMuted
    )

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useRail = maxWidth >= 600.dp

        Scaffold(
            containerColor = ObsidianVoid,
            contentColor = TextPrimary,
            contentWindowInsets = WindowInsets.safeDrawing,
            bottomBar = {
                if (!useRail) {
                    NavigationBar(containerColor = ObsidianBase) {
                        NoraTab.entries.forEach { tab ->
                            NavigationBarItem(
                                selected = currentTab == tab,
                                onClick = { currentTab = tab },
                                icon = { Icon(tab.icon, contentDescription = tab.label) },
                                label = { Text(tab.label) },
                                colors = navItemColors,
                                modifier = Modifier.testTag(tab.testTag)
                            )
                        }
                    }
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (useRail) {
                    NavigationRail(containerColor = ObsidianBase) {
                        NoraTab.entries.forEach { tab ->
                            NavigationRailItem(
                                selected = currentTab == tab,
                                onClick = { currentTab = tab },
                                icon = { Icon(tab.icon, contentDescription = tab.label) },
                                label = { Text(tab.label) },
                                colors = railItemColors,
                                modifier = Modifier.testTag("${tab.testTag}_rail")
                            )
                        }
                    }
                }

                Box(modifier = Modifier.weight(1f).fillMaxSize()) {
                    when (currentTab) {
                        NoraTab.HOME -> NoraHomeScreen(
                            state = state,
                            onRequestMicPermission = onRequestMicPermission,
                            onOrbClick = { viewModel.interruptAndListen() },
                            onSubmitCommand = { viewModel.submitCommand(it) },
                            onEnterPip = onEnterPip,
                            onToggleCornerDock = {
                                val next = !state.settings.dockInCornerWhenActive
                                viewModel.setDockInCornerWhenActive(next)
                                if (next) currentTab = NoraTab.CONTROLS
                            },
                            onToggleVoiceOutput = { viewModel.toggleVoiceOutput() },
                            onEmergencyStop = { viewModel.emergencyStop() },
                            onToggleWorkflowPause = { viewModel.toggleWorkflowPaused() },
                            onApproveStep = { viewModel.approvePendingStep() },
                            onSkipStep = { viewModel.skipPendingStep(it) },
                            onDismissWorkflow = { viewModel.dismissWorkflow() },
                            onPickScreenshot = onPickScreenshot,
                            onCloseScreenGuide = { viewModel.clearScreenGuide() },
                            onSpeakText = { viewModel.speakText(it) },
                            onAskAboutScreen = { viewModel.askAboutCurrentScreen(it) }
                        )

                        NoraTab.CONTROLS -> CapabilitiesScreen(
                            telemetry = state.telemetry,
                            onRefreshTelemetry = { viewModel.refreshTelemetry() },
                            onRunCapability = { prompt ->
                                currentTab = NoraTab.HOME
                                viewModel.submitCommand(prompt)
                            },
                            onPickScreenshot = onPickScreenshot
                        )

                        NoraTab.LOG -> HistoryScreen(
                            messages = state.messages,
                            onClearHistory = { viewModel.clearHistory() }
                        )

                        NoraTab.VOICE -> SettingsScreen(
                            settings = state.settings,
                            availableVoices = state.availableVoices,
                            screenControlEnabled = state.screenControlEnabled,
                            signedInUserId = state.signedInUserId,
                            signedInDisplayName = state.signedInDisplayName,
                            signedInEmail = state.signedInEmail,
                            isProSubscriber = state.isProSubscriber,
                            cloudSyncError = state.cloudSyncError,
                            onSignedIn = { viewModel.syncAuthUserFromFirebase() },
                            onBeforeSignOut = { viewModel.detachCloudListeners() },
                            onSignedOut = { viewModel.onSignedOutCleanup() },
                            onSelectAiProvider = { viewModel.setAiProvider(it) },
                            onSaveProviderConfig = { p, key, model, base ->
                                viewModel.saveProviderConfig(p, key, model, base)
                            },
                            onOpenPlans = onOpenPlans,
                            onReopenOnboarding = { viewModel.reopenOnboarding() },
                            onOpenAccessibilitySettings = onOpenAccessibilitySettings,
                            onVoiceOutputChange = { viewModel.setVoiceOutput(it) },
                            onContinuousListenChange = { viewModel.setContinuousListening(it) },
                            onAutoPipChange = { viewModel.setAutoPipWhenRunning(it) },
                            onDockInCornerChange = { viewModel.setDockInCornerWhenActive(it) },
                            onConfirmHandoffChange = { viewModel.setConfirmBeforeHandoff(it) },
                            onSpeechRateChange = { viewModel.setSpeechRate(it) },
                            onSpeechPitchChange = { viewModel.setSpeechPitch(it) },
                            onSelectVoice = { viewModel.selectVoice(it) },
                            onPreviewVoice = { viewModel.previewVoice() },
                            onSaveCustomInstructions = { viewModel.saveCustomInstructions(it) },
                            onEnterPipNow = onEnterPip
                        )
                    }

                    // Optional persistent draggable corner-snapping PiP overlay across secondary tabs
                    val showDock = currentTab != NoraTab.HOME && state.settings.dockInCornerWhenActive
                    androidx.compose.animation.AnimatedVisibility(
                        visible = showDock,
                        enter = fadeIn(),
                        exit = fadeOut(),
                        modifier = Modifier.fillMaxSize()
                    ) {
                        FloatingCornerDock(
                            phase = state.phase,
                            isRunning = state.isRunning,
                            audioLevel = state.audioLevel,
                            caption = state.liveCaption,
                            workflowSteps = state.workflowSteps,
                            onTapOrb = {
                                if (!state.hasMicPermission) onRequestMicPermission()
                                else viewModel.interruptAndListen()
                            },
                            onStop = { viewModel.emergencyStop() },
                            onExpand = { currentTab = NoraTab.HOME },
                            onPopOutToSystemPip = onEnterPip
                        )
                    }
                }
            }
        }
    }
}
