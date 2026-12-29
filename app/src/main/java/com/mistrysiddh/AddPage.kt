package com.mistrysiddh

import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.selection.selectable
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

// The same limits are enforced by the database (supabase/schema.sql).
private const val TITLE_LIMIT = 80
private const val DESCRIPTION_LIMIT = 4000

@Composable
fun AddPage() {
    val user = currentUser()
    val activity = LocalActivity.current
    var sectionIndex by rememberSaveable { mutableStateOf(0) }
    val section = Section.entries[sectionIndex]
    var title by rememberSaveable { mutableStateOf("") }
    var description by rememberSaveable { mutableStateOf("") }
    val colors = MaterialTheme.colorScheme

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("Add a ${section.noun}", style = MaterialTheme.typography.headlineSmall)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Section.entries.forEachIndexed { index, option ->
                val on = index == sectionIndex
                Text(
                    option.noun.replaceFirstChar { it.uppercase() },
                    color = if (on) colors.onPrimary else colors.onSurface,
                    maxLines = 1,
                    modifier = Modifier
                        .pixelBox(if (on) colors.primary else colors.surface, pixel = 3.dp)
                        .selectable(selected = on, role = Role.Tab) { sectionIndex = index }
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                )
            }
        }
        if (user == null) {
            Text("Sign in to publish. Everyone using the app will see it, with your account name.")
            SignInButtons()
            return@Column
        }
        OutlinedTextField(
            value = title,
            onValueChange = { title = it.take(TITLE_LIMIT) },
            placeholder = { Text("Title") },
            singleLine = true,
            colors = noOutline(),
            modifier = Modifier.fillMaxWidth().pixelBox(colors.surface),
        )
        OutlinedTextField(
            value = description,
            onValueChange = { description = it.take(DESCRIPTION_LIMIT) },
            placeholder = { Text(if (section == Section.Prompts) "The prompt text" else "What is it and how is it used?") },
            minLines = 5,
            colors = noOutline(),
            modifier = Modifier.fillMaxWidth().pixelBox(colors.surface),
        )
        Button(
            onClick = {
                addSkill(section, user, title.trim(), description.trim(), activity) {
                    title = ""
                    description = ""
                }
            },
            enabled = title.isNotBlank() && description.isNotBlank(),
            shape = MaterialTheme.shapes.small,
        ) { Text("Publish") }
    }
}
