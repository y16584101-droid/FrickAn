package com.pickle.dynamicisland.island

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** The spring feels the user can pick with one tap. */
enum class IslandFeel(val label: String, val dampingRatio: Float, val stiffness: Float) {
    APPLE("Apple再現(ぬるぬる)", 0.78f, 380f),
    BOUNCY("弾性あり", 0.50f, 430f),
    SMOOTH("ぬるぬる", 0.84f, 245f),
    SHARP("シャープ", 1.00f, 900f),
    SNAPPY("きびきび", 0.70f, 620f)
}

/**
 * Live-tunable geometry and animation feel of the island.
 * All sizes are in dp. [dampingRatio] closer to 0.3 bounces a lot, 1.0 is critically damped.
 */
data class IslandSettings(
    val offsetX: Float = 0f,
    val offsetY: Float = 4f,
    /** 待機時の高さ */
    val pillHeight: Float = 34f,
    /** 待機時の幅 */
    val idleWidth: Float = 136f,
    /** ライブ（音楽など）の幅 */
    val compactWidth: Float = 236f,
    /** 展開カードの最大幅（画面幅-24dp が上限）。横向きは常に画面幅-24dp */
    val expandedWidth: Float = 460f,
    /** 展開カードの高さに足す余白（中身に合わせて自動で決まる高さへの追加） */
    val cardExtraHeight: Float = 0f,
    val cornerRadius: Float = 42f,
    val dampingRatio: Float = 0.78f,
    val stiffness: Float = 380f,
    val feel: IslandFeel = IslandFeel.APPLE,
    val showBattery: Boolean = true,
    val showAlbumArt: Boolean = true,
    val gloss: Boolean = false,
    val autoStart: Boolean = true,
    val punchHoleDiameter: Float = 18f
)

/** Persists [IslandSettings] in SharedPreferences and exposes them as a hot StateFlow. */
object IslandSettingsStore {

    private const val PREFS_NAME = "pickle_island_settings"

    private const val KEY_OFFSET_X = "offset_x"
    private const val KEY_OFFSET_Y = "offset_y"
    private const val KEY_PILL_HEIGHT = "pill_height"
    private const val KEY_IDLE_WIDTH = "idle_width"
    private const val KEY_COMPACT_WIDTH = "compact_width"
    private const val KEY_EXPANDED_WIDTH = "expanded_width"
    private const val KEY_CARD_EXTRA = "card_extra_height"
    private const val KEY_CORNER = "corner_radius"
    private const val KEY_DAMPING = "damping_ratio"
    private const val KEY_STIFFNESS = "stiffness"
    private const val KEY_FEEL = "feel"
    private const val KEY_SHOW_BATTERY = "show_battery"
    private const val KEY_SHOW_ART = "show_album_art"
    private const val KEY_GLOSS = "gloss"
    private const val KEY_AUTO_START = "auto_start"
    private const val KEY_PUNCH_DIAMETER = "punch_hole_diameter"

    private val _settings = MutableStateFlow(IslandSettings())
    val settings: StateFlow<IslandSettings> = _settings.asStateFlow()

    fun load(context: Context) {
        val d = IslandSettings()
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        _settings.value = IslandSettings(
            offsetX = prefs.getFloat(KEY_OFFSET_X, d.offsetX),
            offsetY = prefs.getFloat(KEY_OFFSET_Y, d.offsetY),
            pillHeight = prefs.getFloat(KEY_PILL_HEIGHT, d.pillHeight),
            idleWidth = prefs.getFloat(KEY_IDLE_WIDTH, d.idleWidth),
            compactWidth = prefs.getFloat(KEY_COMPACT_WIDTH, d.compactWidth),
            expandedWidth = prefs.getFloat(KEY_EXPANDED_WIDTH, d.expandedWidth),
            cardExtraHeight = prefs.getFloat(KEY_CARD_EXTRA, d.cardExtraHeight),
            cornerRadius = prefs.getFloat(KEY_CORNER, d.cornerRadius),
            dampingRatio = prefs.getFloat(KEY_DAMPING, d.dampingRatio),
            stiffness = prefs.getFloat(KEY_STIFFNESS, d.stiffness),
            feel = runCatching {
                IslandFeel.valueOf(prefs.getString(KEY_FEEL, d.feel.name) ?: d.feel.name)
            }.getOrDefault(d.feel),
            showBattery = prefs.getBoolean(KEY_SHOW_BATTERY, d.showBattery),
            showAlbumArt = prefs.getBoolean(KEY_SHOW_ART, d.showAlbumArt),
            gloss = prefs.getBoolean(KEY_GLOSS, d.gloss),
            autoStart = prefs.getBoolean(KEY_AUTO_START, d.autoStart),
            punchHoleDiameter = prefs.getFloat(KEY_PUNCH_DIAMETER, d.punchHoleDiameter)
        )
    }

    fun update(context: Context, transform: (IslandSettings) -> IslandSettings) {
        val next = transform(_settings.value)
        _settings.value = next
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putFloat(KEY_OFFSET_X, next.offsetX)
            .putFloat(KEY_OFFSET_Y, next.offsetY)
            .putFloat(KEY_PILL_HEIGHT, next.pillHeight)
            .putFloat(KEY_IDLE_WIDTH, next.idleWidth)
            .putFloat(KEY_COMPACT_WIDTH, next.compactWidth)
            .putFloat(KEY_EXPANDED_WIDTH, next.expandedWidth)
            .putFloat(KEY_CARD_EXTRA, next.cardExtraHeight)
            .putFloat(KEY_CORNER, next.cornerRadius)
            .putFloat(KEY_DAMPING, next.dampingRatio)
            .putFloat(KEY_STIFFNESS, next.stiffness)
            .putString(KEY_FEEL, next.feel.name)
            .putBoolean(KEY_SHOW_BATTERY, next.showBattery)
            .putBoolean(KEY_SHOW_ART, next.showAlbumArt)
            .putBoolean(KEY_GLOSS, next.gloss)
            .putBoolean(KEY_AUTO_START, next.autoStart)
            .putFloat(KEY_PUNCH_DIAMETER, next.punchHoleDiameter)
            .apply()
    }
}
