# AudioFy

A local music player for Android, written in pure Java and styled after YouTube Music.
Built on the HRA (Hi-Res Audio) engine: 32-bit float decode → DSP → `AudioTrack`
(`ENCODING_PCM_FLOAT`) at the source sample rate (44.1 – 192 kHz), with crossfeed and
432 Hz tuning.

No Gradle, no AndroidX, no third-party dependencies — the APK is built straight from
`aapt2` / `javac` / `d8` / `apksigner`.

## Screens

| Now playing | Home (YouTube Music style) | App icon |
|---|---|---|
| ![Player](screenshots/22_player_fullbleed.png) | ![Home](screenshots/24_nav_pill.png) | ![Icon](screenshots/23_icon_check.png) |

- **Home** — Songs / Albums / Artists filter chips, 2-column Quick picks, full song list
- **Explore** — album grid with artwork
- **Library** — sound-quality card, Liked music, All songs, Albums, Artists, Settings
- **Now playing** — blurred artwork backdrop (full-bleed behind the status bar), HRA chip
  (`HRA · 44.1 kHz · 32-bit float`), seek bar, shuffle / prev / play / next / repeat, up-next queue
- **Search** — songs, albums and artists, live filtering
- **Mini player** — floating card above the bottom nav with progress bar and play / next
- **Bottom nav** — Home / Explore / Library with a rounded active pill and rounded ripple
- **Immersive** — navigation bar hidden (swipe to reveal), status bar transparent
- **Settings** — HRA engine on/off, 432 Hz tuning, crossfeed (+ amount), player volume

## HRA engine

`AudioEngine` opens the current track with `MediaExtractor` / `MediaCodec`, converts the
decoded PCM to 32-bit float (`ENCODING_PCM_FLOAT`), runs `Dsp` (crossfeed blend, optional
432 Hz resampler) and writes to `AudioTrack` at the source sample rate. If the device has
no float output path, it falls back to 16-bit PCM.

- **Crossfeed** — blends each ear with a low-passed copy of the other channel
- **432 Hz tuning** — retunes A4 from 440 Hz to 432 Hz (~0.32 semitone lower, 1.8% slower)
- **HRA toggle** — off switches to a plain 16-bit PCM path

## Project layout

```
app/src/main/AndroidManifest.xml
app/src/main/java/com/tirex/audiofy/
  MainActivity.java    UI, tabs, player, search, settings, queue
  AudioService.java    foreground MediaSessionService + queue
  AudioEngine.java     32-bit float playback pipeline
  Dsp.java             crossfeed + 432 Hz resampler
  Library.java         MediaStore scan (songs / albums / artists)
  ArtLoader.java       artwork cache (memory + disk)
  Ui.java              widget toolkit (M3Slider, M3Switch, Chip, IconView, shaped images)
  Theme.java           YouTube Music dark palette
  Icon.java            canvas-drawn icons
  Prefs.java           SharedPreferences wrapper
tools/ApkPack.java     packs resources + dex into an aligned APK
build.sh               aapt2 → javac → d8 → ApkPack → apksigner
```

## Build

Requires a Java 21 JDK, `android.jar` (API 36) and aapt2 / d8 / apksigner jars.
`build.sh` reads them from `$HOME/tc/env.sh` (`$J`, `$ANDROID_JAR`, `$AAPT2`, `$D8JAR`,
`$APKSIGNER_JAR`, `$LD_LIBRARY_PATH`).

```sh
bash build.sh
```

Output: `AudioFy.apk` next to `build.sh`, also copied to `/storage/emulated/0/Download/AudioFy.apk`.
The debug keystore is generated on first run at `$HOME/.audiofy-debug.keystore`.

## Install

Copy the APK to the device and tap it in the Files app (or `adb install -r AudioFy.apk`).
Permissions: `READ_MEDIA_AUDIO` (or `READ_EXTERNAL_STORAGE` on Android ≤ 12),
`POST_NOTIFICATIONS`, `FOREGROUND_SERVICE_MEDIA_PLAYBACK`, `WAKE_LOCK`.

Package: `com.tirex.audiofy` · version 1.0.2 · minSdk 26 · targetSdk 36

## Changelog

- **1.0.2** — Album art on the lock screen / media controls and as the notification
  large icon; audio focus duck/restore now respects the player volume; `versionCode 3`.
- **1.0.1** — Settings About row reads the app version from the package
  (`versionCode 2`).
- **1.0** — First release: HRA 32-bit float engine, crossfeed, 432 Hz tuning,
  Home / Explore / Library, search, queue, mini player.
