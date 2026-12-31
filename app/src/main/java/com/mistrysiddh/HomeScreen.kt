package com.mistrysiddh

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private class Tab(val label: String, val icon: List<String>)

private const val COMMUNITY_GROUP = "https://chat.whatsapp.com/FzZoHMtLaZQDAG26UIka2W"

/** A square pixel button that opens the community's WhatsApp group in WhatsApp, or in the browser without it. */
@Composable
private fun CommunityButton() {
    val context = LocalContext.current
    val colors = MaterialTheme.colorScheme
    Box(
        Modifier
            .size(56.dp)
            .pixelBox(colors.primary, pixel = 3.dp)
            .clickable(onClickLabel = "Join the WhatsApp group", role = Role.Button) {
                runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(COMMUNITY_GROUP))) }
            },
        contentAlignment = Alignment.Center,
    ) {
        PixelIcon(PixelIcons.group, colors.onPrimary, "Join the WhatsApp group", size = 28.dp)
    }
}

private val tabs = listOf(
    Tab("Skills.md", PixelIcons.document),
    Tab("Prompts", PixelIcons.chat),
    Tab("Add", PixelIcons.add),
    Tab("MCP Server", PixelIcons.server),
    Tab("Account", PixelIcons.account),
)

/** Bottom buttons drawn as square boxes. The selected one is filled black. */
@Composable
private fun BoxBar(selected: Int, onSelect: (Int) -> Unit) {
    val colors = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(colors.surface)
            .navigationBarsPadding()
            .padding(6.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        tabs.forEachIndexed { index, tab ->
            val active = selected == index
            val ink = if (active) colors.onPrimary else colors.onSurface
            Column(
                modifier = Modifier
                    .weight(1f)
                    .pixelBox(if (active) colors.primary else colors.surface, pixel = 3.dp)
                    .selectable(selected = active, role = Role.Tab) { onSelect(index) }
                    .padding(vertical = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                PixelIcon(tab.icon, ink)
                Text(tab.label, color = ink, maxLines = 1, style = MaterialTheme.typography.labelSmall, letterSpacing = 0.sp)
            }
        }
    }
}

/** Search bar on top, five buttons at the bottom. Skills.md, Prompts and MCP Server share one list page. */
@Composable
fun HomeScreen() {
    var query by rememberSaveable { mutableStateOf("") }
    var selected by rememberSaveable { mutableIntStateOf(0) }
    var openId by rememberSaveable { mutableStateOf<String?>(null) }
    // Tab 0 is Skills.md, tab 1 is Prompts, tab 3 is MCP Server.
    val section = when (selected) { 1 -> Section.Prompts; 3 -> Section.Mcp; else -> Section.Skills }
    val skills = liveSkills(section)
    val openSkill = skills.items?.find { it.id == openId }
    // The line above the bottom bar is exactly 2 screen pixels.
    val lineThickness = with(LocalDensity.current) { 2f.toDp() }

    Scaffold(
        // Blur everything behind the popup. Android 12 and later; older phones only dim it.
        modifier = if (openSkill != null) Modifier.blur(12.dp) else Modifier,
        topBar = {
            Column(Modifier.statusBarsPadding()) {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                placeholder = { Text("Search") },
                leadingIcon = { PixelIcon(PixelIcons.search, MaterialTheme.colorScheme.onSurface) },
                colors = noOutline(),
                singleLine = true,
                shape = MaterialTheme.shapes.small,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp)
                    .pixelBox(MaterialTheme.colorScheme.surface),
            )
            AnnouncementBanner()
            UpdateBanner()
            }
        },
        bottomBar = {
            Column {
                HorizontalDivider(thickness = lineThickness, color = MaterialTheme.colorScheme.primary)
                BoxBar(selected) { selected = it; openId = null }
            }
        },
        // Not on Add, where it would sit over the Publish button.
        floatingActionButton = { if (selected != 2 && selected != 4) CommunityButton() },
    ) { padding ->
        // imePadding keeps the comment box above the keyboard.
        Box(
            Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding).imePadding(),
            contentAlignment = Alignment.Center,
        ) {
            if (selected == 0 || selected == 1 || selected == 3) {
                SkillsPage(section, skills, query) { openId = it.id }
            } else if (selected == 2) {
                AddPage()
            } else if (selected == 4) {
                AccountPage()
            }
        }
    }

    openSkill?.let { skill -> SkillPopup(section, skill) { openId = null } }
}
