package com.airdive.android.ui

import android.Manifest
import android.app.Application
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.airdive.android.AirDiveApplication
import com.airdive.android.accessibility.AirDiveAccessibilityService
import com.airdive.android.capture.MediaProjectionHolder
import com.airdive.android.model.AirDiveSettings
import com.airdive.android.model.ProviderKind
import com.airdive.android.model.SandboxState
import com.airdive.android.service.AirDiveSessionService
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class AirDiveViewModel(application: Application) : AndroidViewModel(application) {

    private val app = application as AirDiveApplication
    private val settingsRepo = app.settingsRepository
    private val logStore = app.sessionLogStore
    private val orchestrator = app.orchestrator

    val settings: StateFlow<AirDiveSettings> = settingsRepo.settingsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), AirDiveSettings())

    val apiKeys = settingsRepo.apiKeys
    val logEntries = logStore.entries
    val sandboxState = logStore.sandboxState
    val isHudRunning = orchestrator.isHudVisible
    val sessionPhase = orchestrator.phase
    val lastReply = orchestrator.lastReply

    private val _permissions = MutableStateFlow(PermissionStatus())
    val permissions: StateFlow<PermissionStatus> = _permissions.asStateFlow()

    init {
        refreshPermissions()
        viewModelScope.launch {
            AirDiveAccessibilityService.isConnected.collect {
                refreshPermissions()
            }
        }
        viewModelScope.launch {
            MediaProjectionHolder.isActive.collect {
                refreshPermissions()
            }
        }
    }

    fun refreshPermissions() {
        val ctx = getApplication<Application>()
        val overlayGranted = Settings.canDrawOverlays(ctx)
        val accessEnabled = AirDiveAccessibilityService.instance != null
        val micGranted = ContextCompat.checkSelfPermission(ctx, Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED
        val notifGranted = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) ==
                PackageManager.PERMISSION_GRANTED
        } else true
        val projectionActive = MediaProjectionHolder.isActive.value

        _permissions.value = PermissionStatus(
            overlayGranted = overlayGranted,
            accessibilityEnabled = accessEnabled,
            micGranted = micGranted,
            notificationsGranted = notifGranted,
            mediaProjectionActive = projectionActive
        )
    }

    fun startFloatingHud() {
        val ctx = getApplication<Application>()
        val intent = Intent(ctx, AirDiveSessionService::class.java).apply {
            action = AirDiveSessionService.ACTION_START
        }
        ContextCompat.startForegroundService(ctx, intent)
    }

    fun stopFloatingHud() {
        val ctx = getApplication<Application>()
        val intent = Intent(ctx, AirDiveSessionService::class.java).apply {
            action = AirDiveSessionService.ACTION_STOP
        }
        ctx.startService(intent)
    }

    fun startMediaProjectionStream() {
        val ctx = getApplication<Application>()
        val intent = Intent(ctx, AirDiveSessionService::class.java).apply {
            action = AirDiveSessionService.ACTION_START_PROJECTION
        }
        ContextCompat.startForegroundService(ctx, intent)
    }

    fun submitPrompt(prompt: String) {
        if (!orchestrator.isHudVisible.value && (_permissions.value.overlayGranted || _permissions.value.accessibilityEnabled)) {
            startFloatingHud()
        }
        orchestrator.submitGoal(prompt)
    }

    fun updateSettings(transform: (AirDiveSettings) -> AirDiveSettings) {
        viewModelScope.launch {
            settingsRepo.updateSettings(transform)
        }
    }

    fun saveApiKey(provider: ProviderKind, key: String) {
        settingsRepo.saveApiKey(provider, key)
    }

    fun clearLogs() {
        logStore.clear()
    }

    fun updateSandbox(transform: (SandboxState) -> SandboxState) {
        logStore.updateSandbox(transform)
    }
}
