# Acortube Mobile

**English** | [한국어](README.ko.md)

**A phone-friendly YouTube downloader for Android, powered by yt-dlp**

Share a video from the YouTube app to Acortube, pick the quality and format, and it downloads on the phone itself. No PC needed.
This is the Android version of [Acortube](https://github.com/acortube/Acortube) (Windows).

## Installing

**Download the latest APK from [Releases](https://github.com/acortube/Acortube-Mobile/releases/latest).** Android 7.0 or later.

| File | For |
|---|---|
| `Acortube-<version>-Android-arm64.apk` | **Almost every phone** (64-bit) |
| `Acortube-<version>-Android-armv7.apk` | Only very old 32-bit phones |

1. Download the APK on your phone and open it.
2. Allow "Install unknown apps" for your browser or file manager when asked.
3. To update, install the new APK over the old one (no need to uninstall).

## Usage

1. In the YouTube app, tap **Share → Acortube**, or copy a link and tap the red **[Paste link]** button.
2. On the video card, choose:
   - **Video / Audio**
   - **Quality** (or **bitrate** for audio), with estimated sizes
   - **Format**: MP4, MKV, WebM / MP3, M4A, Opus, FLAC
   - **Save to**: `Download/Acortube` (default), `Download`, `Documents/Acortube` or another folder in Download
   - **Subs/Dub**: the video's own subtitles (embed or `.srt`) and other-language audio tracks
   - **Tags**: title, artist, album, year and cover, pre-filled from the title ("Artist - Song"), or off for a clean file
3. Tap **[Download]**. With **Instant download** on, it starts as soon as the link is loaded.

- Downloads keep going with the screen off; progress is shown in a notification.
- Finished files appear in your gallery and music apps. Tap one to open it, or share it.
- Playlists: pick the videos you want; they can be put in their own folder.
- yt-dlp, Python and FFmpeg are included. yt-dlp updates itself once a day (or from Settings).
- Korean and English, following the system language or chosen in Settings.

### Subscriptions (auto backup)

Subscribe to a YouTube channel or playlist, and new videos are downloaded automatically.

1. On the **Subscriptions** tab, put a channel (`@name`) or playlist link, or load one on the Download tab and tap **[Subscribe]**.
2. Choose what to get first: only new videos from now on (default), the 5 latest too, or everything already there (channels: the latest 30). Shorts and past live streams can be skipped.
3. Each subscription downloads with the card settings chosen when subscribing, into its own folder (e.g. `Download/Acortube/NASA`). Change it later from the subscription's menu → **Use current download settings**.

- Checks run in the background even when the app is closed: every 3 hours by default (1–24 in Settings), **on Wi-Fi only** by default. A notification tells you when new videos are found.
- Videos already seen are never downloaded twice.
- To keep downloading while the screen is off, tap **[Allow]** on the Subscriptions tab to turn off battery optimization for Acortube. Android may still delay checks a little to save battery.

### Troubleshooting

| Problem | Solution |
|---|---|
| "Bot check" error | Turn off any VPN (Cloudflare WARP, etc.), or switch between Wi-Fi and mobile data |
| 403 errors, downloads suddenly stop working | YouTube has often changed. Settings → **Update yt-dlp** |
| A video won't play in the gallery | Turn on **Phone-friendly video (H.264)** in Settings and download again |
| A download failed | Tap it to see the reason, then **Retry** or **Copy log** |

## Building

```
./gradlew assembleRelease
```

Needs Android SDK 35 and JDK 17 or later. One APK is built per CPU type (`arm64-v8a`, `armeabi-v7a`, `x86_64`).
For a signed release build, create `keystore.properties` next to `settings.gradle.kts`:

```
storeFile=/path/to/release.jks
storePassword=...
keyAlias=...
keyPassword=...
```

Without it, release builds are signed with the debug key.

## Project structure

```
app/src/main/java/io/github/formathyun/acortube/
  MainActivity.kt        Screens, share intent, permissions
  MainViewModel.kt       Loading links, the video card, instant download
  Engine.kt              yt-dlp / FFmpeg setup and updates (youtubedl-android)
  Downloads.kt           Download queue, saving the list
  DownloadService.kt     Foreground service and notifications
  Options.kt             Download options → yt-dlp arguments (same rules as the PC app)
  Models.kt              Parsing video / playlist info
  Tags.kt                Tag guessing ("Artist - Song")
  Errors.kt              yt-dlp errors → readable messages
  Settings.kt            Saved choices
  Subscriptions.kt       Channel / playlist subscriptions (same rules as the PC app)
  SubsWorker.kt          Background checks (WorkManager)
  ui/                    Jetpack Compose screens
app/src/main/res/values(-ko)/strings.xml   English / Korean text
app/src/test/            Unit tests (./gradlew test)
```

## License

Acortube Mobile's code is released under the [MIT License](LICENSE).
The APK includes [youtubedl-android](https://github.com/yausername/youtubedl-android) (GPL-3.0), so the distributed APK as a whole is subject to the GPL-3.0. See [NOTICE.md](NOTICE.md).
Only download content you have the right to save.
