# Crewcast for Android TV

Finds computers that are sharing with Crewcast on the same network, and plays their videos on the TV. It
plays the **original files**, MKV included, so nothing is converted or copied first.

The first time you choose a computer, the TV shows a 4‑digit code. Click **Allow** on the computer if it shows the
same one. You only do this once. To take a TV's access away, remove it in Crewcast on the computer under
**Settings → Paired TVs**.

## Build and install

You need JDK 17 or newer and the Android SDK (Android Studio brings both). Open this `android-tv` folder in
Android Studio, or use the terminal. If Gradle can't find the SDK, set `ANDROID_HOME` (on a Mac usually
`~/Library/Android/sdk`).

```bash
cd android-tv
./gradlew assembleDebug
```

The app is then at `app/build/outputs/apk/debug/app-debug.apk`. To install it:

1. On the TV, open **Settings → System → About** and press OK on **Android TV OS build** seven times.
2. In **Settings → System → Developer options**, turn on **USB debugging** (called **Network debugging** or
   **Wireless debugging** on some TVs).
3. Connect from the computer and accept the question on the TV:

```bash
adb connect TV_IP_ADDRESS:5555
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

To see what the app reports while testing: `adb logcat -s CrewcastDiscovery ExoPlayerImplInternal AndroidRuntime`

## Tests

```bash
./gradlew testDebugUnitTest
```

They run on the computer, without a TV, and drive the real screens with remote-control keys. Set
`CREWCAST_SHOTS=/some/folder` to also save pictures of the screens.

## What plays

The TV's own hardware does the decoding, so this differs between TVs. H.264 and 8‑bit HEVC play almost
everywhere. 10‑bit HEVC, AV1, Dolby and DTS sound depend on the TV, and the app says so when the TV can't play
something. Subtitles inside the file work; separate `.srt` files next to it aren't offered yet.

## How it is organised

| Folder | What it does |
|--------|--------------|
| `discovery/` | Finds computers over UDP, as described in [docs/TV-PROTOCOL.md](../docs/TV-PROTOCOL.md) |
| `net/` | Reads folders from the computer. Refuses every address outside a home network |
| `pairing/` | Asks the computer to let this TV in, and keeps the key it gets |
| `ui/` | The find, address, pairing and browse screens |
| `player/` | Playback with Media3 ExoPlayer, and the controls |

This is its own Gradle project. It isn't part of the Maven build of the computer app.

## Privacy

The app talks only to computers on your own network. It has no accounts, analytics or ads. It saves the
last address you typed in, a random ID for this TV, and the key from each computer it is paired with.
