package com.pickle.dynamicisland

import android.content.Intent
import android.os.Build
import android.net.Uri
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.core.app.NotificationManagerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.pickle.dynamicisland.island.IslandAccessibilityService
import com.pickle.dynamicisland.island.IslandSettingsStore
import com.pickle.dynamicisland.ui.ControlScreen
import com.pickle.dynamicisland.ui.PickleIslandTheme
import kotlinx.coroutines.delay

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        IslandSettingsStore.load(this)

        setContent {
            PickleIslandTheme {
                val context = this
                var accessibilityGranted by remember {
                    mutableStateOf(IslandAccessibilityService.isEnabled(context))
                }
                var listenerGranted by remember { mutableStateOf(hasNotificationAccess()) }
                var batteryExempt by remember { mutableStateOf(isIgnoringBattery()) }
                var islandRunning by remember { mutableStateOf(IslandAccessibilityService.isRunning) }

                val lifecycleOwner = LocalLifecycleOwner.current
                DisposableEffect(lifecycleOwner) {
                    val observer = LifecycleEventObserver { _, event ->
                        if (event == Lifecycle.Event.ON_RESUME) {
                            accessibilityGranted = IslandAccessibilityService.isEnabled(context)
                            listenerGranted = hasNotificationAccess()
                            batteryExempt = isIgnoringBattery()
                            islandRunning = IslandAccessibilityService.isRunning
                        }
                    }
                    lifecycleOwner.lifecycle.addObserver(observer)
                    onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
                }

                LaunchedEffect(Unit) {
                    while (true) {
                        islandRunning = IslandAccessibilityService.isRunning
                        if (!accessibilityGranted) {
                            accessibilityGranted = IslandAccessibilityService.isEnabled(context)
                        }
                        delay(800L)
                    }
                }

                ControlScreen(
                    accessibilityGranted = accessibilityGranted,
                    listenerGranted = listenerGranted,
                    batteryExempt = batteryExempt,
                    islandRunning = islandRunning || accessibilityGranted,
                    onOpenAccessibilitySettings = {
                        IslandAccessibilityService.openSettings(context)
                    },
                    onOpenListenerSettings = { openNotificationAccessSettings() },
                    onOpenBatterySettings = { requestBatteryExemption() }
                )
            }
        }
    }

    private fun hasNotificationAccess(): Boolean =
        NotificationManagerCompat.getEnabledListenerPackages(this).contains(packageName)

    private fun isIgnoringBattery(): Boolean {
        val power = getSystemService(POWER_SERVICE) as? PowerManager ?: return false
        return power.isIgnoringBatteryOptimizations(packageName)
    }

    private fun openNotificationAccessSettings() {
        try {
            startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
        } catch (_: Throwable) {
        }
    }

    private fun requestBatteryExemption() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            try {
                startActivity(
                    Intent(
                        Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                        Uri.parse("package:$packageName")
                    )
                )
                return
            } catch (_: Throwable) {
            }
        }
        try {
            startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
        } catch (_: Throwable) {
        }
    }
}
