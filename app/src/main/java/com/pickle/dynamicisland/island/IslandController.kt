package com.pickle.dynamicisland.island

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.Locale

/**
 * Single source of truth for the island. The overlay service and the in-app preview both collect
 * [state], so every real system event and every test button animates in both places at once.
 */
object IslandController {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private val _state = MutableStateFlow(IslandUiState())
    val state: StateFlow<IslandUiState> = _state.asStateFlow()

    private var alertJob: Job? = null
    private var timerJob: Job? = null
    private var recordJob: Job? = null
    private var mediaLostJob: Job? = null

    private var lastMediaKey: String = ""

    /**
     * The charging state from the previous battery reading, or `null` until the first one. The 5s
     * charge alert belongs to the *edge* (unplugged -> plugged) only: a phone that is charging
     * keeps broadcasting ACTION_BATTERY_CHANGED (level, temperature, and so on), and comparing
     * against that stored reading instead of the fresh state means those repeats can never post the
     * alert again.
     */
    private var lastChargingReading: Boolean? = null

    /** When the current charge alert was posted, so a flapping reading cannot restart it. */
    private var lastChargeCardAt: Long = 0L

    /** Same, for the "cable removed" card, which is allowed far sooner after a charge card. */
    private var lastUnplugCardAt: Long = 0L

    /**
     * Ongoing notifications from clock / navigation apps are held here until their own app leaves
     * the foreground. "Start a timer, close the app, and only then it shows up on the island."
     */
    private var heldClock: ClockTimer? = null
    private var heldNav: NavInfo? = null

    /** Package currently in front of the user, reported by the accessibility service. */
    private var foregroundPackage: String? = null

    init {
        // Keeps the recency order (newest first) and the user's pick honest, whatever changed.
        scope.launch {
            _state.collect { syncActivities(it) }
        }
    }

    private fun syncActivities(current: IslandUiState) {
        val live = current.liveActivities
        val fresh = live.filter { it !in current.activityOrder }
        val order = fresh + current.activityOrder.filter { it in live }
        val selected = current.selected?.takeIf { it in live }
        if (order != current.activityOrder || selected != current.selected) {
            _state.update { it.copy(activityOrder = order, selected = selected) }
        }
    }

    // ---- state transitions -------------------------------------------------

    /** The shape to spring back to when nothing special is happening. */
    private fun restingMode(): IslandMode =
        if (_state.value.track.playing || _state.value.hasTimer || _state.value.isRecording) {
            IslandMode.COMPACT
        } else {
            IslandMode.COLLAPSED
        }

    private fun oneOf(track: Boolean, timer: Boolean, recording: Boolean): IslandMode =
        if (track || timer || recording) IslandMode.COMPACT else IslandMode.COLLAPSED

    fun cycle() {
        when (_state.value.mode) {
            IslandMode.COLLAPSED -> expand()
            IslandMode.COMPACT -> expand()
            IslandMode.EXPANDED -> collapse()
            IslandMode.ALERT -> compact()
        }
    }

    fun expand() {
        alertJob?.cancel()
        _state.update { it.copy(mode = IslandMode.EXPANDED, alertKind = AlertKind.NONE) }
    }

    fun compact() {
        alertJob?.cancel()
        _state.update { it.copy(mode = IslandMode.COMPACT, alertKind = AlertKind.NONE) }
    }

    fun collapse() {
        alertJob?.cancel()
        _state.update { current ->
            current.copy(
                mode = if (current.hasLiveActivity) IslandMode.COMPACT else IslandMode.COLLAPSED,
                alertKind = AlertKind.NONE
            )
        }
    }

    /** The user tapped the round satellite pill (or a chip): that activity takes the main pill. */
    fun focusOn(activity: IslandActivity) {
        if (activity !in _state.value.liveActivities) return
        _state.update { it.copy(selected = activity) }
    }

    fun reset() {
        alertJob?.cancel()
        timerJob?.cancel()
        recordJob?.cancel()
        mediaLostJob?.cancel()
        lastMediaKey = ""
        heldClock = null
        heldNav = null
        _state.value = IslandUiState(
            batteryPercent = _state.value.batteryPercent,
            charging = _state.value.charging,
            notificationAccess = _state.value.notificationAccess
        )
    }

    /**
     * Pops the island into [IslandMode.ALERT] with a neon glow, then springs back.
     */
    fun postAlert(
        kind: AlertKind,
        title: String,
        text: String,
        durationMillis: Long = 2800L,
        returnTo: IslandMode? = null
    ) {
        alertJob?.cancel()
        _state.update {
            it.copy(mode = IslandMode.ALERT, alertKind = kind, alertTitle = title, alertText = text)
        }
        Log.i(TAG, "alert start kind=$kind duration=$durationMillis returnTo=$returnTo")
        alertJob = scope.launch {
            delay(durationMillis)
            _state.update { current ->
                if (current.mode == IslandMode.ALERT && current.alertKind == kind) {
                    Log.i(TAG, "alert end kind=$kind -> ${returnTo ?: restingMode()}")
                    current.copy(mode = returnTo ?: restingMode(), alertKind = AlertKind.NONE)
                } else {
                    Log.i(TAG, "alert end kind=$kind skipped (mode=${current.mode})")
                    current
                }
            }
        }
    }

    // ---- battery / charging ------------------------------------------------

    fun battery(percent: Int, charging: Boolean) {
        val previous = lastChargingReading
        lastChargingReading = charging
        val now = System.currentTimeMillis()
        val startedCharging = previous == false && charging
        _state.update {
            it.copy(
                batteryPercent = percent,
                charging = charging,
                chargePluggedAt = if (startedCharging || (charging && previous == null)) now
                else it.chargePluggedAt
            )
        }
        // The very first reading after the service starts only tells us where we are; the phone
        // may well have been on the cable for hours, and that is not a reason to pop up a card.
        if (previous == null) return
        Log.i(
            TAG,
            "battery percent=$percent charging=$charging previous=$previous mode=${_state.value.mode}"
        )
        when {
            startedCharging && now - lastChargeCardAt >= CHARGE_CARD_MIN_INTERVAL_MS -> {
                lastChargeCardAt = now
                postAlert(
                    AlertKind.CHARGING,
                    "$percent% 充電中",
                    "Pickle Charge 45W ・ すばやく充電しています",
                    5000L,
                    if (_state.value.track.playing) IslandMode.COMPACT else IslandMode.COLLAPSED
                )
            }
            previous == true && !charging &&
                now - lastUnplugCardAt >= UNPLUG_CARD_MIN_INTERVAL_MS &&
                now - lastChargeCardAt >= UNPLUG_CARD_QUIET_AFTER_CHARGE_MS -> {
                lastUnplugCardAt = now
                postAlert(
                    AlertKind.CHARGING,
                    "ケーブルを外しました",
                    "$percent% ・ バッテリー駆動",
                    2200L,
                    restingMode()
                )
            }
        }
    }

    fun simulateCharging() {
        _state.update { it.copy(batteryPercent = 87, charging = true) }
        postAlert(AlertKind.CHARGING, "87% 充電中", "Pickle Charge 45W ・ すばやく充電しています", 5000L)
    }

    // ---- notifications -----------------------------------------------------

    fun notification(
        appName: String,
        title: String,
        text: String,
        icon: Bitmap? = null,
        key: String = "",
        packageName: String = "",
        contentIntent: PendingIntent? = null
    ) {
        val notice = IslandNotice(
            appName = appName,
            title = title,
            text = text,
            icon = icon,
            key = key,
            packageName = packageName,
            contentIntent = contentIntent
        )
        _state.update { it.copy(notice = notice) }
        val headline = title.ifBlank { appName }
        val detail = if (text.isBlank()) appName else "$appName ・ $text"
        postAlert(AlertKind.NOTIFICATION, headline, detail, 3000L, null)
    }

    fun simulateNotification() {
        notification(
            appName = "Gmail",
            title = "新しいメッセージ",
            text = "いつきさん、週末の予定を確認してください"
        )
    }

    /** Opens the notification the card is currently showing, on top of whatever app is open. */
    fun openNotice(context: Context) {
        val notice = _state.value.notice ?: return
        val intent = notice.contentIntent
        if (intent != null) {
            try {
                intent.send()
                return
            } catch (_: PendingIntent.CanceledException) {
                return
            } catch (_: Throwable) {
                // Fall through to the plain app launch below.
            }
        }
        launchPackage(context, notice.packageName)
    }

    fun dismissNotice() {
        _state.update { it.copy(notice = null) }
        if (_state.value.mode == IslandMode.EXPANDED) collapse()
    }

    fun simulateCall() {
        postAlert(AlertKind.CALL, "着信", "コルタナ・ソリューション", 4200L)
    }

    // ---- clock timers from real clock apps ---------------------------------

    /**
     * A clock app's ongoing timer notification arrived. It is kept on hold while that app is in
     * front, and shown the moment the user leaves it.
     */
    fun clockTimer(timer: ClockTimer) {
        heldClock = timer
        publishHeld()
    }

    fun clearClockTimer(packageName: String) {
        if (heldClock?.packageName != packageName) return
        heldClock = null
        publishHeld()
    }

    /** Tapping the timer card's stop button fires the clock app's own action when we have it. */
    fun stopAppTimer() {
        val stop = _state.value.timerStopIntent
        if (stop != null) {
            try {
                stop.send()
            } catch (_: Throwable) {
            }
        }
        heldClock = null
        clearTimerState()
    }

    // ---- navigation --------------------------------------------------------

    /** A navigation notification arrived; held until the map app is closed, like clock timers. */
    fun navigation(nav: NavInfo) {
        heldNav = nav
        publishHeld()
    }

    fun clearNavigation(packageName: String) {
        if (heldNav?.packageName != packageName) return
        heldNav = null
        publishHeld()
    }

    fun dismissNav() {
        heldNav = null
        publishHeld()
    }

    fun openNavigation(context: Context) {
        val nav = _state.value.navigation ?: return
        val intent = nav.contentIntent
        if (intent != null) {
            try {
                intent.send()
                return
            } catch (_: PendingIntent.CanceledException) {
                return
            } catch (_: Throwable) {
            }
        }
        launchPackage(context, nav.packageName)
    }

    /** Called by the accessibility service with the package the user is looking at. */
    fun foreground(packageName: String) {
        if (packageName == foregroundPackage) return
        foregroundPackage = packageName
        publishHeld()
    }

    private fun publishHeld() {
        val clock = heldClock?.takeIf { it.packageName != foregroundPackage }
        val nav = heldNav?.takeIf { it.packageName != foregroundPackage }
        _state.update { current ->
            var next = current
            if (clock != null) {
                next = next.copy(
                    timerEndMillis = clock.endMillis,
                    timerTotalSeconds = clock.totalSeconds,
                    timerLabel = clock.label,
                    timerAppName = clock.appName,
                    timerPaused = clock.paused,
                    timerPausedSeconds = clock.pausedSeconds,
                    timerStopIntent = clock.stopIntent,
                    mode = if (next.mode == IslandMode.COLLAPSED) IslandMode.COMPACT else next.mode
                )
            } else if (next.timerAppName.isNotBlank()) {
                next = next.copy(
                    timerEndMillis = 0L,
                    timerTotalSeconds = 0,
                    timerLabel = "",
                    timerAppName = "",
                    timerPaused = false,
                    timerPausedSeconds = 0,
                    timerStopIntent = null
                )
            }
            if (next.navigation != nav) {
                next = next.copy(navigation = nav)
            }
            if (next.mode == IslandMode.COMPACT && !next.hasLiveActivity) {
                next = next.copy(mode = IslandMode.COLLAPSED)
            }
            next
        }
    }

    fun simulateClockTimer(totalSeconds: Int = 4 * 60 + 55) {
        val now = System.currentTimeMillis()
        foregroundPackage = null
        heldClock = ClockTimer(
            appName = "時計",
            label = "タイマー",
            endMillis = now + totalSeconds * 1000L,
            totalSeconds = totalSeconds,
            packageName = "com.sec.android.app.clockpackage",
            key = "demo-clock"
        )
        publishHeld()
    }

    fun simulateNavigation() {
        foregroundPackage = null
        heldNav = NavInfo(
            appName = "マップ",
            instruction = "300m先 右折",
            detail = "国道206号 を道なりに進む",
            distance = "300m",
            eta = "12:34",
            packageName = "com.google.android.apps.maps",
            key = "demo-nav"
        )
        publishHeld()
    }

    // ---- media -------------------------------------------------------------

    fun startDemoMusic() {
        mediaLostJob?.cancel()
        lastMediaKey = ""
        _state.update {
            it.copy(
                track = TrackInfo(
                    title = "Midnight City Lights",
                    artist = "Pickle Sound",
                    playing = true,
                    isDemo = true,
                    durationMs = 214_000L,
                    positionMs = 0L
                ),
                mode = if (it.mode == IslandMode.EXPANDED) IslandMode.EXPANDED else IslandMode.COMPACT
            )
        }
        scope.launch {
            while (_state.value.track.isDemo && _state.value.track.playing) {
                delay(1000L)
                _state.update { current ->
                    if (!current.track.isDemo || !current.track.playing) {
                        current
                    } else {
                        val next = (current.track.positionMs + 1000L)
                        current.copy(
                            track = current.track.copy(
                                positionMs = if (current.track.durationMs > 0L) {
                                    next % current.track.durationMs
                                } else {
                                    next
                                }
                            )
                        )
                    }
                }
            }
        }
    }

    fun togglePlayback(context: Context) {
        if (_state.value.track.isDemo) {
            _state.update { it.copy(track = it.track.copy(playing = !it.track.playing)) }
            return
        }
        val playing = !_state.value.track.playing
        MediaBridge.playPause(context, playing)
        _state.update { it.copy(track = it.track.copy(playing = playing)) }
    }

    fun next(context: Context) {
        if (!_state.value.track.isDemo) MediaBridge.skipNext(context)
        _state.update { it.copy(track = it.track.copy(playing = true, positionMs = 0L)) }
    }

    fun previous(context: Context) {
        if (!_state.value.track.isDemo) MediaBridge.skipPrevious(context)
        _state.update { it.copy(track = it.track.copy(playing = true, positionMs = 0L)) }
    }

    fun seekRelative(context: Context, deltaMs: Long) {
        val track = _state.value.track
        if (track.isDemo) {
            val next = (track.positionMs + deltaMs).coerceIn(0L, track.durationMs.coerceAtLeast(0L))
            _state.update { it.copy(track = it.track.copy(positionMs = next)) }
        } else {
            val next = (MediaBridge.positionMs(context) + deltaMs).coerceAtLeast(0L)
            MediaBridge.seekTo(context, next)
            _state.update { it.copy(track = it.track.copy(positionMs = next)) }
        }
    }

    /** Called by the overlay service poll. Real playback always wins over the demo track. */
    fun syncMedia(context: Context) {
        if (!_state.value.notificationAccess) return
        val snapshot = MediaBridge.snapshot(context)
        if (snapshot == null) {
            onMediaLost()
            return
        }
        val key = "${snapshot.packageName}|${snapshot.title}|${snapshot.artist}"
        val changed = key != lastMediaKey
        lastMediaKey = key
        mediaLostJob?.cancel()
        mediaLostJob = null

        _state.update { current ->
            val merged = if (changed) {
                snapshot
            } else {
                // Keep the artwork bitmap we already loaded, refresh the position.
                current.track.copy(
                    playing = snapshot.playing,
                    positionMs = snapshot.positionMs,
                    durationMs = if (snapshot.durationMs > 0L) snapshot.durationMs else current.track.durationMs,
                    art = current.track.art ?: snapshot.art
                )
            }
            val needsCompact = snapshot.playing && current.mode == IslandMode.COLLAPSED
            current.copy(
                track = merged,
                mode = if (needsCompact) IslandMode.COMPACT else current.mode
            )
        }
    }

    private fun onMediaLost() {
        val track = _state.value.track
        if (!track.hasTrack || track.isDemo) return
        if (mediaLostJob != null) return
        mediaLostJob = scope.launch {
            delay(4000L)
            lastMediaKey = ""
            _state.update { current ->
                current.copy(
                    track = TrackInfo(),
                    mode = if (current.mode == IslandMode.COMPACT) restingMode() else current.mode
                )
            }
            mediaLostJob = null
        }
    }

    // ---- timer -------------------------------------------------------------

    fun startTimer(seconds: Int, label: String = "") {
        timerJob?.cancel()
        alertJob?.cancel()
        heldClock = null
        val total = seconds.coerceAtLeast(1)
        val endAt = System.currentTimeMillis() + total * 1000L
        _state.update {
            it.copy(
                timerEndMillis = endAt,
                timerTotalSeconds = total,
                timerLabel = label,
                timerAppName = "",
                timerPaused = false,
                timerPausedSeconds = 0,
                timerStopIntent = null,
                mode = if (it.mode == IslandMode.EXPANDED) IslandMode.EXPANDED else IslandMode.COMPACT,
                alertKind = AlertKind.NONE
            )
        }
        timerJob = scope.launch {
            while (System.currentTimeMillis() < endAt) {
                delay(200L)
            }
            if (_state.value.timerEndMillis == endAt) {
                clearTimerState()
                postAlert(
                    AlertKind.TIMER,
                    "タイマー終了",
                    "${formatDuration(total)} が経過しました",
                    4500L,
                    IslandMode.EXPANDED
                )
            }
        }
    }

    fun stopTimer() {
        val stop = _state.value.timerStopIntent
        timerJob?.cancel()
        if (stop != null) {
            try {
                stop.send()
            } catch (_: Throwable) {
            }
        }
        heldClock = null
        clearTimerState()
    }

    private fun clearTimerState() {
        _state.update { current ->
            val cleared = current.copy(
                timerEndMillis = 0L,
                timerTotalSeconds = 0,
                timerLabel = "",
                timerAppName = "",
                timerPaused = false,
                timerPausedSeconds = 0,
                timerStopIntent = null
            )
            cleared.copy(
                mode = when (cleared.mode) {
                    IslandMode.EXPANDED -> IslandMode.EXPANDED
                    else -> oneOf(cleared.track.playing, cleared.hasTimer, cleared.isRecording)
                }
            )
        }
    }

    // ---- recording live activity ------------------------------------------

    fun startRecordingDemo() {
        if (_state.value.isRecording) {
            stopRecording()
            return
        }
        recordJob?.cancel()
        alertJob?.cancel()
        _state.update {
            it.copy(
                recordingStartMillis = System.currentTimeMillis(),
                mode = IslandMode.COMPACT,
                alertKind = AlertKind.NONE
            )
        }
        postAlert(AlertKind.RECORDING, "録音を開始", "アイランドに波形を表示します", 2200L, IslandMode.COMPACT)
        recordJob = scope.launch {
            // Auto-stop after 10 minutes so the pill never stays red forever by accident.
            while (_state.value.isRecording) {
                delay(1000L)
                if (_state.value.recordingSeconds() >= 600) {
                    stopRecording()
                }
            }
        }
    }

    fun stopRecording() {
        recordJob?.cancel()
        _state.update {
            it.copy(
                recordingStartMillis = 0L,
                mode = if (it.mode == IslandMode.EXPANDED) IslandMode.EXPANDED else restingMode()
            )
        }
    }

    fun onNotificationAccess(granted: Boolean) {
        _state.update { it.copy(notificationAccess = granted) }
    }

    // ---- helpers -----------------------------------------------------------

    private fun launchPackage(context: Context, packageName: String) {
        if (packageName.isBlank()) return
        try {
            val launch = context.packageManager
                .getLaunchIntentForPackage(packageName)
                ?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            if (launch != null) context.startActivity(launch)
        } catch (_: Throwable) {
        }
    }

    fun formatDuration(totalSeconds: Int): String {
        val safe = totalSeconds.coerceAtLeast(0)
        val hours = safe / 3600
        val minutes = (safe % 3600) / 60
        val seconds = safe % 60
        return if (hours > 0) {
            String.format(Locale.US, "%d:%02d:%02d", hours, minutes, seconds)
        } else {
            String.format(Locale.US, "%d:%02d", minutes, seconds)
        }
    }

    /**
     * While a charge alert is up, a reading that flips charging on and off again (the battery
     * service does this for a moment when the cable goes in) must not restart its 5 seconds.
     *
     * The guard is deliberately much longer than the 5s card: a phone on a cable sends battery
     * broadcasts all the time, and some of them report the status a beat late, so "charging" can
     * flicker. With a 30s floor between charge cards, flicker can never keep the card on screen —
     * the card opens once when the cable goes in, closes after its 5 seconds, and stays closed.
     */
    private const val CHARGE_CARD_MIN_INTERVAL_MS = 30000L

    /** The unplug card may follow a charge card quickly (plug in, pull out) but not instantly. */
    private const val UNPLUG_CARD_MIN_INTERVAL_MS = 4000L
    private const val UNPLUG_CARD_QUIET_AFTER_CHARGE_MS = 6000L

    private const val TAG = "PickleIsland"
}
