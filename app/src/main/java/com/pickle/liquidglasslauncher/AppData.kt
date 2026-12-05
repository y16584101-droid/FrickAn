package com.pickle.liquidglasslauncher

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.graphics.drawable.toBitmap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** One launchable activity on the device. */
data class AppEntry(
    val label: String,
    val packageName: String,
    val activityName: String
) {
    val key: String get() = "$packageName/$activityName"
}

/**
 * Loads every installed app once, then its icon in the background. Labels appear first so
 * the home screen is usable immediately; icons fill in as they are decoded.
 */
class AppRepo(private val context: Context) {
    val apps = mutableStateListOf<AppEntry>()
    val icons = mutableStateMapOf<String, ImageBitmap>()
    var ready by mutableStateOf(false)
        private set
    private var started = false

    fun start(scope: CoroutineScope) {
        if (started) return
        started = true
        scope.launch {
            val pm = context.packageManager
            val found = withContext(Dispatchers.IO) { queryApps(pm) }
            apps.clear()
            apps.addAll(found)
            ready = true
            for (entry in found) {
                if (!isActive) break
                val icon = withContext(Dispatchers.IO) { loadIcon(pm, entry) }
                if (icon != null) icons[entry.key] = icon
            }
        }
    }

    /** Rebuilds the list when apps were installed or removed while the launcher was alive. */
    fun refresh(scope: CoroutineScope) {
        scope.launch {
            val pm = context.packageManager
            val found = withContext(Dispatchers.IO) { queryApps(pm) }
            val known = apps.map { it.key }.toSet()
            if (found.map { it.key } == apps.map { it.key }) return@launch
            icons.keys.retainAll(found.map { it.key }.toSet())
            apps.clear()
            apps.addAll(found)
            for (entry in found) {
                if (!isActive) break
                if (entry.key in icons) continue
                if (entry.key in known) continue
                val icon = withContext(Dispatchers.IO) { loadIcon(pm, entry) }
                if (icon != null) icons[entry.key] = icon
            }
        }
    }

    fun open(entry: AppEntry) {
        val direct = Intent(Intent.ACTION_MAIN).apply {
            addCategory(Intent.CATEGORY_LAUNCHER)
            setClassName(entry.packageName, entry.activityName)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
        }
        try {
            context.startActivity(direct)
            return
        } catch (t: Throwable) {
            // Try the generic launch intent below.
        }
        try {
            val fallback = context.packageManager.getLaunchIntentForPackage(entry.packageName)
            if (fallback != null) {
                fallback.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                context.startActivity(fallback)
            }
        } catch (t: Throwable) {
            // Nothing more we can do; the app refuses to launch.
        }
    }

    private fun queryApps(pm: PackageManager): List<AppEntry> {
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val resolved = try {
            pm.queryIntentActivities(intent, 0)
        } catch (t: Throwable) {
            emptyList()
        }
        return resolved.mapNotNull { info ->
            val activity = info.activityInfo ?: return@mapNotNull null
            val pkg = activity.packageName ?: return@mapNotNull null
            val name = activity.name ?: return@mapNotNull null
            if (pkg == context.packageName) return@mapNotNull null
            val label = try {
                info.loadLabel(pm).toString().ifBlank { pkg }
            } catch (t: Throwable) {
                pkg
            }
            AppEntry(label = label, packageName = pkg, activityName = name)
        }.distinctBy { it.key }.sortedBy { it.label.lowercase() }
    }

    private fun loadIcon(pm: PackageManager, entry: AppEntry): ImageBitmap? = try {
        val drawable = pm.getActivityIcon(ComponentName(entry.packageName, entry.activityName))
        drawable.toBitmap(ICON_PX, ICON_PX).asImageBitmap()
    } catch (t: Throwable) {
        null
    }

    private companion object {
        const val ICON_PX = 176
    }
}

/** The four apps that sit in the dock: phone, messages, browser, camera, then whatever else. */
fun pickDock(apps: List<AppEntry>): List<AppEntry> {
    val hints = listOf(
        listOf("dialer", "phone", "contacts"),
        listOf("messaging", "mms", "messages", "message"),
        listOf("chrome", "browser", "sbrowser", "firefox", "opera", "edge"),
        listOf("camera")
    )
    val used = mutableSetOf<String>()
    val dock = mutableListOf<AppEntry>()
    for (group in hints) {
        val hit = apps.firstOrNull { app ->
            val pkg = app.packageName.lowercase()
            val label = app.label.lowercase()
            app.key !in used && group.any { pkg.contains(it) || label.contains(it) }
        }
        if (hit != null) {
            used += hit.key
            dock += hit
        }
    }
    for (app in apps) {
        if (dock.size >= 4) break
        if (used.add(app.key)) dock += app
    }
    return dock.take(4)
}

/** The little the simple launcher remembers: the chosen wallpaper. */
class LauncherSettings(context: Context) {
    private val prefs = context.getSharedPreferences("liquid_glass_v5", Context.MODE_PRIVATE)

    var wallpaper by mutableStateOf(WallpaperStyle.fromId(prefs.getString(KEY_WALLPAPER, null)))
        private set

    fun chooseWallpaper(style: WallpaperStyle) {
        wallpaper = style
        prefs.edit().putString(KEY_WALLPAPER, style.id).apply()
    }

    private companion object {
        const val KEY_WALLPAPER = "wallpaper"
    }
}
