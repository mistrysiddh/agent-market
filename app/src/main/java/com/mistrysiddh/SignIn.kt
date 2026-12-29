package com.mistrysiddh

import android.app.Activity
import android.widget.Toast
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.GetCredentialException
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuthUserCollisionException
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.GoogleAuthProvider
import com.google.firebase.auth.OAuthProvider
import com.google.firebase.auth.auth
import kotlinx.coroutines.launch

/** The Google and GitHub sign-in buttons. */
@Composable
fun SignInButtons() {
    val activity = LocalActivity.current
    val scope = rememberCoroutineScope()
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(
            onClick = { activity?.let { scope.launch { signInWithGoogle(it) } } },
            shape = MaterialTheme.shapes.small,
            modifier = Modifier.fillMaxWidth(),
        ) { Text("Sign in with Google") }
        Button(
            onClick = { activity?.let { signInWithGitHub(it) } },
            shape = MaterialTheme.shapes.small,
            modifier = Modifier.fillMaxWidth(),
        ) { Text("Sign in with GitHub") }
    }
}

private fun Activity.showError(message: String?) =
    Toast.makeText(this, message ?: "Sign-in failed", Toast.LENGTH_LONG).show()

/** Android's account picker returns a Google token, which Firebase then accepts. */
suspend fun signInWithGoogle(activity: Activity, linkTo: FirebaseUser? = null) {
    // default_web_client_id is generated from google-services.json.
    val option = GetSignInWithGoogleOption.Builder(activity.getString(R.string.default_web_client_id)).build()
    val request = GetCredentialRequest.Builder().addCredentialOption(option).build()
    try {
        val credential = CredentialManager.create(activity).getCredential(activity, request).credential
        if (credential is CustomCredential &&
            credential.type == GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL
        ) {
            val token = GoogleIdTokenCredential.createFrom(credential.data).idToken
            val google = GoogleAuthProvider.getCredential(token, null)
            if (linkTo != null) {
                linkTo.linkWithCredential(google)
                    .addOnSuccessListener { accountVersion++ }
                    .addOnFailureListener { activity.showError(it.localizedMessage) }
            } else {
                Firebase.auth.signInWithCredential(google)
                    .addOnFailureListener { activity.showError(it.localizedMessage) }
            }
        }
    } catch (_: GetCredentialCancellationException) {
        // The user closed the picker.
    } catch (error: GetCredentialException) {
        activity.showError(error.localizedMessage)
    }
}

/** Firebase opens GitHub's own login page in a browser tab, then returns here signed in. */
private fun signInWithGitHub(activity: Activity) {
    Firebase.auth.startActivityForSignInWithProvider(activity, gitHubProvider())
        .addOnFailureListener { error ->
            // The same email is already used by a Google account. Sign in with Google once, then link GitHub from Account.
            activity.showError(
                if (error is FirebaseAuthUserCollisionException) {
                    "This email already has an account. Sign in with Google, then tap Link GitHub on Account."
                } else {
                    error.localizedMessage
                },
            )
        }
}

private fun gitHubProvider() = OAuthProvider.newBuilder("github.com").setScopes(listOf("user:email")).build()

/** True once the signed-in account can also log in with GitHub. */
fun FirebaseUser.hasGitHub() = providerData.any { it.providerId == "github.com" }

/** Adds GitHub to the signed-in account, so both logins open the same account. */
fun linkGitHub(activity: Activity, user: FirebaseUser) {
    user.startActivityForLinkWithProvider(activity, gitHubProvider())
        .addOnSuccessListener {
            accountVersion++
            Toast.makeText(activity, "GitHub linked", Toast.LENGTH_SHORT).show()
        }
        .addOnFailureListener { activity.showError(it.localizedMessage) }
}
