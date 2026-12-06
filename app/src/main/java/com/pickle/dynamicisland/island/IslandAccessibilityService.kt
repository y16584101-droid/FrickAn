package com.pickle.dynamicisland.island

import android.accessibilityservice.AccessibilityService
import android.content.BroadcastReceiver
import android.content.ComponentCallbacks
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.res.Configuration
import android.graphics.Point
import android.graphics.Rect
import android.hardware.display.DisplayManager
import android.graphics.PixelFormat
import android.os.BatteryManager
import android.os.Build
import android.provider.Settings
import android.util.Log
import android.view.Display
import android.view.Gravity
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.widget.FrameLayout
import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.unit.dp
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.pickle.dynamicisland.ui.PickleIslandTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Hosts the island as a TYPE_ACCESSIBILITY_OVERLAY window, which is allowed to sit above the status
 * bar and over the punch-hole even when another app is full screen.
 *
 * The window is sized to the pill (+ a small shadow margin) and is resized at most once per state
 * change, *before* the Compose animation starts. Nothing in this class touches the window during an
 * animation, which is what keeps the morph perfectly smooth.
 */
class IslandAccessibilityService : AccessibilityService() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private var windowManager: WindowManager? = null
    private var rootView: IslandRootView? = null
    private var islandOwner: IslandLifecycleOwner? = null
    private var layoutJob: Job? = null
    private var mediaJob: Job? = null
    private var accessJob: Job? = null
    private var resizeJob: Job? = null

    /**
     * Real display metrics. A Service's [Configuration] is never updated by rotation, so the
     * overlay measures the display itself and publishes the result to the Compose island.
     */
    private var measuredWidthPx: Int = 0
    private var measuredHeightPx: Int = 0
    private var measuredLandscape: Boolean = false

    private val displayListener = object : DisplayManager.DisplayListener {
        override fun onDisplayAdded(displayId: Int) = Unit
        override fun onDisplayRemoved(displayId: Int) = Unit
        override fun onDisplayChanged(displayId: Int) {
            if (displayId != Display.DEFAULT_DISPLAY) return
            onDisplayGeometryChanged()
        }
    }

    /**
     * Rotation (and any other configuration change) moves the punch hole and changes the pixel
     * width of the screen, so the overlay window has to be measured against the new display.
     */
    private val configurationCallbacks = object : ComponentCallbacks {
        override fun onConfigurationChanged(newConfig: Configuration) {
            repinToScreen()
            // The display metrics can settle a beat after the callback; pin again afterwards.
            scope.launch {
                delay(120L)
                repinToScreen()
                delay(380L)
                repinToScreen()
            }
        }

        override fun onLowMemory() {}
    }

    private val batteryReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            when (intent?.action) {
                Intent.ACTION_BATTERY_CHANGED -> readBattery(intent)
                Intent.ACTION_POWER_CONNECTED, Intent.ACTION_POWER_DISCONNECTED ->
                    refreshBattery()
            }
        }
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        isRunning = true
        IslandSettingsStore.load(this)
        showIsland()
        registerBatteryReceiver()
        refreshBattery()
        startMediaPolling()
        watchNotificationAccess()
        registerComponentCallbacks(configurationCallbacks)
        refreshScreenMetrics()
        try {
            (getSystemService(Context.DISPLAY_SERVICE) as? DisplayManager)
                ?.registerDisplayListener(displayListener, null)
        } catch (_: Throwable) {
        }

        // One relayout per real geometry change (mode, content, settings, rotation).
        layoutJob = scope.launch {
            combine(
                IslandController.state,
                IslandSettingsStore.settings,
                IslandDisplay.space
            ) { state, settings, _ ->
                state.mode to contentSizeDp(settings, state)
            }
                .distinctUntilChanged()
                .collect { applyWindowGeometry() }
        }
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        val e = event ?: return
        // Not reading screen content: only *which app* is in front, so a clock timer or a
        // navigation card can wait until its own app has been put away.
        if (e.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return
        val pkg = e.packageName?.toString() ?: return
        if (pkg == packageName) return
        IslandController.foreground(pkg)
    }

    override fun onInterrupt() {
    }

    override fun onUnbind(intent: Intent?): Boolean {
        teardown()
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        teardown()
        super.onDestroy()
    }

    private fun teardown() {
        layoutJob?.cancel()
        mediaJob?.cancel()
        accessJob?.cancel()
        resizeJob?.cancel()
        try {
            unregisterComponentCallbacks(configurationCallbacks)
        } catch (_: Throwable) {
        }
        try {
            (getSystemService(Context.DISPLAY_SERVICE) as? DisplayManager)
                ?.unregisterDisplayListener(displayListener)
        } catch (_: Throwable) {
        }
        scope.cancel()
        try {
            unregisterReceiver(batteryReceiver)
        } catch (_: Throwable) {
        }
        val view = rootView
        val wm = windowManager
        if (view != null && wm != null) {
            try {
                wm.removeView(view)
            } catch (_: Throwable) {
            }
        }
        rootView = null
        islandOwner?.destroy()
        islandOwner = null
        isRunning = false
    }

    // ---- overlay -----------------------------------------------------------

    private fun showIsland() {
        if (rootView != null) return
        val wm = getSystemService(Context.WINDOW_SERVICE) as? WindowManager ?: return
        windowManager = wm

        val owner = IslandLifecycleOwner()
        owner.attach()
        islandOwner = owner

        val composeView = ComposeView(this).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setContent {
                val state by IslandController.state.collectAsState()
                val settings by IslandSettingsStore.settings.collectAsState()
                PickleIslandTheme {
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.TopCenter
                    ) {
                        // While the card is open, a tap anywhere else in the window (the shadow
                        // margin around the card, the gap under the pill) closes it — the same
                        // "tap outside to dismiss" the iPhone and Hyper Island have.
                        if (state.mode == IslandMode.EXPANDED || state.mode == IslandMode.ALERT) {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .clickable(
                                        interactionSource = remember { MutableInteractionSource() },
                                        indication = null
                                    ) { IslandController.collapse() }
                            )
                        }
                        DynamicIsland(
                            state = state,
                            settings = settings,
                            modifier = Modifier.padding(top = WINDOW_PAD_DP.dp),
                            onTap = {
                                if (state.mode == IslandMode.ALERT &&
                                    state.alertKind == AlertKind.NOTIFICATION
                                ) {
                                    IslandController.openNotice(this@IslandAccessibilityService)
                                } else {
                                    IslandController.cycle()
                                }
                            },
                            onLongPress = { IslandController.expand() },
                            onExpand = { IslandController.expand() },
                            onCollapse = { IslandController.collapse() },
                            onTogglePlay = {
                                IslandController.togglePlayback(this@IslandAccessibilityService)
                            },
                            onNext = { IslandController.next(this@IslandAccessibilityService) },
                            onPrevious = {
                                IslandController.previous(this@IslandAccessibilityService)
                            },
                            onStopTimer = { IslandController.stopTimer() },
                            onStopRecording = { IslandController.stopRecording() },
                            onOpenNotice = {
                                IslandController.openNotice(this@IslandAccessibilityService)
                            },
                            onDismissNotice = { IslandController.dismissNotice() },
                            onSeek = { position ->
                                IslandController.seekRelative(
                                    this@IslandAccessibilityService,
                                    position - IslandController.state.value.track.positionMs
                                )
                            },
                            onOpenNav = {
                                IslandController.openNavigation(this@IslandAccessibilityService)
                            },
                            onSelectActivity = { activity ->
                                IslandController.focusOn(activity)
                            }
                        )
                    }
                }
            }
        }

        ViewTreeOwnerBinder.bind(composeView, owner, owner, owner)

        val root = IslandRootView(this).apply {
            onConfigChanged = { onDisplayGeometryChanged() }
            onOutsideTouch = {
                val mode = IslandController.state.value.mode
                if (mode == IslandMode.EXPANDED || mode == IslandMode.ALERT) {
                    IslandController.collapse()
                }
            }
            addView(
                composeView,
                FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT,
                    FrameLayout.LayoutParams.MATCH_PARENT
                )
            )
        }
        ViewTreeOwnerBinder.bind(root, owner, owner, owner)

        try {
            wm.addView(root, buildLayoutParams())
            rootView = root
            applyWindowGeometry()
        } catch (t: Throwable) {
            owner.destroy()
            islandOwner = null
            Toast.makeText(
                this,
                "アイランドを表示できませんでした。ユーザー補助サービスを確認してください。",
                Toast.LENGTH_LONG
            ).show()
            stopSelf()
        }
    }

    private fun buildLayoutParams(): WindowManager.LayoutParams {
        val flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
            WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
            WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
            WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH

        val settings = IslandSettingsStore.settings.value
        val (wDp, hDp) = contentSizeDp(settings, IslandController.state.value)
        val params = WindowManager.LayoutParams(
            dpToPx(wDp + WINDOW_PAD_DP * 2f).coerceAtMost(screenWidthPx()),
            dpToPx(hDp + WINDOW_PAD_DP * 2f),
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            flags,
            PixelFormat.TRANSLUCENT
        )
        params.gravity = Gravity.TOP or Gravity.START
        params.x = (screenWidthPx() - params.width) / 2 + dpToPx(settings.offsetX)
        params.y = contentTopPx(settings) - dpToPx(WINDOW_PAD_DP)
        placeOverStatusBar(params)
        return params
    }

    /**
     * Only on API 30+ can we say it outright: do not let the system fit this window inside the
     * status bar, the cutout or any other inset. We already placed it ourselves in
     * [contentTopPx] and the system's own fitting is what made the pill sit at a different height
     * in different modes.
     */
    private fun placeOverStatusBar(params: WindowManager.LayoutParams) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            // 0 types = fit no insets at all (status bar, cutout, navigation) on every side.
            params.fitInsetsTypes = 0
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            params.layoutInDisplayCutoutMode =
                WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        }
    }

    /**
     * The top edge of the island content in screen pixels: just under the status bar, then the
     * user's Y offset. The same number is used for every mode (idle pill, compact pill, charge
     * alert, expanded card), so the island never jumps vertically when it changes state.
     *
     * The window itself starts [WINDOW_PAD_DP] higher, which is the transparent room its shadow
     * is drawn in.
     */
    private fun contentTopPx(settings: IslandSettings): Int =
        statusBarPx() + dpToPx(settings.offsetY)

    /** Height of the status bar, falling back to AOSP's 24dp when the resource is not exposed. */
    private fun statusBarPx(): Int {
        val id = resources.getIdentifier("status_bar_height", "dimen", "android")
        if (id > 0) {
            val px = try {
                resources.getDimensionPixelSize(id)
            } catch (_: Throwable) {
                0
            }
            if (px > 0) return px
        }
        return dpToPx(24f)
    }

    /**
     * Grows the window immediately (before the pill animation starts) and shrinks it only after
     * the pill has settled. That is one relayout per state change, never one per frame.
     */
    private fun applyWindowGeometry() {
        val wm = windowManager ?: return
        val view = rootView ?: return
        val params = view.layoutParams as? WindowManager.LayoutParams ?: return
        val settings = IslandSettingsStore.settings.value
        val (wDp, hDp) = contentSizeDp(settings, IslandController.state.value)
        val targetW = dpToPx(wDp + WINDOW_PAD_DP * 2f).coerceAtMost(screenWidthPx())
        val targetH = dpToPx(hDp + WINDOW_PAD_DP * 2f)
        val targetY = contentTopPx(settings) - dpToPx(WINDOW_PAD_DP)
        Log.i(
            TAG,
            "geometry mode=${IslandController.state.value.mode} statusBar=${statusBarPx()}px " +
                "offsetY=${settings.offsetY}dp contentTopPx=${contentTopPx(settings)} " +
                "window y=$targetY w=$targetW h=$targetH"
        )

        val growing = targetW > params.width || targetH > params.height
        if (growing) {
            resizeJob?.cancel()
            params.width = targetW
            params.height = targetH
        }
        params.x = (screenWidthPx() - params.width) / 2 + dpToPx(settings.offsetX)
        params.y = contentTopPx(settings) - dpToPx(WINDOW_PAD_DP)
        safeUpdate(wm, view, params)

        if (!growing && (targetW < params.width || targetH < params.height)) {
            resizeJob?.cancel()
            resizeJob = scope.launch {
                delay(SHRINK_DELAY_MS)
                shrinkToCurrentState()
            }
        }
    }

    private fun shrinkToCurrentState() {
        val wm = windowManager ?: return
        val view = rootView ?: return
        val params = view.layoutParams as? WindowManager.LayoutParams ?: return
        val settings = IslandSettingsStore.settings.value
        val (wDp, hDp) = contentSizeDp(settings, IslandController.state.value)
        val targetW = dpToPx(wDp + WINDOW_PAD_DP * 2f).coerceAtMost(screenWidthPx())
        val targetH = dpToPx(hDp + WINDOW_PAD_DP * 2f)
        if (params.width == targetW && params.height == targetH) return
        params.width = targetW
        params.height = targetH
        params.x = (screenWidthPx() - params.width) / 2 + dpToPx(settings.offsetX)
        params.y = contentTopPx(settings) - dpToPx(WINDOW_PAD_DP)
        safeUpdate(wm, view, params)
    }

    private fun safeUpdate(
        wm: WindowManager,
        view: IslandRootView,
        params: WindowManager.LayoutParams
    ) {
        try {
            wm.updateViewLayout(view, params)
        } catch (_: Throwable) {
        }
    }

    /**
     * Sizes of the island content itself (without the shadow margin), for the current mode.
     * Expanded / alert use the Xiaomi layout: the pill plus the card that hangs below it.
     */
    private fun contentSizeDp(settings: IslandSettings, state: IslandUiState): Pair<Float, Float> {
        val screenDp = screenWidthDpNow()
        val wide = measuredLandscape
        // Slack on both sides of the pill so the round satellite pill can grow out to the right
        // while the main pill itself stays centred on the punch hole.
        val satellite = IslandGeometry.satelliteZoneDp(state, settings) * 2f
        val w = when (state.mode) {
            IslandMode.COLLAPSED -> settings.idleWidth + satellite
            IslandMode.COMPACT -> minOf(settings.compactWidth, screenDp - 12f) + satellite
            IslandMode.EXPANDED, IslandMode.ALERT ->
                maxOf(
                    IslandGeometry.cardWidthDp(screenDp, settings, wide).coerceAtMost(screenDp),
                    settings.idleWidth + satellite
                )
        }
        val h = when (state.mode) {
            IslandMode.COLLAPSED, IslandMode.COMPACT -> settings.pillHeight
            IslandMode.EXPANDED, IslandMode.ALERT ->
                settings.pillHeight + IslandGeometry.GAP_DP +
                    IslandGeometry.cardHeightDp(state, wide) + settings.cardExtraHeight
        }
        return w to h
    }

    /**
     * Re-centres the window on the (possibly rotated) screen: horizontally on the punch hole,
     * vertically at the same distance from the top edge as before. Never moves sideways.
     */
    private fun repinToScreen() {
        val wm = windowManager ?: return
        val view = rootView ?: return
        val params = view.layoutParams as? WindowManager.LayoutParams ?: return
        val settings = IslandSettingsStore.settings.value
        val (wDp, hDp) = contentSizeDp(settings, IslandController.state.value)
        val targetW = dpToPx(wDp + WINDOW_PAD_DP * 2f).coerceAtMost(screenWidthPx())
        val targetH = dpToPx(hDp + WINDOW_PAD_DP * 2f)
        params.width = targetW
        params.height = targetH
        params.x = (screenWidthPx() - params.width) / 2 + dpToPx(settings.offsetX)
        params.y = contentTopPx(settings) - dpToPx(WINDOW_PAD_DP)
        safeUpdate(wm, view, params)
    }

    private fun screenWidthPx(): Int =
        if (measuredWidthPx > 0) measuredWidthPx else resources.displayMetrics.widthPixels

    private fun screenWidthDpNow(): Float {
        val width = screenWidthPx()
        return (width / resources.displayMetrics.density).coerceAtLeast(200f)
    }

    private fun screenHeightDpNow(): Float {
        val height = if (measuredHeightPx > 0) measuredHeightPx else resources.displayMetrics.heightPixels
        return (height / resources.displayMetrics.density).coerceAtLeast(200f)
    }

    /** Measures the real display (WindowMetrics on API 30+) and tells the island about it. */
    private fun refreshScreenMetrics() {
        val wm = windowManager ?: (getSystemService(Context.WINDOW_SERVICE) as? WindowManager)
        var width = 0
        var height = 0
        try {
            if (wm != null) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    val bounds: Rect = wm.currentWindowMetrics.bounds
                    width = bounds.width()
                    height = bounds.height()
                } else {
                    val point = Point()
                    @Suppress("DEPRECATION")
                    wm.defaultDisplay.getRealSize(point)
                    width = point.x
                    height = point.y
                }
            }
        } catch (_: Throwable) {
        }
        if (width <= 0 || height <= 0) {
            width = resources.displayMetrics.widthPixels
            height = resources.displayMetrics.heightPixels
        }
        measuredWidthPx = width
        measuredHeightPx = height
        measuredLandscape = width > height
        IslandDisplay.set(
            isLandscape = measuredLandscape,
            screenWidthDp = screenWidthDpNow(),
            screenHeightDp = screenHeightDpNow()
        )
    }

    /** Rotation: re-measure, re-pin, and let the Compose island re-lay itself out. */
    private fun onDisplayGeometryChanged() {
        refreshScreenMetrics()
        repinToScreen()
        // The metrics can settle a beat after the callback; pin again afterwards.
        scope.launch {
            delay(120L)
            refreshScreenMetrics()
            repinToScreen()
            delay(380L)
            refreshScreenMetrics()
            repinToScreen()
        }
    }

    private fun dpToPx(value: Float): Int = (value * resources.displayMetrics.density).toInt()

    // ---- real system events -------------------------------------------------

    private fun startMediaPolling() {
        if (mediaJob != null) return
        mediaJob = scope.launch {
            while (isActive) {
                delay(1000L)
                if (IslandController.state.value.notificationAccess) {
                    try {
                        IslandController.syncMedia(this@IslandAccessibilityService)
                    } catch (_: Throwable) {
                    }
                }
            }
        }
    }

    /** Notification access can be revoked or granted while the service runs, so keep checking. */
    private fun watchNotificationAccess() {
        if (accessJob != null) return
        accessJob = scope.launch {
            while (isActive) {
                val granted = try {
                    NotificationManagerCompat.getEnabledListenerPackages(this@IslandAccessibilityService)
                        .contains(packageName)
                } catch (_: Throwable) {
                    false
                }
                if (granted != IslandController.state.value.notificationAccess) {
                    IslandController.onNotificationAccess(granted)
                }
                delay(5000L)
            }
        }
    }

    private fun readBattery(intent: Intent) {
        val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
        val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, -1)
        val percent = if (level >= 0 && scale > 0) level * 100 / scale else -1
        val status = intent.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
        val charging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
            status == BatteryManager.BATTERY_STATUS_FULL
        if (percent >= 0) {
            IslandController.battery(percent, charging)
        }
    }

    private fun refreshBattery() {
        try {
            val intent = registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
            if (intent != null) readBattery(intent)
        } catch (_: Throwable) {
        }
    }

    private fun registerBatteryReceiver() {
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_BATTERY_CHANGED)
            addAction(Intent.ACTION_POWER_CONNECTED)
            addAction(Intent.ACTION_POWER_DISCONNECTED)
        }
        try {
            ContextCompat.registerReceiver(
                this,
                batteryReceiver,
                filter,
                ContextCompat.RECEIVER_NOT_EXPORTED
            )
        } catch (_: Throwable) {
        }
    }

    companion object {
        private const val TAG = "PickleIsland"

        /** Shadow / drag / squish room around the pill inside the overlay window. */
        const val WINDOW_PAD_DP = 20f

        /** Time the pill needs to finish shrinking before the window may follow it. */
        private const val SHRINK_DELAY_MS = 560L

        @Volatile
        var isRunning: Boolean = false

        /** True when the user has switched the accessibility service on in system settings. */
        fun isEnabled(context: Context): Boolean {
            val expected = ComponentName(context, IslandAccessibilityService::class.java)
            val enabled = try {
                Settings.Secure.getString(
                    context.contentResolver,
                    Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
                )
            } catch (_: Throwable) {
                null
            } ?: return false
            return enabled.split(':').any { entry ->
                entry.equals(expected.flattenToString(), ignoreCase = true) ||
                    entry.equals(expected.flattenToShortString(), ignoreCase = true)
            }
        }

        fun openSettings(context: Context) {
            try {
                context.startActivity(
                    Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
            } catch (_: Throwable) {
            }
        }
    }
}
