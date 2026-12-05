package com.pickle.liquidglasslauncher

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.os.Build
import android.provider.Settings
import android.util.Log
import android.view.WindowManager
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/** Everything that talks to real Android radios, sliders and system screens. */
class SystemBridge(private val ctx: Context) {

    var activity: Activity? = null

    private val audio: AudioManager? =
        ctx.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    private val cameraManager: CameraManager? =
        ctx.getSystemService(Context.CAMERA_SERVICE) as? CameraManager

    var torchOn by mutableStateOf(false)
        private set

    var brightness by mutableStateOf(loadBrightness())
        private set

    var lastMessage by mutableStateOf<String?>(null)
        private set

    // ---- volume ------------------------------------------------------------

    fun maxVolume(): Int = try {
        audio?.getStreamMaxVolume(AudioManager.STREAM_MUSIC) ?: 15
    } catch (t: Throwable) {
        15
    }

    fun volumeFraction(): Float = try {
        val max = maxVolume().coerceAtLeast(1)
        (audio?.getStreamVolume(AudioManager.STREAM_MUSIC) ?: 0).toFloat() / max.toFloat()
    } catch (t: Throwable) {
        0f
    }

    fun setVolume(fraction: Float) {
        try {
            val max = maxVolume().coerceAtLeast(1)
            val value = (fraction.coerceIn(0f, 1f) * max).toInt()
            audio?.setStreamVolume(AudioManager.STREAM_MUSIC, value, 0)
        } catch (t: Throwable) {
            Log.w("LiquidGlass", "volume: ${t.message}")
        }
    }

    // ---- brightness --------------------------------------------------------

    private fun loadBrightness(): Float {
        val fromWindow = activity?.window?.attributes?.screenBrightness ?: -1f
        if (fromWindow >= 0f) return fromWindow
        return try {
            Settings.System.getInt(ctx.contentResolver, Settings.System.SCREEN_BRIGHTNESS).toFloat() / 255f
        } catch (t: Throwable) {
            0.6f
        }
    }

    fun canWriteSettings(): Boolean = try {
        Settings.System.canWrite(ctx)
    } catch (t: Throwable) {
        false
    }

    fun applyBrightness(fraction: Float) {
        val f = fraction.coerceIn(0.02f, 1f)
        brightness = f
        try {
            val act = activity
            if (act != null) {
                val attrs: WindowManager.LayoutParams = act.window.attributes
                attrs.screenBrightness = f
                act.window.attributes = attrs
            }
        } catch (t: Throwable) {
            Log.w("LiquidGlass", "brightness window: ${t.message}")
        }
        if (canWriteSettings()) {
            try {
                Settings.System.putInt(
                    ctx.contentResolver,
                    Settings.System.SCREEN_BRIGHTNESS,
                    (f * 255f).toInt().coerceIn(5, 255)
                )
            } catch (t: Throwable) {
                Log.w("LiquidGlass", "brightness system: ${t.message}")
            }
        }
    }

    fun requestWriteSettings() {
        try {
            ctx.startActivity(
                Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        } catch (t: Throwable) {
            openSettings()
        }
    }

    // ---- flashlight --------------------------------------------------------

    fun torchAvailable(): Boolean {
        return try {
            val cm = cameraManager ?: return false
            cm.cameraIdList.any { id ->
                val c = cm.getCameraCharacteristics(id)
                c.get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
            }
        } catch (t: Throwable) {
            false
        }
    }

    fun toggleTorch() {
        try {
            val cm = cameraManager ?: return
            val id = cm.cameraIdList.firstOrNull { cid ->
                cm.getCameraCharacteristics(cid).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
            } ?: return
            val next = !torchOn
            cm.setTorchMode(id, next)
            torchOn = next
        } catch (t: Throwable) {
            lastMessage = "ライトを操作できませんでした"
        }
    }

    // ---- state readers -----------------------------------------------------

    fun wifiEnabled(): Boolean = try {
        val wm = ctx.getSystemService(Context.WIFI_SERVICE) as? android.net.wifi.WifiManager
        wm?.isWifiEnabled == true
    } catch (t: Throwable) {
        false
    }

    fun rotationEnabled(): Boolean = try {
        Settings.System.getInt(ctx.contentResolver, Settings.System.ACCELEROMETER_ROTATION) == 1
    } catch (t: Throwable) {
        false
    }

    fun toggleRotation(): Boolean {
        val next = !rotationEnabled()
        return try {
            Settings.System.putInt(
                ctx.contentResolver,
                Settings.System.ACCELEROMETER_ROTATION,
                if (next) 1 else 0
            )
            next
        } catch (t: Throwable) {
            requestWriteSettings()
            !next
        }
    }

    // ---- system screens ----------------------------------------------------

    fun openSettings() = start(Intent(Settings.ACTION_SETTINGS))

    fun openWifiPanel() {
        val panel = try {
            Intent(Settings.Panel.ACTION_INTERNET_CONNECTIVITY)
        } catch (t: Throwable) {
            Intent(Settings.ACTION_WIFI_SETTINGS)
        }
        if (!start(panel)) start(Intent(Settings.ACTION_WIFI_SETTINGS))
    }

    fun openBluetoothSettings() = start(Intent(Settings.ACTION_BLUETOOTH_SETTINGS))

    fun openAirplaneSettings() = start(Intent(Settings.ACTION_AIRPLANE_MODE_SETTINGS))

    fun openHomeSettings(): Boolean {
        if (start(Intent(Settings.ACTION_HOME_SETTINGS))) return true
        return start(Intent(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS))
    }

    fun openDisplaySettings() = start(Intent(Settings.ACTION_DISPLAY_SETTINGS))

    fun openBatterySettings() = start(Intent(Settings.ACTION_BATTERY_SAVER_SETTINGS))

    private fun start(intent: Intent): Boolean = try {
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        ctx.startActivity(intent)
        true
    } catch (t: Throwable) {
        false
    }

    fun clearMessage() {
        lastMessage = null
    }
}
