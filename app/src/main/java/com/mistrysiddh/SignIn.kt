package com.mistrysiddh

import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/** The sign-in buttons. Each opens the provider's own login page in the browser, then returns here. */
@Composable
fun SignInButtons() {
    val activity = LocalActivity.current
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(
            onClick = { activity?.let { Session.signIn(it, "github") } },
            shape = MaterialTheme.shapes.small,
            modifier = Modifier.fillMaxWidth(),
        ) { Text("Sign in with GitHub") }
        if (SupabaseConfig.GOOGLE) {
            Button(
                onClick = { activity?.let { Session.signIn(it, "google") } },
                shape = MaterialTheme.shapes.small,
                modifier = Modifier.fillMaxWidth(),
            ) { Text("Sign in with Google") }
        }
    }
}

/** True once the signed-in account can also log in with [provider]. */
fun User.hasProvider(provider: String) = provider in providers
