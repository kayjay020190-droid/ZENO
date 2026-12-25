package com.example.ui

import android.app.Application
import android.graphics.Bitmap
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.billing.BillingManager
import com.example.billing.BillingState
import com.example.billing.StorePlanInfo
import com.example.data.AiProvider
import com.example.data.AssistantPreferences
import com.example.data.ChatMessage
import com.example.data.DeviceTelemetry
import com.example.data.MessageSender
import com.example.data.MultiProviderAiClient
import com.example.data.NoraAiDecision
import com.example.data.NoraAiRepository
import com.example.data.NoraPhase
import com.example.data.PlannedStep
import com.example.data.ScreenGuideResult
import com.example.data.StepStatus
import com.example.data.UserCloudRepository
import com.example.data.UserProfile
import com.example.data.VoiceOption
import com.example.data.VoiceSettings
import com.example.data.WorkflowStep
import com.example.device.DeviceCommandExecutor
import com.example.device.FastCommandRouter
import com.example.device.NoraVoiceCallbacks
import com.example.device.NoraVoiceEngine
import com.example.device.ZenoAccessibilityService
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.UUID

private const val TAG = "NoraViewModel"

data class NoraUiState(
    val phase: NoraPhase = NoraPhase.IDLE,
    val isRunning: Boolean = false,
    val liveCaption: String = "Tap the orb or ask anything to begin.",
    val partialTranscript: String = "",
    val audioLevel: Float = 0f,
    val messages: List<ChatMessage> = emptyList(),
    val workflowSteps: List<WorkflowStep> = emptyList(),
    val isWorkflowPaused: Boolean = false,
    val pendingConfirmStepId: String? = null,
    val settings: VoiceSettings = VoiceSettings(),
    val telemetry: DeviceTelemetry = DeviceTelemetry(),
    val availableVoices: List<VoiceOption> = emptyList(),
    val errorMessage: String? = null,
    val hasMicPermission: Boolean = false,
    val screenGuideBitmap: Bitmap? = null,
    val screenGuideResult: ScreenGuideResult? = null,
    val isAnalyzingScreen: Boolean = false,
    val screenGuideError: String? = null,
    val screenControlEnabled: Boolean = false,
    val signedInUserId: String? = null,
    val signedInDisplayName: String = "",
    val signedInEmail: String = "",
    val signedInPhotoUrl: String? = null,
    val cloudSyncError: String? = null,
    val isProSubscriber: Boolean = false,
    val activeSubscriptionProductId: String? = null,
    val billingState: BillingState = BillingState(),
    val forceShowOnboarding: Boolean = false,
    val settingsLoaded: Boolean = false
)

class NoraViewModel(application: Application) : AndroidViewModel(application), NoraVoiceCallbacks {

    private val preferences = AssistantPreferences(application)
    private val aiRepository = NoraAiRepository()
    private val multiProviderClient = MultiProviderAiClient()
    private val cloudRepository = UserCloudRepository(application)
    private val commandExecutor = DeviceCommandExecutor(application)
    private val voiceEngine = NoraVoiceEngine(application, this)
    private val billingManager = BillingManager(application) { active, productId ->
        handleBillingEntitlementChanged(active, productId)
    }

    private val _uiState = MutableStateFlow(NoraUiState())
    val uiState: StateFlow<NoraUiState> = _uiState.asStateFlow()

    private val _enterPipEvents = MutableSharedFlow<Unit>(extraBufferCapacity = 2)
    val enterPipEvents: SharedFlow<Unit> = _enterPipEvents.asSharedFlow()

    private var activeTaskJob: Job? = null
    private var cloudProfileJob: Job? = null
    private var cloudMessagesJob: Job? = null
    private var workflowResumeRequested = false

    private val handoffActions = setOf(
        "open_app", "open_settings", "open_camera", "dial_number",
        "send_sms", "send_email", "navigate", "web_search", "open_url",
        "set_alarm", "set_timer", "add_calendar_event", "share_text"
    )

    init {
        refreshTelemetry()
        refreshScreenControlStatus()
        viewModelScope.launch {
            ZenoAccessibilityService.isConnected.collect { connected ->
                _uiState.update {
                    it.copy(
                        screenControlEnabled = connected || ZenoAccessibilityService.isEnabledInSettings(getApplication())
                    )
                }
            }
        }
        viewModelScope.launch {
            preferences.settingsFlow.collect { settings ->
                _uiState.update { it.copy(settings = settings, settingsLoaded = true) }
                voiceEngine.applySettings(settings)
            }
        }
        viewModelScope.launch {
            billingManager.state.collect { bState ->
                _uiState.update {
                    it.copy(
                        billingState = bState,
                        isProSubscriber = bState.isProActive || it.isProSubscriber,
                        activeSubscriptionProductId = bState.activeProductId ?: it.activeSubscriptionProductId
                    )
                }
            }
        }
        billingManager.connect()
        syncAuthUserFromFirebase()
    }

    fun syncAuthUserFromFirebase() {
        val user = runCatching { Firebase.auth.currentUser }.getOrNull()
        if (user == null || user.uid.isBlank()) {
            detachCloudListeners()
            _uiState.update {
                it.copy(
                    signedInUserId = null,
                    signedInDisplayName = "",
                    signedInEmail = "",
                    signedInPhotoUrl = null,
                    cloudSyncError = null
                )
            }
            return
        }

        val uid = user.uid
        val previousUid = _uiState.value.signedInUserId
        if (previousUid == uid && cloudProfileJob?.isActive == true) return

        detachCloudListeners()
        _uiState.update {
            it.copy(
                signedInUserId = uid,
                signedInDisplayName = user.displayName.orEmpty().ifBlank { "Zeno User" },
                signedInEmail = user.email.orEmpty(),
                signedInPhotoUrl = user.photoUrl?.toString(),
                cloudSyncError = null
            )
        }

        viewModelScope.launch {
            val s = _uiState.value.settings
            val ensure = cloudRepository.ensureProfileExists(
                displayName = user.displayName.orEmpty(),
                email = user.email.orEmpty(),
                photoUrl = user.photoUrl?.toString(),
                preferredProvider = s.aiProvider,
                customInstructions = s.customInstructions,
                onboardingCompleted = s.onboardingCompleted
            )
            ensure.onFailure { err ->
                _uiState.update { it.copy(cloudSyncError = err.localizedMessage ?: "Cloud profile sync failed.") }
            }
        }

        cloudProfileJob = viewModelScope.launch {
            try {
                cloudRepository.observeProfile(uid).collect { profile: UserProfile? ->
                    if (profile != null) {
                        val cloudProvider = enumValues<AiProvider>()
                            .firstOrNull { it.name == profile.preferredProvider }
                            ?: AiProvider.GEMINI
                        _uiState.update { state ->
                            state.copy(
                                isProSubscriber = profile.subscriptionActive || state.billingState.isProActive,
                                activeSubscriptionProductId = profile.subscriptionProductId ?: state.activeSubscriptionProductId,
                                cloudSyncError = null
                            )
                        }
                        if (profile.customInstructions.isNotBlank() &&
                            profile.customInstructions != _uiState.value.settings.customInstructions
                        ) {
                            preferences.setCustomInstructions(profile.customInstructions)
                        }
                        if (profile.onboardingCompleted && !_uiState.value.settings.onboardingCompleted) {
                            preferences.setOnboardingCompleted(true)
                        }
                        if (cloudProvider != _uiState.value.settings.aiProvider) {
                            preferences.setAiProvider(cloudProvider)
                        }
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.update { it.copy(cloudSyncError = e.localizedMessage ?: "Unable to sync profile.") }
            }
        }

        cloudMessagesJob = viewModelScope.launch {
            try {
                cloudRepository.observeMessages(uid).collect { cloudMessages ->
                    if (cloudMessages.isNotEmpty()) {
                        _uiState.update { it.copy(messages = cloudMessages, cloudSyncError = null) }
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.update { it.copy(cloudSyncError = e.localizedMessage ?: "Unable to sync message log.") }
            }
        }
    }

    fun detachCloudListeners() {
        cloudProfileJob?.cancel()
        cloudProfileJob = null
        cloudMessagesJob?.cancel()
        cloudMessagesJob = null
    }

    fun onSignedOutCleanup() {
        detachCloudListeners()
        _uiState.update {
            it.copy(
                signedInUserId = null,
                signedInDisplayName = "",
                signedInEmail = "",
                signedInPhotoUrl = null,
                messages = emptyList(),
                workflowSteps = emptyList(),
                isProSubscriber = it.billingState.isProActive,
                cloudSyncError = null
            )
        }
    }

    private fun handleBillingEntitlementChanged(active: Boolean, productId: String?) {
        val billing = _uiState.value.billingState
        val isAuthoritative = active || (billing.isConnected && billing.productsLoadedFromPlay)
        if (!isAuthoritative) return

        _uiState.update {
            it.copy(
                isProSubscriber = active,
                activeSubscriptionProductId = if (active) productId else null
            )
        }
        val uid = _uiState.value.signedInUserId
        if (!uid.isNullOrBlank()) {
            viewModelScope.launch {
                cloudRepository.syncSubscriptionEntitlement(active, productId)
            }
        }
    }

    fun refreshBilling() {
        billingManager.refreshCatalogAndPurchases()
    }

    fun launchPlanPurchase(activity: android.app.Activity, plan: StorePlanInfo) {
        billingManager.launchPurchase(activity, plan)
    }

    fun setMicPermissionGranted(granted: Boolean) {
        _uiState.update { it.copy(hasMicPermission = granted) }
    }

    fun refreshScreenControlStatus() {
        val active = ZenoAccessibilityService.isConnected.value ||
            ZenoAccessibilityService.isEnabledInSettings(getApplication())
        _uiState.update { it.copy(screenControlEnabled = active) }
    }

    fun refreshTelemetry() {
        _uiState.update { it.copy(telemetry = commandExecutor.readTelemetry()) }
    }

    fun toggleAssistantRunning() {
        if (_uiState.value.isRunning) {
            stopAssistant()
        } else {
            startAssistant()
        }
    }

    fun startAssistant() {
        _uiState.update {
            it.copy(
                isRunning = true,
                errorMessage = null,
                liveCaption = if (it.hasMicPermission) "Listening…" else "Ready — type or enable mic"
            )
        }
        if (_uiState.value.hasMicPermission) {
            voiceEngine.startListening()
        } else {
            _uiState.update { it.copy(phase = NoraPhase.IDLE) }
        }
    }

    fun stopAssistant() {
        activeTaskJob?.cancel()
        activeTaskJob = null
        voiceEngine.stopListening()
        voiceEngine.stopSpeaking()
        _uiState.update {
            it.copy(
                isRunning = false,
                phase = NoraPhase.IDLE,
                partialTranscript = "",
                audioLevel = 0f,
                pendingConfirmStepId = null,
                isWorkflowPaused = false,
                liveCaption = "Paused. Tap the orb whenever you need me."
            )
        }
    }

    fun emergencyStop() {
        activeTaskJob?.cancel()
        activeTaskJob = null
        voiceEngine.stopListening()
        voiceEngine.stopSpeaking()
        _uiState.update {
            it.copy(
                isRunning = false,
                phase = NoraPhase.IDLE,
                partialTranscript = "",
                audioLevel = 0f,
                pendingConfirmStepId = null,
                isWorkflowPaused = false,
                workflowSteps = it.workflowSteps.map { step ->
                    if (step.status == StepStatus.RUNNING || step.status == StepStatus.AWAITING_CONFIRMATION) {
                        step.copy(status = StepStatus.SKIPPED, resultDetail = "Stopped by user")
                    } else step
                },
                liveCaption = "Stopped immediately. You have full control."
            )
        }
    }

    fun interruptAndListen() {
        activeTaskJob?.cancel()
        activeTaskJob = null
        voiceEngine.stopSpeaking()
        if (_uiState.value.hasMicPermission) {
            _uiState.update {
                it.copy(
                    isRunning = true,
                    phase = NoraPhase.LISTENING,
                    errorMessage = null,
                    partialTranscript = "",
                    pendingConfirmStepId = null,
                    liveCaption = "Listening — steer me anytime…"
                )
            }
            voiceEngine.startListening()
        } else {
            _uiState.update {
                it.copy(
                    isRunning = true,
                    phase = NoraPhase.IDLE,
                    liveCaption = "Enable microphone to speak or type below."
                )
            }
        }
    }

    fun requestPipMode() {
        _enterPipEvents.tryEmit(Unit)
    }

    fun submitCommand(rawText: String) {
        val text = rawText.trim()
        if (text.isEmpty()) return

        // Barge-in steering: cancel any running step/speech cleanly
        activeTaskJob?.cancel()
        voiceEngine.stopListening()
        voiceEngine.stopSpeaking()

        val activeSummary = _uiState.value.workflowSteps
            .takeIf { steps -> steps.any { it.status == StepStatus.PENDING || it.status == StepStatus.RUNNING || it.status == StepStatus.AWAITING_CONFIRMATION } }
            ?.joinToString("; ") { "${it.stepNumber}. ${it.title} [${it.status}]" }
            .orEmpty()

        val userMsg = ChatMessage(
            id = UUID.randomUUID().toString(),
            sender = MessageSender.USER,
            text = text
        )

        _uiState.update {
            it.copy(
                isRunning = true,
                phase = NoraPhase.THINKING,
                partialTranscript = "",
                errorMessage = null,
                pendingConfirmStepId = null,
                isWorkflowPaused = false,
                liveCaption = "Thinking…",
                messages = it.messages + userMsg
            )
        }
        persistMessageIfSignedIn(userMsg)

        activeTaskJob = viewModelScope.launch {
            try {
                val telemetry = commandExecutor.readTelemetry()
                val fastDecision = if (activeSummary.isBlank()) {
                    FastCommandRouter.tryResolve(text, telemetry)
                } else null

                val liveScreenSnapshot = runCatching {
                    ZenoAccessibilityService.instance?.readScreenElements(maxItems = 24).orEmpty()
                }.getOrDefault("")

                val currentSettings = _uiState.value.settings
                val decision = fastDecision ?: if (currentSettings.aiProvider == AiProvider.GEMINI) {
                    aiRepository.planAndRespond(
                        userText = text,
                        history = _uiState.value.messages,
                        telemetry = telemetry,
                        customInstructions = currentSettings.customInstructions,
                        activeWorkflowSummary = activeSummary,
                        screenSnapshot = liveScreenSnapshot
                    )
                } else {
                    multiProviderClient.planAndRespond(
                        provider = currentSettings.aiProvider,
                        settings = currentSettings,
                        userText = text,
                        history = _uiState.value.messages,
                        telemetry = telemetry,
                        customInstructions = currentSettings.customInstructions,
                        activeWorkflowSummary = activeSummary,
                        screenSnapshot = liveScreenSnapshot
                    )
                }

                val plannedSteps = decision.steps.mapIndexed { idx, step ->
                    WorkflowStep(
                        id = UUID.randomUUID().toString(),
                        stepNumber = idx + 1,
                        title = step.title,
                        actionType = step.actionType,
                        target = step.target,
                        secondaryValue = step.secondaryValue,
                        tertiaryValue = step.tertiaryValue,
                        amount = step.amount,
                        status = StepStatus.PENDING
                    )
                }

                if (plannedSteps.isEmpty()) {
                    handleConversationOnly(decision)
                } else {
                    executeWorkflow(plannedSteps, decision)
                }
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "AI request timed out", e)
                surfaceError("Zeno timed out waiting for AI. Please try again.")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Command planning failed", e)
                surfaceError(e.localizedMessage ?: "Couldn't reach Zeno's AI backend.")
            }
        }
    }

    private fun handleConversationOnly(decision: NoraAiDecision) {
        val reply = decision.displayReply.ifBlank { decision.spokenReply }
        val botMsg = ChatMessage(
            id = UUID.randomUUID().toString(),
            sender = MessageSender.NORA,
            text = reply
        )
        _uiState.update {
            it.copy(
                workflowSteps = emptyList(),
                messages = it.messages + botMsg,
                liveCaption = reply,
                phase = if (it.settings.voiceOutputEnabled) NoraPhase.SPEAKING else NoraPhase.IDLE
            )
        }
        persistMessageIfSignedIn(botMsg)
        refreshTelemetry()
        if (decision.autoEnterPip) {
            _enterPipEvents.tryEmit(Unit)
        }
        voiceEngine.speak(decision.spokenReply.ifBlank { reply })
    }

    private suspend fun executeWorkflow(
        initialSteps: List<WorkflowStep>,
        decision: NoraAiDecision
    ) {
        _uiState.update {
            it.copy(
                phase = NoraPhase.EXECUTING,
                workflowSteps = initialSteps,
                liveCaption = "Running ${initialSteps.size}-step plan…"
            )
        }

        var lastAction: com.example.data.ExecutedAction? = null
        var overrideReply: String? = null
        var shouldEnterPip = decision.autoEnterPip

        for (i in initialSteps.indices) {
            val step = initialSteps[i]
            while (_uiState.value.isWorkflowPaused) {
                delay(180L)
            }

            val needsConfirm = _uiState.value.settings.confirmBeforeHandoff &&
                step.actionType in handoffActions

            if (needsConfirm) {
                _uiState.update { state ->
                    state.copy(
                        pendingConfirmStepId = step.id,
                        liveCaption = "Approve step ${step.stepNumber}: ${step.title}",
                        workflowSteps = state.workflowSteps.map {
                            if (it.id == step.id) it.copy(status = StepStatus.AWAITING_CONFIRMATION) else it
                        }
                    )
                }
                workflowResumeRequested = false
                while (_uiState.value.pendingConfirmStepId == step.id && !workflowResumeRequested) {
                    delay(120L)
                }
                val stillWaiting = _uiState.value.workflowSteps
                    .firstOrNull { it.id == step.id }?.status == StepStatus.SKIPPED
                if (stillWaiting) continue
            }

            _uiState.update { state ->
                state.copy(
                    phase = NoraPhase.EXECUTING,
                    liveCaption = "Step ${step.stepNumber}/${initialSteps.size}: ${step.title}",
                    workflowSteps = state.workflowSteps.map {
                        if (it.id == step.id) it.copy(status = StepStatus.RUNNING) else it
                    }
                )
            }

            val stepDecision = NoraAiDecision(
                spokenReply = decision.spokenReply,
                displayReply = decision.displayReply,
                actionType = step.actionType,
                target = step.target,
                secondaryValue = step.secondaryValue,
                tertiaryValue = step.tertiaryValue,
                amount = step.amount,
                autoEnterPip = decision.autoEnterPip
            )

            val outcome = commandExecutor.execute(stepDecision)
            val action = outcome.action
            if (action != null) lastAction = action
            if (outcome.overrideSpokenReply != null) overrideReply = outcome.overrideSpokenReply
            if (outcome.shouldEnterPip) shouldEnterPip = true

            _uiState.update { state ->
                state.copy(
                    workflowSteps = state.workflowSteps.map {
                        if (it.id == step.id) {
                            it.copy(
                                status = if (action?.succeeded != false) StepStatus.DONE else StepStatus.FAILED,
                                resultDetail = action?.detail.orEmpty()
                            )
                        } else it
                    }
                )
            }
            refreshTelemetry()

            if (i < initialSteps.lastIndex) {
                delay(80L)
            }
        }

        val finalReply = overrideReply ?: decision.displayReply.ifBlank { decision.spokenReply }
        val botMsg = ChatMessage(
            id = UUID.randomUUID().toString(),
            sender = MessageSender.NORA,
            text = finalReply,
            executedAction = lastAction
        )

        _uiState.update {
            it.copy(
                messages = it.messages + botMsg,
                liveCaption = finalReply,
                phase = if (it.settings.voiceOutputEnabled) NoraPhase.SPEAKING else NoraPhase.IDLE
            )
        }
        persistMessageIfSignedIn(botMsg)

        if (shouldEnterPip && _uiState.value.settings.autoPipWhenRunning) {
            _enterPipEvents.tryEmit(Unit)
        }
        voiceEngine.speak(overrideReply ?: decision.spokenReply.ifBlank { finalReply })
    }

    fun approvePendingStep() {
        workflowResumeRequested = true
        _uiState.update { it.copy(pendingConfirmStepId = null) }
    }

    fun skipPendingStep(stepId: String) {
        _uiState.update { state ->
            state.copy(
                pendingConfirmStepId = null,
                workflowSteps = state.workflowSteps.map {
                    if (it.id == stepId) it.copy(status = StepStatus.SKIPPED, resultDetail = "Skipped") else it
                }
            )
        }
    }

    fun toggleWorkflowPaused() {
        _uiState.update { state ->
            val next = !state.isWorkflowPaused
            state.copy(
                isWorkflowPaused = next,
                liveCaption = if (next) "Workflow paused. Tap resume when ready." else "Resuming workflow…"
            )
        }
    }

    fun dismissWorkflow() {
        _uiState.update { it.copy(workflowSteps = emptyList(), pendingConfirmStepId = null, isWorkflowPaused = false) }
    }

    fun analyzeScreenBitmap(bitmap: Bitmap, question: String) {
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    screenGuideBitmap = bitmap,
                    screenGuideResult = null,
                    screenGuideError = null,
                    isAnalyzingScreen = true,
                    phase = NoraPhase.THINKING,
                    liveCaption = "Inspecting screen for step-by-step guide…"
                )
            }
            try {
                val result = aiRepository.analyzeScreenshotWithAnnotations(bitmap, question)
                val botMsg = ChatMessage(
                    id = UUID.randomUUID().toString(),
                    sender = MessageSender.NORA,
                    text = result.summary
                )
                _uiState.update {
                    it.copy(
                        screenGuideResult = result,
                        isAnalyzingScreen = false,
                        messages = it.messages + botMsg,
                        liveCaption = result.summary,
                        phase = if (it.settings.voiceOutputEnabled) NoraPhase.SPEAKING else NoraPhase.IDLE
                    )
                }
                voiceEngine.speak(result.spokenReply)
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "Screen guide timed out", e)
                _uiState.update {
                    it.copy(
                        isAnalyzingScreen = false,
                        screenGuideError = "Screen analysis timed out. Please try again.",
                        phase = NoraPhase.ERROR
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Screen guide failed", e)
                _uiState.update {
                    it.copy(
                        isAnalyzingScreen = false,
                        screenGuideError = e.localizedMessage ?: "Couldn't analyze screenshot.",
                        phase = NoraPhase.ERROR
                    )
                }
            }
        }
    }

    fun clearScreenGuide() {
        _uiState.update {
            it.copy(screenGuideBitmap = null, screenGuideResult = null, screenGuideError = null)
        }
    }

    fun speakText(text: String) {
        if (text.isBlank()) return
        _uiState.update {
            it.copy(
                liveCaption = text,
                phase = if (it.settings.voiceOutputEnabled) NoraPhase.SPEAKING else it.phase
            )
        }
        voiceEngine.speak(text)
    }

    fun askAboutCurrentScreen(question: String) {
        val bmp = _uiState.value.screenGuideBitmap ?: return
        analyzeScreenBitmap(bmp, question)
    }

    fun clearHistory() {
        _uiState.update { it.copy(messages = emptyList(), workflowSteps = emptyList()) }
        if (!_uiState.value.signedInUserId.isNullOrBlank()) {
            viewModelScope.launch { cloudRepository.clearMessages() }
        }
    }

    private fun persistMessageIfSignedIn(message: ChatMessage) {
        if (!_uiState.value.signedInUserId.isNullOrBlank()) {
            viewModelScope.launch {
                cloudRepository.addMessage(message)
            }
        }
    }

    fun setAiProvider(provider: AiProvider) {
        viewModelScope.launch { preferences.setAiProvider(provider) }
        if (!_uiState.value.signedInUserId.isNullOrBlank()) {
            viewModelScope.launch { cloudRepository.updatePreferences(preferredProvider = provider) }
        }
    }

    fun saveProviderConfig(
        provider: AiProvider,
        apiKey: String,
        model: String,
        customBaseUrl: String = ""
    ) {
        viewModelScope.launch {
            preferences.saveProviderConfig(provider, apiKey, model, customBaseUrl)
        }
        if (!_uiState.value.signedInUserId.isNullOrBlank()) {
            viewModelScope.launch { cloudRepository.updatePreferences(preferredProvider = provider) }
        }
    }

    fun completeOnboarding() {
        _uiState.update { it.copy(forceShowOnboarding = false) }
        viewModelScope.launch { preferences.setOnboardingCompleted(true) }
        if (!_uiState.value.signedInUserId.isNullOrBlank()) {
            viewModelScope.launch { cloudRepository.updatePreferences(onboardingCompleted = true) }
        }
    }

    fun reopenOnboarding() {
        _uiState.update { it.copy(forceShowOnboarding = true) }
    }

    fun toggleVoiceOutput() {
        val next = !_uiState.value.settings.voiceOutputEnabled
        if (!next) voiceEngine.stopSpeaking()
        viewModelScope.launch { preferences.setVoiceOutputEnabled(next) }
    }

    fun setVoiceOutput(enabled: Boolean) {
        if (!enabled) voiceEngine.stopSpeaking()
        viewModelScope.launch { preferences.setVoiceOutputEnabled(enabled) }
    }

    fun setContinuousListening(enabled: Boolean) {
        viewModelScope.launch { preferences.setContinuousListening(enabled) }
    }

    fun setAutoPipWhenRunning(enabled: Boolean) {
        viewModelScope.launch { preferences.setAutoPipWhenRunning(enabled) }
    }

    fun setDockInCornerWhenActive(enabled: Boolean) {
        viewModelScope.launch { preferences.setDockInCornerWhenActive(enabled) }
    }

    fun setConfirmBeforeHandoff(enabled: Boolean) {
        viewModelScope.launch { preferences.setConfirmBeforeHandoff(enabled) }
    }

    fun setSpeechRate(rate: Float) {
        viewModelScope.launch { preferences.setSpeechRate(rate) }
    }

    fun setSpeechPitch(pitch: Float) {
        viewModelScope.launch { preferences.setSpeechPitch(pitch) }
    }

    fun selectVoice(voiceId: String) {
        viewModelScope.launch { preferences.setSelectedVoiceId(voiceId) }
    }

    fun saveCustomInstructions(text: String) {
        val clean = text.trim()
        viewModelScope.launch { preferences.setCustomInstructions(clean) }
        if (!_uiState.value.signedInUserId.isNullOrBlank()) {
            viewModelScope.launch { cloudRepository.updatePreferences(customInstructions = clean) }
        }
    }

    fun previewVoice() {
        voiceEngine.speak("Hi, I'm Zeno. I execute commands instantly, run multi-step workflows, and float right in the corner while you use your phone.")
    }

    private fun surfaceError(message: String) {
        val errMsg = ChatMessage(
            id = UUID.randomUUID().toString(),
            sender = MessageSender.NORA,
            text = message,
            isError = true
        )
        _uiState.update {
            it.copy(
                phase = NoraPhase.ERROR,
                errorMessage = message,
                liveCaption = message,
                messages = it.messages + errMsg
            )
        }
    }

    // NoraVoiceCallbacks
    override fun onListeningStarted() {
        _uiState.update {
            it.copy(
                phase = NoraPhase.LISTENING,
                errorMessage = null,
                liveCaption = it.partialTranscript.ifBlank { "Listening…" }
            )
        }
    }

    override fun onPartialTranscript(text: String) {
        _uiState.update {
            it.copy(partialTranscript = text, liveCaption = text)
        }
    }

    override fun onFinalTranscript(text: String) {
        submitCommand(text)
    }

    override fun onAudioLevelChanged(normalizedLevel: Float) {
        _uiState.update { it.copy(audioLevel = normalizedLevel) }
    }

    override fun onSpeechError(message: String, recoverable: Boolean) {
        val state = _uiState.value
        if (recoverable && state.isRunning && state.settings.continuousListening && state.hasMicPermission) {
            _uiState.update { it.copy(phase = NoraPhase.IDLE, liveCaption = "Ready — listening again…") }
            viewModelScope.launch {
                delay(700L)
                if (_uiState.value.isRunning && _uiState.value.phase == NoraPhase.IDLE) {
                    voiceEngine.startListening()
                }
            }
        } else {
            _uiState.update {
                it.copy(
                    phase = if (recoverable) NoraPhase.IDLE else NoraPhase.ERROR,
                    liveCaption = message,
                    errorMessage = if (recoverable) null else message
                )
            }
        }
    }

    override fun onSpeakingStarted() {
        _uiState.update { it.copy(phase = NoraPhase.SPEAKING) }
    }

    override fun onSpeakingFinished() {
        val state = _uiState.value
        if (state.isRunning && state.settings.continuousListening && state.hasMicPermission &&
            state.phase == NoraPhase.SPEAKING
        ) {
            _uiState.update { it.copy(phase = NoraPhase.IDLE) }
            viewModelScope.launch {
                delay(150L)
                if (_uiState.value.isRunning && _uiState.value.phase == NoraPhase.IDLE) {
                    voiceEngine.startListening()
                }
            }
        } else if (state.phase == NoraPhase.SPEAKING) {
            _uiState.update { it.copy(phase = NoraPhase.IDLE) }
        }
    }

    override fun onVoicesLoaded(voices: List<VoiceOption>) {
        _uiState.update { it.copy(availableVoices = voices) }
    }

    override fun onCleared() {
        super.onCleared()
        activeTaskJob?.cancel()
        detachCloudListeners()
        billingManager.release()
        voiceEngine.release()
    }
}
