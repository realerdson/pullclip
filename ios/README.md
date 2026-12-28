# PullClip for iPhone

The iPhone version of PullClip: SwiftUI, iOS 16 and later. It does what the Android app does, with the same texts in the same five languages. yt-dlp runs on the phone itself, inside an embedded Python.

## Get the app

Each push to `ios-app` builds and tests the app on GitHub's Macs (`.github/workflows/ios.yml`). A successful run has an artifact **PullClip-ipa** with `PullClip.ipa`.

That file is unsigned. A tool such as [Sideloadly](https://sideloadly.io) or [AltStore](https://altstore.io) signs it with your own Apple ID and installs it from a Windows PC or a Mac:

1. Download the artifact and unzip it.
2. Connect the iPhone by cable, open Sideloadly, drop `PullClip.ipa` on it, enter your Apple ID and press Start.
3. On the iPhone, trust the developer under Settings → General → VPN & Device Management, and turn on Settings → Privacy & Security → Developer Mode.

With a free Apple ID the app works for 7 days, then has to be installed again (your files stay when you install over it). With a paid Apple Developer account it is a year. Apple's rules don't allow apps that download from sites like YouTube, so don't expect the App Store to accept it.

## Build it yourself

On a Mac with a recent Xcode:

```sh
brew install xcodegen
ios/scripts/prepare.sh        # fetches Python, yt-dlp and certificates (checksums are pinned), makes the project
open ios/PullClip.xcodeproj
```

The shared logic has no iPhone parts, so its tests also run on Linux: `swift test --package-path ios/Core`.

## What is where

```
Core/            logic without iOS: models, yt-dlp output parsing, play queue, song matching, download plans
App/Native/      Python, JavaScriptCore and LAME, in Objective-C
App/Services/    downloads, joining and converting, settings, notifications, Photos, Shortcuts
App/Music/       library, covers, player (AVAudioEngine with equalizer)
App/Views/       the screens
Python/          the bridge the app calls, and the yt-dlp plugin that solves YouTube's JavaScript with JavaScriptCore
ShareExtension/  "PullClip" in the Share menu
Tests/ UITests/  run against a small web server on the Mac
scripts/         make_strings.py writes the texts from the Android app's; make_images.mjs the icons
```

## Different from Android

- **Background.** Plain files keep downloading while PullClip is closed. Streams (HLS/DASH, some sites) stop about half a minute after leaving the app and continue when it is opened again.
- **Files** are in the Files app under On My iPhone → PullClip. Videos and photos are also added to Photos, unless that is switched off in Settings.
- **Clipboard.** iPhone apps can't read it without consent. PullClip only learns that a link was copied, and reads it when you tap Paste.
- **Quick Settings tile** is a "Download copied link" action in the Shortcuts app instead.
- **Music** plays what PullClip downloaded and songs synced to the Music app. Apple Music songs are protected and can't be played.
- **Left out:** surround sound, the Folders tab, and checking for new versions of PullClip.
- WebM and MPEG-TS files can be downloaded, but iPhones can't play them.
