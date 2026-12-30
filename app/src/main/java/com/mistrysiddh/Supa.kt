package com.mistrysiddh

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.net.Uri
import android.util.Base64
import android.widget.Toast
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.security.SecureRandom
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

// A small Supabase client over plain HTTPS. No Google or Firebase libraries are involved.

internal val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

class ApiError(val status: Int, message: String) : Exception(message)

/** Screens refresh when [version] changes. Writes bump it, so the list updates at once. */
object Poll {
    var version by mutableStateOf(0)
        private set

    /** False while the app is in the background, so nothing is fetched then. */
    @Volatile
    var foreground = true

    fun refresh() {
        version++
    }
}

/** The signed-in person, as Supabase describes them. [createdAt] is the day of the first login. */
data class User(
    val uid: String,
    val displayName: String?,
    val email: String?,
    val createdAt: Long,
    val providers: List<String>,
)

val User.shownName get() = displayName?.takeIf { it.isNotBlank() } ?: "User"

/** Reads a Postgres timestamp such as 2026-12-29T10:31:08.186154+00:00 into milliseconds. The server sends UTC. */
fun parseTime(text: String?): Long {
    if (text.isNullOrBlank() || text.length < 19 || text == "null") return 0L
    val format = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", Locale.US).apply { timeZone = TimeZone.getTimeZone("UTC") }
    val seconds = format.parse(text.substring(0, 19))?.time ?: return 0L
    var millis = 0L
    if (text.length > 20 && text[19] == '.') {
        val digits = text.substring(20).takeWhile { it.isDigit() }.take(3).padEnd(3, '0')
        millis = digits.toLong()
    }
    return seconds + millis
}

fun isoTime(millis: Long): String =
    SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US).apply { timeZone = TimeZone.getTimeZone("UTC") }.format(Date(millis))

private fun errorMessage(body: String): String = try {
    val json = JSONObject(body)
    json.optString("message").ifBlank { json.optString("msg") }.ifBlank { json.optString("error_description") }
        .ifBlank { json.optString("error") }.ifBlank { "Something went wrong" }
} catch (_: Exception) {
    body.take(200).ifBlank { "Something went wrong" }
}

private suspend fun http(method: String, path: String, body: String?, bearer: String?, prefer: String?): String =
    withContext(Dispatchers.IO) {
        val connection = URL(SupabaseConfig.URL + path).openConnection() as HttpURLConnection
        try {
            connection.requestMethod = method
            connection.connectTimeout = 15_000
            connection.readTimeout = 20_000
            connection.setRequestProperty("apikey", SupabaseConfig.KEY)
            connection.setRequestProperty("Accept", "application/json")
            bearer?.let { connection.setRequestProperty("Authorization", "Bearer $it") }
            prefer?.let { connection.setRequestProperty("Prefer", it) }
            if (body != null) {
                connection.doOutput = true
                connection.setRequestProperty("Content-Type", "application/json")
                connection.outputStream.use { it.write(body.toByteArray()) }
            }
            val code = connection.responseCode
            val stream = if (code in 200..299) connection.inputStream else connection.errorStream
            val text = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
            if (code !in 200..299) throw ApiError(code, errorMessage(text))
            text
        } finally {
            connection.disconnect()
        }
    }

/** Calls the database API as the signed-in user, or as a visitor when nobody is signed in. */
suspend fun api(method: String, path: String, body: String? = null, prefer: String? = null): String =
    http(method, path, body, Session.accessToken(), prefer)

suspend fun rows(path: String): List<JSONObject> {
    val all = JSONArray(api("GET", "/rest/v1/$path"))
    return (0 until all.length()).map { all.getJSONObject(it) }
}

/** Account, login and the saved sign-in. */
object Session {
    var user by mutableStateOf<User?>(null)
        private set

    private var access = ""
    private var refresh = ""
    private var expiresAt = 0L
    private val lock = Mutex()
    private lateinit var prefs: SharedPreferences
    private lateinit var appContext: Context

    fun load(context: Context) {
        appContext = context.applicationContext
        prefs = appContext.getSharedPreferences("session", Context.MODE_PRIVATE)
        access = prefs.getString("access", "").orEmpty()
        refresh = prefs.getString("refresh", "").orEmpty()
        expiresAt = prefs.getLong("expiresAt", 0L)
        prefs.getString("user", null)?.let { user = runCatching { parseUser(JSONObject(it)) }.getOrNull() }
    }

    fun say(message: String?) {
        if (::appContext.isInitialized) Toast.makeText(appContext, message ?: "Something went wrong", Toast.LENGTH_LONG).show()
    }

    private fun parseUser(json: JSONObject): User {
        val meta = json.optJSONObject("user_metadata")
        val name = listOf("full_name", "name", "user_name", "preferred_username")
            .firstNotNullOfOrNull { key -> meta?.optString(key)?.takeIf { it.isNotBlank() && it != "null" } }
        val identities = json.optJSONArray("identities")
        val providers = if (identities != null) {
            (0 until identities.length()).map { identities.getJSONObject(it).optString("provider") }
        } else {
            val list = json.optJSONObject("app_metadata")?.optJSONArray("providers")
            if (list != null) (0 until list.length()).map { list.getString(it) } else emptyList()
        }
        return User(
            json.getString("id"),
            name,
            json.optString("email").takeIf { it.isNotBlank() && it != "null" },
            parseTime(json.optString("created_at")),
            providers.distinct(),
        )
    }

    private fun save(json: JSONObject) {
        access = json.getString("access_token")
        refresh = json.getString("refresh_token")
        expiresAt = System.currentTimeMillis() + json.optLong("expires_in", 3600) * 1000
        val userJson = json.getJSONObject("user")
        user = parseUser(userJson)
        prefs.edit().putString("access", access).putString("refresh", refresh).putLong("expiresAt", expiresAt)
            .putString("user", userJson.toString()).apply()
        Poll.refresh()
    }

    private fun clear() {
        access = ""
        refresh = ""
        expiresAt = 0L
        user = null
        prefs.edit().clear().apply()
        Poll.refresh()
    }

    /** A valid access token, renewed when it is about to run out. Null when signed out. */
    suspend fun accessToken(): String? = lock.withLock {
        if (refresh.isEmpty()) return@withLock null
        if (System.currentTimeMillis() > expiresAt - 60_000) {
            try {
                val body = JSONObject().put("refresh_token", refresh).toString()
                save(JSONObject(http("POST", "/auth/v1/token?grant_type=refresh_token", body, null, null)))
            } catch (error: ApiError) {
                // The refresh token is no longer good, so the person has to sign in again.
                // Other errors, such as 429 (too many requests), are temporary.
                if (error.status in listOf(400, 401, 403)) clear()
                return@withLock null
            } catch (_: Exception) {
                // No connection. Keep the old token and try again on the next call.
            }
        }
        access.takeIf { it.isNotEmpty() }
    }

    /** Opens the provider's own login page in the browser. The browser returns to [handleCallback]. */
    fun signIn(activity: Activity, provider: String) {
        val random = ByteArray(48).also { SecureRandom().nextBytes(it) }
        val verifier = Base64.encodeToString(random, Base64.URL_SAFE or Base64.NO_PADDING or Base64.NO_WRAP)
        val challenge = Base64.encodeToString(
            MessageDigest.getInstance("SHA-256").digest(verifier.toByteArray()),
            Base64.URL_SAFE or Base64.NO_PADDING or Base64.NO_WRAP,
        )
        prefs.edit().putString("verifier", verifier).apply()
        val address = SupabaseConfig.URL + "/auth/v1/authorize?provider=$provider" +
            "&redirect_to=" + Uri.encode(SupabaseConfig.REDIRECT) +
            "&code_challenge=$challenge&code_challenge_method=s256"
        activity.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(address)))
    }

    /** Finishes a login. Returns true when the address was a login callback. */
    fun handleCallback(uri: Uri?): Boolean {
        if (uri == null || uri.scheme != "com.mistrysiddh" || uri.host != "login-callback") return false
        val problem = uri.getQueryParameter("error_description")
        val code = uri.getQueryParameter("code")
        if (code == null) {
            say(problem ?: "Sign-in was cancelled")
            return true
        }
        val verifier = prefs.getString("verifier", "").orEmpty()
        appScope.launch {
            try {
                val body = JSONObject().put("auth_code", code).put("code_verifier", verifier).toString()
                save(JSONObject(http("POST", "/auth/v1/token?grant_type=pkce", body, null, null)))
                prefs.edit().remove("verifier").apply()
                say("Signed in")
            } catch (error: Exception) {
                say(error.message)
            }
        }
        return true
    }

    fun signOut() {
        val token = access
        clear()
        appScope.launch {
            try {
                http("POST", "/auth/v1/logout", null, token.ifEmpty { null }, null)
            } catch (_: Exception) {
                // Already signed out on this phone.
            }
        }
    }

    /** Forget the sign-in on this phone, after the account was deleted on the server. */
    fun forget() = clear()
}

@Composable
fun currentUser(): User? = Session.user

fun signOut() = Session.signOut()
