# PullClip

An Android app that downloads media from direct links. You paste a link, share one to the app, or let it notice a link on the clipboard. Files are saved to shared storage and can be played in the app.

Kotlin · Jetpack Compose (Material 3, DM Sans) · MVVM + Clean Architecture · Hilt · Room · Retrofit/OkHttp · WorkManager · Media3 · Coil 3

## Build

Requires JDK 17+ (Android Studio's bundled JBR works) and the Android SDK with platform 37.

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
│   ├── worker/       DownloadWorker (foreground CoroutineWorker, resumes with Range), ProgressThrottle, notifications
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

## Scope and yt-dlp

`LinkResolver` is `data/api/SmartLinkResolver.kt`:

- **Direct file links** go to `DirectLinkResolver`.
- **TikTok, Instagram, YouTube, Facebook, X and Snapchat links** (`domain/model/Platform.kt`) go to [yt-dlp](https://github.com/yt-dlp/yt-dlp), which runs on the phone (`data/extract/YtDlpExtractor.kt`, through [youtubedl-android](https://github.com/yausername/youtubedl-android), which bundles yt-dlp and a Python runtime).
- **Any other link that turns out to be a web page** is offered to yt-dlp too, before the "not a media file" message.

yt-dlp only *finds* the file (`--dump-single-json`, parsed by `data/extract/YtDlpOutput.kt`). The download itself is the usual `DownloadWorker` request, so progress, pause/resume, notifications and the player work as for any link. Details:

- **One file:** the format chosen is a single file holding both picture and sound, over plain HTTP(S). Sites that keep picture and sound apart (YouTube above 360p) would need merging, which PullClip doesn't do. Streams (HLS/DASH) aren't saved.
- **Photo posts:** Instagram photos come from yt-dlp itself: with `--ignore-no-formats-error` it lists a post's pictures as thumbnails, and `YtDlpOutput` takes the largest when an item has no video at all. yt-dlp doesn't know TikTok photo posts, so PullClip ships a yt-dlp plugin (`assets/ytdlp-plugins/…/pullclip_tiktok.py`, loaded with `--plugin-dirs`). It reuses yt-dlp's TikTok page loading and returns each photo as a format with id `photo`, which the format selector accepts last.
- **Site headers:** each file comes with the headers its site requires (user agent, referer, cookies). They are kept in memory only. The worker finds the file again from the saved page link (`originUrl`, `originIndex`) after a restart or on a retry, since such links also expire. A resume on the new link is guarded by If-Range.
- **Updates:** sites change often, and the yt-dlp bundled in the APK ages fast (an old one reports public Instagram reels as "login required"). `UpdateExtractorWorker` fetches the latest stable yt-dlp soon after install and then weekly, whenever the phone is online. **Settings → Update yt-dlp** does it right away, and a failure that an update may fix shows a snackbar with a Settings action.
- **First start:** yt-dlp is unpacked (a few seconds) in the background when the app starts.
- **APK size:** Python ships as native libraries, so the build makes one APK per processor type (`splits.abi`): about 20 MB each. Phones use `arm64-v8a`, the emulator `x86_64`.
- **Licence:** youtubedl-android is GPL-3.0. Sharing builds of PullClip means sharing its source under the GPL.
- **Privacy:** links are read on the phone and sent only to the site they belong to. yt-dlp errors are logged by category only, never with the link.

## Text and translations

Every user-facing string is in `res/values/strings.xml` (English), translated in `values-fr`, `values-es`, `values-pt` and `values-sw`. A new string must be added to all five, or lint fails with MissingTranslation. Android's own folder names (Movies, Music, Pictures, Download) stay in English in every language, as they appear on the phone. `generateLocaleConfig` lists the languages under **Settings → Apps → PullClip → Language** on Android 13+.

Code outside Compose never builds display text:

- ViewModels and background components send `UiText` (a string resource plus arguments), resolved in the UI. Errors from starting a download are typed `DownloadError`s, mapped to resources in `presentation/util/Messages.kt`.
- Why a download is waiting or failed is a `DownloadNote`, saved in Room as a stable code (`storage_full`, `http:404`, …), not as text, so it shows in the current language. Older rows that still hold free text are shown as they are.
- `DownloadError` messages are for logs only.

## Tests

```sh
./gradlew :app:testDebugUnitTest          # JVM: link parsing, headers, range logic, start rules, yt-dlp output parsing
./gradlew :app:connectedDebugAndroidTest  # emulator/device: DownloadWorker vs a local server, MediaStore expiry, DownloadCard, Room migrations
```

When you change the database: bump `version` in `PullClipDatabase`, add a `Migration` to `ALL_MIGRATIONS`, build once so Room exports the new schema to `app/schemas/` (keep every version there), and add a case to `DatabaseMigrationTest`. It upgrades real databases built from the old schemas and also opens them the way the app does, so a missing migration fails the test rather than wiping users' download history.

The on-device worker tests use a plain-HTTP local server; `app/src/debug` allows cleartext to localhost in debug builds only.

## Next steps

- Have native speakers review the translations
- Compose UI tests for whole screens (Home, Downloads)
- Install from the signed release APK (sideload); the app isn't meant for the Play Store
