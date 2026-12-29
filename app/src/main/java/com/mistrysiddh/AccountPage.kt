package com.mistrysiddh

import android.text.format.DateUtils
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.google.firebase.auth.FirebaseUser
import kotlinx.coroutines.launch

private const val NAME_LIMIT = 50
private const val BIO_LIMIT = 200

/** Everything for a signed-in user lives under Account: one menu, and a page for each item. */
@Composable
fun AccountPage() {
    val user = currentUser()
    var page by rememberSaveable { mutableStateOf("menu") }
    BackHandler(enabled = page != "menu") { page = "menu" }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (user == null) {
            if (page == "board") {
                BoardPage(null) { page = "menu" }
                return@Column
            }
            if (page == "about") {
                AboutPage { page = "menu" }
                return@Column
            }
            Text("Account", style = MaterialTheme.typography.headlineSmall)
            Text("Sign in to publish, like, comment and save.")
            SignInButtons()
            MenuRow("Leaderboard") { page = "board" }
            MenuRow("About") { page = "about" }
            return@Column
        }
        when (page) {
            "mine" -> MinePage(user) { page = "menu" }
            "saved" -> SavedPage(user) { page = "menu" }
            "replies" -> RepliesPage(user) { page = "menu" }
            "profile" -> ProfilePage(user) { page = "menu" }
            "linked" -> LinkedPage(user) { page = "menu" }
            "board" -> BoardPage(user.uid) { page = "menu" }
            "about" -> AboutPage { page = "menu" }
            "owner" -> if (user.isOwner()) OwnerPage { page = "menu" } else page = "menu"
            else -> MenuPage(user) { page = it }
        }
    }
}

@Composable
internal fun Header(title: String, onBack: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        TextButton(onClick = onBack, shape = MaterialTheme.shapes.small) { Text("< Back") }
        Text(title, style = MaterialTheme.typography.headlineSmall)
    }
}

@Composable
private fun MenuRow(label: String, detail: String? = null, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().pixelBox(MaterialTheme.colorScheme.surface).clickable(onClick = onClick).padding(horizontal = 20.dp, vertical = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
        detail?.let { Text(it, style = MaterialTheme.typography.labelLarge) }
        Text(" >")
    }
}

@Composable
private fun MenuPage(user: FirebaseUser, open: (String) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val activity = LocalActivity.current
    val profile = liveProfile(user.uid).items?.firstOrNull()
    val mine = liveMine(user.uid)
    val saved = liveSaved(user.uid).items.orEmpty()
    val stats = insight(mine, user.uid).value
    var confirmDelete by rememberSaveable { mutableStateOf(false) }
    val name = profile?.name?.takeIf { it.isNotBlank() } ?: user.displayName?.takeIf { it.isNotBlank() } ?: "User"

    Text("Account", style = MaterialTheme.typography.headlineSmall)
    Column(
        Modifier.fillMaxWidth().pixelBox(MaterialTheme.colorScheme.surface).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(name + if (user.isOwner()) " [OWNER]" else "", style = MaterialTheme.typography.titleLarge)
        user.email?.let { Text(it) }
        profile?.bio?.takeIf { it.isNotBlank() }?.let { Text(it, style = MaterialTheme.typography.bodyLarge) }
        Text(
            "${mine.size} posts   ${mine.sumOf { it.skill.likeCount }} likes   ${stats?.comments ?: "-"} comments",
            style = MaterialTheme.typography.labelLarge,
        )
        val likes = mine.sumOf { it.skill.likeCount }
        val score = scoreOf(mine.size, likes)
        val (level, next) = levelFor(score)
        val days = ageDays(user)
        val since = user.metadata?.creationTimestamp?.let {
            android.text.format.DateUtils.formatDateTime(context, it, android.text.format.DateUtils.FORMAT_SHOW_DATE or android.text.format.DateUtils.FORMAT_SHOW_YEAR)
        }
        Text(
            "${level.name}, $score points" + (next?.let { ", ${it.from - score} to ${it.name}" } ?: ""),
            style = MaterialTheme.typography.titleMedium,
        )
        Text(
            "${ageTitle(days)}: member for $days ${if (days == 1L) "day" else "days"}" + (since?.let { " (since $it)" } ?: ""),
            style = MaterialTheme.typography.labelLarge,
        )
        badges(mine.size, likes, days).takeIf { it.isNotEmpty() }?.let {
            Text("Badges: ${it.joinToString(", ")}", style = MaterialTheme.typography.labelLarge)
        }
    }
    MenuRow("My posts", "${mine.size}") { open("mine") }
    MenuRow("Saved", "${saved.size}") { open("saved") }
    MenuRow("Replies", stats?.replies?.size?.toString()) { open("replies") }
    MenuRow("Leaderboard") { open("board") }
    if (user.isOwner()) MenuRow("Owner panel") { open("owner") }
    MenuRow("Edit profile") { open("profile") }
    MenuRow("Linked accounts") { open("linked") }
    MenuRow("About") { open("about") }
    Row(
        Modifier.fillMaxWidth().pixelBox(MaterialTheme.colorScheme.surface).padding(horizontal = 20.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text("Dark mode", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
        Switch(checked = Prefs.dark, onCheckedChange = { Prefs.setDark(context, it) })
    }
    Button(onClick = { signOut() }, shape = MaterialTheme.shapes.small, modifier = Modifier.fillMaxWidth()) { Text("Sign out") }
    TextButton(onClick = { confirmDelete = true }, shape = MaterialTheme.shapes.small, modifier = Modifier.fillMaxWidth()) {
        Text("Delete account")
    }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Delete account?") },
            text = { Text("This permanently deletes your posts, saved items and profile, and removes your sign-in. Your comments and likes on other posts stay.") },
            confirmButton = {
                TextButton(onClick = {
                    confirmDelete = false
                    scope.launch {
                        deleteAccount(user)?.let { message -> toast(activity, message) }
                    }
                }) { Text("Delete") }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Cancel") } },
        )
    }
}

private fun toast(activity: android.app.Activity?, message: String) {
    activity?.let { android.widget.Toast.makeText(it, message, android.widget.Toast.LENGTH_LONG).show() }
}

@Composable
private fun PostRow(label: String, skill: Skill, onOpen: () -> Unit, action: String, onAction: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().pixelBox(MaterialTheme.colorScheme.surface).clickable(onClick = onOpen).padding(start = 20.dp, top = 8.dp, end = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.labelMedium)
            Text(skill.title, style = MaterialTheme.typography.titleMedium)
        }
        TextButton(onClick = onAction, shape = MaterialTheme.shapes.small) { Text(action) }
    }
}

private fun Section.label() = noun.replaceFirstChar { it.uppercase() }

@Composable
private fun MinePage(user: FirebaseUser, back: () -> Unit) {
    val activity = LocalActivity.current
    val mine = liveMine(user.uid)
    var openPost by rememberSaveable { mutableStateOf<String?>(null) }
    var deleting by rememberSaveable { mutableStateOf<String?>(null) }
    fun key(post: Mine) = "${post.section.path}/${post.skill.id}"

    Header("My posts", back)
    if (mine.isEmpty()) Text("Nothing published yet. Use Add to publish your first one.")
    mine.forEach { post ->
        PostRow(post.section.label(), post.skill, { openPost = key(post) }, "Delete") { deleting = key(post) }
    }
    mine.find { key(it) == openPost }?.let { SkillPopup(it.section, it.skill) { openPost = null } }
    mine.find { key(it) == deleting }?.let { post ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text("Delete this ${post.section.noun}?") },
            text = { Text(post.skill.title) },
            confirmButton = {
                TextButton(onClick = {
                    deletePost(post.section, post.skill.id, activity)
                    deleting = null
                }) { Text("Delete") }
            },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun SavedPage(user: FirebaseUser, back: () -> Unit) {
    val activity = LocalActivity.current
    val saved = liveSaved(user.uid).items.orEmpty()
    var open by rememberSaveable { mutableStateOf<String?>(null) }
    fun key(item: Saved) = "${item.section.path}/${item.skill.id}"

    Header("Saved", back)
    if (saved.isEmpty()) Text("Nothing saved yet. Open a card and tap Save.")
    saved.forEach { item ->
        PostRow(item.section.label(), item.skill, { open = key(item) }, "Remove") {
            setSaved(user, item.section, item.skill, false, activity)
        }
    }
    saved.find { key(it) == open }?.let { SkillPopup(it.section, it.skill) { open = null } }
}

@Composable
private fun RepliesPage(user: FirebaseUser, back: () -> Unit) {
    val mine = liveMine(user.uid)
    val insight = insight(mine, user.uid).value

    Header("Replies", back)
    Text("The latest comments from other people on your posts. Push alerts need a server, so they are not included.")
    when {
        insight == null -> Text("Loading...")
        insight.replies.isEmpty() -> Text("No comments from others yet.")
        else -> insight.replies.forEach {
            Column(
                Modifier.fillMaxWidth().pixelBox(MaterialTheme.colorScheme.surface).padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text("${it.author} on ${it.post}", style = MaterialTheme.typography.labelMedium)
                Text(it.text, style = MaterialTheme.typography.bodyLarge)
                if (it.time > 0) Text(DateUtils.getRelativeTimeSpanString(it.time).toString(), style = MaterialTheme.typography.labelSmall)
            }
        }
    }
}

@Composable
private fun ProfilePage(user: FirebaseUser, back: () -> Unit) {
    val activity = LocalActivity.current
    val profile = liveProfile(user.uid)
    var name by rememberSaveable { mutableStateOf<String?>(null) }
    var bio by rememberSaveable { mutableStateOf<String?>(null) }
    val colors = MaterialTheme.colorScheme

    Header("Edit profile", back)
    if (profile.items == null) {
        Text("Loading...")
        return
    }
    val saved = profile.items.first()
    val shownName = name ?: saved.name
    val shownBio = bio ?: saved.bio
    Text("Your name appears on new posts and comments. Leave it empty to use your sign-in name.")
    OutlinedTextField(
        value = shownName,
        onValueChange = { name = it.take(NAME_LIMIT) },
        placeholder = { Text(user.displayName ?: "Name") },
        singleLine = true,
        colors = noOutline(),
        modifier = Modifier.fillMaxWidth().pixelBox(colors.surface),
    )
    OutlinedTextField(
        value = shownBio,
        onValueChange = { bio = it.take(BIO_LIMIT) },
        placeholder = { Text("Short bio") },
        minLines = 3,
        colors = noOutline(),
        modifier = Modifier.fillMaxWidth().pixelBox(colors.surface),
    )
    Button(
        onClick = { saveProfile(user, shownName.trim(), shownBio.trim(), activity) { name = null; bio = null; back() } },
        shape = MaterialTheme.shapes.small,
        modifier = Modifier.fillMaxWidth(),
    ) { Text("Save") }
}

@Composable
private fun LinkedPage(user: FirebaseUser, back: () -> Unit) {
    val activity = LocalActivity.current
    val scope = rememberCoroutineScope()
    val linked = user.providerData.map { it.providerId }.filter { it != "firebase" }
    val canUnlink = linked.size > 1

    Header("Linked accounts", back)
    Text("Linked accounts open the same profile, posts and saved items.")
    listOf("google.com" to "Google", "github.com" to "GitHub").forEach { (id, label) ->
        val on = id in linked
        Row(
            Modifier.fillMaxWidth().pixelBox(MaterialTheme.colorScheme.surface).padding(start = 20.dp, top = 8.dp, end = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(label, style = MaterialTheme.typography.titleMedium)
                Text(if (on) "Linked" else "Not linked", style = MaterialTheme.typography.labelMedium)
            }
            when {
                !on -> TextButton(
                    onClick = {
                        activity?.let {
                            if (id == "github.com") linkGitHub(it, user) else scope.launch { signInWithGoogle(it, linkTo = user) }
                        }
                    },
                    shape = MaterialTheme.shapes.small,
                ) { Text("Link") }
                canUnlink -> TextButton(onClick = { unlinkProvider(user, id, activity) }, shape = MaterialTheme.shapes.small) { Text("Unlink") }
                else -> Text("Only login", Modifier.padding(end = 12.dp), style = MaterialTheme.typography.labelMedium)
            }
        }
    }
}

@Composable
private fun BoardPage(myUid: String?, back: () -> Unit) {
    val board = leaderboard().value

    Header("Leaderboard", back)
    Text("Posts are worth 10 points and each like 2. Levels: " + Levels.joinToString(", ") { "${it.name} ${it.from}" } + ".")
    when {
        board == null -> Text("Loading...")
        board.isEmpty() -> Text("No posts yet, so nobody is ranked.")
        else -> board.forEachIndexed { index, rank ->
            val me = rank.uid == myUid
            Row(
                Modifier.fillMaxWidth()
                    .pixelBox(if (me) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surface)
                    .padding(horizontal = 20.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val ink = if (me) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface
                Text("#${index + 1}", Modifier.padding(end = 12.dp), color = ink, style = MaterialTheme.typography.titleMedium)
                Column(Modifier.weight(1f)) {
                    Text(rank.name.ifBlank { "User" }, color = ink, style = MaterialTheme.typography.titleMedium)
                    Text("${levelFor(rank.score).first.name}: ${rank.posts} posts, ${rank.likes} likes", color = ink, style = MaterialTheme.typography.labelMedium)
                }
                Text("${rank.score}", color = ink, style = MaterialTheme.typography.titleLarge)
            }
        }
    }
}

/** Owner only: every post in the three lists, with totals, and a delete button for each. */
@Composable
private fun OwnerPage(back: () -> Unit) {
    val lists = Section.entries.map { it to liveSkills(it) }
    var openPost by rememberSaveable { mutableStateOf<String?>(null) }
    var deleting by rememberSaveable { mutableStateOf<String?>(null) }
    val activity = LocalActivity.current
    fun key(section: Section, skill: Skill) = "${section.path}/${skill.id}"
    val all = lists.flatMap { (section, live) -> live.items.orEmpty().map { Mine(section, it) } }

    Header("Owner panel", back)
    Text(
        "${all.size} posts: " + lists.joinToString(", ") { (section, live) -> "${live.items?.size ?: 0} ${section.path}" } +
            ". ${all.sumOf { it.skill.likeCount }} likes in total.",
    )
    OwnerExtras(all.toList(), activity)
    Heading("All posts")
    Text("Open a post to pin, feature, hide, edit or remove comments. Delete removes the post and its comments for everyone.")
    if (all.isEmpty()) Text("No posts yet.")
    all.forEach { post ->
        PostRow(
            (if (post.skill.pinned) "[PINNED] " else "") + (if (post.skill.featured) "[FEATURED] " else "") + (if (post.skill.hidden) "[HIDDEN] " else "") + post.section.label() + " by " + post.skill.author,
            post.skill,
            { openPost = key(post.section, post.skill) },
            "Delete",
        ) { deleting = key(post.section, post.skill) }
    }
    all.find { key(it.section, it.skill) == openPost }?.let { SkillPopup(it.section, it.skill) { openPost = null } }
    all.find { key(it.section, it.skill) == deleting }?.let { post ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text("Delete this ${post.section.noun}?") },
            text = { Text("${post.skill.title}, by ${post.skill.author}") },
            confirmButton = {
                TextButton(onClick = {
                    ownerDeletePost(post.section, post.skill.id, activity)
                    deleting = null
                }) { Text("Delete") }
            },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun Heading(text: String) = Text(text, Modifier.padding(top = 8.dp), style = MaterialTheme.typography.titleMedium)
