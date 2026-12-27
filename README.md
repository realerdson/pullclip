# PullClip

An Android app that downloads media from direct links and from TikTok, Instagram, YouTube and many other sites. You paste a link, share one to the app, or let it notice a link on the clipboard. Files are saved to shared storage and can be played in the app. Choose **Video** or **Audio only** on Home; **Settings → High quality** gets up to 1080p.

Kotlin · Jetpack Compose (Material 3, DM Sans) · MVVM + Clean Architecture · Hilt · Room · Retrofit/OkHttp · WorkManager · Media3 · Coil 3

## Build

Requires JDK 17+ (Android Studio's bundled JBR works) and the Android SDK with platform 37, NDK 30.0.16248370 and CMake 4.1.2 (for the MP3 encoder; Android Studio's SDK Manager installs both).

```sh
./gradlew :app:assembleDebug        # app/build/outputs/apk/debug/app-<abi>-debug.apk
./gradlew :app:testDebugUnitTest    # domain + data unit tests
./gradlew :app:lintDebug
```

### Release builds

```sh
./gradlew :app:bundleRelease        # app/build/outputs/bundle/release/app-release.aab
./gradlew :app:assembleRelease      # app/build/outputs/apk/release/app-<abi>-release.apk (arm64-v8a for phones)
```

Release builds are shrunk with R8 and signed with the upload key. The key and its passwords are kept outside the project:

- Keystore: `~/.android/pullclip/pullclip-upload.jks` (alias `pullclip-upload`, RSA 4096, valid until 2054)
- Passwords: `~/.android/pullclip/keystore.properties` (`storeFile`, `storePassword`, `keyAlias`, `keyPassword`)

To use another location (another machine, CI), set `PULLCLIP_SIGNING_PROPERTIES` to the path of a properties file with those four keys. Without one, the release build is produced unsigned (`app-release-unsigned.apk`). Never commit either file; `.gitignore` excludes `*.jks`, `*.keystore` and `keystore.properties`.

Upload certificate SHA-256: `7C:A9:4C:C4:5A:90:4B:77:E9:FC:5C:A7:B4:A9:8B:68:65:B2:8D:59:68:90:03:86:3C:EF:4B:89:35:C1:91:E7`

Toolchain: AGP 9.1 with built-in Kotlin (no `kotlin-android` plugin), Kotlin 2.4, KSP 2.3, Gradle 9.3.1. Supports Android 10 (minSdk 29) and up; compiled against SDK 37, targets SDK 36.

## Layers

```
app/src/main/java/com/pullclip/app/
├── domain/        pure Kotlin, no Android imports
│   ├── model/        Download, ResolvedMedia, DownloadError
│   ├── repository/   DownloadRepository, LinkResolver, ClipboardRepository (interfaces)
│   ├── usecase/      StartDownload, Observe*, Cancel/Retry/Delete, Get/DetectClipboardLink
│   └── util/         LinkParser
├── data/          implementations
│   ├── api/          MediaApi (Retrofit), DirectLinkResolver, MediaHeaders (header parsing)
│   ├── db/           Room entity, DAO, database
│   ├── storage/      MediaStorage (MediaStore / Scoped Storage)
│   ├── extract/      YtDlpExtractor, YtDlpOutput (JSON parsing), YtDlpProgress, MediaJoiner, Mp3Converter + LameEncoder (JNI)
│   ├── worker/       DownloadWorker (foreground CoroutineWorker, resumes with Range), ProgressThrottle, notifications,
│   │                 UpdateExtractorWorker (yt-dlp), AppUpdateWorker (PullClip), KeepPartialFilesWorker
│   ├── update/       GitHubReleases, GitHubAppUpdates
│   ├── settings/     PrefsDownloadPreferences (Video / Audio only, quality, MP3), PrefsAppearancePreferences (System / Light / Dark)
│   ├── clipboard/    AndroidClipboardRepository
│   └── repository/   DownloadRepositoryImpl (Room + WorkManager)
├── di/            Hilt modules
├── presentation/  Compose screens, ViewModels (StateFlow), theme, components
├── MainActivity.kt   receives ACTION_SEND shares
└── PullClipApp.kt    Hilt app, WorkManager + Coil config
```

ViewModels call only use cases. Use cases see only domain interfaces. Room entities and Retrofit types stay in `data/`.

## How the Android constraints are handled

| Constraint | Approach |
|---|---|
| Clipboard is readable only by the focused app (Android 10+) | Checked when the window regains focus, plus an explicit **Paste link** button. On Android 12+ every read shows a system "pasted" notice, so `hasNewLinkCandidate()` first looks at the `ClipDescription` (timestamp, URL classification, sensitive flag), which reads no content. It reads the text only for a new, link-like clip. |
| Receiving links reliably | Share target: `ACTION_SEND` `text/plain` → `IncomingLinks` → Home. |
| Downloading without opening the app | Quick Settings tile **Download link** (`presentation/tile/`). A tile has no window, so it can't read the clipboard. It opens `ClipboardDownloadActivity`, an invisible trampoline that waits for window focus, reads the link, queues it on an app-wide scope and closes at once. Its toast waits until Android 13+'s own "pasted" notice is gone. On Android 13+, the How-to sheet offers an **Add Quick Settings tile** button (`StatusBarManager.requestAddTileService`). |
| Long downloads get killed | `DownloadWorker` calls `setForeground()` with `FOREGROUND_SERVICE_TYPE_DATA_SYNC`, requires network, retries with exponential backoff, and tells a user cancel apart from a system stop. |
| Room write spam | `ProgressThrottle`: at most one write per whole percent, no more than every 400 ms. On a timer when the size is unknown. |
| Dropped connections | An interrupted download keeps its pending MediaStore file. The next attempt sends `Range: bytes=<size on disk>-` with `If-Range` (strong ETag or Last-Modified) and appends on 206. It starts over on 200 (file changed) and finishes on 416 when the file is already whole. Decisions live in the pure, unit-tested `RangeResume`. Pause (status `PAUSED`) stops the work but keeps the partial file; Resume continues from it. Cancelling deletes the partial file. |
| Duplicates | A link that is downloading or already downloaded (file still present) is refused, also after redirects; a paused one is resumed. The Home snackbar offers "Download again". |
| Storage | A file of known size must fit with 50 MB to spare before it is queued. A full disk while writing fails at once (no retries) and keeps the partial file for Retry. |
| Long pauses | Android deletes pending files about a week after they were last marked pending. Pausing renews that, and `KeepPartialFilesWorker` renews every partial file daily. |
| Scoped Storage | MediaStore insert with `IS_PENDING` → stream → publish. Saves to Movies/Music/Pictures/Download `/PullClip`. No storage permission needed. |
| Notifications (Android 13+) | `POST_NOTIFICATIONS` is requested on the first download. The download runs whether or not it's granted. |
| Failure notices | A failed download (or a post with failed files) notifies on its own channel, **Download problems**, which can make a sound while progress stays quiet. It says why, in the app's words, and offers **Retry** (`RetryDownloadReceiver`) unless trying again can't help (private, deleted, login-only…; `DownloadNote.canRetry`), plus **Free up space** when storage is full. |

## Scope and yt-dlp

`LinkResolver` is `data/api/SmartLinkResolver.kt`:

- **Direct file links** go to `DirectLinkResolver`.
- **TikTok, Instagram, YouTube, Facebook, X and Snapchat links** (`domain/model/Platform.kt`) go to [yt-dlp](https://github.com/yt-dlp/yt-dlp), which runs on the phone (`data/extract/YtDlpExtractor.kt`, through [youtubedl-android](https://github.com/yausername/youtubedl-android), which bundles yt-dlp and a Python runtime).
- **Any other link that turns out to be a web page** is offered to yt-dlp too, before the "not a media file" message.

yt-dlp first *finds* the file (`--dump-single-json`, parsed by `data/extract/YtDlpOutput.kt`, with the format choices in `YtDlpExtractor`). Then one of two engines downloads it:

- **One plain file** (TikTok, Instagram, YouTube's 360p or M4A sound, most sites): the usual `DownloadWorker` request, resumable with `Range`, exactly as for a direct link.
- **Anything else** (YouTube above 360p, where picture and sound are separate; streams; sound to take out of a video): yt-dlp downloads it itself (`YtDlpExtractor.download`, an item saved as `extractorItem` in Room) into `noBackupFilesDir/extractor-downloads/<id>/`. Pause stops yt-dlp and keeps its `.part` files, so Resume continues them. When it's done, `MediaJoiner` puts the parts together and the result is copied into MediaStore; the folder is deleted, also on cancel or delete. Progress is read from yt-dlp's output (`YtDlpProgress`, which adds the parts up).
- **Joining without ffmpeg:** `MediaJoiner` uses Android's own `MediaExtractor`/`MediaMuxer`. It copies tracks without re-encoding: an H.264 picture and an AAC sound into MP4, the AAC sound of a video into M4A, an MPEG-TS stream into MP4. So the high-quality choice asks yt-dlp for H.264 + AAC (`bv[vcodec^=avc]+ba[acodec^=mp4a]`, sorted to 1080p). PullClip doesn't bundle youtubedl-android's ffmpeg: it can't start on phones with 16 KB memory pages (Android 15+ devices, the Android 17 emulator), and it would add about 35 MB per APK.
- **Audio only:** a ready-made sound file when the site has one (YouTube's M4A, TikTok's MP3), downloaded by PullClip itself; otherwise the sound is taken out of the video. A link downloaded as video and as audio is not a duplicate.
- **MP3 (Settings → Audio format):** a sound that isn't MP3 already goes to yt-dlp (so it stays resumable), then `Mp3Converter` decodes it with Android's `MediaCodec` and encodes it with LAME at 192 kbit/s CBR: a few seconds per minute of sound. LAME 3.100 (encoder only) is built from source in `app/src/main/cpp` with the NDK and CMake set in `app/build.gradle.kts` (16 KB page aligned, about 0.2 MB per processor type). LAME is LGPL-2.0 (`app/src/main/cpp/lame/COPYING`).
- **Live streams** aren't saved.
- **Photo posts:** Instagram photos come from yt-dlp itself: with `--ignore-no-formats-error` it lists a post's pictures as thumbnails, and `YtDlpOutput` takes the largest when an item has no video at all. yt-dlp doesn't know TikTok photo posts, so PullClip ships a yt-dlp plugin (`assets/ytdlp-plugins/…/pullclip_tiktok.py`, loaded with `--plugin-dirs`). It reuses yt-dlp's TikTok page loading and returns each photo as a format with id `photo`, which the format selector accepts last. TikTok's `/photo/` pages no longer carry the post (the browser loads it later), so the plugin falls back to the `/video/` page of the same id, which still lists the photos. To try the plugin on a computer: `yt-dlp --plugin-dirs app/src/main/assets/ytdlp-plugins -f photo -g <link>`.
- **Posts with several files** (up to 35: a TikTok photo post, an Instagram carousel) are still one download each, but they share a `batchId` (the first file's id) and a `postTitle`. The lists join them with `groupIntoPosts()` into one `PostCard`, which shows their progress together, acts on all of them, and opens to a grid of the files. The worker sends one notification for the post once its last file is finished. Database version 6 groups posts saved before then: same page link, started within a minute.
- **Playing and viewing:** every card, the player and the photo viewer show the file's type (`Download.fileType`: MP4, M4A, MP3, JPG…). The player has its own controls (`PlayerControls`): seek bar, play/pause, stop, back and forward 10 s, repeat and speed; a video's frame follows its shape (up to 4:5 for tall phone videos). Pictures open in `PhotoViewerScreen` (swipe between them, pinch or double-tap to zoom), with their post's other photos; the **Gallery** tab shows every saved photo.
- **Music player** (the **Music** tab): songs from the phone's media index (`MediaStoreMusicLibrary`), as Songs, Downloaded (Music/PullClip), Favourites, Playlists, Albums, Artists and Folders, with search. Without a permission the index lists only the files PullClip saved; **Allow** asks for `READ_MEDIA_AUDIO` (`READ_EXTERNAL_STORAGE` before Android 13) to list all of them. A downloaded song opened from Home or Downloads plays here, with the other downloaded songs after it; videos still open in the player. Playback runs in `PlaybackService` (a media3 `MediaSessionService`), so it goes on in the background with controls in the notification, on the lock screen and from headphones; the screens talk to it through `MediaControllerMusicPlayer`. Now Playing shows a turning record with the cover as its label (or the cover alone), shuffle, repeat (all / one), the queue, favourite and add-to-playlist; a mini player sits above the tabs. Favourites and playlists are Room tables (database version 7), keyed by the song's content URI.
- **Equalizer and bass boost:** `AndroidAudioEffects` puts the phone's own `Equalizer`, `BassBoost` and `Virtualizer` (android.media.audiofx) on the player's audio session and keeps the settings in SharedPreferences. Bass boost is on by default (60%); on a phone without the bass boost effect it is made with the equalizer's bands below 400 Hz.
- **Covers:** `LocalArtworkRepository` finds a song's cover once and saves it under the app's files (`files/artwork`), so it works offline: first the picture inside the file, then, if **Settings → Find covers online** is on (the default), Apple's free iTunes Search API, which needs no account or key. Only the cleaned-up title and artist are sent. `SongQuery` decides whether a result really is the song, and errs towards no cover: a TikTok caption such as "Best wallpapers ever" doesn't get some album's art. A song with no cover is tried again after a week, or after half an hour if the search failed.
- **Site headers:** each file comes with the headers its site requires (user agent, referer, cookies). They are kept in memory only. The worker finds the file again from the saved page link (`originUrl`, `originIndex`) after a restart or on a retry, since such links also expire. A resume on the new link is guarded by If-Range.
- **Updates:** sites change often, and the yt-dlp bundled in the APK ages fast (an old one reports public Instagram reels as "login required"). `UpdateExtractorWorker` fetches the latest stable yt-dlp soon after install and then weekly, whenever the phone is online. **Settings → Update yt-dlp** does it right away, and a failure that an update may fix shows a snackbar with a Settings action.
- **First start:** yt-dlp is unpacked (a few seconds) in the background when the app starts.
- **APK size:** Python ships as native libraries, so the build makes one APK per processor type (`splits.abi`): about 24 MB each. Phones use `arm64-v8a`, the emulator `x86_64`.
- **Speed:** finding a YouTube video takes yt-dlp a while on a phone (up to a minute or two, longer the first time), because it must solve YouTube's JavaScript challenge with the bundled QuickJS.
- **Licence:** youtubedl-android is GPL-3.0 (LAME is LGPL-2.0, compatible with it). Sharing builds of PullClip means sharing its source under the GPL.
- **Privacy:** links are read on the phone and sent only to the site they belong to. yt-dlp errors are logged by category only, never with the link.

## App updates

PullClip isn't in a store, so it checks GitHub Releases itself: `AppUpdateWorker` weekly, and **Settings → Check for updates**. A newer release (tag `vX.Y.Z`, compared with `versionName`) shows a notification, once per version, that opens the APK for the phone's processor type (or the release page). Installing stays the user's choice.

It is off until a repository is set: `pullclip.updateRepo=owner/repo` in `gradle.properties` (empty means off, and the Settings section is hidden). Only public repositories work, since the app sends no token.

To publish an update:

1. Raise `versionCode` and `versionName` in `app/build.gradle.kts`.
2. `./gradlew :app:assembleRelease` (signed with the upload key; every update must use the same key, or Android refuses to install it over the old one).
3. Create a GitHub release tagged `v<versionName>` and attach the four `app-<abi>-release.apk` files with their names unchanged: the app picks its APK by the processor type in the name.

## Text and translations

Every user-facing string is in `res/values/strings.xml` (English), translated in `values-fr`, `values-es`, `values-pt` and `values-sw`. A new string must be added to all five, or lint fails with MissingTranslation. Android's own folder names (Movies, Music, Pictures, Download) stay in English in every language, as they appear on the phone. `generateLocaleConfig` lists the languages under **Settings → Apps → PullClip → Language** on Android 13+.

Code outside Compose never builds display text:

- ViewModels and background components send `UiText` (a string resource plus arguments), resolved in the UI. Errors from starting a download are typed `DownloadError`s, mapped to resources in `presentation/util/Messages.kt`.
- Why a download is waiting or failed is a `DownloadNote`, saved in Room as a stable code (`storage_full`, `http:404`, …), not as text, so it shows in the current language. Older rows that still hold free text are shown as they are.
- `DownloadError` messages are for logs only.

## Tests

```sh
./gradlew :app:testDebugUnitTest          # JVM: link parsing, headers, range logic, start rules, yt-dlp output and progress parsing, version comparison, GitHub releases
./gradlew :app:connectedDebugAndroidTest  # emulator/device: DownloadWorker (both engines) vs a local server, MediaJoiner, Mp3Converter, MediaStore expiry, Room migrations, Home/Downloads/Settings screens
```

When you change the database: bump `version` in `PullClipDatabase`, add a `Migration` to `ALL_MIGRATIONS`, build once so Room exports the new schema to `app/schemas/` (keep every version there), and add a case to `DatabaseMigrationTest`. It upgrades real databases built from the old schemas and also opens them the way the app does, so a missing migration fails the test rather than wiping users' download history.

The on-device worker tests use a plain-HTTP local server; `app/src/debug` allows cleartext to localhost in debug builds only.

## Next steps

- Have native speakers review the translations (so far reviewed only by machine)
- Set `pullclip.updateRepo` once there is a public GitHub repository for releases
- Install from the signed release APK (sideload); the app isn't meant for the Play Store
