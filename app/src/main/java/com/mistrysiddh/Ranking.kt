package com.mistrysiddh

import com.google.firebase.auth.FirebaseUser

/** A level is reached at [from] points. */
data class Level(val name: String, val from: Int)

val Levels = listOf(
    Level("Newcomer", 0),
    Level("Contributor", 10),
    Level("Builder", 50),
    Level("Expert", 150),
    Level("Legend", 400),
)

/** A post is worth 10 points and each like on it 2. Likes are counted by rules nobody can bypass, so scores cannot be faked. */
fun scoreOf(posts: Int, likes: Long): Long = posts * 10L + likes * 2L

/** The level for [score], and the next one up (null at the top). */
fun levelFor(score: Long): Pair<Level, Level?> {
    val index = Levels.indexOfLast { score >= it.from }
    return Levels[index] to Levels.getOrNull(index + 1)
}

/** Whole days since the account was created, which is the day of the first login. */
fun ageDays(user: FirebaseUser): Long {
    val created = user.metadata?.creationTimestamp ?: return 0
    return ((System.currentTimeMillis() - created) / DAY).coerceAtLeast(0)
}

fun ageTitle(days: Long) = when {
    days >= 365 -> "Elder"
    days >= 30 -> "Veteran"
    days >= 7 -> "Regular"
    else -> "Fresh"
}

fun badges(posts: Int, likes: Long, days: Long): List<String> = buildList {
    if (posts >= 1) add("First post")
    if (posts >= 10) add("10 posts")
    if (likes >= 10) add("10 likes")
    if (likes >= 50) add("50 likes")
    if (days >= 7) add("1 week")
    if (days >= 30) add("1 month")
    if (days >= 365) add("1 year")
}

/** Trending: likes, spread over how old the post is, so a new post with a few likes beats an old one with the same. */
fun trendingScore(skill: Skill, now: Long): Double {
    val ageInDays = ((now - skill.created).coerceAtLeast(0)).toDouble() / DAY
    return skill.likeCount / (ageInDays + 2)
}

private const val DAY = 24L * 60 * 60 * 1000
