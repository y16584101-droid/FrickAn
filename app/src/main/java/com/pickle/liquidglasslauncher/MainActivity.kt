package com.pickle.liquidglasslauncher

import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.lifecycleScope

class MainActivity : ComponentActivity() {

    private var homeTick by mutableIntStateOf(0)
    private lateinit var repo: AppRepo
    private lateinit var settings: LauncherSettings

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT)
        )
        repo = AppRepo(applicationContext)
        settings = LauncherSettings(applicationContext)
        repo.start(lifecycleScope)
        setContent {
            HomeScreen(repo = repo, settings = settings, homeTick = homeTick)
        }
    }

    override fun onResume() {
        super.onResume()
        if (::repo.isInitialized) repo.refresh(lifecycleScope)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        homeTick++
    }
}
