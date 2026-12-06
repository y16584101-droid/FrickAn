package com.pickle.dynamicisland.island

import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.ComponentName
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.os.Bundle
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification

/**
 * Turns real notifications into island alerts and tells the controller whether media session
 * access is available. Requires notification access, which MainActivity links to.
 *
 * Two families of ongoing notification are special-cased and never pop as a plain alert:
 * clock-app timers become a live countdown, navigation apps become a live "next turn" card.
 */
class IslandNotificationListener : NotificationListenerService() {

    private var lastKey: String = ""
    private var lastTimeMillis: Long = 0L
    private var lastClockKey: String = ""
    private var lastClockAt: Long = 0L
    private var lastNavKey: String = ""
    private var lastNavAt: Long = 0L

    override fun onListenerConnected() {
        super.onListenerConnected()
        IslandController.onNotificationAccess(true)
    }

    override fun onListenerDisconnected() {
        super.onListenerDisconnected()
        IslandController.onNotificationAccess(false)
        try {
            requestRebind(ComponentName(this, IslandNotificationListener::class.java))
        } catch (_: Throwable) {
        }
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        val notification = sbn?.notification ?: return
        val pkg = sbn.packageName ?: return
        if (pkg == packageName) return

        val extras = notification.extras ?: Bundle()
        val category = notification.category

        // A clock's running timer: a live countdown instead of a pop-up.
        if (isClockTimer(pkg, notification)) {
            handleClock(sbn, extras)
            return
        }
        // A navigation app's ongoing guidance: a live "next turn" card.
        if (isNavigation(pkg, notification, category)) {
            handleNavigation(sbn, extras)
            return
        }

        // Media notifications carry no text worth popping; they just refresh the track card.
        if (category == Notification.CATEGORY_TRANSPORT) {
            IslandController.syncMedia(this)
            return
        }
        if (notification.flags and Notification.FLAG_ONGOING_EVENT != 0) return
        if (notification.flags and Notification.FLAG_GROUP_SUMMARY != 0) return
        if (notification.flags and Notification.FLAG_FOREGROUND_SERVICE != 0) return

        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty().trim()
        val text = (
            extras.getCharSequence(Notification.EXTRA_TEXT)
                ?: extras.getCharSequence(Notification.EXTRA_BIG_TEXT)
            )?.toString().orEmpty().trim()
        if (title.isBlank() && text.isBlank()) return

        val now = System.currentTimeMillis()
        val key = "$pkg|${sbn.id}|$title"
        if (key == lastKey && now - lastTimeMillis < 1500L) return
        lastKey = key
        lastTimeMillis = now

        val appName = resolveAppName(pkg)
        val icon = resolveIcon(sbn, notification)

        if (category == Notification.CATEGORY_CALL ||
            category == Notification.CATEGORY_MISSED_CALL
        ) {
            IslandController.postAlert(
                AlertKind.CALL,
                title.ifBlank { "着信" },
                if (text.isBlank()) appName else text,
                4200L
            )
            return
        }

        IslandController.notification(
            appName = appName,
            title = title,
            text = text,
            icon = icon,
            key = key,
            packageName = pkg,
            contentIntent = notification.contentIntent
        )
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification?) {
        val removed = sbn ?: return
        if (removed.packageName in CLOCK_PACKAGES) {
            IslandController.clearClockTimer(removed.packageName)
        }
        if (removed.packageName in NAV_PACKAGES ||
            removed.notification?.category == Notification.CATEGORY_NAVIGATION
        ) {
            IslandController.clearNavigation(removed.packageName)
        }
        val notice = IslandController.state.value.notice ?: return
        if (notice.packageName == removed.packageName &&
            notice.key.startsWith("${removed.packageName}|${removed.id}|")
        ) {
            IslandController.dismissNotice()
        }
    }

    // ---- clock timers ------------------------------------------------------

    private fun isClockTimer(pkg: String, n: Notification): Boolean {
        if (pkg !in CLOCK_PACKAGES) return false
        // A ringing alarm is a notification, not a countdown.
        if (n.category == Notification.CATEGORY_ALARM && n.fullScreenIntent != null) return false
        val extras = n.extras
        val title = extras?.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
        val text = (
            extras?.getCharSequence(Notification.EXTRA_TEXT)
                ?: extras?.getCharSequence(Notification.EXTRA_BIG_TEXT)
            )?.toString().orEmpty()
        val chrono = usesChronometer(n)
        val ongoing = n.flags and Notification.FLAG_ONGOING_EVENT != 0
        val looksTimer = title.contains("タイマー") || title.contains("timer", true) ||
            text.contains("残り") || TIME_PATTERN.containsMatchIn(text) ||
            text.contains("分") || text.contains("秒")
        return chrono || (ongoing && looksTimer)
    }

    private fun handleClock(sbn: StatusBarNotification, extras: Bundle) {
        val n = sbn.notification
        val now = System.currentTimeMillis()
        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.trim().orEmpty()
        val text = (
            extras.getCharSequence(Notification.EXTRA_TEXT)
                ?: extras.getCharSequence(Notification.EXTRA_BIG_TEXT)
            )?.toString()?.trim().orEmpty()
        val chrono = usesChronometer(n)
        val textSeconds = parseDurationSeconds(text) ?: parseDurationSeconds(title)

        var endAt = 0L
        var total = 0
        if (chrono && n.`when` > now - 2_000L) {
            endAt = n.`when`
            total = ((endAt - now) / 1000L).toInt().coerceAtLeast(1)
        } else if (textSeconds != null) {
            total = textSeconds
            endAt = now + textSeconds * 1000L
        }
        if (endAt <= 0L) return

        val paused = text.contains("一時停止") || text.contains("停止中") ||
            text.contains("paused", true) || title.contains("一時停止") ||
            title.contains("paused", true)
        val remaining = ((endAt - now) / 1000L).toInt().coerceAtLeast(0)

        val key = "${sbn.packageName}|${sbn.id}|$title|$text"
        if (key == lastClockKey && now - lastClockAt < 900L) return
        lastClockKey = key
        lastClockAt = now

        IslandController.clockTimer(
            ClockTimer(
                appName = resolveAppName(sbn.packageName),
                label = title.ifBlank { "タイマー" },
                endMillis = endAt,
                totalSeconds = total,
                paused = paused,
                pausedSeconds = if (paused) (textSeconds ?: remaining) else 0,
                packageName = sbn.packageName,
                key = key,
                stopIntent = findStopIntent(n)
            )
        )
    }

    private fun findStopIntent(n: Notification): PendingIntent? {
        val actions = n.actions ?: return null
        for (action in actions) {
            val label = action?.title?.toString().orEmpty()
            if (label.contains("停止") || label.contains("キャンセル") || label.contains("解除") ||
                label.contains("stop", true) || label.contains("cancel", true) ||
                label.contains("dismiss", true) || label.contains("reset", true)
            ) {
                return action.actionIntent
            }
        }
        return null
    }

    // ---- navigation --------------------------------------------------------

    private fun isNavigation(pkg: String, n: Notification, category: String?): Boolean {
        if (category == Notification.CATEGORY_NAVIGATION) return true
        return pkg in NAV_PACKAGES && n.flags and Notification.FLAG_ONGOING_EVENT != 0
    }

    private fun handleNavigation(sbn: StatusBarNotification, extras: Bundle) {
        val n = sbn.notification
        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.trim().orEmpty()
        val big = extras.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString()?.trim().orEmpty()
        val text = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString()?.trim().orEmpty()
        val sub = extras.getCharSequence(Notification.EXTRA_SUB_TEXT)?.toString()?.trim().orEmpty()
        val lines = extras.getCharSequenceArray(Notification.EXTRA_TEXT_LINES)
            ?.mapNotNull { it?.toString()?.trim()?.takeIf(String::isNotBlank) }
            .orEmpty()

        val instruction = title.ifBlank { lines.firstOrNull().orEmpty() }
        val detail = big.ifBlank { text }.ifBlank { lines.drop(1).joinToString(" ・ ") }
        if (instruction.isBlank() && detail.isBlank()) return

        val etaLine = (listOf(sub) + lines).firstOrNull {
            it.contains("到着") || it.contains("arriv", true) || it.contains("eta", true)
        }
        val eta = etaLine?.let { Regex("(\\d{1,2}:\\d{2})").find(it)?.value ?: it.trim() }
            ?: Regex("(\\d{1,2}:\\d{2})").find(sub)?.value
        val distance = Regex("\\d+(\\.\\d+)?\\s*(km|m|メートル|キロ)").find("$instruction $detail")
            ?.value

        val now = System.currentTimeMillis()
        val key = "${sbn.packageName}|${sbn.id}|$instruction|$detail"
        if (key == lastNavKey && now - lastNavAt < 900L) return
        lastNavKey = key
        lastNavAt = now

        IslandController.navigation(
            NavInfo(
                appName = resolveAppName(sbn.packageName),
                instruction = instruction,
                detail = detail,
                distance = distance.orEmpty(),
                eta = eta.orEmpty(),
                icon = resolveIcon(sbn, n),
                packageName = sbn.packageName,
                key = key,
                contentIntent = n.contentIntent
            )
        )
    }

    // ---- helpers -----------------------------------------------------------

    /** The chronometer flag itself is a hidden field, so read it defensively. */
    private fun usesChronometer(n: Notification): Boolean {
        val extras = n.extras
        if (extras != null &&
            (extras.getBoolean(Notification.EXTRA_SHOW_CHRONOMETER) ||
                extras.getBoolean("android.chronometerCountDown"))
        ) {
            return true
        }
        return try {
            Notification::class.java.getField("usesChronometer").getBoolean(n)
        } catch (_: Throwable) {
            false
        }
    }

    private fun parseDurationSeconds(raw: String): Int? {
        if (raw.isBlank()) return null
        Regex("(\\d{1,2}):(\\d{2}):(\\d{2})").find(raw)?.let { m ->
            return m.groupValues[1].toInt() * 3600 +
                m.groupValues[2].toInt() * 60 + m.groupValues[3].toInt()
        }
        Regex("(\\d{1,3})\\s*分\\s*(\\d{1,2})\\s*秒").find(raw)?.let { m ->
            return m.groupValues[1].toInt() * 60 + m.groupValues[2].toInt()
        }
        Regex("(\\d{1,3}):(\\d{2})").find(raw)?.let { m ->
            return m.groupValues[1].toInt() * 60 + m.groupValues[2].toInt()
        }
        Regex("(\\d{1,3})\\s*分").find(raw)?.let { m -> return m.groupValues[1].toInt() * 60 }
        Regex("(\\d{1,3})\\s*秒").find(raw)?.let { m -> return m.groupValues[1].toInt() }
        return null
    }

    private fun resolveAppName(pkg: String): String {
        return try {
            val info = packageManager.getApplicationInfo(pkg, 0)
            packageManager.getApplicationLabel(info).toString()
        } catch (t: Throwable) {
            pkg
        }
    }

    @Suppress("DEPRECATION")
    private fun resolveIcon(sbn: StatusBarNotification, notification: Notification): Bitmap? {
        try {
            notification.getLargeIcon()?.loadDrawable(this)?.let { return it.toBitmap() }
        } catch (_: Throwable) {
        }
        return try {
            val resources = packageManager.getResourcesForApplication(sbn.packageName)
            val drawable = resources.getDrawable(notification.icon, null)
            drawable?.toBitmap()
        } catch (_: Throwable) {
            null
        }
    }

    private fun Drawable.toBitmap(): Bitmap? {
        if (this is BitmapDrawable && bitmap != null) {
            val source = bitmap
            if (source.width <= 256 && source.height <= 256) return source
        }
        val width = intrinsicWidth.coerceIn(1, 256)
        val height = intrinsicHeight.coerceIn(1, 256)
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        setBounds(0, 0, canvas.width, canvas.height)
        draw(canvas)
        return bitmap
    }

    companion object {
        /** Used by MainActivity to check access without instantiating the service. */
        fun isEnabled(packages: Set<String>): Boolean = packages.isNotEmpty()

        fun importanceAllowed(manager: NotificationManager, channelId: String, pkg: String): Boolean =
            try {
                manager.getNotificationChannel(channelId)?.importance !=
                    NotificationManager.IMPORTANCE_MIN
            } catch (t: Throwable) {
                true
            }

        /** Clock apps whose running timer becomes an island countdown. */
        val CLOCK_PACKAGES = setOf(
            "com.sec.android.app.clockpackage",
            "com.google.android.deskclock",
            "com.android.deskclock",
            "com.miui.clock",
            "com.oneplus.deskclock",
            "com.coloros.alarmclock",
            "com.oplus.alarmclock",
            "com.transsion.clock",
            "com.sonyericsson.organizer"
        )

        /** Navigation apps whose live guidance becomes the island's turn card. */
        val NAV_PACKAGES = setOf(
            "com.google.android.apps.maps",
            "com.waze",
            "jp.co.yahoo.android.apps.navi",
            "com.yahoo.android.navi",
            "com.yahoo.android.ycar",
            "com.nhn.android.nmap",
            "com.skt.tmap.ku",
            "com.kakao.navi",
            "com.navitime"
        )

        private val TIME_PATTERN = Regex("\\d{1,2}:\\d{2}")
    }
}
