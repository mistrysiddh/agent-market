package com.mistrysiddh

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.job.JobInfo
import android.app.job.JobScheduler
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

// Tells people who installed the APK directly that GitHub has a newer release, and can install it.
// F-Droid installs are skipped, because F-Droid updates those itself.

private const val LATEST = "https://api.github.com/repos/mistrysiddh/agent-market/releases/latest"
private const val DOWNLOADS = "https://github.com/mistrysiddh/agent-market/releases/download/"
private const val JOB_ID = 1301
private const val WEEK_MS = 7L * 24 * 60 * 60 * 1000
private const val CHANNEL = "updates"
private val STORES = setOf("org.fdroid.fdroid", "org.fdroid.basic", "com.looker.droidify", "com.machiavelli.fdroid")

/** [sha256Url] is the checksum file next to the APK. Without it the app will not install the file itself. */
data class Release(val version: String, val url: String, val sha256Url: String?)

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

fun currentVersion(context: Context): String? =
    runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }.getOrNull()

private fun open(url: String): HttpURLConnection {
    val connection = URL(url).openConnection() as HttpURLConnection
    connection.connectTimeout = 10_000
    connection.readTimeout = 20_000
    connection.setRequestProperty("Accept", "application/vnd.github+json")
    return connection
}

/** Asks GitHub for the newest release. Throws when offline or when the release has no APK. */
private fun fetchLatest(): Release {
    val connection = open(LATEST)
    try {
        val json = JSONObject(connection.inputStream.bufferedReader().use { it.readText() })
        val assets = json.getJSONArray("assets")
        val urls = (0 until assets.length()).map { assets.getJSONObject(it).getString("browser_download_url") }
            .filter { it.startsWith(DOWNLOADS) }
        val apk = urls.firstOrNull { it.endsWith(".apk") } ?: error("This release has no APK")
        return Release(json.getString("tag_name").removePrefix("v"), apk, urls.firstOrNull { it == "$apk.sha256" })
    } finally {
        connection.disconnect()
    }
}

/** Downloads the APK into the app's cache and refuses it unless its SHA-256 matches the checksum file. */
private fun download(context: Context, release: Release): File {
    val dir = File(context.cacheDir, "updates").apply { mkdirs() }
    dir.listFiles()?.forEach { it.delete() }
    val sumConnection = open(release.sha256Url ?: error("No checksum file"))
    val expected = try {
        sumConnection.inputStream.bufferedReader().use { it.readText() }.trim().split(Regex("\\s+")).first().lowercase()
    } finally {
        sumConnection.disconnect()
    }
    require(expected.length == 64) { "The checksum file is not valid" }
    val file = File(dir, "Skills.md-v${release.version}.apk")
    val digest = MessageDigest.getInstance("SHA-256")
    val connection = open(release.url)
    try {
        connection.inputStream.use { input ->
            file.outputStream().use { output ->
                val buffer = ByteArray(64 * 1024)
                while (true) {
                    val n = input.read(buffer)
                    if (n < 0) break
                    digest.update(buffer, 0, n)
                    output.write(buffer, 0, n)
                }
            }
        }
    } finally {
        connection.disconnect()
    }
    val actual = digest.digest().joinToString("") { "%02x".format(it) }
    if (actual != expected) {
        file.delete()
        error("The download does not match its checksum")
    }
    return file
}

object Updates {
    var available by mutableStateOf<Release?>(null)
    var status by mutableStateOf<String?>(null)
    var busy by mutableStateOf(false)
    private var checked = false

    private fun installer(context: Context): String? = runCatching {
        if (Build.VERSION.SDK_INT >= 30) {
            context.packageManager.getInstallSourceInfo(context.packageName).installingPackageName
        } else {
            @Suppress("DEPRECATION")
            context.packageManager.getInstallerPackageName(context.packageName)
        }
    }.getOrNull()

    fun fromStore(context: Context) = installer(context) in STORES

    private fun prefs(context: Context) = context.getSharedPreferences("prefs", Context.MODE_PRIVATE)

    /** Looks once per app start. Failures are ignored: the next start tries again. */
    fun check(context: Context) {
        if (checked) return
        checked = true
        if (fromStore(context)) return
        look(context, announce = false)
    }

    /** The Check now button: same look, but it says what it found. */
    fun checkNow(context: Context) {
        if (busy) return
        if (fromStore(context)) {
            status = "Updates come from your app store."
            return
        }
        look(context, announce = true)
    }

    private fun look(context: Context, announce: Boolean) {
        val current = currentVersion(context) ?: return
        appScope.launch {
            if (announce) {
                busy = true
                status = "Checking..."
            }
            val result = runCatching { withContext(Dispatchers.IO) { fetchLatest() } }
            if (announce) busy = false
            result.onSuccess { release ->
                if (isNewer(release.version, current)) {
                    available = release
                    if (announce) status = "Version ${release.version} is out."
                } else if (announce) {
                    status = "You have the latest version ($current)."
                }
            }.onFailure { if (announce) status = "Could not check. Are you online?" }
        }
    }

    /**
     * Downloads the new version, checks its SHA-256 against the checksum file published with the release, and hands it
     * to Android's installer. Android still asks the person to confirm, and refuses a file signed with another key.
     */
    fun install(context: Context, release: Release) {
        if (busy) return
        if (release.sha256Url == null) {
            // Without a checksum there is nothing to verify, so leave it to the browser.
            runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(release.url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            return
        }
        if (Build.VERSION.SDK_INT >= 26 && !context.packageManager.canRequestPackageInstalls()) {
            status = "Allow installs from Skills.md in the settings that just opened, then tap Install again."
            runCatching {
                context.startActivity(
                    Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}"))
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                )
            }
            return
        }
        val app = context.applicationContext
        appScope.launch {
            busy = true
            status = "Downloading ${release.version}..."
            val file = runCatching { withContext(Dispatchers.IO) { download(app, release) } }
            busy = false
            file.onSuccess {
                status = "Checked. Android will ask you to confirm."
                val uri = FileProvider.getUriForFile(app, "${app.packageName}.updates", it)
                val intent = Intent(Intent.ACTION_VIEW)
                    .setDataAndType(uri, "application/vnd.android.package-archive")
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
                runCatching { context.startActivity(intent) }.onFailure { status = "Could not open the installer." }
            }.onFailure { status = "Download failed: ${it.message ?: "unknown error"}" }
        }
    }

    // --- Weekly check ---

    fun weeklyEnabled(context: Context) = prefs(context).getBoolean("weekly", true)

    /** Schedules the weekly job, or cancels it when the switch is off or an app store handles updates. */
    fun scheduleWeekly(context: Context) {
        runCatching {
            val scheduler = context.getSystemService(JobScheduler::class.java)
            if (!weeklyEnabled(context) || fromStore(context)) {
                scheduler.cancel(JOB_ID)
                return
            }
            if (scheduler.getPendingJob(JOB_ID) != null) return
            val job = JobInfo.Builder(JOB_ID, ComponentName(context, UpdateJob::class.java))
                .setPeriodic(WEEK_MS)
                .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                .setPersisted(true)
                .build()
            scheduler.schedule(job)
        }
    }

    /** Runs on the weekly job's own thread. Tells the person once per version. */
    fun weeklyCheck(context: Context) {
        if (!weeklyEnabled(context) || fromStore(context)) return
        val current = currentVersion(context) ?: return
        val release = fetchLatest()
        if (!isNewer(release.version, current)) return
        val prefs = prefs(context)
        if (prefs.getString("notifiedVersion", "") == release.version) return
        if (notify(context, release)) prefs.edit().putString("notifiedVersion", release.version).apply()
    }

    private fun canNotify(context: Context) =
        Build.VERSION.SDK_INT < 33 ||
            context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    /** Returns false when the person has not allowed notifications. */
    private fun notify(context: Context, release: Release): Boolean {
        if (!canNotify(context)) return false
        val manager = context.getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= 26) {
            manager.createNotificationChannel(NotificationChannel(CHANNEL, "App updates", NotificationManager.IMPORTANCE_DEFAULT))
        }
        val open = PendingIntent.getActivity(
            context, 0,
            Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val builder = if (Build.VERSION.SDK_INT >= 26) Notification.Builder(context, CHANNEL) else @Suppress("DEPRECATION") Notification.Builder(context)
        manager.notify(
            JOB_ID,
            builder.setSmallIcon(android.R.drawable.stat_sys_download_done)
                .setContentTitle("Skills.md ${release.version} is out")
                .setContentText("Open the app to install the update.")
                .setContentIntent(open)
                .setAutoCancel(true)
                .build(),
        )
        return true
    }

    /** Asks for the notification permission once, on Android 13 and newer, so the weekly check can speak up. */
    fun askNotifications(context: Context, launcher: ActivityResultLauncher<String>) {
        if (Build.VERSION.SDK_INT < 33 || fromStore(context) || canNotify(context)) return
        val prefs = prefs(context)
        if (prefs.getBoolean("askedNotifications", false)) return
        prefs.edit().putBoolean("askedNotifications", true).apply()
        launcher.launch(Manifest.permission.POST_NOTIFICATIONS)
    }
}

/** Install downloads and checks the file, then Android asks the person before installing. */
@Composable
fun UpdateBanner() {
    val context = LocalContext.current
    val release = Updates.available ?: return
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)
            .pixelBox(MaterialTheme.colorScheme.surface, pixel = 3.dp).padding(start = 12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Version ${release.version} is out", Modifier.weight(1f), style = MaterialTheme.typography.labelLarge)
            TextButton(onClick = { Updates.install(context, release) }, enabled = !Updates.busy) { Text("Install") }
            TextButton(onClick = { Updates.available = null }) { Text("Later") }
        }
        Updates.status?.let { Text(it, Modifier.padding(bottom = 8.dp, end = 12.dp), style = MaterialTheme.typography.labelMedium) }
    }
}

/** The Updates box in About: check now, install, and the weekly check switch. */
@Composable
fun UpdateSettings() {
    val context = LocalContext.current
    val store = remember { Updates.fromStore(context) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
    Column(
        Modifier.fillMaxWidth().pixelBox(MaterialTheme.colorScheme.surface).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text("Updates", style = MaterialTheme.typography.titleMedium)
        if (store) {
            Text("This copy came from an app store, which also delivers the updates.", style = MaterialTheme.typography.bodyMedium)
            return@Column
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Look for a new version", Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
            TextButton(onClick = { Updates.checkNow(context) }, enabled = !Updates.busy) { Text("Check now") }
        }
        Updates.status?.let { Text(it, style = MaterialTheme.typography.labelLarge) }
        Updates.available?.let { release ->
            TextButton(onClick = { Updates.install(context, release) }, enabled = !Updates.busy) { Text("Install ${release.version}") }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Check every week and send a notification", Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
            Switch(checked = Prefs.weekly, onCheckedChange = { on ->
                Prefs.setWeekly(context, on)
                if (on && Build.VERSION.SDK_INT >= 33) ask.launch(Manifest.permission.POST_NOTIFICATIONS)
            })
        }
    }
}
