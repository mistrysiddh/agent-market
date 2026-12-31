package com.mistrysiddh

import androidx.activity.SystemBarStyle
import android.graphics.Color.TRANSPARENT
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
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
    // The answer is not needed: the weekly check simply stays quiet when notifications are refused.
    private val askNotifications = registerForActivityResult(ActivityResultContracts.RequestPermission()) {}

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        Session.handleCallback(intent.data)
    }

    override fun onStart() {
        super.onStart()
        Poll.foreground = true
        Poll.refresh()
    }

    override fun onStop() {
        Poll.foreground = false
        super.onStop()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Prefs.load(this)
        Session.load(this)
        Config.start()
        Updates.check(applicationContext)
        Updates.scheduleWeekly(applicationContext)
        if (savedInstanceState == null) Updates.askNotifications(this, askNotifications)
        // The browser returns here after a login. On a cold start the address is in this intent.
        if (savedInstanceState == null) Session.handleCallback(intent?.data)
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
                        WhatsNewDialog()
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
