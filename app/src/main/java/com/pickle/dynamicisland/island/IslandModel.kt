package com.pickle.dynamicisland.island

import android.app.PendingIntent
import android.graphics.Bitmap
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** The visual states of the island. */
enum class IslandMode {
    /** A tiny pill that hugs the punch-hole, with ジギング sitting beside it. */
    COLLAPSED,

    /** A wider pill with artwork, waveform, timer and battery. */
    COMPACT,

    /** The full card: media controls, notification detail, timer, recording, navigation. */
    EXPANDED,

    /** A pop-up card used for charging, notifications, calls and timers. */
    ALERT
}

enum class AlertKind {
    NONE,
    CHARGING,
    NOTIFICATION,
    CALL,
    TIMER,
    MEDIA,
    RECORDING
}

/**
 * Everything that can share the island at the same time. The newest one owns the main pill, the
 * previous one moves to the round satellite pill on its right (Xiaomi Hyper Island).
 */
enum class IslandActivity {
    MEDIA,
    NAV,
    NOTICE,
    TIMER,
    RECORDING,
    CHARGE
}

/** One band of the Xiaomi-style drop-down card. */
enum class CardSection {
    MEDIA,
    NAV,
    NAV_EXTRA,
    NOTICE,
    TIMER,
    TIMER_EXTRA,
    RECORDING,
    RECORDING_EXTRA,
    IDLE,
    CHARGE,
    ALERT
}

/**
 * The screen the overlay lives on, measured from the real display.
 *
 * `AccessibilityService` never receives a configuration change, so this cannot come from
 * `resources.configuration` — the service measures the display itself and publishes it here.
 */
data class IslandSpace(
    val known: Boolean = false,
    val isLandscape: Boolean = false,
    val screenWidthDp: Float = 360f,
    val screenHeightDp: Float = 780f
)

/** Single place the overlay's measured screen is published to, so the UI can follow rotation. */
object IslandDisplay {
    private val _space = MutableStateFlow(IslandSpace())
    val space: StateFlow<IslandSpace> = _space.asStateFlow()

    fun set(isLandscape: Boolean, screenWidthDp: Float, screenHeightDp: Float) {
        val next = IslandSpace(true, isLandscape, screenWidthDp, screenHeightDp)
        if (_space.value != next) _space.value = next
    }
}

/**
 * Geometry of the Xiaomi Hyper Island layout. Both the overlay window (which has to be enlarged
 * *before* the animation starts) and the Compose island read their sizes from here, so the two can
 * never disagree.
 */
object IslandGeometry {

    /** Air between the pill and the card, like the reference clip. */
    const val GAP_DP = 6f

    /** Air between the main pill and the round satellite pill. */
    const val SATELLITE_GAP_DP = 7f

    /** Left/right margin of the card on the screen. */
    const val SIDE_MARGIN_DP = 12f

    /** Corner radius of the drop-down card. */
    const val CARD_CORNER_DP = 28f

    /**
     * Landscape always uses the full width (screen − 24dp) for the drop-down card; portrait keeps
     * the user's width setting as its ceiling.
     */
    fun cardWidthDp(screenWidthDp: Float, settings: IslandSettings, wide: Boolean): Float {
        val maxWidth = screenWidthDp - SIDE_MARGIN_DP * 2f
        return (if (wide) maxWidth else minOf(settings.expandedWidth, maxWidth))
            .coerceAtLeast(220f)
    }

    /** Room the round satellite pill needs to the right of the main pill (0 when there is none). */
    fun satelliteZoneDp(state: IslandUiState, settings: IslandSettings): Float =
        if (state.secondaryActivity != null) SATELLITE_GAP_DP + settings.pillHeight else 0f

    /** Which bands the card shows, in order, for the current state. */
    fun sections(state: IslandUiState): List<CardSection> {
        if (state.mode == IslandMode.ALERT) {
            return listOf(
                if (state.alertKind == AlertKind.CHARGING) CardSection.CHARGE else CardSection.ALERT
            )
        }
        val focus = state.focusActivity
        val primary = when (focus) {
            IslandActivity.MEDIA -> CardSection.MEDIA
            IslandActivity.NAV -> CardSection.NAV
            IslandActivity.NOTICE -> CardSection.NOTICE
            IslandActivity.TIMER -> CardSection.TIMER
            IslandActivity.RECORDING -> CardSection.RECORDING
            IslandActivity.CHARGE -> CardSection.CHARGE
            // Nothing live but a notification still sitting there: its card is what to open.
            null -> if (state.notice != null) CardSection.NOTICE else CardSection.IDLE
        }
        val list = mutableListOf(primary)
        // The activity the small pill keeps on top is already visible, so it does not repeat as a
        // band. A third activity still gets its own band underneath, at most two of them.
        val pill = state.secondaryActivity
        state.liveActivities
            .filter { it != focus && it != pill }
            .take(2)
            .forEach { activity ->
                when (activity) {
                    IslandActivity.TIMER -> list.add(CardSection.TIMER_EXTRA)
                    IslandActivity.RECORDING -> list.add(CardSection.RECORDING_EXTRA)
                    IslandActivity.NAV -> list.add(CardSection.NAV_EXTRA)
                    else -> {}
                }
            }
        return list
    }

    /** Landscape cards are lower and wider, so the same content fits in a shallower band. */
    fun heightOf(section: CardSection, wide: Boolean = false): Float = when (section) {
        CardSection.MEDIA -> if (wide) 112f else 132f
        CardSection.NAV -> if (wide) 108f else 124f
        CardSection.NAV_EXTRA -> if (wide) 72f else 78f
        CardSection.NOTICE -> if (wide) 82f else 96f
        CardSection.TIMER -> if (wide) 82f else 96f
        CardSection.TIMER_EXTRA -> if (wide) 52f else 58f
        CardSection.RECORDING -> if (wide) 82f else 96f
        CardSection.RECORDING_EXTRA -> if (wide) 52f else 58f
        CardSection.IDLE -> if (wide) 96f else 112f
        CardSection.CHARGE -> if (wide) 104f else 118f
        CardSection.ALERT -> if (wide) 78f else 86f
    }

    fun cardHeightDp(state: IslandUiState, wide: Boolean = false): Float =
        sections(state).fold(0f) { total, section -> total + heightOf(section, wide) }
}

/** What is currently playing on any media session (or the built-in demo track). */
data class TrackInfo(
    val title: String = "",
    val artist: String = "",
    val playing: Boolean = false,
    val isDemo: Boolean = false,
    val packageName: String = "",
    val art: Bitmap? = null,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L
) {
    val hasTrack: Boolean
        get() = title.isNotBlank()
}

/** A real posted notification, kept so the card can be reopened later. */
data class IslandNotice(
    val appName: String = "",
    val title: String = "",
    val text: String = "",
    val icon: Bitmap? = null,
    val accentArgb: Int? = null,
    val key: String = "",
    val packageName: String = "",
    val contentIntent: PendingIntent? = null
)

/** A live turn-by-turn navigation notification (Google Maps, Yahoo! カーナビ, …). */
data class NavInfo(
    val appName: String = "",
    val instruction: String = "",
    val detail: String = "",
    val distance: String = "",
    val eta: String = "",
    val icon: Bitmap? = null,
    val packageName: String = "",
    val key: String = "",
    val contentIntent: PendingIntent? = null
) {
    val hasNav: Boolean
        get() = instruction.isNotBlank() || detail.isNotBlank()
}

/** A countdown owned by a clock app (Samsung 時計, Google 時計, …). */
data class ClockTimer(
    val appName: String = "",
    val label: String = "",
    val endMillis: Long = 0L,
    val totalSeconds: Int = 0,
    val paused: Boolean = false,
    val pausedSeconds: Int = 0,
    val packageName: String = "",
    val key: String = "",
    val stopIntent: PendingIntent? = null
)

data class IslandUiState(
    val mode: IslandMode = IslandMode.COLLAPSED,
    val alertKind: AlertKind = AlertKind.NONE,
    val alertTitle: String = "",
    val alertText: String = "",
    val batteryPercent: Int = -1,
    val charging: Boolean = false,
    val chargePluggedAt: Long = 0L,
    val track: TrackInfo = TrackInfo(),
    val notice: IslandNotice? = null,
    val navigation: NavInfo? = null,
    val timerEndMillis: Long = 0L,
    val timerTotalSeconds: Int = 0,
    val timerLabel: String = "",
    /** Non-blank when the timer belongs to a clock app instead of the island itself. */
    val timerAppName: String = "",
    val timerPaused: Boolean = false,
    val timerPausedSeconds: Int = 0,
    val timerStopIntent: PendingIntent? = null,
    val recordingStartMillis: Long = 0L,
    val notificationAccess: Boolean = false,
    /** Live activities, most recently started first. Maintained by [IslandController]. */
    val activityOrder: List<IslandActivity> = emptyList(),
    /** The activity the user picked last: the main pill (and the first card band) shows it. */
    val selected: IslandActivity? = null
) {
    val hasTimer: Boolean
        get() = timerEndMillis > 0L

    val isRecording: Boolean
        get() = recordingStartMillis > 0L

    /** True when the pill should sit in the wide "live activity" shape. */
    val hasLiveActivity: Boolean
        get() = track.playing || hasTimer || isRecording || charging || notice != null

    /**
     * Everything that is live right now, in the card's default priority.
     *
     * A notification is only an activity while it is the one on show — otherwise a notice the user
     * never dismissed would keep stealing the main pill from the music that is still playing.
     */
    val liveActivities: List<IslandActivity>
        get() = buildList {
            if (track.hasTrack) add(IslandActivity.MEDIA)
            if (navigation?.hasNav == true) add(IslandActivity.NAV)
            if (notice != null && mode == IslandMode.ALERT && alertKind == AlertKind.NOTIFICATION) {
                add(IslandActivity.NOTICE)
            }
            if (hasTimer) add(IslandActivity.TIMER)
            if (isRecording) add(IslandActivity.RECORDING)
            if (charging) add(IslandActivity.CHARGE)
        }

    /** The activity in charge of the main pill: what the user picked, else the newest one. */
    val focusActivity: IslandActivity?
        get() {
            val live = liveActivities
            if (live.isEmpty()) return null
            val chosen = selected
            if (chosen != null && chosen in live) return chosen
            return activityOrder.firstOrNull { it in live } ?: live.first()
        }

    /**
     * The other activity: it keeps the round satellite pill on the right while the main pill holds
     * the newest one. `null` means only one thing is live, so the pill itself becomes the card.
     */
    val secondaryActivity: IslandActivity?
        get() {
            val live = liveActivities
            if (live.size < 2) return null
            val focus = focusActivity ?: return null
            return activityOrder.firstOrNull { it in live && it != focus }
                ?: live.firstOrNull { it != focus }
        }

    val hasSecondary: Boolean
        get() = secondaryActivity != null

    fun timerRemainingSeconds(now: Long = System.currentTimeMillis()): Int {
        if (timerEndMillis <= 0L) return 0
        if (timerPaused) return timerPausedSeconds.coerceAtLeast(0)
        val remaining = (timerEndMillis - now).coerceAtLeast(0L)
        return ((remaining + 999L) / 1000L).toInt()
    }

    fun recordingSeconds(now: Long = System.currentTimeMillis()): Int {
        if (recordingStartMillis <= 0L) return 0
        return ((now - recordingStartMillis).coerceAtLeast(0L) / 1000L).toInt()
    }
}
