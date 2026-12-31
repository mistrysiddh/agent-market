package com.mistrysiddh

import androidx.compose.ui.text.style.TextOverflow
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.clickable
import androidx.compose.foundation.selection.selectable
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog

@Composable
fun SkillsPage(section: Section, skills: Live<Skill>, query: String, onOpen: (Skill) -> Unit) {
    var sort by rememberSaveable { mutableStateOf(0) }
    var tag by rememberSaveable { mutableStateOf("") }
    val user = currentUser()
    val myLikes = liveMyLikes(user?.uid).items.orEmpty().toSet()
    val wanted = query.trim()
    val now = System.currentTimeMillis()
    // The tags people use most, as filter chips. A chosen tag that is no longer in this list is ignored.
    val topTags = skills.items.orEmpty().filter { !it.hidden }.flatMap { it.tags }
        .groupingBy { it }.eachCount().entries
        .sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { it.key })
        .take(12).map { it.key }
    val activeTag = tag.takeIf { it in topTags }
    // The list arrives newest first. The sorts are stable, so ties stay newest first.
    val shown = skills.items.orEmpty()
        .filter {
            it.title.contains(wanted, true) || it.description.contains(wanted, true) ||
                it.tags.any { t -> t.contains(wanted.removePrefix("#"), true) }
        }
        .filter { activeTag == null || activeTag in it.tags }
        // Hidden posts stay visible to the owner and to their own author.
        .filter { !it.hidden || user.isOwner() || it.authorId == user?.uid }
        .let { list ->
            when (sort) {
                1 -> list.sortedByDescending { it.likeCount }
                2 -> list.sortedByDescending { trendingScore(it, now) }
                else -> list
            }
        }
        // Pinned posts stay on top. The sort is stable, so the order inside each group is kept.
        .sortedByDescending { it.pinned }

    val message = when {
        skills.error != null -> "Could not load ${section.path}: ${skills.error}"
        skills.items == null -> "Loading..."
        skills.items.isEmpty() -> "No ${section.noun}s yet. Publish the first one from Add."
        shown.isEmpty() -> "No ${section.noun}s match your search."
        else -> null
    }
    Column(Modifier.fillMaxSize()) {
    Row(Modifier.padding(start = 16.dp, top = 4.dp, end = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf("New", "Top", "Trending").forEachIndexed { index, label ->
            val on = index == sort
            Text(
                label,
                color = if (on) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                modifier = Modifier
                    .pixelBox(if (on) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surface, pixel = 3.dp)
                    .selectable(selected = on, role = Role.Tab) { sort = index }
                    .padding(horizontal = 12.dp, vertical = 6.dp),
            )
        }
    }
    TagFilter(topTags, activeTag) { tag = it.orEmpty() }
    StaffPicks(shown.filter { it.featured }, onOpen)
    if (message != null) {
        Text(message, Modifier.padding(24.dp))
    }
    LazyColumn(
        modifier = Modifier.weight(1f).fillMaxWidth(),
        contentPadding = PaddingValues(start = 16.dp, top = 16.dp, end = 16.dp, bottom = 88.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        items(shown, key = { it.id }) { skill -> SkillCard(section, skill, skill.id in myLikes) { onOpen(skill) } }
    }
    }
}

@Composable
private fun SkillCard(section: Section, skill: Skill, liked: Boolean, onOpen: () -> Unit) {
    Column(
        Modifier
            .fillMaxWidth()
            .pixelBox(MaterialTheme.colorScheme.surface)
            .clickable(onClick = onOpen)
            .padding(start = 20.dp, top = 18.dp, end = 20.dp, bottom = 8.dp),
    ) {
        Text(skill.title, style = MaterialTheme.typography.titleLarge)
        Text(
            skill.description,
            Modifier.padding(top = 6.dp),
            maxLines = 3,
            overflow = TextOverflow.Ellipsis,
            style = MaterialTheme.typography.bodyLarge,
        )
        Text(byLine(skill), Modifier.padding(top = 6.dp), style = MaterialTheme.typography.labelMedium)
        TagLine(skill.tags, Modifier.padding(top = 4.dp))
        Reactions(section, skill, skill.likeCount, liked, skill.commentCount, onComments = onOpen)
    }
}

@Composable
private fun Reactions(section: Section, skill: Skill, likeCount: Long, liked: Boolean, commentCount: Long, onComments: () -> Unit) {
    val ink = MaterialTheme.colorScheme.onSurface
    val user = currentUser()
    val activity = LocalActivity.current
    Row(verticalAlignment = Alignment.CenterVertically) {
        TextButton(
            // Liking needs an account. A signed-out tap leads to the popup, which has the sign-in buttons.
            onClick = {
                when {
                    user == null -> onComments()
                    !liked && skill.authorId == user.uid -> Session.say("You can't like your own post")
                    else -> setLike(section, skill.id, user, !liked, activity)
                }
            },
            shape = MaterialTheme.shapes.small,
            contentPadding = PaddingValues(end = 16.dp),
        ) {
            PixelIcon(if (liked) PixelIcons.heartFull else PixelIcons.heartEmpty, ink, if (liked) "Unlike" else "Like")
            Text("$likeCount", Modifier.padding(start = 8.dp))
        }
        TextButton(onClick = onComments, shape = MaterialTheme.shapes.small) {
            PixelIcon(PixelIcons.comment, ink, "Comments")
            Text("$commentCount", Modifier.padding(start = 8.dp))
        }
    }
}

/** The popup for one card: full text, likes and comments. */
@Composable
fun SkillPopup(section: Section, skill: Skill, onClose: () -> Unit) {
    var draft by rememberSaveable { mutableStateOf("") }
    val colors = MaterialTheme.colorScheme
    val user = currentUser()
    val activity = LocalActivity.current
    val comments = liveComments(section, skill.id)

    Dialog(onDismissRequest = onClose) {
        Column(
            Modifier
                .fillMaxWidth()
                .pixelBox(colors.surface, pixel = 5.dp)
                .padding(5.dp)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(skill.title, Modifier.weight(1f), style = MaterialTheme.typography.headlineSmall)
                IconButton(onClick = onClose) {
                    PixelIcon(PixelIcons.close, colors.onSurface, "Close", size = 18.dp)
                }
            }
            Text(skill.description, style = MaterialTheme.typography.bodyLarge)
            Text(byLine(skill), Modifier.padding(top = 6.dp), style = MaterialTheme.typography.labelMedium)
            TagLine(skill.tags, Modifier.padding(top = 4.dp))
            CopyShareButtons(skill)
            Row(verticalAlignment = Alignment.CenterVertically) {
                val likes = liveLikes(section, skill.id).items
                Reactions(
                    section, skill,
                    likeCount = likes?.size?.toLong() ?: skill.likeCount,
                    liked = user != null && user.uid in likes.orEmpty(),
                    commentCount = comments.items?.size?.toLong() ?: skill.commentCount,
                    onComments = {},
                )
                if (user != null) SaveButton(section, skill, user, activity)
                if (user != null && !user.isOwner() && skill.authorId != user.uid) ReportButton(section, skill, user, activity)
            }
            HorizontalDivider(thickness = 4.dp)
            comments.error?.let { Text("Could not load comments: $it", Modifier.padding(top = 8.dp)) }
            if (comments.items?.isEmpty() == true) {
                Text("No comments yet.", Modifier.padding(top = 8.dp))
            }
            comments.items.orEmpty().forEach {
                Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("${it.author}: ${it.text}", Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                    if (user.isOwner()) {
                        IconButton(onClick = { ownerDeleteComment(section, skill.id, it.id, activity) }) {
                            PixelIcon(PixelIcons.close, colors.onSurface, "Delete comment", size = 14.dp)
                        }
                    }
                }
            }
            if (user.isOwner()) OwnerTools(section, skill, activity, onClose)
            if (user == null) {
                Text("Sign in to like or comment.", Modifier.padding(vertical = 8.dp))
                SignInButtons()
            } else {
                OutlinedTextField(
                    value = draft,
                    onValueChange = { draft = it.take(1000) },
                    placeholder = { Text("Add a comment") },
                    colors = noOutline(),
                    modifier = Modifier.fillMaxWidth().padding(top = 12.dp).pixelBox(colors.surface),
                    trailingIcon = {
                        IconButton(
                            onClick = {
                                addComment(section, skill.id, user, draft.trim(), activity)
                                draft = ""
                            },
                            enabled = draft.isNotBlank(),
                        ) {
                            val ink = if (draft.isNotBlank()) colors.onSurface else colors.onSurface.copy(alpha = 0.3f)
                            PixelIcon(PixelIcons.send, ink, "Post comment", size = 18.dp)
                        }
                    },
                )
            }
        }
    }
}

/** Hides the smooth outline of a text field, so the pixel box is the only border. */
@Composable
fun noOutline() = OutlinedTextFieldDefaults.colors(
    focusedBorderColor = Color.Transparent,
    unfocusedBorderColor = Color.Transparent,
)

/** Bookmarks the card on the Account page. */
@Composable
private fun SaveButton(section: Section, skill: Skill, user: User, activity: android.app.Activity?) {
    val saved = liveSaved(user.uid).items.orEmpty().any { it.section == section && it.skill.id == skill.id }
    TextButton(onClick = { setSaved(user, section, skill, !saved, activity) }, shape = MaterialTheme.shapes.small) {
        PixelIcon(if (saved) PixelIcons.bookmarkFull else PixelIcons.bookmark, MaterialTheme.colorScheme.onSurface, if (saved) "Unsave" else "Save")
        Text(if (saved) "Saved" else "Save", Modifier.padding(start = 8.dp))
    }
}

/** "by Name", with tags for pinned, hidden, owner, verified and edited. */
fun byLine(skill: Skill): String = buildString {
    if (skill.pinned) append("[PINNED] ")
    if (skill.hidden) append("[HIDDEN] ")
    append("by ${skill.author}")
    if (skill.authorId.isNotBlank() && skill.authorId == Config.ownerId) append(" [OWNER]") else if (skill.authorId in Config.verified) append(" [VERIFIED]")
    if (skill.edited) append(" (edited by owner)")
}
