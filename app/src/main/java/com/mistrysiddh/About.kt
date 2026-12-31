package com.mistrysiddh

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp

/** What the app is, how it works, and what is kept private. Open to everyone, signed in or not. */
@Composable
fun ColumnScope.AboutPage(back: () -> Unit) {
    val context = LocalContext.current
    val version = remember(context) {
        runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }.getOrNull() ?: "1.0"
    }

    Header("About", back)
    Image(
        painterResource(R.drawable.about_logo),
        contentDescription = "Skills.md logo: a robot reading a book, with Skills.md, Prompts and MCP Servers around it",
        modifier = Modifier.size(180.dp).align(Alignment.CenterHorizontally),
    )
    Text("Skills.md", Modifier.align(Alignment.CenterHorizontally), style = MaterialTheme.typography.headlineMedium)
    Text("Version $version", Modifier.align(Alignment.CenterHorizontally), style = MaterialTheme.typography.labelLarge)
    Text("A community app for sharing what makes AI agents useful: skill files, prompts and MCP servers.", style = MaterialTheme.typography.bodyLarge)

    UpdateSettings()
    Block(
        "What you can share",
        "Skills.md: instruction files that teach an agent a task.\n" +
            "Prompts: ready-to-use prompts for any assistant.\n" +
            "MCP Server: servers that give an agent new tools.",
    )
    Block(
        "What you can do",
        "Publish your own, like and comment on others, and save the ones you want to keep. " +
            "Sort by New, Top or Trending, and search by title or text. " +
            "Report anything that does not belong, and the owner will review it.",
    )
    Block(
        "Points and levels",
        "A post earns 10 points and each like on it earns 2. " +
            "Levels: " + Levels.joinToString(", ") { "${it.name} (${it.from})" } + ". " +
            "The Leaderboard ranks the top 50 authors. Your account also earns age badges, counted from your first sign-in.",
    )
    Block(
        "Your data",
        "Posts, likes, comments and your display name are public. " +
            "Your profile bio and saved items are private to you. " +
            "You sign in with GitHub, and the app never sees your password. " +
            "Delete account in the Account menu removes your posts, saved items and profile.",
    )
    Text("What's new", style = MaterialTheme.typography.titleLarge)
    ChangelogList()
    Block("Made by", "Mistry Siddh, for the AI Agent Community.")
}

@Composable
private fun Block(title: String, body: String) {
    Column(
        Modifier.fillMaxWidth().pixelBox(MaterialTheme.colorScheme.surface).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(title, style = MaterialTheme.typography.titleMedium)
        Text(body, style = MaterialTheme.typography.bodyMedium)
    }
}
