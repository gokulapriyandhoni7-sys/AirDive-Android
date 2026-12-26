package com.airdive.android.service

import android.content.Context
import android.content.Intent
import com.airdive.android.MainActivity
import com.airdive.android.accessibility.ActionExecutor
import com.airdive.android.accessibility.AirDiveAccessibilityService
import com.airdive.android.ai.AgentStepRequest
import com.airdive.android.ai.AgentTurnSummary
import com.airdive.android.ai.AiAgentClientFactory
import com.airdive.android.ai.DemoAgentClient
import com.airdive.android.ai.LiveSessionEvent
import com.airdive.android.ai.RealtimeVoiceSession
import com.airdive.android.capture.ScreenCaptureCoordinator
import com.airdive.android.data.SessionLogStore
import com.airdive.android.data.SettingsRepository
import com.airdive.android.model.AgentAction
import com.airdive.android.model.AgentStepResponse
import com.airdive.android.model.InteractionMode
import com.airdive.android.model.LogKind
import com.airdive.android.model.ProviderKind
import com.airdive.android.model.SafetyPrompt
import com.airdive.android.model.ScreenSnapshot
import com.airdive.android.model.SessionPhase
import com.airdive.android.model.VoiceMode
import com.airdive.android.overlay.HudCallbacks
import com.airdive.android.overlay.HudOverlayController
import com.airdive.android.overlay.InkOverlayController
import com.airdive.android.safety.SafetyGuard
import com.airdive.android.voice.VoiceController
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

class AgentOrchestrator(
    private val context: Context,
    private val settingsRepository: SettingsRepository,
    private val logStore: SessionLogStore
) : HudCallbacks {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    val captureCoordinator = ScreenCaptureCoordinator(context)
    val inkOverlay = InkOverlayController(context)
    val actionExecutor = ActionExecutor(context, captureCoordinator, inkOverlay)
    val realtimeSession = RealtimeVoiceSession(AiAgentClientFactory.sharedHttpClient)

    private lateinit var voiceController: VoiceController
    val hudOverlay = HudOverlayController(context, this)

    private val _phase = MutableStateFlow(SessionPhase.IDLE)
    val phase: StateFlow<SessionPhase> = _phase.asStateFlow()

    private val _isHudVisible = MutableStateFlow(false)
    val isHudVisible: StateFlow<Boolean> = _isHudVisible.asStateFlow()

    private val _isMicActive = MutableStateFlow(false)
    val isMicActive: StateFlow<Boolean> = _isMicActive.asStateFlow()

    private val _lastReply = MutableStateFlow("")
    val lastReply: StateFlow<String> = _lastReply.asStateFlow()

    private val _pendingSafetyPrompt = MutableStateFlow<SafetyPrompt?>(null)
    val pendingSafetyPrompt: StateFlow<SafetyPrompt?> = _pendingSafetyPrompt.asStateFlow()

    private var activeGoalJob: Job? = null
    private var realtimeFrameJob: Job? = null
    private var safetyDecisionDeferred: CompletableDeferred<Boolean>? = null
    private var pauseResumeDeferred: CompletableDeferred<Unit>? = null

    @Volatile
    private var latestSettings = com.airdive.android.model.AirDiveSettings()

    init {
        voiceController = VoiceController(
            context = context,
            onTranscriptReady = { spoken ->
                logStore.add(LogKind.USER, "Voice input", spoken)
                submitGoal(spoken)
            },
            onRmsChanged = { rms ->
                hudOverlay.updateMicLevel(rms)
            },
            onVoiceError = { err ->
                _isMicActive.value = false
                logStore.add(LogKind.ERROR, "Voice", err)
                syncHudState()
            }
        )

        AirDiveAccessibilityService.onUserInteractionDetected = {
            scope.launch {
                if (latestSettings.pauseOnUserTouch &&
                    (_phase.value == SessionPhase.ACTING || _phase.value == SessionPhase.THINKING || _phase.value == SessionPhase.OBSERVING)
                ) {
                    pauseForUserTakeover("Paused — you touched the screen")
                }
            }
        }

        scope.launch {
            settingsRepository.settingsFlow.collect { s ->
                latestSettings = s
                inkOverlay.setTheme(s.inkTheme)
                syncHudState()
            }
        }

        scope.launch {
            realtimeSession.events.collect { event ->
                handleRealtimeEvent(event)
            }
        }
    }

    fun showOverlays(): Boolean {
        val inkOk = inkOverlay.show()
        val hudOk = hudOverlay.show(latestSettings.hudPillX, latestSettings.hudPillY)
        _isHudVisible.value = hudOk
        if (hudOk) {
            logStore.add(LogKind.SYSTEM, "Floating HUD started", if (inkOk) "Ink + HUD active" else "HUD active")
            syncHudState()
        }
        return hudOk
    }

    fun hideOverlays() {
        stopEverything()
        hudOverlay.hide()
        inkOverlay.hide()
        _isHudVisible.value = false
        logStore.add(LogKind.SYSTEM, "Floating HUD closed")
    }

    fun submitGoal(goal: String) {
        val clean = goal.trim()
        if (clean.isEmpty()) return

        logStore.add(LogKind.USER, "Prompt", clean)
        voiceController.stopSpeaking()

        // If full-duplex realtime WebSocket is connected, forward snapshot + prompt directly into live stream
        if (realtimeSession.isConnected.value) {
            scope.launch {
                val snap = captureCoordinator.captureSnapshot(includeImage = true)
                realtimeSession.sendScreenSnapshot(snap, clean)
            }
            return
        }

        activeGoalJob?.cancel()
        safetyDecisionDeferred?.cancel()
        pauseResumeDeferred?.cancel()
        _pendingSafetyPrompt.value = null

        activeGoalJob = scope.launch {
            runTurnLoop(clean)
        }
    }

    fun stopEverything() {
        activeGoalJob?.cancel()
        activeGoalJob = null
        realtimeFrameJob?.cancel()
        realtimeFrameJob = null
        safetyDecisionDeferred?.complete(false)
        safetyDecisionDeferred = null
        pauseResumeDeferred?.cancel()
        pauseResumeDeferred = null
        _pendingSafetyPrompt.value = null

        realtimeSession.disconnect()
        voiceController.stopListening()
        voiceController.stopSpeaking()
        _isMicActive.value = false
        _phase.value = SessionPhase.IDLE
        syncHudState()
    }

    override fun onSubmitPrompt(text: String) {
        submitGoal(text)
    }

    override fun onToggleMic() {
        if (_isMicActive.value) {
            _isMicActive.value = false
            realtimeFrameJob?.cancel()
            realtimeSession.disconnect()
            voiceController.stopListening()
            if (_phase.value == SessionPhase.LISTENING) {
                _phase.value = SessionPhase.IDLE
            }
            syncHudState()
            return
        }

        if (!voiceController.hasRecordPermission()) {
            logStore.add(LogKind.ERROR, "Microphone permission missing", "Grant Microphone in AirDive app")
            inkOverlay.showToast("Grant Microphone permission in AirDive app")
            return
        }

        scope.launch {
            val settings = settingsRepository.currentSettings()
            val apiKey = settingsRepository.getApiKey(settings.selectedProvider)
            val canUseRealtime = settings.voiceMode == VoiceMode.REALTIME_DUPLEX &&
                (settings.selectedProvider == ProviderKind.OPENAI || settings.selectedProvider == ProviderKind.GEMINI) &&
                apiKey.isNotBlank()

            _isMicActive.value = true
            _phase.value = SessionPhase.LISTENING
            syncHudState()

            if (canUseRealtime) {
                logStore.add(LogKind.SYSTEM, "Live WebSocket Voice", "Connecting ${settings.selectedProvider.displayName}…")
                realtimeSession.connect(settings, apiKey)
                voiceController.pcmAudioEngine.startCapture(
                    scope = scope,
                    onAudioChunk = { chunk -> realtimeSession.sendPcmAudioChunk(chunk) },
                    onRmsLevel = { rms -> hudOverlay.updateMicLevel(rms) }
                )
                realtimeFrameJob?.cancel()
                realtimeFrameJob = scope.launch {
                    while (isActive && _isMicActive.value) {
                        val snap = captureCoordinator.captureSnapshot(includeImage = true)
                        realtimeSession.sendScreenSnapshot(snap, null)
                        delay(settings.captureIntervalMs)
                    }
                }
            } else {
                voiceController.startSpeechTurnListening()
            }
        }
    }

    override fun onStopOrStart() {
        stopEverything()
        logStore.add(LogKind.SYSTEM, "Session stopped by user")
    }

    override fun onTogglePause() {
        if (_phase.value == SessionPhase.PAUSED_BY_USER) {
            _phase.value = SessionPhase.ACTING
            pauseResumeDeferred?.complete(Unit)
            pauseResumeDeferred = null
            syncHudState()
        } else if (activeGoalJob?.isActive == true) {
            pauseForUserTakeover("Paused by user")
        }
    }

    override fun onToggleMode() {
        scope.launch {
            settingsRepository.updateSettings { cur ->
                val next = if (cur.interactionMode == InteractionMode.ACT) {
                    InteractionMode.GUIDE_ONLY
                } else {
                    InteractionMode.ACT
                }
                cur.copy(interactionMode = next)
            }
        }
    }

    override fun onTestInk() {
        scope.launch {
            val snap = captureCoordinator.captureSnapshot(includeImage = false)
            val settings = settingsRepository.currentSettings()
            val demo = DemoAgentClient().nextStep(
                AgentStepRequest("draw parachute", snap, emptyList(), settings, "", 0)
            ).getOrNull() ?: return@launch
            applyStepAnnotationsAndReply(demo, speak = false)
        }
    }

    override fun onClearInk() {
        inkOverlay.clearInk()
        logStore.add(LogKind.INK, "Cleared overlay ink")
    }

    override fun onOpenMainApp() {
        val intent = Intent(context, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        }
        context.startActivity(intent)
    }

    override fun onDismissHud() {
        context.stopService(Intent(context, AirDiveSessionService::class.java))
        hideOverlays()
    }

    override fun onConfirmSafety(allow: Boolean) {
        _pendingSafetyPrompt.value = null
        safetyDecisionDeferred?.complete(allow)
        safetyDecisionDeferred = null
        syncHudState()
    }

    override fun onPositionChanged(x: Int, y: Int) {
        scope.launch {
            settingsRepository.updateSettings { it.copy(hudPillX = x, hudPillY = y) }
        }
    }

    private suspend fun runTurnLoop(goal: String) {
        val settings = settingsRepository.currentSettings()
        val apiKey = settingsRepository.getApiKey(settings.selectedProvider)
        val client = AiAgentClientFactory.create(settings.selectedProvider)
        val history = mutableListOf<AgentTurnSummary>()

        try {
            val maxSteps = settings.maxAgentStepsPerGoal.coerceIn(1, 25)
            for (stepIdx in 0 until maxSteps) {
                waitIfPaused()

                _phase.value = SessionPhase.OBSERVING
                syncHudState()
                val snapshot = captureCoordinator.captureSnapshot(
                    includeImage = settings.selectedProvider != ProviderKind.DEMO
                )

                _phase.value = SessionPhase.THINKING
                syncHudState()
                val t0 = System.currentTimeMillis()
                val stepResult = client.nextStep(
                    AgentStepRequest(
                        goal = goal,
                        snapshot = snapshot,
                        history = history,
                        settings = settings,
                        apiKey = apiKey,
                        stepIndex = stepIdx
                    )
                )
                val latency = System.currentTimeMillis() - t0

                val step = stepResult.getOrElse { err ->
                    val msg = err.message ?: "Provider request failed"
                    _phase.value = SessionPhase.ERROR
                    _lastReply.value = msg
                    inkOverlay.showToast(msg)
                    logStore.add(LogKind.ERROR, "${settings.selectedProvider.displayName} error", msg, latency)
                    syncHudState()
                    return
                }

                applyStepAnnotationsAndReply(step, speak = settings.autoSpeakReplies)
                logStore.add(
                    LogKind.AGENT,
                    "${settings.selectedProvider.displayName} step ${stepIdx + 1}",
                    step.replyText.ifBlank { step.thought },
                    latency
                )

                if (step.actions.isEmpty()) {
                    break
                }

                val executedOutcomes = mutableListOf<String>()
                var hitDone = step.isComplete

                for (action in step.actions) {
                    waitIfPaused()

                    if (action is AgentAction.Done) {
                        hitDone = true
                        executedOutcomes.add(action.summary)
                        break
                    }

                    if (settings.interactionMode == InteractionMode.GUIDE_ONLY) {
                        executedOutcomes.add("Guide-only skipped ${action::class.simpleName}")
                        continue
                    }

                    if (settings.safetyConfirmationEnabled) {
                        val prompt = SafetyGuard.evaluate(
                            action = action,
                            snapshot = snapshot,
                            modelFlaggedConfirmation = step.requiresUserConfirmation,
                            modelConfirmationReason = step.confirmationReason
                        )
                        if (prompt != null) {
                            val allowed = awaitSafetyConfirmation(prompt)
                            if (!allowed) {
                                logStore.add(LogKind.SAFETY, "Denied: ${prompt.title}", prompt.description)
                                _phase.value = SessionPhase.IDLE
                                _lastReply.value = "Action cancelled by safety review."
                                inkOverlay.showToast("Cancelled: ${prompt.title}")
                                syncHudState()
                                return
                            }
                            logStore.add(LogKind.SAFETY, "Approved: ${prompt.title}", prompt.description)
                        }
                    }

                    _phase.value = SessionPhase.ACTING
                    syncHudState()
                    val outcome = actionExecutor.execute(action, settings.actionSpeed)
                    executedOutcomes.add(outcome.summary)
                    logStore.add(LogKind.ACTION, outcome.summary, action.reason)

                    if (!outcome.success) {
                        hitDone = true
                        _lastReply.value = outcome.summary
                        inkOverlay.showToast(outcome.summary)
                        break
                    }

                    delay(settings.actionSpeed.stepDelayMs)
                }

                history.add(
                    AgentTurnSummary(
                        stepIndex = stepIdx + 1,
                        actionSummary = step.actions.joinToString(", ") { it::class.simpleName.orEmpty() },
                        outcome = executedOutcomes.joinToString("; ")
                    )
                )

                if (hitDone) break
            }
        } finally {
            if (_phase.value != SessionPhase.ERROR && _phase.value != SessionPhase.PAUSED_BY_USER) {
                _phase.value = if (_isMicActive.value) SessionPhase.LISTENING else SessionPhase.IDLE
            }
            syncHudState()
        }
    }

    private suspend fun applyStepAnnotationsAndReply(step: AgentStepResponse, speak: Boolean) {
        if (step.annotations.isNotEmpty() || step.clearPreviousInk) {
            inkOverlay.renderAnnotations(step.annotations, step.clearPreviousInk)
            if (step.annotations.isNotEmpty()) {
                logStore.add(LogKind.INK, "Drew ${step.annotations.size} ink overlay item(s)")
            }
        }
        if (step.replyText.isNotBlank()) {
            _lastReply.value = step.replyText
            inkOverlay.showToast(step.replyText)
            if (speak && !realtimeSession.isConnected.value) {
                voiceController.speak(step.replyText)
            }
        }
        syncHudState()
    }

    private suspend fun awaitSafetyConfirmation(prompt: SafetyPrompt): Boolean {
        _phase.value = SessionPhase.WAITING_CONFIRMATION
        _pendingSafetyPrompt.value = prompt
        syncHudState()

        val deferred = CompletableDeferred<Boolean>()
        safetyDecisionDeferred = deferred
        return try {
            deferred.await()
        } finally {
            _pendingSafetyPrompt.value = null
            safetyDecisionDeferred = null
        }
    }

    private fun pauseForUserTakeover(reason: String) {
        _phase.value = SessionPhase.PAUSED_BY_USER
        _lastReply.value = reason
        inkOverlay.showToast(reason)
        logStore.add(LogKind.SYSTEM, reason)
        if (pauseResumeDeferred == null || pauseResumeDeferred?.isCompleted == true) {
            pauseResumeDeferred = CompletableDeferred()
        }
        syncHudState()
    }

    private suspend fun waitIfPaused() {
        val pending = pauseResumeDeferred ?: return
        if (!pending.isCompleted) {
            pending.await()
        }
    }

    private fun handleRealtimeEvent(event: LiveSessionEvent) {
        when (event) {
            is LiveSessionEvent.Connected -> {
                logStore.add(LogKind.SYSTEM, "Live WebSocket connected (${event.provider.displayName})")
            }
            is LiveSessionEvent.AudioOutChunk -> {
                voiceController.pcmAudioEngine.playPcm16(event.pcm16Bytes, event.sampleRateHz)
            }
            is LiveSessionEvent.SpeechInterrupted -> {
                voiceController.pcmAudioEngine.interruptPlayback()
            }
            is LiveSessionEvent.UserSpeechTranscript -> {
                logStore.add(LogKind.USER, "Live Speech", event.text)
            }
            is LiveSessionEvent.TranscriptDelta -> {
                if (event.isFinal) {
                    _lastReply.value = event.text
                    inkOverlay.showToast(event.text)
                    logStore.add(LogKind.AGENT, "Live Reply", event.text)
                    syncHudState()
                }
            }
            is LiveSessionEvent.StepCommand -> {
                scope.launch {
                    val settings = settingsRepository.currentSettings()
                    val snap = captureCoordinator.captureSnapshot(includeImage = false)
                    applyStepAnnotationsAndReply(event.step, speak = false)
                    if (settings.interactionMode == InteractionMode.ACT) {
                        for (action in event.step.actions) {
                            if (action is AgentAction.Done) continue
                            if (settings.safetyConfirmationEnabled) {
                                val prompt = SafetyGuard.evaluate(action, snap)
                                if (prompt != null && !awaitSafetyConfirmation(prompt)) {
                                    return@launch
                                }
                            }
                            actionExecutor.execute(action, settings.actionSpeed)
                        }
                    }
                }
            }
            is LiveSessionEvent.Error -> {
                logStore.add(LogKind.ERROR, "Live WebSocket", event.message)
                inkOverlay.showToast(event.message)
            }
            is LiveSessionEvent.Closed -> {
                _isMicActive.value = false
                if (_phase.value == SessionPhase.LISTENING) {
                    _phase.value = SessionPhase.IDLE
                }
                syncHudState()
            }
        }
    }

    private fun syncHudState() {
        scope.launch {
            val s = settingsRepository.currentSettings()
            hudOverlay.updateState(
                phase = _phase.value,
                micActive = _isMicActive.value,
                mode = s.interactionMode,
                lastReply = _lastReply.value,
                safetyPrompt = _pendingSafetyPrompt.value
            )
        }
    }

    fun shutdown() {
        stopEverything()
        hudOverlay.hide()
        inkOverlay.hide()
        voiceController.release()
    }
}
