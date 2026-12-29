<p align="center">
  <img src="docs/logo.png" width="180" alt="Skills.md logo: a pixel robot reading a book">
</p>

<h1 align="center">Skills.md</h1>

<p align="center">An Android community app for sharing what makes AI agents useful:<br>
<b>Skills.md files</b>, <b>prompts</b> and <b>MCP servers</b>.</p>

Black-and-white, pixel-art look (Pixelify Sans). Built with Kotlin, Jetpack Compose and Firebase.

## Download

**Option 1: direct APK.** Get the latest from the **[Releases page](https://github.com/mistrysiddh/agent-market/releases/latest)**.

1. Download `Skills.md-v1.0.1.apk` on your Android phone (Android 7.0 or newer).
2. Open it. If Android asks, allow your browser or file manager to **install unknown apps**.
3. Tap **Install**, then open **Skills.md** and sign in with Google or GitHub.

**Option 2: F-Droid, with automatic updates.** Add this repository in the F-Droid app
(Settings, Repositories, **+**), or open the link on your phone:

```
https://mistrysiddh.github.io/agent-market/repo?fingerprint=E77DBACE4B997B25540B84D084C835C195EFBDCE6C361F13F416D1A9CFF9FFA4
```

Then search for **Skills.md** and install. F-Droid will offer updates when a new version is published.
This is a personal repository, not the main F-Droid catalogue: the app uses Firebase,
which the main F-Droid repository does not accept.

Each release lists a SHA-256 checksum so you can check the file wasn't changed.

## Features

**Sharing**
- Three lists: **Skills.md**, **Prompts** and **MCP Server**, one shared post format
- Publish, like, comment and save posts, with search
- Sort by **New**, **Top** or **Trending** (likes spread over the post's age)

**Accounts**
- Sign in with **Google** or **GitHub**, and link both to one account
- My posts, Saved, Replies, Edit profile (name and bio), Stats, Linked accounts
- Light and dark mode, sign out, delete account
- An About page, open to signed-out users too

**Ranking**
- 10 points per post and 2 per like. Levels: Newcomer, Contributor, Builder, Expert, Legend
- Account age tiers (Fresh, Regular, Veteran, Elder) and badges, counted from first sign-in
- A top-50 leaderboard, worked out on the phone from the public posts

**Owner tools** (one account, enforced by the Firestore rules, not just hidden in the UI)
- Pin, feature (a "Staff picks" strip), hide, edit and delete any post, and delete any comment
- Report queue, block users, verified badge
- Announcement banner with a timer, which users can close
- Dashboard and a JSON export of all posts

## How the pieces fit

| Part | What it does |
|---|---|
| `app/src/main/java/com/mistrysiddh/` | The whole app, in Compose |
| `Backend.kt` | Firestore reads and writes, auth state, leaderboard |
| `Owner.kt` | Owner-only actions and the owner panel sections |
| `Ranking.kt` | Points, levels, age tiers, badges, trending score |
| `firestore.rules` | The real security: what each user may read and write |

Posts live in the `skills`, `prompts` and `mcp` collections, each with `likes/{uid}` and `comments`.
A post's `likeCount` can only move by exactly one, in the same batched write as that person's own like, so scores can't be faked.

## Build it yourself

You need your own Firebase project, because the real `google-services.json` is not in this repo.

1. **Create a Firebase project** and add an Android app with the package name `com.mistrysiddh`.
   Add your debug key's SHA-1 to it: `keytool -list -v -keystore ~/.android/debug.keystore -alias androiddebugkey -storepass android`.
2. **Enable** Authentication (Google and GitHub providers) and Firestore.
3. Download `google-services.json` into `app/`. A placeholder is in `app/google-services.json.example`.
4. **Publish `firestore.rules`** in the Firebase console, under Firestore, then Rules.
5. **Set the owner.** Put your own Firebase user id in two places, then sign in once to find it in the Authentication tab:
   - `OWNER_UID` in `app/src/main/java/com/mistrysiddh/Backend.kt`
   - the `isOwner()` function and the `blocked` rule in `firestore.rules`
6. Build and install:

```bash
./gradlew assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

For a non-debuggable release APK, signed with your key, run `tools/release.sh`
(set `KEYSTORE`, `KS_PASS` and `KS_ALIAS` for your own key; it defaults to the debug key).

Built and tested with JDK 25, Android Gradle Plugin 9.5, compileSdk 37 and minSdk 24.

> **Keep your signing key safe.** An app update must be signed with the same key as the installed one,
> and Google sign-in only works for fingerprints registered in Firebase. If you lose the key, you must
> uninstall the app, register a new fingerprint and download a fresh `google-services.json`.

## Notes and limits

- **Hidden posts** are filtered in the app, not by the rules. Someone calling the database directly could still read them.
- **The leaderboard** reads up to 500 posts per list. A much bigger community would need a server-side score.
- **Export** shares all posts as one JSON text through Android's share sheet, which suits a few thousand posts.
- Announcement end times use the owner's phone clock.

## License

Licensed under the [Apache License 2.0](LICENSE). Copyright 2026 Mistry Siddh.

## Credits

Made by Mistry Siddh for the AI Agent Community.
The pixel font is [Pixelify Sans](https://fonts.google.com/specimen/Pixelify+Sans), under the SIL Open Font License.
