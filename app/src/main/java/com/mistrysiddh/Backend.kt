package com.mistrysiddh

import android.app.Activity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.json.JSONObject

/** The three shared lists. [path] is the value stored in the posts table, [noun] is used in messages. */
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
    val commentCount: Long = 0,
    val tags: List<String> = emptyList(),
)

data class Comment(val id: String, val author: String, val text: String)

/** What a query has returned so far. [items] is null until the first answer. */
data class Live<T>(val items: List<T>? = null, val error: String? = null)

/** How often lists are fetched again. Writes and reopening the app refresh at once. */
private const val POLL_MILLIS = 60_000L

/** Faster, for the likes and comments of the one post that is open. */
private const val OPEN_POST_MILLIS = 6_000L

/** Runs [fetch] now, again when something is written, and every few seconds while the app is open. */
@Composable
internal fun <T> live(key: Any, every: Long = POLL_MILLIS, fetch: suspend () -> List<T>): Live<T> {
    var state by remember(key) { mutableStateOf(Live<T>()) }
    val version = Poll.version
    LaunchedEffect(key, version) {
        while (true) {
            if (Poll.foreground) {
                state = try {
                    Live(fetch())
                } catch (error: Exception) {
                    Live(state.items, error.message ?: "No connection")
                }
            }
            delay(every)
        }
    }
    return state
}

private fun JSONObject.toSkill() = Skill(
    getString("id"),
    optString("title"),
    optString("description"),
    optString("author_name"),
    optLong("like_count"),
    parseTime(optString("created_at")).takeIf { it > 0 } ?: System.currentTimeMillis(),
    optString("author_id"),
    optBoolean("pinned"),
    optBoolean("featured"),
    optBoolean("hidden"),
    optBoolean("edited"),
    optLong("comment_count"),
    // A database without the tags column sends none, which is fine.
    optJSONArray("tags")?.let { list -> (0 until list.length()).map { list.optString(it) }.filter { it.isNotBlank() } }.orEmpty(),
)

private fun sectionOf(path: String?) = Section.entries.firstOrNull { it.path == path } ?: Section.Skills

private suspend fun fetchPosts(filter: String): List<Skill> = rows("posts?select=*&$filter").map { it.toSkill() }

@Composable
fun liveSkills(section: Section): Live<Skill> =
    live(section.path) { fetchPosts("section=eq.${section.path}&order=created_at.desc&limit=500") }

/** The ids of the users who liked a skill. */
@Composable
fun liveLikes(section: Section, skillId: String): Live<String> =
    live("likes/$skillId", OPEN_POST_MILLIS) { rows("likes?post_id=eq.$skillId&select=user_id").map { it.getString("user_id") } }

/** The ids of the posts this user liked, in one request for the whole list. */
@Composable
fun liveMyLikes(uid: String?): Live<String> = live("myLikes/$uid") {
    if (uid == null) emptyList() else rows("likes?user_id=eq.$uid&select=post_id").map { it.getString("post_id") }
}

@Composable
fun liveComments(section: Section, skillId: String): Live<Comment> = live("comments/$skillId", OPEN_POST_MILLIS) {
    rows("comments?post_id=eq.$skillId&order=created_at.asc&select=id,author_name,text")
        .map { Comment(it.getString("id"), it.optString("author_name"), it.optString("text")) }
}

/** Runs a change on the server. Shows the reason when it is refused, and refreshes the lists when it works. */
internal fun write(activity: Activity?, done: () -> Unit = {}, block: suspend () -> Unit) {
    appScope.launch {
        try {
            block()
            Poll.refresh()
            done()
        } catch (error: ApiError) {
            val denied = error.status == 401 || error.status == 403
            Session.say(if (denied) "Not allowed. Your account may be blocked, or the item was removed." else error.message)
        } catch (error: Exception) {
            Session.say(error.message ?: "No connection")
        }
    }
}

fun setLike(section: Section, skillId: String, user: User, liked: Boolean, activity: Activity?) = write(activity) {
    // The like and the post's counter move together: a database trigger does the counting.
    if (liked) {
        api("POST", "/rest/v1/likes", JSONObject().put("post_id", skillId).toString(), prefer = "resolution=ignore-duplicates")
    } else {
        api("DELETE", "/rest/v1/likes?post_id=eq.$skillId&user_id=eq.${user.uid}")
    }
}

/** The name shown on new posts and comments: the profile name, else the sign-in name. */
private suspend fun authorName(user: User): String {
    val custom = runCatching { rows("profiles?user_id=eq.${user.uid}&select=name").firstOrNull()?.optString("name") }.getOrNull()
    return custom?.takeIf { it.isNotBlank() } ?: user.shownName
}

fun addComment(section: Section, skillId: String, user: User, text: String, activity: Activity?) = write(activity) {
    val body = JSONObject().put("post_id", skillId).put("author_name", authorName(user)).put("text", text)
    api("POST", "/rest/v1/comments", body.toString())
}

fun addSkill(
    section: Section, user: User, title: String, description: String, tags: List<String>,
    activity: Activity?, onDone: () -> Unit,
) =
    write(activity, done = {
        Session.say("${section.noun.replaceFirstChar { it.uppercase() }} published")
        onDone()
    }) {
        val body = JSONObject().put("section", section.path).put("author_name", authorName(user))
            .put("title", title).put("description", description)
        // Only sent when there are tags, so a post without tags works on a database that has no tags column yet.
        if (tags.isNotEmpty()) body.put("tags", org.json.JSONArray(tags))
        api("POST", "/rest/v1/posts", body.toString())
    }

// ---- Account: profile, saved items, my posts, stats, replies

/** A name and a short bio the user wrote. Blank means "use the sign-in name". */
data class Profile(val name: String, val bio: String)

data class Saved(val section: Section, val skill: Skill)

data class Mine(val section: Section, val skill: Skill)

/** A comment someone else left on one of my posts. */
data class Reply(val post: String, val author: String, val text: String, val time: Long)

data class Insight(val likes: Long, val comments: Long, val replies: List<Reply>)

@Composable
fun liveProfile(uid: String): Live<Profile> = live("profile/$uid") {
    val row = rows("profiles?user_id=eq.$uid&select=name,bio").firstOrNull()
    listOf(Profile(row?.optString("name").orEmpty(), row?.optString("bio").orEmpty()))
}

fun saveProfile(user: User, name: String, bio: String, activity: Activity?, onDone: () -> Unit) =
    write(activity, done = {
        Session.say("Profile saved")
        onDone()
    }) {
        val body = JSONObject().put("user_id", user.uid).put("name", name).put("bio", bio)
        api("POST", "/rest/v1/profiles", body.toString(), prefer = "resolution=merge-duplicates")
    }

@Composable
fun liveSaved(uid: String): Live<Saved> = live("saved/$uid") {
    rows("saved?user_id=eq.$uid&order=created_at.desc").map {
        Saved(
            sectionOf(it.optString("section")),
            Skill(it.optString("item_id"), it.optString("title"), it.optString("description"), it.optString("author")),
        )
    }
}

fun setSaved(user: User, section: Section, skill: Skill, save: Boolean, activity: Activity?) = write(activity) {
    if (save) {
        val body = JSONObject().put("user_id", user.uid).put("section", section.path).put("item_id", skill.id)
            .put("title", skill.title).put("description", skill.description).put("author", skill.author)
        api("POST", "/rest/v1/saved", body.toString(), prefer = "resolution=merge-duplicates")
    } else {
        api("DELETE", "/rest/v1/saved?user_id=eq.${user.uid}&section=eq.${section.path}&item_id=eq.${skill.id}")
    }
}

/** Everything the user has published, across the three lists. */
@Composable
fun liveMine(uid: String): List<Mine> {
    val all = live("mine/$uid") {
        rows("posts?select=*&author_id=eq.$uid&order=created_at.desc").map { Mine(sectionOf(it.optString("section")), it.toSkill()) }
    }
    return all.items.orEmpty()
}

fun deletePost(section: Section, skillId: String, activity: Activity?) = write(activity) {
    api("DELETE", "/rest/v1/posts?id=eq.$skillId")
}

/** Likes and comments on my posts, and the latest comments from other people. Null while loading. */
@Composable
fun insight(posts: List<Mine>, uid: String): State<Insight?> =
    produceState<Insight?>(null, posts.map { it.skill.id to it.skill.likeCount }, Poll.version) {
        value = try {
            val likes = posts.sumOf { it.skill.likeCount }
            if (posts.isEmpty()) {
                Insight(0, 0, emptyList())
            } else {
                val titles = posts.associate { it.skill.id to it.skill.title }
                val ids = posts.joinToString(",") { it.skill.id }
                val comments = rows("comments?post_id=in.($ids)&order=created_at.desc&limit=200&select=post_id,author_id,author_name,text,created_at")
                val replies = comments.filter { it.optString("author_id") != uid }.take(20).map {
                    Reply(titles[it.optString("post_id")].orEmpty(), it.optString("author_name"), it.optString("text"), parseTime(it.optString("created_at")))
                }
                Insight(likes, comments.size.toLong(), replies)
            }
        } catch (_: Exception) {
            Insight(0, 0, emptyList())
        }
    }

/** Removes the user's posts, saved items and profile, then the sign-in itself. Returns an error message, or null when done. */
suspend fun deleteAccount(user: User): String? = try {
    api("POST", "/rest/v1/rpc/delete_my_account", "{}")
    Session.forget()
    null
} catch (error: ApiError) {
    error.message
} catch (error: Exception) {
    error.message ?: "Could not delete the account"
}

data class Rank(val uid: String, val name: String, val posts: Int, val likes: Long) {
    val score get() = scoreOf(posts, likes)
}

/** The top authors, worked out by the database from the public posts. Null while loading. */
@Composable
fun leaderboard(): State<List<Rank>?> = produceState<List<Rank>?>(null) {
    value = try {
        val all = org.json.JSONArray(api("POST", "/rest/v1/rpc/leaderboard", "{}"))
        (0 until all.length()).map {
            val row = all.getJSONObject(it)
            Rank(row.optString("uid"), row.optString("name"), row.optInt("posts"), row.optLong("likes"))
        }
    } catch (_: Exception) {
        emptyList()
    }
}

// ---- Owner: one account, checked again by the database rules

fun User?.isOwner() = this != null && Config.ownerId.isNotBlank() && uid == Config.ownerId

/** Removes any post together with its comments, which the database deletes with it. */
fun ownerDeletePost(section: Section, skillId: String, activity: Activity?) = write(activity) {
    api("DELETE", "/rest/v1/posts?id=eq.$skillId")
}

fun ownerDeleteComment(section: Section, skillId: String, commentId: String, activity: Activity?) = write(activity) {
    api("DELETE", "/rest/v1/comments?id=eq.$commentId")
}
