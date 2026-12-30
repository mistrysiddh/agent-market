package com.mistrysiddh

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

// Tells people who installed the APK directly that GitHub has a newer release.
// F-Droid installs are skipped, because F-Droid updates those itself.

private const val LATEST = "https://api.github.com/repos/mistrysiddh/agent-market/releases/latest"
private const val DOWNLOADS = "https://github.com/mistrysiddh/agent-market/releases/download/"
private val STORES = setOf("org.fdroid.fdroid", "org.fdroid.basic", "com.looker.droidify", "com.machiavelli.fdroid")

data class Release(val version: String, val url: String)

/** True when [latest] is a higher version than [current], comparing the numbers: 1.10.0 is above 1.9.0. */
fun isNewer(latest: String, current: String): Boolean {
    val a = latest.split(".").map { it.toIntOrNull() ?: 0 }
    val b = current.split(".").map { it.toIntOrNull() ?: 0 }
    for (i in 0 until maxOf(a.size, b.size)) {
        val difference = a.getOrElse(i) { 0 } - b.getOrElse(i) { 0 }
        if (difference != 0) return difference > 0
    }
    return false
}

object Updates {
    var available by mutableStateOf<Release?>(null)
    private var checked = false

    private fun installer(context: Context): String? = runCatching {
        if (Build.VERSION.SDK_INT >= 30) {
            context.packageManager.getInstallSourceInfo(context.packageName).installingPackageName
        } else {
            @Suppress("DEPRECATION")
            context.packageManager.getInstallerPackageName(context.packageName)
        }
    }.getOrNull()

    /** Looks once per app start. Failures are ignored: the next start tries again. */
    fun check(context: Context) {
        if (checked) return
        checked = true
        if (installer(context) in STORES) return
        val current = runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }.getOrNull() ?: return
        appScope.launch {
            available = runCatching { withContext(Dispatchers.IO) { latest(current) } }.getOrNull()
        }
    }

    private fun latest(current: String): Release? {
        val connection = URL(LATEST).openConnection() as HttpURLConnection
        try {
            connection.connectTimeout = 10_000
            connection.readTimeout = 10_000
            connection.setRequestProperty("Accept", "application/vnd.github+json")
            val json = JSONObject(connection.inputStream.bufferedReader().use { it.readText() })
            val version = json.getString("tag_name").removePrefix("v")
            if (!isNewer(version, current)) return null
            val assets = json.getJSONArray("assets")
            val url = (0 until assets.length())
                .map { assets.getJSONObject(it).getString("browser_download_url") }
                .firstOrNull { it.startsWith(DOWNLOADS) && it.endsWith(".apk") } ?: return null
            return Release(version, url)
        } finally {
            connection.disconnect()
        }
    }
}

/** Download opens the browser, and Android asks the person before installing. */
@Composable
fun UpdateBanner() {
    val context = LocalContext.current
    val release = Updates.available ?: return
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)
            .pixelBox(MaterialTheme.colorScheme.surface, pixel = 3.dp).padding(start = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text("Version ${release.version} is out", Modifier.weight(1f), style = MaterialTheme.typography.labelLarge)
        TextButton(onClick = {
            runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(release.url))) }
        }) { Text("Download") }
        TextButton(onClick = { Updates.available = null }) { Text("Later") }
    }
}
