# Music

Native Android offline and cloud-hybrid music player (**Apple Music Offline**, `v2.7.4` / `versionCode 123`) built with **Kotlin** and **Jetpack Compose**.

## Tech Stack
- **UI:** Jetpack Compose + Material 3 (`androidx.compose`)
- **Playback:** AndroidX Media3 (`media3-exoplayer`, `media3-session`, `media3-common`) with foreground `MediaSessionService`
- **Metadata & Tagging:** `jaudiotagger` (`2.3.15`) + local SQLite & MediaStore scanning
- **Cloud / Bot Integration:** Telegram TDLib MTProto (`io.github.tdlib-android:core`), Firebase RTDB sync, OneDrive integration, encrypted `.amo` / `.amobackup` settings backup/import
- **Discovery & Catalog:** Parallel free public metadata/search across Apple iTunes Search/Lookup (`country=IN`), Wikipedia, and MusicBrainz (`ws/2` official JSON API for tracklist, singer, and duration verification), plus local `MassifyCatalogIndex` filmographies
- **Casting:** Google Cast (`play-services-cast-framework`), MediaRouter, and built-in DLNA/UPnP local LAN media server

## Project Requirements
- **Android Gradle Plugin:** `9.0.1`
- **Kotlin:** `2.3.20` (JVM Toolchain 17)
- **SDK:** `minSdk = 26`, `compileSdk = 36`, `targetSdk = 36`

## Build
```bash
./gradlew assembleDebug
```

Debug APK output: `app/build/outputs/apk/debug/app-debug.apk`
