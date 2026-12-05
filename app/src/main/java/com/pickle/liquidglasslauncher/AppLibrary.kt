package com.pickle.liquidglasslauncher

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.Locale

/** The last page: every installed app in a searchable glass library. */
@Composable
fun AppLibraryPage(model: LauncherModel, onLaunch: (String) -> Unit) {
    var query by remember { mutableStateOf("") }
    val all = model.apps
    val filtered = remember(query, all) {
        val q = query.trim().lowercase(Locale.getDefault())
        if (q.isEmpty()) all
        else all.filter { it.label.lowercase(Locale.getDefault()).contains(q) || it.pkg.contains(q) }
    }

    Box(Modifier.fillMaxSize().padding(horizontal = 12.dp, vertical = 2.dp)) {
        GlassSurface(
            modifier = Modifier.fillMaxSize(),
            shape = RoundedCornerShape(36.dp),
            tint = Color(0xFF07131F).copy(alpha = 0.22f),
            borderAlpha = 0.8f,
            contentPadding = PaddingValues(14.dp)
        ) {
            Column(Modifier.fillMaxSize()) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    GlyphView(Glyph.Grid, size = 18.dp, color = LG.Cyan)
                    Spacer(Modifier.width(8.dp))
                    Txt("App Library", size = 21.sp, weight = FontWeight.Bold)
                    Spacer(Modifier.width(8.dp))
                    Txt("${all.size}", size = 11.sp, color = LG.Faint)
                    Spacer(Modifier.weight(1f))
                    Txt("すべてのアプリ", size = 10.sp, color = LG.Sub)
                }
                Spacer(Modifier.height(10.dp))
                GlassSurface(
                    modifier = Modifier.fillMaxWidth().height(42.dp),
                    shape = RoundedCornerShape(21.dp),
                    tint = Color.White.copy(alpha = 0.12f),
                    contentPadding = PaddingValues(horizontal = 14.dp)
                ) {
                    Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
                        GlyphView(Glyph.Search, size = 14.dp, color = LG.Sub, stroke = 1.6.dp)
                        Spacer(Modifier.width(8.dp))
                        Box(Modifier.weight(1f)) {
                            if (query.isEmpty()) Txt("ライブラリ内を検索", size = 12.sp, color = LG.Faint)
                            BasicTextField(
                                value = query,
                                onValueChange = { query = it },
                                singleLine = true,
                                textStyle = TextStyle(color = LG.Text, fontSize = 13.sp),
                                cursorBrush = androidx.compose.ui.graphics.SolidColor(LG.Cyan),
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                        if (query.isNotEmpty()) {
                            GlyphView(
                                Glyph.Close,
                                size = 13.dp,
                                color = LG.Sub,
                                stroke = 2.dp,
                                modifier = Modifier.pointerInput(Unit) { detectTapGestures { query = "" } }
                            )
                        }
                    }
                }
                Spacer(Modifier.height(10.dp))
                if (all.isEmpty()) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Txt("アプリを読み込み中…", size = 12.sp, color = LG.Sub)
                    }
                } else {
                    LazyVerticalGrid(
                        columns = GridCells.Fixed(4),
                        modifier = Modifier.fillMaxSize(),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        horizontalArrangement = Arrangement.spacedBy(2.dp),
                        contentPadding = PaddingValues(bottom = 12.dp)
                    ) {
                        items(filtered, key = { it.pkg }) { app ->
                            Column(
                                Modifier
                                    .fillMaxWidth()
                                    .pointerInput(app.pkg) {
                                        detectTapGestures { onLaunch(app.pkg) }
                                    },
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                AppIcon(
                                    model = model,
                                    pkg = app.pkg,
                                    label = app.label,
                                    size = 52.dp
                                )
                                Spacer(Modifier.height(4.dp))
                                Txt(
                                    app.label,
                                    size = 9.5.sp,
                                    color = LG.Text,
                                    align = TextAlign.Center,
                                    shadow = true,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
