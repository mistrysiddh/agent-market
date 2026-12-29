package com.mistrysiddh

import android.app.Activity
import android.widget.Toast
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.google.android.gms.tasks.Task
import com.google.firebase.auth.FirebaseAuthRecentLoginRequiredException
import com.google.firebase.firestore.AggregateSource
import com.google.firebase.firestore.CollectionReference
import androidx.compose.runtime.State
import androidx.compose.runtime.produceState
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.firestore

/** The three shared lists. [path] is the Firestore collection, [noun] is used in messages. */
enum class Section(val path: String, val noun: String) {
    Skills("skills", "skill"),
    Prompts("prompts", "prompt"),
    Mcp("mcp", "MCP server"),
}

data class Skill(
    val id: String,
    val title: String,
    val description: String,
    val author: String,
    val likeCount: Long = 0,
    val created: Long = 0,
    val authorId: String = "",
    val pinned: Boolean = false,
    val featured: Boolean = false,
    val hidden: Boolean = false,
    val edited: Boolean = false,
)

data class Comment(val id: String, val author: String, val text: String)

/** What a live query has returned so far. [items] is null until the first answer. */
data class Live<T>(val items: List<T>? = null, val error: String? = null)

internal fun ref(section: Section) = Firebase.firestore.collection(section.path)

private val FirebaseUser.shownName get() = displayName?.takeIf { it.isNotBlank() } ?: "User"

@Composable
internal fun <T> live(key: Any, query: () -> Query, map: (DocumentSnapshot) -> T): Live<T> {
    var state by remember(key) { mutableStateOf(Live<T>()) }
    DisposableEffect(key) {
        val registration = query().addSnapshotListener { snapshot, error ->
            state = if (snapshot != null) {
                Live(snapshot.documents.map(map))
            } else {
                Live(state.items, error?.localizedMessage)
            }
        }
        onDispose { registration.remove() }
    }
    return state
}

@Composable
fun liveSkills(section: Section): Live<Skill> = live(
    section.path,
    { ref(section).orderBy("createdAt", Query.Direction.DESCENDING) },
) {
    it.toSkill()
}

private fun DocumentSnapshot.toSkill() = Skill(
    id,
    getString("title").orEmpty(),
    getString("description").orEmpty(),
    getString("authorName").orEmpty(),
    getLong("likeCount") ?: 0,
    // A just-published post has no server time yet, so count it as new.
    getTimestamp("createdAt")?.toDate()?.time ?: System.currentTimeMillis(),
    getString("authorId").orEmpty(),
    getBoolean("pinned") ?: false,
    getBoolean("featured") ?: false,
    getBoolean("hidden") ?: false,
    getBoolean("edited") ?: false,
)

/** The ids of the users who liked a skill. */
@Composable
fun liveLikes(section: Section, skillId: String): Live<String> =
    live("likes/${section.path}/$skillId", { ref(section).document(skillId).collection("likes") }) { it.id }

@Composable
fun liveComments(section: Section, skillId: String): Live<Comment> = live(
    "comments/${section.path}/$skillId",
    { ref(section).document(skillId).collection("comments").orderBy("createdAt") },
) { Comment(it.id, it.getString("authorName").orEmpty(), it.getString("text").orEmpty()) }

/** Bumped when the signed-in account changes without a new sign-in, such as linking GitHub. */
var accountVersion by mutableStateOf(0)

@Composable
fun currentUser(): FirebaseUser? {
    accountVersion // read here so that screens using the user redraw when it changes
    var user by remember(accountVersion) { mutableStateOf(Firebase.auth.currentUser) }
    DisposableEffect(Unit) {
        val listener = com.google.firebase.auth.FirebaseAuth.AuthStateListener { user = it.currentUser }
        Firebase.auth.addAuthStateListener(listener)
        onDispose { Firebase.auth.removeAuthStateListener(listener) }
    }
    return user
}

internal fun <T> Task<T>.toastFailure(activity: Activity?) = addOnFailureListener { error ->
    val denied = (error as? com.google.firebase.firestore.FirebaseFirestoreException)?.code ==
        com.google.firebase.firestore.FirebaseFirestoreException.Code.PERMISSION_DENIED
    val message = if (denied) "Not allowed. Your account may be blocked, or the item was removed." else error.localizedMessage
    activity?.let { Toast.makeText(it, message, Toast.LENGTH_LONG).show() }
}

fun signOut() = Firebase.auth.signOut()

fun setLike(section: Section, skillId: String, user: FirebaseUser, liked: Boolean, activity: Activity?) {
    val post = ref(section).document(skillId)
    val like = post.collection("likes").document(user.uid)
    // One batch: the like and the post's counter move together, which the rules check.
    val batch = Firebase.firestore.batch()
    if (liked) batch.set(like, mapOf("createdAt" to FieldValue.serverTimestamp())) else batch.delete(like)
    batch.update(post, "likeCount", FieldValue.increment(if (liked) 1 else -1))
    batch.commit().toastFailure(activity)
}

fun addComment(section: Section, skillId: String, user: FirebaseUser, text: String, activity: Activity?) {
    withAuthorName(user) { name ->
        ref(section).document(skillId).collection("comments").add(
            mapOf(
                "authorId" to user.uid,
                "authorName" to name,
                "text" to text,
                "createdAt" to FieldValue.serverTimestamp(),
            ),
        ).toastFailure(activity)
    }
}

fun addSkill(section: Section, user: FirebaseUser, title: String, description: String, activity: Activity?, onDone: () -> Unit) {
    withAuthorName(user) { name ->
        ref(section).add(
            mapOf(
                "authorId" to user.uid,
                "authorName" to name,
                "title" to title,
                "description" to description,
                "likeCount" to 0,
                "createdAt" to FieldValue.serverTimestamp(),
            ),
        ).addOnSuccessListener {
            activity?.let { Toast.makeText(it, "${section.noun.replaceFirstChar { it.uppercase() }} published", Toast.LENGTH_SHORT).show() }
            onDone()
        }.toastFailure(activity)
    }
}

// ---- Account: profile, saved items, my posts, stats, replies

private fun userRef(uid: String) = Firebase.firestore.collection("users").document(uid)

private fun savedRef(uid: String): CollectionReference = userRef(uid).collection("saved")

/** A name and a short bio the user wrote. Blank means "use the sign-in name". */
data class Profile(val name: String, val bio: String)

data class Saved(val section: Section, val skill: Skill)

data class Mine(val section: Section, val skill: Skill)

/** A comment someone else left on one of my posts. */
data class Reply(val post: String, val author: String, val text: String, val time: Long)

data class Insight(val likes: Long, val comments: Long, val replies: List<Reply>)

private suspend fun <T> Task<T>.await(): T = suspendCancellableCoroutine { go ->
    addOnSuccessListener { go.resume(it) }
    addOnFailureListener { go.resumeWithException(it) }
}

/** The name shown on new posts and comments: the profile name, else the sign-in name. */
private fun withAuthorName(user: FirebaseUser, then: (String) -> Unit) {
    userRef(user.uid).get().addOnCompleteListener { task ->
        val custom = if (task.isSuccessful) task.result?.getString("name") else null
        then(custom?.takeIf { it.isNotBlank() } ?: user.shownName)
    }
}

@Composable
fun liveProfile(uid: String): Live<Profile> {
    var state by remember(uid) { mutableStateOf(Live<Profile>()) }
    DisposableEffect(uid) {
        val registration = userRef(uid).addSnapshotListener { snapshot, error ->
            state = if (snapshot != null) {
                Live(listOf(Profile(snapshot.getString("name").orEmpty(), snapshot.getString("bio").orEmpty())))
            } else {
                Live(state.items, error?.localizedMessage)
            }
        }
        onDispose { registration.remove() }
    }
    return state
}

fun saveProfile(user: FirebaseUser, name: String, bio: String, activity: Activity?, onDone: () -> Unit) {
    userRef(user.uid).set(mapOf("name" to name, "bio" to bio)).addOnSuccessListener {
        activity?.let { Toast.makeText(it, "Profile saved", Toast.LENGTH_SHORT).show() }
        onDone()
    }.toastFailure(activity)
}

@Composable
fun liveSaved(uid: String): Live<Saved> = live("saved/$uid", { savedRef(uid).orderBy("createdAt", Query.Direction.DESCENDING) }) {
    val section = Section.entries.firstOrNull { s -> s.path == it.getString("section") } ?: Section.Skills
    Saved(section, Skill(it.getString("itemId").orEmpty(), it.getString("title").orEmpty(), it.getString("description").orEmpty(), it.getString("author").orEmpty()))
}

fun setSaved(user: FirebaseUser, section: Section, skill: Skill, save: Boolean, activity: Activity?) {
    val doc = savedRef(user.uid).document("${section.path}_${skill.id}")
    val write = if (save) {
        doc.set(
            mapOf(
                "section" to section.path,
                "itemId" to skill.id,
                "title" to skill.title,
                "description" to skill.description,
                "author" to skill.author,
                "createdAt" to FieldValue.serverTimestamp(),
            ),
        )
    } else {
        doc.delete()
    }
    write.toastFailure(activity)
}

/** Everything the user has published, across the three lists. */
@Composable
fun liveMine(uid: String): List<Mine> {
    val all = Section.entries.map { section ->
        section to live("mine/${section.path}/$uid", { ref(section).whereEqualTo("authorId", uid) }) { it.toSkill() }
    }
    return all.flatMap { (section, live) -> live.items.orEmpty().map { Mine(section, it) } }
}

fun deletePost(section: Section, skillId: String, activity: Activity?) {
    ref(section).document(skillId).delete().toastFailure(activity)
}

/** Likes and comments on my posts, and the latest comments from other people. Null while loading. */
@Composable
fun insight(posts: List<Mine>, uid: String): State<Insight?> =
    produceState<Insight?>(null, posts.map { it.skill.id to it.skill.likeCount }) {
        value = try {
            var likes = 0L
            var comments = 0L
            val replies = mutableListOf<Reply>()
            for (post in posts) {
                val doc = ref(post.section).document(post.skill.id)
                likes += doc.collection("likes").count().get(AggregateSource.SERVER).await().count
                comments += doc.collection("comments").count().get(AggregateSource.SERVER).await().count
                doc.collection("comments").orderBy("createdAt", Query.Direction.DESCENDING).limit(10).get().await().documents
                    .filter { it.getString("authorId") != uid }
                    .mapTo(replies) {
                        Reply(post.skill.title, it.getString("authorName").orEmpty(), it.getString("text").orEmpty(), it.getTimestamp("createdAt")?.toDate()?.time ?: 0L)
                    }
            }
            Insight(likes, comments, replies.sortedByDescending { it.time }.take(20))
        } catch (_: Exception) {
            Insight(0, 0, emptyList())
        }
    }

/** Removes the user's posts, saved items and profile, then the sign-in itself. Returns an error message, or null when done. */
suspend fun deleteAccount(user: FirebaseUser): String? {
    // Firebase only deletes a sign-in that is recent. Check first, so nothing is half-deleted.
    val signedInAt = user.metadata?.lastSignInTimestamp ?: 0L
    if (System.currentTimeMillis() - signedInAt > 4 * 60_000) {
        return "For safety, sign out, sign in again, then delete the account within a few minutes."
    }
    return try {
        for (section in Section.entries) {
            ref(section).whereEqualTo("authorId", user.uid).get().await().documents.forEach { it.reference.delete().await() }
        }
        savedRef(user.uid).get().await().documents.forEach { it.reference.delete().await() }
        userRef(user.uid).delete().await()
        user.delete().await()
        null
    } catch (error: FirebaseAuthRecentLoginRequiredException) {
        "Sign out, sign in again, then delete the account."
    } catch (error: Exception) {
        error.localizedMessage ?: "Could not delete the account"
    }
}

fun unlinkProvider(user: FirebaseUser, providerId: String, activity: Activity?) {
    user.unlink(providerId).addOnSuccessListener { accountVersion++ }.toastFailure(activity)
}

data class Rank(val uid: String, val name: String, val posts: Int, val likes: Long) {
    val score get() = scoreOf(posts, likes)
}

/** The top authors, worked out on the phone from the public posts. Null while loading. */
@Composable
fun leaderboard(): State<List<Rank>?> = produceState<List<Rank>?>(null) {
    value = try {
        val byAuthor = mutableMapOf<String, Rank>()
        for (section in Section.entries) {
            ref(section).orderBy("likeCount", Query.Direction.DESCENDING).limit(500).get().await().documents.forEach { post ->
                val uid = post.getString("authorId") ?: return@forEach
                if (post.getBoolean("hidden") == true) return@forEach
                val before = byAuthor[uid]
                byAuthor[uid] = Rank(
                    uid,
                    post.getString("authorName")?.takeIf { it.isNotBlank() } ?: before?.name.orEmpty(),
                    (before?.posts ?: 0) + 1,
                    (before?.likes ?: 0) + (post.getLong("likeCount") ?: 0),
                )
            }
        }
        byAuthor.values.sortedByDescending { it.score }.take(50)
    } catch (_: Exception) {
        emptyList()
    }
}

// ---- Owner: one account, checked again by firestore.rules

/** The one account that can moderate. The same id is written in firestore.rules, which is what really enforces it. */
const val OWNER_UID = "mTQrkuf8TDNDyWfne2EAKCVwIRh2"

fun FirebaseUser?.isOwner() = this?.uid == OWNER_UID


/** Removes any post together with its comments. Likes stay behind, but nothing shows them once the post is gone. */
fun ownerDeletePost(section: Section, skillId: String, activity: Activity?) {
    val post = ref(section).document(skillId)
    post.collection("comments").get().addOnSuccessListener { comments ->
        val batch = Firebase.firestore.batch()
        comments.documents.forEach { batch.delete(it.reference) }
        batch.delete(post)
        batch.commit().toastFailure(activity)
    }.toastFailure(activity)
}

fun ownerDeleteComment(section: Section, skillId: String, commentId: String, activity: Activity?) {
    ref(section).document(skillId).collection("comments").document(commentId).delete().toastFailure(activity)
}
