package com.mistrysiddh

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp

// What changed in each version. Newest first. Add an entry here for every release.

data class Change(val version: String, val date: String, val notes: List<String>)

val Changelog = listOf(
    Change(
        "1.4.1", "2026-12-31",
        listOf("Join the community: a WhatsApp group button on the Skills.md, Prompts and MCP Server lists."),
    ),
    Change(
        "1.4.0", "2026-12-31",
        listOf(
            "What's new catalog in About, and a note the first time you open an updated app.",
            "The update banner can now download and install the new version. The file is checked against its SHA-256 first.",
            "Check now button in About.",
            "Weekly update check with a notification. Switch it off in About.",
        ),
    ),
    Change(
        "1.3.0", "2026-12-31",
        listOf(
            "Copy and Share buttons on every post.",
            "Tags: add up to 5 per post, filter lists by tag, and search finds tags.",
        ),
    ),
    Change(
        "1.2.0", "2026-12-30",
        listOf(
            "Update notice for direct downloads.",
            "Lighter data use: lists refresh every minute, an open post every few seconds.",
            "You cannot like your own post. Limits: 10 posts a day and 30 comments an hour.",
            "Security fixes.",
        ),
    ),
    Change(
        "1.1.0", "2026-12-29",
        listOf(
            "Rebuilt without Firebase or Google libraries. Data lives on Supabase and login is GitHub.",
            "Live lists, a server-side leaderboard and owner rules in the database.",
        ),
    ),
    Change(
        "1.0.1", "2026-12-29",
        listOf("Release build, announcement banner with a close button and timer, Apache-2.0 license."),
    ),
)

/** Every version with its notes, for the About page. */
@Composable
fun ChangelogList() {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Changelog.forEach { change ->
            Column(
                Modifier.fillMaxWidth().pixelBox(MaterialTheme.colorScheme.surface).padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text("${change.version}   ${change.date}", style = MaterialTheme.typography.titleMedium)
                change.notes.forEach { Text("- $it", style = MaterialTheme.typography.bodyMedium) }
            }
        }
    }
}

/** Shown once after the app was installed or updated to a version the person has not seen yet. */
@Composable
fun WhatsNewDialog() {
    val context = LocalContext.current
    val version = remember { currentVersion(context) }
    val entry = Changelog.firstOrNull { it.version == version }
    var show by remember { mutableStateOf(version != null && Prefs.seenVersion != version) }
    if (!show) return
    if (entry == null) {
        // A version without notes: remember it and say nothing.
        Prefs.markSeen(context, version.orEmpty())
        return
    }
    AlertDialog(
        onDismissRequest = {
            Prefs.markSeen(context, entry.version)
            show = false
        },
        confirmButton = {
            TextButton(onClick = {
                Prefs.markSeen(context, entry.version)
                show = false
            }) { Text("OK") }
        },
        title = { Text("What's new in ${entry.version}") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                entry.notes.forEach { Text("- $it", style = MaterialTheme.typography.bodyMedium) }
            }
        },
    )
}
