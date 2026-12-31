package com.mistrysiddh

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp

// Copy and share a post, and the tags that sort the lists.

const val MAX_TAGS = 5
private const val TAG_LENGTH = 20

/**
 * Turns what the person typed ("#Coding, security  AI") into clean tags: lowercase letters, digits and dashes,
 * at most [MAX_TAGS] of up to 20 characters. The database cleans tags the same way, so it has the last word.
 */
fun parseTags(input: String): List<String> = input.split(',', ' ', '\n', '\t')
    .map { word -> word.lowercase().filter { it in 'a'..'z' || it in '0'..'9' || it == '-' }.take(TAG_LENGTH) }
    .filter { it.isNotEmpty() }
    .distinct()
    .take(MAX_TAGS)

/** Puts the post's text on the clipboard, ready to paste into an agent. */
fun copyPost(context: Context, skill: Skill) {
    val clipboard = context.getSystemService(ClipboardManager::class.java)
    clipboard.setPrimaryClip(ClipData.newPlainText(skill.title, skill.description))
    Session.say("Copied")
}

/** Opens Android's share sheet with the title, the text and the tags. */
fun sharePost(context: Context, skill: Skill) {
    val text = buildString {
        append(skill.title).append("\n\n").append(skill.description)
        if (skill.tags.isNotEmpty()) append("\n\n").append(skill.tags.joinToString(" ") { "#$it" })
        append("\n\nShared from Skills.md: https://github.com/mistrysiddh/agent-market")
    }
    val send = Intent(Intent.ACTION_SEND)
        .setType("text/plain")
        .putExtra(Intent.EXTRA_SUBJECT, skill.title)
        .putExtra(Intent.EXTRA_TEXT, text)
    runCatching { context.startActivity(Intent.createChooser(send, "Share")) }
}

/** "#coding  #security" under a post. Draws nothing when there are no tags. */
@Composable
fun TagLine(tags: List<String>, modifier: Modifier = Modifier) {
    if (tags.isEmpty()) return
    Text(tags.joinToString("  ") { "#$it" }, modifier, style = MaterialTheme.typography.labelMedium)
}

@Composable
fun CopyShareButtons(skill: Skill) {
    val context = LocalContext.current
    val ink = MaterialTheme.colorScheme.onSurface
    Row {
        TextButton(onClick = { copyPost(context, skill) }, shape = MaterialTheme.shapes.small) {
            PixelIcon(PixelIcons.copy, ink, "Copy")
            Text("Copy", Modifier.padding(start = 8.dp))
        }
        TextButton(onClick = { sharePost(context, skill) }, shape = MaterialTheme.shapes.small) {
            PixelIcon(PixelIcons.share, ink, "Share")
            Text("Share", Modifier.padding(start = 8.dp))
        }
    }
}

/** One chip per tag in use. Tapping a chip filters the list, and tapping it again clears the filter. */
@Composable
fun TagFilter(tags: List<String>, selected: String?, onSelect: (String?) -> Unit) {
    if (tags.isEmpty()) return
    val colors = MaterialTheme.colorScheme
    Row(
        Modifier.horizontalScroll(rememberScrollState()).padding(start = 16.dp, top = 8.dp, end = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        tags.forEach { tag ->
            val on = tag == selected
            Text(
                "#$tag",
                color = if (on) colors.onPrimary else colors.onSurface,
                maxLines = 1,
                modifier = Modifier
                    .pixelBox(if (on) colors.primary else colors.surface, pixel = 3.dp)
                    .selectable(selected = on, role = Role.Tab) { onSelect(if (on) null else tag) }
                    .padding(horizontal = 12.dp, vertical = 6.dp),
            )
        }
    }
}
