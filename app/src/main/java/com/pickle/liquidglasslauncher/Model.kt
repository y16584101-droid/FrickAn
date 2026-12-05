package com.pickle.liquidglasslauncher

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.net.Uri
import android.provider.Settings
import android.widget.Toast
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.text.Collator
import java.util.Locale

/** An installed, launchable app. */
data class AppEntry(val pkg: String, val label: String)

/**
 * One slot on the home screen. Either an app (KIND_APP) or a folder of apps (KIND_FOLDER).
 */
data class HomeItem(
    val id: String,
    val kind: Int = KIND_APP,
    val pkg: String = "",
    val label: String = "",
    val items: List<HomeItem> = emptyList()
) {
    val isFolder: Boolean get() = kind == KIND_FOLDER

    companion object {
        const val KIND_APP = 0
        const val KIND_FOLDER = 1
    }
}

fun AppEntry.toHomeItem() = HomeItem(id = "p:$pkg", kind = HomeItem.KIND_APP, pkg = pkg, label = label)

/**
 * Holds the launcher's data (installed apps, icons, page layout, dock) and the
 * actions the UI fires at it. Layout is persisted as JSON in SharedPreferences.
 */
class LauncherModel(private val ctx: Context, private val scope: CoroutineScope) {

    private val pm: PackageManager = ctx.packageManager
    private val prefs: SharedPreferences =
        ctx.getSharedPreferences("liquid_glass_launcher", Context.MODE_PRIVATE)

    var apps by mutableStateOf<List<AppEntry>>(emptyList())
        private set
    var ready by mutableStateOf(false)
        private set
    var pages by mutableStateOf<List<List<HomeItem>>>(emptyList())
        private set
    var dock by mutableStateOf<List<HomeItem>>(emptyList())
        private set

    val icons = mutableStateMapOf<String, ImageBitmap>()

    /** The hosting activity, set by MainActivity so launches can carry an ActivityOptions. */
    var activity: android.app.Activity? = null

    var wallpaperId by mutableStateOf(prefs.getString(KEY_WALLPAPER, "deepsea") ?: "deepsea")
        private set
    var widgetStyle by mutableStateOf(prefs.getInt(KEY_WIDGET_STYLE, 0))
        private set
    var wallpaper by mutableStateOf<WallpaperSet?>(null)

    // ---- loading -----------------------------------------------------------

    fun start() {
        scope.launch {
            val list = withContext(Dispatchers.IO) {
                runCatching { queryApps() }.getOrDefault(emptyList())
            }
            apps = list
            val restored = runCatching { restoreOrBuild(list) }.getOrNull()
            if (restored != null) {
                pages = restored.first
                dock = restored.second
            }
            ready = true
            loadIcons(list)
        }
    }

    private fun queryApps(): List<AppEntry> {
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val resolved = pm.queryIntentActivities(intent, 0)
        val seen = HashSet<String>()
        val out = ArrayList<AppEntry>(resolved.size)
        for (ri in resolved) {
            val pkg = ri.activityInfo?.packageName ?: continue
            if (pkg == ctx.packageName) continue
            if (!seen.add(pkg)) continue
            val label = try {
                ri.loadLabel(pm)?.toString()?.takeIf { it.isNotBlank() } ?: pkg
            } catch (t: Throwable) {
                pkg
            }
            out.add(AppEntry(pkg, label))
        }
        val collator = Collator.getInstance(Locale.JAPANESE)
        out.sortWith(Comparator { a, b -> collator.compare(a.label, b.label) })
        return out
    }

    private suspend fun loadIcons(list: List<AppEntry>) {
        withContext(Dispatchers.IO) {
            val size = 160
            for (entry in list) {
                if (icons.containsKey(entry.pkg)) continue
                val bmp = try {
                    val d = pm.getApplicationIcon(entry.pkg)
                    val b = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
                    val c = Canvas(b)
                    d.setBounds(0, 0, size, size)
                    d.draw(c)
                    b.asImageBitmap()
                } catch (t: Throwable) {
                    null
                }
                if (bmp != null) {
                    withContext(Dispatchers.Main) { icons[entry.pkg] = bmp }
                }
            }
        }
    }

    fun unloadedIconCount(): Int = apps.count { !icons.containsKey(it.pkg) }

    // ---- layout persistence ------------------------------------------------

    private fun restoreOrBuild(list: List<AppEntry>): Pair<List<List<HomeItem>>, List<HomeItem>> {
        val installed = list.associateBy { it.pkg }
        val saved = prefs.getString(KEY_LAYOUT, null)
        if (saved != null) {
            try {
                val root = JSONObject(saved)
                val pagesJson = root.optJSONArray("pages")
                val dockJson = root.optJSONArray("dock")
                val outPages = ArrayList<List<HomeItem>>()
                if (pagesJson != null) {
                    for (i in 0 until pagesJson.length()) {
                        val arr = pagesJson.optJSONArray(i) ?: continue
                        val items = ArrayList<HomeItem>()
                        for (j in 0 until arr.length()) {
                            val o = arr.optJSONObject(j) ?: continue
                            readItem(o, installed)?.let { items.add(it) }
                        }
                        outPages.add(items)
                    }
                }
                val outDock = ArrayList<HomeItem>()
                if (dockJson != null) {
                    for (j in 0 until dockJson.length()) {
                        val o = dockJson.optJSONObject(j) ?: continue
                        readItem(o, installed)?.let { outDock.add(it) }
                    }
                }
                if (outPages.isNotEmpty()) {
                    while (outPages.size < 2) outPages.add(emptyList())
                    return outPages to (outDock.ifEmpty { defaultDock(list) })
                }
            } catch (t: Throwable) {
                // fall through to defaults
            }
        }
        return buildDefault(list)
    }

    private fun readItem(o: JSONObject, installed: Map<String, AppEntry>): HomeItem? {
        return try {
            val kind = o.optInt("kind", HomeItem.KIND_APP)
            if (kind == HomeItem.KIND_FOLDER) {
                val arr = o.optJSONArray("items") ?: return null
                val kids = ArrayList<HomeItem>()
                for (i in 0 until arr.length()) {
                    val c = arr.optJSONObject(i) ?: continue
                    val pkg = c.optString("pkg")
                    val app = installed[pkg] ?: continue
                    kids.add(app.toHomeItem())
                }
                if (kids.isEmpty()) null
                else HomeItem(
                    id = o.optString("id").ifBlank { "f:${System.nanoTime()}" },
                    kind = HomeItem.KIND_FOLDER,
                    label = o.optString("label").ifBlank { "フォルダ" },
                    items = kids
                )
            } else {
                val pkg = o.optString("pkg")
                val app = installed[pkg] ?: return null
                app.toHomeItem()
            }
        } catch (t: Throwable) {
            null
        }
    }

    private fun writeItem(item: HomeItem): JSONObject = JSONObject().apply {
        put("kind", item.kind)
        put("id", item.id)
        put("label", item.label)
        if (item.isFolder) {
            val arr = JSONArray()
            item.items.forEach { child ->
                arr.put(JSONObject().apply { put("pkg", child.pkg); put("label", child.label) })
            }
            put("items", arr)
        } else {
            put("pkg", item.pkg)
        }
    }

    fun save() {
        try {
            val root = JSONObject()
            val pagesJson = JSONArray()
            pages.forEach { page ->
                val arr = JSONArray()
                page.forEach { arr.put(writeItem(it)) }
                pagesJson.put(arr)
            }
            root.put("pages", pagesJson)
            val dockJson = JSONArray()
            dock.forEach { dockJson.put(writeItem(it)) }
            root.put("dock", dockJson)
            prefs.edit().putString(KEY_LAYOUT, root.toString()).apply()
        } catch (t: Throwable) {
            // never let persistence take the launcher down
        }
    }

    private fun defaultDock(list: List<AppEntry>): List<HomeItem> {
        val preferred = listOf(
            "com.samsung.android.dialer",
            "com.samsung.android.messaging",
            "com.sec.android.app.sbrowser",
            "com.sec.android.app.camera",
            "com.google.android.dialer",
            "com.google.android.apps.messaging",
            "com.android.chrome",
            "com.google.android.googlequicksearchbox",
            "com.sec.android.app.launcher"
        )
        val byPkg = list.associateBy { it.pkg }
        val picked = ArrayList<HomeItem>()
        for (pkg in preferred) {
            if (picked.size >= 4) break
            byPkg[pkg]?.let { picked.add(it.toHomeItem()) }
        }
        for (app in list) {
            if (picked.size >= 4) break
            if (picked.any { it.pkg == app.pkg }) continue
            picked.add(app.toHomeItem())
        }
        return picked
    }

    private fun buildDefault(list: List<AppEntry>): Pair<List<List<HomeItem>>, List<HomeItem>> {
        val dockItems = defaultDock(list)
        val used = dockItems.map { it.pkg }.toMutableSet()

        val toolApps = list.filter { isTool(it.pkg) && !used.contains(it.pkg) }.take(8)
        toolApps.forEach { used.add(it.pkg) }
        val folder = if (toolApps.size >= 2) {
            HomeItem(
                id = "f:tools",
                kind = HomeItem.KIND_FOLDER,
                label = "ツール",
                items = toolApps.map { it.toHomeItem() }
            )
        } else null

        val rest = list.filter { !used.contains(it.pkg) }
        val firstPage = ArrayList<HomeItem>()
        if (folder != null) firstPage.add(folder)
        if (folder == null) {
            rest.take(24).forEach { firstPage.add(it.toHomeItem()) }
        } else {
            rest.take(23).forEach { firstPage.add(it.toHomeItem()) }
        }

        val pages = ArrayList<List<HomeItem>>()
        pages.add(firstPage)
        var index = firstPage.count { !it.isFolder } + if (folder != null) 0 else 0
        // remaining apps after the first page
        val consumed = dockItems.size + (folder?.items?.size ?: 0) + (firstPage.count { !it.isFolder })
        val remaining = rest.drop(firstPage.count { !it.isFolder })
        var cursor = 0
        while (cursor < remaining.size && pages.size < 5) {
            pages.add(remaining.drop(cursor).take(24).map { it.toHomeItem() })
            cursor += 24
        }
        if (pages.size < 2) pages.add(emptyList())
        return pages to dockItems
    }

    private fun isTool(pkg: String): Boolean {
        val keys = listOf(
            "settings", "calculator", "calc", "clock", "deskclock", "calendar",
            "memo", "notes", "voice", "recorder", "compass", "myfiles", "files",
            "weather", "contacts", "phone", "dialer", "messages", "gallery",
            "camera", "music", "video", "email", "store", "tips"
        )
        val lower = pkg.lowercase(Locale.ROOT)
        return keys.any { lower.contains(it) }
    }

    // ---- actions -----------------------------------------------------------

    fun launch(pkg: String, scaleFrom: android.graphics.Rect? = null) {
        if (pkg.isBlank()) return
        try {
            val intent = pm.getLaunchIntentForPackage(pkg)
            if (intent == null) {
                toast("起動できるアプリが見つかりません")
                return
            }
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
            val act = activity
            val options = if (scaleFrom != null && act != null) {
                try {
                    android.app.ActivityOptions.makeScaleUpAnimation(
                        act.window.decorView,
                        scaleFrom.left,
                        scaleFrom.top,
                        scaleFrom.width().coerceAtLeast(1),
                        scaleFrom.height().coerceAtLeast(1)
                    ).toBundle()
                } catch (t: Throwable) {
                    null
                }
            } else null
            if (act != null && !act.isFinishing) {
                act.startActivity(intent, options)
            } else {
                ctx.startActivity(intent)
            }
        } catch (t: Throwable) {
            toast("起動できませんでした: ${t.javaClass.simpleName}")
        }
    }

    fun openAppInfo(pkg: String) {
        try {
            val i = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$pkg"))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            ctx.startActivity(i)
        } catch (t: Throwable) {
            toast("アプリ情報を開けませんでした")
        }
    }

    fun uninstall(pkg: String) {
        try {
            val i = Intent(Intent.ACTION_DELETE, Uri.parse("package:$pkg"))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            ctx.startActivity(i)
        } catch (t: Throwable) {
            toast("アンインストール画面を開けませんでした")
        }
    }

    fun removeFromHome(item: HomeItem) {
        pages = pages.map { page -> page.filterNot { it.id == item.id } }
        save()
        toast("ホームから削除しました")
    }

    fun removeFromFolder(folderId: String, childPkg: String) {
        pages = pages.map { page ->
            page.map { slot ->
                if (slot.id == folderId) {
                    val kids = slot.items.filterNot { it.pkg == childPkg }
                    if (kids.isEmpty()) null else slot.copy(items = kids)
                } else slot
            }.filterNotNull()
        }
        save()
    }

    fun addToFirstFreeSlot(pkg: String) {
        val app = apps.firstOrNull { it.pkg == pkg } ?: return
        if (isOnHome(pkg)) {
            toast("すでにホームにあります")
            return
        }
        val newItem = app.toHomeItem()
        val mutable = pages.map { it.toMutableList() }.toMutableList()
        for (page in mutable) {
            if (page.size < 24) {
                page.add(newItem)
                pages = mutable
                save()
                return
            }
        }
        mutable.add(mutableListOf(newItem))
        pages = mutable
        save()
    }

    fun isOnHome(pkg: String): Boolean =
        pages.any { page -> page.any { it.pkg == pkg || it.items.any { c -> c.pkg == pkg } } }

    fun moveItem(pageIndex: Int, from: Int, to: Int) {
        val page = pages.getOrNull(pageIndex)?.toMutableList() ?: return
        if (from !in page.indices) return
        val target = to.coerceIn(0, page.size - 1)
        if (from == target) return
        val item = page.removeAt(from)
        page.add(target, item)
        pages = pages.toMutableList().also { it[pageIndex] = page }
        save()
    }

    /** Combine the dragged icon into the icon it was dropped on, iOS style. */
    fun makeFolder(pageIndex: Int, targetIndex: Int, dragged: HomeItem) {
        val page = pages.getOrNull(pageIndex)?.toMutableList() ?: return
        val target = page.getOrNull(targetIndex) ?: return
        if (dragged.kind != HomeItem.KIND_APP && !dragged.isFolder) return
        if (target.id == dragged.id) return
        val draggedList = if (dragged.isFolder) dragged.items else listOf(dragged)
        val newFolder = if (target.isFolder) {
            target.copy(items = (target.items + draggedList).distinctBy { it.pkg })
        } else {
            HomeItem(
                id = "f:${System.currentTimeMillis()}",
                kind = HomeItem.KIND_FOLDER,
                label = "フォルダ",
                items = (listOf(target) + draggedList).distinctBy { it.pkg }
            )
        }
        page[targetIndex] = newFolder
        val fromIdx = page.indexOfFirst { it.id == dragged.id }
        if (fromIdx >= 0) page.removeAt(fromIdx)
        pages = pages.toMutableList().also { it[pageIndex] = page }
        save()
    }

    fun renameFolder(folderId: String, name: String) {
        pages = pages.map { page ->
            page.map { if (it.id == folderId) it.copy(label = name.ifBlank { "フォルダ" }) else it }
        }
        save()
    }

    fun chooseWallpaper(id: String) {
        wallpaperId = id
        prefs.edit().putString(KEY_WALLPAPER, id).apply()
    }

    fun cycleWidgetStyle() {
        widgetStyle = (widgetStyle + 1) % 3
        prefs.edit().putInt(KEY_WIDGET_STYLE, widgetStyle).apply()
    }

    fun resetLayout() {
        prefs.edit().remove(KEY_LAYOUT).apply()
        val restored = runCatching { buildDefault(apps) }.getOrNull() ?: return
        pages = restored.first
        dock = restored.second
        save()
        toast("レイアウトを初期化しました")
    }

    fun freeMemoryText(): String {
        return try {
            val am = ctx.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
            val info = ActivityManager.MemoryInfo()
            am.getMemoryInfo(info)
            val freeGb = info.availMem.toDouble() / (1024.0 * 1024.0 * 1024.0)
            if (freeGb >= 1.0) String.format(Locale.US, "%.1fGB", freeGb)
            else String.format(Locale.US, "%dMB", (freeGb * 1024).toInt())
        } catch (t: Throwable) {
            "--"
        }
    }

    fun totalMemoryText(): String {
        return try {
            val am = ctx.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
            val info = ActivityManager.MemoryInfo()
            am.getMemoryInfo(info)
            String.format(Locale.US, "%.0fGB", info.totalMem.toDouble() / (1024.0 * 1024.0 * 1024.0))
        } catch (t: Throwable) {
            "--"
        }
    }

    fun memoryUsedFraction(): Float {
        return try {
            val am = ctx.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
            val info = ActivityManager.MemoryInfo()
            am.getMemoryInfo(info)
            val used = info.totalMem - info.availMem
            (used.toFloat() / info.totalMem.toFloat()).coerceIn(0f, 1f)
        } catch (t: Throwable) {
            0f
        }
    }

    fun toast(message: String) {
        try {
            Toast.makeText(ctx, message, Toast.LENGTH_SHORT).show()
        } catch (t: Throwable) {
        }
    }

    fun search(query: String): List<AppEntry> {
        val q = query.trim()
        if (q.isEmpty()) return emptyList()
        val lower = q.lowercase(Locale.getDefault())
        return apps.filter { it.label.lowercase(Locale.getDefault()).contains(lower) || it.pkg.contains(lower) }
            .take(40)
    }

    fun context(): Context = ctx

    /** True only the first time the launcher is opened. */
    fun consumeGuideFlag(): Boolean {
        val seen = prefs.getBoolean("guide_seen", false)
        if (!seen) prefs.edit().putBoolean("guide_seen", true).apply()
        return !seen
    }

    fun restart() {
        start()
    }

    companion object {
        private const val KEY_WALLPAPER = "wallpaper_id"
        private const val KEY_WIDGET_STYLE = "widget_style"
        private const val KEY_LAYOUT = "layout_v1"
    }
}
