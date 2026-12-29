package com.mistrysiddh

import android.app.Activity
import android.content.Intent
import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.material3.IconButton
import androidx.compose.ui.platform.LocalContext
import androidx.compose.foundation.selection.selectable
import androidx.compose.ui.semantics.Role
import kotlinx.coroutines.delay
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import org.json.JSONArray
import kotlinx.coroutines.launch
import org.json.JSONObject

// ---- Settings everybody reads: the announcement banner, the verified list and who the owner is

/** Live app-wide settings. [start] begins fetching them once, for the life of the app. */
object Config {
    /** The account that moderates. It is set in the database, never in the app. */
    var ownerId by mutableStateOf("")

    var announcement by mutableStateOf("")

    /** When the announcement ends, in milliseconds. 0 means it stays until cleared. */
    var announcementExpires by mutableStateOf(0L)

    /** The announcement's publish time. It identifies the announcement, for "closed by this user". */
    var announcementId by mutableStateOf(0L)

    /** Verified user ids, mapped to the name they had when verified. */
    var verified by mutableStateOf(emptyMap<String, String>())
    private var started = false

    private suspend fun fetch() {
        ownerId = rows("owner?select=id").firstOrNull()?.optString("id").orEmpty()
        val note = rows("announcement?id=eq.1").firstOrNull()
        announcement = note?.optString("text").orEmpty()
        announcementExpires = if (note == null || note.isNull("expires_at")) 0L else parseTime(note.optString("expires_at"))
        announcementId = note?.let { parseTime(it.optString("updated_at")) } ?: 0L
        verified = rows("verified?select=user_id,name").associate { it.getString("user_id") to it.optString("name") }
    }

    fun start() {
        if (started) return
        started = true
        appScope.launch {
            while (true) {
                val seen = Poll.version
                if (Poll.foreground) runCatching { fetch() }
                val until = System.currentTimeMillis() + 15_000
                while (System.currentTimeMillis() < until && Poll.version == seen) delay(500)
            }
        }
    }
}

// ---- Owner writes. The database lets only the owner do each of these.

fun setFlag(section: Section, id: String, field: String, value: Boolean, activity: Activity?) = write(activity) {
    api("POST", "/rest/v1/rpc/set_post_flag", JSONObject().put("p_id", id).put("p_field", field).put("p_value", value).toString())
}

fun ownerEdit(section: Section, id: String, title: String, description: String, activity: Activity?, onDone: () -> Unit) =
    write(activity, done = onDone) {
        api("POST", "/rest/v1/rpc/owner_edit_post", JSONObject().put("p_id", id).put("p_title", title).put("p_description", description).toString())
    }

private fun say(activity: Activity?, message: String) = Session.say(message)

/** Publishes the banner. [lastsMillis] of 0 keeps it up until cleared; otherwise it ends by itself after that long. */
fun setAnnouncement(text: String, lastsMillis: Long, activity: Activity?) = write(activity, done = {
    say(activity, if (text.isBlank()) "Announcement cleared" else "Announcement published")
}) {
    val ends = if (text.isNotBlank() && lastsMillis > 0) isoTime(System.currentTimeMillis() + lastsMillis) else JSONObject.NULL
    api("POST", "/rest/v1/rpc/set_announcement", JSONObject().put("p_text", text).put("p_expires", ends).toString())
}

fun setVerified(uid: String, name: String, on: Boolean, activity: Activity?) = write(activity, done = {
    say(activity, if (on) "$name is verified" else "$name is no longer verified")
}) {
    if (on) {
        api("POST", "/rest/v1/verified", JSONObject().put("user_id", uid).put("name", name).toString(), prefer = "resolution=merge-duplicates")
    } else {
        api("DELETE", "/rest/v1/verified?user_id=eq.$uid")
    }
}

data class Blocked(val uid: String, val name: String)

fun blockUser(uid: String, name: String, activity: Activity?) = write(activity, done = { say(activity, "$name is blocked") }) {
    api("POST", "/rest/v1/blocked", JSONObject().put("user_id", uid).put("name", name).toString(), prefer = "resolution=merge-duplicates")
}

fun unblockUser(uid: String, activity: Activity?) = write(activity) {
    api("DELETE", "/rest/v1/blocked?user_id=eq.$uid")
}

@Composable
fun liveBlocked(): Live<Blocked> = live("blocked") {
    rows("blocked?order=created_at.desc").map { Blocked(it.getString("user_id"), it.optString("name")) }
}

data class Report(val id: String, val section: Section, val postId: String, val title: String, val reason: String)

fun reportPost(section: Section, skill: Skill, user: User, reason: String, activity: Activity?) =
    write(activity, done = { say(activity, "Reported. Thank you.") }) {
        val body = JSONObject().put("section", section.path).put("post_id", skill.id).put("title", skill.title).put("reason", reason)
        api("POST", "/rest/v1/reports", body.toString())
    }

fun dismissReport(id: String, activity: Activity?) = write(activity) {
    api("DELETE", "/rest/v1/reports?id=eq.$id")
}

@Composable
fun liveReports(): Live<Report> = live("reports") {
    rows("reports?order=created_at.desc").map {
        Report(
            it.getString("id"),
            Section.entries.firstOrNull { s -> s.path == it.optString("section") } ?: Section.Skills,
            it.optString("post_id"),
            it.optString("title"),
            it.optString("reason"),
        )
    }
}

/** Every post as JSON text, for a backup. */
fun exportText(posts: List<Mine>): String {
    val all = JSONArray()
    posts.forEach { (section, post) ->
        all.put(
            JSONObject().put("section", section.path).put("id", post.id).put("title", post.title)
                .put("description", post.description).put("author", post.author).put("authorId", post.authorId)
                .put("likes", post.likeCount).put("created", post.created),
        )
    }
    return all.toString(2)
}

fun shareExport(activity: Activity?, text: String) {
    val send = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_SUBJECT, "Skills.md backup")
        putExtra(Intent.EXTRA_TEXT, text)
    }
    activity?.startActivity(Intent.createChooser(send, "Export backup"))
}

// ---- What everybody sees

/** The banner everyone sees. It goes away when its time is up, and each user can close it. */
@Composable
fun AnnouncementBanner() {
    val context = LocalContext.current
    val text = Config.announcement
    val expires = Config.announcementExpires
    var now by remember { mutableStateOf(System.currentTimeMillis()) }
    // Wake up when the time is up, so the banner leaves without a refresh.
    LaunchedEffect(expires) {
        if (expires > 0) {
            val wait = expires - System.currentTimeMillis()
            if (wait > 0) delay(wait)
            now = System.currentTimeMillis()
        }
    }
    val over = expires in 1..now
    val closed = Config.announcementId != 0L && Prefs.dismissedAnnouncement == Config.announcementId
    if (text.isBlank() || over || closed) return
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .pixelBox(MaterialTheme.colorScheme.primary, pixel = 3.dp)
            .padding(start = 12.dp, top = 2.dp, bottom = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text,
            Modifier.weight(1f),
            color = MaterialTheme.colorScheme.onPrimary,
            style = MaterialTheme.typography.labelLarge,
        )
        IconButton(onClick = { Prefs.dismissAnnouncement(context, Config.announcementId) }) {
            PixelIcon(PixelIcons.close, MaterialTheme.colorScheme.onPrimary, "Close announcement", size = 14.dp)
        }
    }
}

@Composable
fun StaffPicks(picks: List<Skill>, onOpen: (Skill) -> Unit) {
    if (picks.isEmpty()) return
    Text("Staff picks", Modifier.padding(start = 16.dp, top = 8.dp), style = MaterialTheme.typography.titleMedium)
    Row(
        Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        picks.forEach {
            Text(
                it.title,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .widthIn(max = 180.dp)
                    .pixelBox(MaterialTheme.colorScheme.surface, pixel = 3.dp)
                    .clickable { onOpen(it) }
                    .padding(horizontal = 12.dp, vertical = 6.dp),
            )
        }
    }
}

/** Lets any signed-in user flag a post for the owner. */
@Composable
fun ReportButton(section: Section, skill: Skill, user: User, activity: Activity?) {
    var open by rememberSaveable { mutableStateOf(false) }
    var reason by rememberSaveable { mutableStateOf("") }
    TextButton(onClick = { open = true }, shape = MaterialTheme.shapes.small) { Text("Report") }
    if (open) {
        AlertDialog(
            onDismissRequest = { open = false },
            title = { Text("Report this ${section.noun}?") },
            text = {
                OutlinedTextField(
                    value = reason,
                    onValueChange = { reason = it.take(200) },
                    placeholder = { Text("What is wrong with it?") },
                )
            },
            confirmButton = {
                TextButton(
                    enabled = reason.isNotBlank(),
                    onClick = {
                        reportPost(section, skill, user, reason.trim(), activity)
                        reason = ""
                        open = false
                    },
                ) { Text("Send") }
            },
            dismissButton = { TextButton(onClick = { open = false }) { Text("Cancel") } },
        )
    }
}

// ---- Owner only: buttons inside the post popup

@Composable
private fun OwnerButton(label: String, onClick: () -> Unit) {
    TextButton(onClick = onClick, shape = MaterialTheme.shapes.small, contentPadding = PaddingValues(horizontal = 8.dp)) { Text(label) }
}

@Composable
fun OwnerTools(section: Section, skill: Skill, activity: Activity?, onClose: () -> Unit) {
    var editing by rememberSaveable { mutableStateOf(false) }
    var title by rememberSaveable(skill.id) { mutableStateOf(skill.title) }
    var description by rememberSaveable(skill.id) { mutableStateOf(skill.description) }
    val author = skill.authorId.isNotBlank() && skill.authorId != Config.ownerId
    val verified = skill.authorId in Config.verified

    Column(Modifier.padding(top = 8.dp)) {
        Row {
            OwnerButton(if (skill.pinned) "Unpin" else "Pin") { setFlag(section, skill.id, "pinned", !skill.pinned, activity) }
            OwnerButton(if (skill.featured) "Unfeature" else "Feature") { setFlag(section, skill.id, "featured", !skill.featured, activity) }
            OwnerButton(if (skill.hidden) "Unhide" else "Hide") { setFlag(section, skill.id, "hidden", !skill.hidden, activity) }
            OwnerButton("Edit") { editing = true }
        }
        Row {
            if (author) {
                OwnerButton("Block author") { blockUser(skill.authorId, skill.author, activity) }
                OwnerButton(if (verified) "Unverify" else "Verify") { setVerified(skill.authorId, skill.author, !verified, activity) }
            }
            OwnerButton("Delete post") {
                ownerDeletePost(section, skill.id, activity)
                onClose()
            }
        }
    }
    if (editing) {
        AlertDialog(
            onDismissRequest = { editing = false },
            title = { Text("Edit this ${section.noun}") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(title, { title = it.take(80) }, label = { Text("Title") })
                    OutlinedTextField(description, { description = it.take(4000) }, label = { Text("Text") }, minLines = 3, maxLines = 8)
                }
            },
            confirmButton = {
                TextButton(
                    enabled = title.isNotBlank() && description.isNotBlank(),
                    onClick = { ownerEdit(section, skill.id, title.trim(), description.trim(), activity) { editing = false } },
                ) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { editing = false }) { Text("Cancel") } },
        )
    }
}

// ---- Owner only: the panel sections

@Composable
private fun Heading(text: String) = Text(text, Modifier.padding(top = 8.dp), style = MaterialTheme.typography.titleMedium)

@Composable
private fun Line(text: String, action: String, onAction: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().pixelBox(MaterialTheme.colorScheme.surface).padding(start = 16.dp, top = 4.dp, end = 4.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(text, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
        TextButton(onClick = onAction, shape = MaterialTheme.shapes.small) { Text(action) }
    }
}

/** Dashboard, announcement, reports, blocked and verified lists, and export. [all] is every post in all three lists. */
@Composable
fun OwnerExtras(all: List<Mine>, activity: Activity?) {
    val reports = liveReports()
    val blocked = liveBlocked()
    var note by rememberSaveable { mutableStateOf(Config.announcement) }
    var lasts by rememberSaveable { mutableStateOf(2) }
    val day = 24L * 60 * 60 * 1000
    val now = System.currentTimeMillis()
    val perDay = (0 until 7).map { d -> all.count { now - it.skill.created in (d * day) until ((d + 1) * day) } }
    val topLiked = all.sortedByDescending { it.skill.likeCount }.take(3).filter { it.skill.likeCount > 0 }
    val topAuthors = all.groupBy { it.skill.authorId }.entries.sortedByDescending { it.value.size }.take(3)

    Heading("Dashboard")
    Text(
        "Posts per day, today first: ${perDay.joinToString(", ")}\n" +
            "Most liked: " + (topLiked.joinToString(", ") { "${it.skill.title} (${it.skill.likeCount})" }.ifBlank { "none yet" }) + "\n" +
            "Most active: " + (topAuthors.joinToString(", ") { "${it.value.first().skill.author} (${it.value.size})" }.ifBlank { "none yet" }) + "\n" +
            "Pinned ${all.count { it.skill.pinned }}, featured ${all.count { it.skill.featured }}, hidden ${all.count { it.skill.hidden }}. " +
            "Open reports ${reports.items?.size ?: 0}, blocked ${blocked.items?.size ?: 0}, verified ${Config.verified.size}.",
        style = MaterialTheme.typography.bodyMedium,
    )

    Heading("Announcement")
    Text(
        "Shown at the top of the app for everyone. They can close it, and it ends by itself after the time you pick.",
        style = MaterialTheme.typography.bodyMedium,
    )
    OutlinedTextField(note, { note = it.take(200) }, Modifier.fillMaxWidth(), placeholder = { Text("Message") })
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
        durations.forEachIndexed { index, (label, _) ->
            val on = index == lasts
            Text(
                label,
                color = if (on) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                modifier = Modifier
                    .pixelBox(if (on) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surface, pixel = 3.dp)
                    .selectable(selected = on, role = Role.Tab) { lasts = index }
                    .padding(horizontal = 10.dp, vertical = 6.dp),
            )
        }
    }
    val live = Config.announcement.isNotBlank() && Config.announcementExpires.let { it == 0L || it > System.currentTimeMillis() }
    Text(
        if (!live) "No announcement is showing."
        else "Showing now. " + (Config.announcementExpires.takeIf { it > 0 }
            ?.let { "Ends " + android.text.format.DateUtils.getRelativeTimeSpanString(it, System.currentTimeMillis(), android.text.format.DateUtils.MINUTE_IN_MILLIS) }
            ?: "It stays until you clear it."),
        style = MaterialTheme.typography.labelLarge,
    )
    Row {
        TextButton(onClick = { setAnnouncement(note.trim(), durations[lasts].second, activity) }, shape = MaterialTheme.shapes.small) { Text("Publish") }
        TextButton(onClick = { note = ""; setAnnouncement("", 0, activity) }, shape = MaterialTheme.shapes.small) { Text("Clear") }
    }

    Heading("Reports")
    reports.error?.let { Text("Could not load reports: $it") }
    if (reports.items?.isEmpty() == true) Text("No open reports.", style = MaterialTheme.typography.bodyMedium)
    reports.items.orEmpty().forEach { report ->
        Column(Modifier.fillMaxWidth().pixelBox(MaterialTheme.colorScheme.surface).padding(start = 16.dp, top = 8.dp, end = 4.dp, bottom = 4.dp)) {
            Text("${report.section.noun}: ${report.title}", style = MaterialTheme.typography.titleSmall)
            Text(report.reason, style = MaterialTheme.typography.bodyMedium)
            Row {
                OwnerButton("Hide post") {
                    setFlag(report.section, report.postId, "hidden", true, activity)
                    dismissReport(report.id, activity)
                }
                OwnerButton("Dismiss") { dismissReport(report.id, activity) }
            }
        }
    }

    Heading("Blocked users")
    if (blocked.items?.isEmpty() == true) Text("Nobody is blocked.", style = MaterialTheme.typography.bodyMedium)
    blocked.items.orEmpty().forEach { Line(it.name.ifBlank { it.uid }, "Unblock") { unblockUser(it.uid, activity) } }

    Heading("Verified users")
    if (Config.verified.isEmpty()) Text("Nobody is verified. Open one of their posts and tap Verify.", style = MaterialTheme.typography.bodyMedium)
    Config.verified.forEach { (uid, name) -> Line(name.ifBlank { uid }, "Remove") { setVerified(uid, name, false, activity) } }

    Heading("Backup")
    Text("Shares every post, with its text and likes, as JSON. Comments are not included.", style = MaterialTheme.typography.bodyMedium)
    TextButton(onClick = { shareExport(activity, exportText(all)) }, shape = MaterialTheme.shapes.small) { Text("Export all posts") }
}

/** How long a new announcement lasts: a label and milliseconds, where 0 means until cleared. */
private val durations = listOf(
    "1 hour" to 60L * 60 * 1000,
    "6 hours" to 6L * 60 * 60 * 1000,
    "24 hours" to 24L * 60 * 60 * 1000,
    "7 days" to 7L * 24 * 60 * 60 * 1000,
    "No end" to 0L,
)
