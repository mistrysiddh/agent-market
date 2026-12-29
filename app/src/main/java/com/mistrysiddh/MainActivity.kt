package com.mistrysiddh

import androidx.activity.SystemBarStyle
import android.graphics.Color.TRANSPARENT
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Prefs.load(this)
        Config.start()
        setContent {
            // Light bars need dark icons and the other way round.
            val dark = Prefs.dark
            DisposableEffect(dark) {
                val bars = if (dark) SystemBarStyle.dark(TRANSPARENT) else SystemBarStyle.light(TRANSPARENT, TRANSPARENT)
                enableEdgeToEdge(statusBarStyle = bars, navigationBarStyle = bars)
                onDispose {}
            }
            AppTheme {
                Surface(modifier = Modifier.fillMaxSize()) {
                    var loaded by rememberSaveable { mutableStateOf(false) }
                    if (loaded) {
                        HomeScreen()
                    } else {
                        Box(contentAlignment = Alignment.Center) {
                            Preloader(color = MaterialTheme.colorScheme.primary) { loaded = true }
                        }
                    }
                }
            }
        }
    }
}
