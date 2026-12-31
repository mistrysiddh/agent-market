<p align="center">
  <img src="docs/logo.png" width="180" alt="Skills.md logo: a pixel robot reading a book">
</p>

<h1 align="center">Skills.md</h1>

<p align="center">An Android community app for sharing what makes AI agents useful:<br>
<b>Skills.md files</b>, <b>prompts</b> and <b>MCP servers</b>.</p>

Black-and-white, pixel-art look (Pixelify Sans). Built with Kotlin, Jetpack Compose and [Supabase](https://supabase.com) (open source). No Google or Firebase libraries.

## Download and updates

Pick one. Routes 2 and 3 update the app for you.

**1. Direct APK.** Get the latest from the **[Releases page](https://github.com/mistrysiddh/agent-market/releases/latest)**.

1. Download `Skills.md-v1.4.1.apk` on your Android phone (Android 7.0 or newer).
2. Open it. If Android asks, allow your browser or file manager to **install unknown apps**.
3. Tap **Install**, then open **Skills.md** and sign in with GitHub or Google.

Updates for a direct install: the app looks for a new version when it opens and once a week (a notification tells you), and the banner's **Install** button downloads the file, checks its SHA-256 against the release checksum and hands it to Android's installer. You can also tap **Check now** in Account, About. The weekly check can be switched off there.

**2. F-Droid repository, with automatic updates.** Add this repository in the F-Droid app
(Settings, Repositories, **+**), or open the link on your phone:

```
https://mistrysiddh.github.io/agent-market/repo?fingerprint=E77DBACE4B997B25540B84D084C835C195EFBDCE6C361F13F416D1A9CFF9FFA4
```

Then search for **Skills.md** and install. F-Droid shows an update and a notification when a new version is published.
The app is not in the main F-Droid catalogue yet; until it is, use this repository.

**3. Obtainium, straight from GitHub releases.** Install [Obtainium](https://obtainium.imranr.dev/), then open
[this link](obtainium://add/https://github.com/mistrysiddh/agent-market) on your phone, or paste
`https://github.com/mistrysiddh/agent-market` into Obtainium's **Add app**. It watches the releases, notifies you of new versions and installs them.

Each release lists a SHA-256 checksum (`Skills.md-vX.Y.Z.apk.sha256`) so you can check the file wasn't changed.

## Features

**Sharing**
- Three lists: **Skills.md**, **Prompts** and **MCP Server**, one shared post format
- Publish, like, comment and save posts, with search
- Sort by **New**, **Top** or **Trending** (likes spread over the post's age)

**Accounts**
- Sign in with **GitHub** or **Google** (the browser opens the login page, then returns to the app)
- My posts, Saved, Replies, Edit profile (name and bio), Stats, Linked accounts
- Light and dark mode, sign out, delete account (removes your posts and sign-in from the server)
- An About page, open to signed-out users too

**Ranking**
- 10 points per post and 2 per like. Levels: Newcomer, Contributor, Builder, Expert, Legend
- Account age tiers (Fresh, Regular, Veteran, Elder) and badges, counted from first sign-in
- A top-50 leaderboard, worked out by the database from the public posts

**Owner tools** (one account, enforced by the database's row level security, not just hidden in the UI)
- Pin, feature (a "Staff picks" strip), hide, edit and delete any post, and delete any comment
- Report queue, block users, verified badge
- Announcement banner with a timer, which users can close
- Dashboard and a JSON export of all posts

## How the pieces fit

| Part | What it does |
|---|---|
| `app/src/main/java/com/mistrysiddh/` | The whole app, in Compose |
| `Supa.kt` | A small Supabase client over plain HTTPS: login (GitHub, PKCE), session, requests |
| `Backend.kt` | Reads and writes for posts, likes, comments, profile, saved items, leaderboard |
| `Owner.kt` | Owner-only actions and the owner panel sections |
| `Ranking.kt` | Points, levels, age tiers, badges, trending score |
| `supabase/schema.sql` | The database and its security rules: what each user may read and write |

All three lists live in one `posts` table (`section` is `skills`, `prompts` or `mcp`), with `likes` and `comments` tables.
Likes are counted by a database trigger, so scores can't be faked. Hidden posts, blocked users and the
owner's powers are enforced by row level security in `supabase/schema.sql`. The app only holds the project's
public key, which can do nothing the rules don't allow.

## Build it yourself

You need your own free Supabase project.

1. **Create a Supabase project.** In the SQL editor, run `supabase/schema.sql`.
2. **Set up GitHub login.** Create a GitHub OAuth app whose callback is `https://<your-project>.supabase.co/auth/v1/callback`,
   then enable GitHub under Authentication, Providers, and paste its client id and secret.
   Under Authentication, URL Configuration, add `com.mistrysiddh://login-callback` to the redirect list.
3. **Put your project in the app.** Set `URL` and `KEY` (the publishable key) in
   `app/src/main/java/com/mistrysiddh/SupabaseConfig.kt`.
4. **Pick the owner.** Sign in once, find your user id under Authentication, Users, and run
   `insert into public.owner (id) values ('<your user id>');`
5. Build and install:

```bash
./gradlew assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

For a non-debuggable release APK, signed with your key, run `tools/release.sh`
(set `KEYSTORE`, `KS_PASS` and `KS_ALIAS` for your own key; it defaults to the debug key).

Built and tested with JDK 25, Android Gradle Plugin 9.5, compileSdk 37 and minSdk 24.

> **Keep your signing key safe.** An app update must be signed with the same key as the installed one.
> If you lose the key, people must uninstall the app and install again.

## Notes and limits

- **Login:** GitHub or Google, both through the browser (no Google libraries, so F-Droid accepts it). The same email on both is one account.
- **Live updates** arrive by polling while the app is open (every minute for lists, every few seconds for an open post), not by a push connection.
- **Posting limits:** 10 posts a day and 30 comments an hour per person.
- **App updates:** direct APK installs show a notice when GitHub has a newer release. F-Droid installs update through F-Droid.
- **Export** shares all posts as one JSON text through Android's share sheet, which suits a few thousand posts.
- Announcement end times use the owner's phone clock.
- The data is stored on Supabase's servers, so the app needs an internet connection.

## License

Licensed under the [Apache License 2.0](LICENSE). Copyright 2026 Mistry Siddh.

## Credits

Made by Mistry Siddh for the AI Agent Community.
The pixel font is [Pixelify Sans](https://fonts.google.com/specimen/Pixelify+Sans), under the SIL Open Font License.
