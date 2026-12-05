package com.pickle.liquidglasslauncher

import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.core.view.WindowCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Liquid Glass — a full home-screen replacement for Android.
 *
 * The activity answers ACTION_MAIN + CATEGORY_HOME, so Galaxy lets the user pick
 * it as the default launcher, and it draws the whole home screen (pages, dock,
 * widget, control centre, Spotlight, folders, App Library) with Compose.
 */
class MainActivity : ComponentActivity() {

    private lateinit var model: LauncherModel
    private lateinit var bridge: SystemBridge
    private lateinit var scope: CoroutineScope

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        try {
            enableEdgeToEdge()
        } catch (t: Throwable) {
            WindowCompat.setDecorFitsSystemWindows(window, false)
        }
        window.addFlags(WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS)
        try {
            window.statusBarColor = Color.Transparent.toArgb()
            window.navigationBarColor = Color.Transparent.toArgb()
        } catch (t: Throwable) {
        }
        WindowCompat.getInsetsController(window, window.decorView).apply {
            isAppearanceLightStatusBars = false
            isAppearanceLightNavigationBars = false
        }
        // The launcher draws its own iOS status bar, island and home indicator, so the
        // system bars step aside (swipe from the edge still reveals them momentarily).
        try {
            val controller = WindowCompat.getInsetsController(window, window.decorView)
            controller.hide(androidx.core.view.WindowInsetsCompat.Type.statusBars())
            controller.hide(androidx.core.view.WindowInsetsCompat.Type.navigationBars())
            controller.systemBarsBehavior =
                androidx.core.view.WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            if (android.os.Build.VERSION.SDK_INT >= 28) {
                window.attributes = window.attributes.apply {
                    layoutInDisplayCutoutMode =
                        WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
                }
            }
        } catch (t: Throwable) {
        }

        scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        model = LauncherModel(applicationContext, scope)
        model.activity = this
        bridge = SystemBridge(applicationContext)
        bridge.activity = this

        setContent {
            LauncherScreen(model = model, bridge = bridge)
        }

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                // A home screen never leaves itself with Back.
            }
        })

        model.start()
    }

    override fun onResume() {
        super.onResume()
        // keep the icon set fresh when the user installs or removes apps
        if (::model.isInitialized) {
            scope.launch { refreshIfNeeded() }
        }
    }

    private fun refreshIfNeeded() {
        try {
            val pm = packageManager
            val intent = android.content.Intent(android.content.Intent.ACTION_MAIN)
                .addCategory(android.content.Intent.CATEGORY_LAUNCHER)
            val count = pm.queryIntentActivities(intent, 0).mapNotNull { it.activityInfo?.packageName }.distinct().size
            if (count > model.apps.size) {
                model.restart()
            }
        } catch (t: Throwable) {
        }
    }
}
