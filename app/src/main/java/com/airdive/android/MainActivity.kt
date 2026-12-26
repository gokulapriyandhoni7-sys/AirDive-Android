package com.airdive.android

import android.Manifest
import android.content.Context
import android.content.Intent
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.SportsEsports
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.airdive.android.capture.MediaProjectionHolder
import com.airdive.android.ui.ActivityLogScreen
import com.airdive.android.ui.AirDiveViewModel
import com.airdive.android.ui.HomeScreen
import com.airdive.android.ui.SandboxScreen
import com.airdive.android.ui.SettingsScreen
import com.airdive.android.ui.theme.AirDiveTheme
import com.airdive.android.ui.theme.SkyBackground
import com.airdive.android.ui.theme.SkyCyan
import com.airdive.android.ui.theme.SkySurface
import com.airdive.android.ui.theme.SkyTextSecondary

private enum class AirDiveTab(val route: String, val label: String, val icon: ImageVector) {
    HOME("home", "Launchpad", Icons.Rounded.Home),
    SANDBOX("sandbox", "Sandbox", Icons.Rounded.SportsEsports),
    ACTIVITY("activity", "Activity", Icons.Rounded.History),
    SETTINGS("settings", "Settings", Icons.Rounded.Settings)
}

class MainActivity : ComponentActivity() {

    private var viewModelRef: AirDiveViewModel? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val vm: AirDiveViewModel = viewModel()
            viewModelRef = vm
            AirDiveTheme {
                AirDiveAppRoot(
                    viewModel = vm,
                    onOpenOverlaySettings = ::openOverlaySettings,
                    onOpenAccessibilitySettings = ::openAccessibilitySettings
                )
            }
        }
    }

    override fun onResume() {
        super.onResume()
        viewModelRef?.refreshPermissions()
    }

    private fun openOverlaySettings() {
        val intent = Intent(
            Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
            Uri.parse("package:$packageName")
        )
        startActivity(intent)
    }

    private fun openAccessibilitySettings() {
        val intent = Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)
        startActivity(intent)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AirDiveAppRoot(
    viewModel: AirDiveViewModel,
    onOpenOverlaySettings: () -> Unit,
    onOpenAccessibilitySettings: () -> Unit
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val navController = rememberNavController()
    val backStack by navController.currentBackStackEntryAsState()
    val currentRoute = backStack?.destination?.route ?: AirDiveTab.HOME.route

    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val apiKeys by viewModel.apiKeys.collectAsStateWithLifecycle()
    val permissions by viewModel.permissions.collectAsStateWithLifecycle()
    val isHudRunning by viewModel.isHudRunning.collectAsStateWithLifecycle()
    val sessionPhase by viewModel.sessionPhase.collectAsStateWithLifecycle()
    val lastReply by viewModel.lastReply.collectAsStateWithLifecycle()
    val logs by viewModel.logEntries.collectAsStateWithLifecycle()
    val sandbox by viewModel.sandboxState.collectAsStateWithLifecycle()

    val micLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { viewModel.refreshPermissions() }

    val notifLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { viewModel.refreshPermissions() }

    val projectionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == android.app.Activity.RESULT_OK && result.data != null) {
            MediaProjectionHolder.setPendingConsent(result.resultCode, result.data)
            viewModel.startMediaProjectionStream()
        } else {
            Toast.makeText(context, "Screen stream consent skipped", Toast.LENGTH_SHORT).show()
        }
        viewModel.refreshPermissions()
    }

    Scaffold(
        containerColor = SkyBackground,
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = "AirDive",
                        fontWeight = FontWeight.Bold
                    )
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = SkyBackground,
                    titleContentColor = SkyCyan
                )
            )
        },
        bottomBar = {
            NavigationBar(containerColor = SkySurface) {
                AirDiveTab.entries.forEach { tab ->
                    val selected = currentRoute == tab.route
                    NavigationBarItem(
                        selected = selected,
                        onClick = {
                            navController.navigate(tab.route) {
                                popUpTo(AirDiveTab.HOME.route) { saveState = true }
                                launchSingleTop = true
                                restoreState = true
                            }
                        },
                        icon = { Icon(tab.icon, contentDescription = tab.label) },
                        label = { Text(tab.label) },
                        colors = NavigationBarItemDefaults.colors(
                            selectedIconColor = SkyCyan,
                            selectedTextColor = SkyCyan,
                            unselectedIconColor = SkyTextSecondary,
                            unselectedTextColor = SkyTextSecondary,
                            indicatorColor = SkyCyan.copy(alpha = 0.14f)
                        )
                    )
                }
            }
        }
    ) { innerPadding ->
        NavHost(
            navController = navController,
            startDestination = AirDiveTab.HOME.route,
            modifier = Modifier.padding(innerPadding)
        ) {
            composable(AirDiveTab.HOME.route) {
                HomeScreen(
                    settings = settings,
                    apiKeys = apiKeys,
                    permissions = permissions,
                    isHudRunning = isHudRunning,
                    sessionPhase = sessionPhase,
                    lastReply = lastReply,
                    onLaunchHud = {
                        if (!permissions.overlayGranted && !permissions.accessibilityEnabled) {
                            Toast.makeText(
                                context,
                                "Grant 'Display over other apps' or enable Accessibility first.",
                                Toast.LENGTH_LONG
                            ).show()
                            onOpenOverlaySettings()
                        } else {
                            viewModel.startFloatingHud()
                        }
                    },
                    onStopHud = { viewModel.stopFloatingHud() },
                    onOpenOverlaySettings = onOpenOverlaySettings,
                    onOpenAccessibilitySettings = onOpenAccessibilitySettings,
                    onRequestMicPermission = { micLauncher.launch(Manifest.permission.RECORD_AUDIO) },
                    onRequestNotificationPermission = {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                        }
                    },
                    onRequestMediaProjection = {
                        if (MediaProjectionHolder.isActive.value) {
                            MediaProjectionHolder.stop()
                            viewModel.refreshPermissions()
                        } else {
                            val mgr = context.getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
                            projectionLauncher.launch(mgr.createScreenCaptureIntent())
                        }
                    },
                    onSubmitPrompt = { prompt -> viewModel.submitPrompt(prompt) },
                    onOpenSandbox = { navController.navigate(AirDiveTab.SANDBOX.route) },
                    onOpenSettings = { navController.navigate(AirDiveTab.SETTINGS.route) }
                )
            }

            composable(AirDiveTab.SANDBOX.route) {
                SandboxScreen(
                    state = sandbox,
                    onUpdate = { transform -> viewModel.updateSandbox(transform) },
                    onRunDemoPrompt = { prompt ->
                        if (!permissions.overlayGranted && !permissions.accessibilityEnabled) {
                            Toast.makeText(
                                context,
                                "Grant Display Over Other Apps to see the click-through ink overlay!",
                                Toast.LENGTH_LONG
                            ).show()
                            onOpenOverlaySettings()
                        } else {
                            viewModel.submitPrompt(prompt)
                        }
                    }
                )
            }

            composable(AirDiveTab.ACTIVITY.route) {
                ActivityLogScreen(
                    entries = logs,
                    onClear = { viewModel.clearLogs() }
                )
            }

            composable(AirDiveTab.SETTINGS.route) {
                SettingsScreen(
                    settings = settings,
                    apiKeys = apiKeys,
                    onUpdateSettings = { transform -> viewModel.updateSettings(transform) },
                    onSaveApiKey = { provider, key -> viewModel.saveApiKey(provider, key) }
                )
            }
        }
    }
}
