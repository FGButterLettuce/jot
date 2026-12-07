# Jot

Jot is a personal fork of the [Pebble mobile app](https://github.com/coredevices/mobileapp) (GPL-3.0)
cut down to the **Index** features only (voice capture → notes, reminders, lists, timers, answers),
for iPhone only. The iPhone **Action Button** takes the place of the Index 01 ring.

Not affiliated with Core Devices. "Pebble" is their trademark and is not used in Jot's name.

## How it works

1. Press the Action Button (Shortcut → **Jot → Capture Thought**). Jot opens on the recorder.
2. Speak, then tap **Finish**.
3. Speech is transcribed on the phone (Apple SpeechAnalyzer by default; Pebble's downloadable
   on-device model is selectable in Settings → Speech recognition).
4. The Index agent (prompt and tools are unchanged from upstream) runs on **Claude** using the
   user's own API key, and files the result as a note, reminder, list item, timer or answer.

## What changed from upstream

| Area | Upstream | Jot |
|---|---|---|
| Home screen | Watch home with bottom tabs | Index feed only (`composeApp/.../ui/JotHome.kt`) |
| Startup | Watch BLE, weather, health, locker sync | Index only (`CommonAppDelegate.init`) |
| Agent backend | Pebble's private Nenya server | Claude Messages API, user's key (`experimental/.../ring/api/ClaudeNenyaClient.kt`) |
| API key | n/a (Pebble pays) | Settings → Claude → Claude API key, stored in Keychain |
| Speech-to-text default | Pebble cloud (Wispr Flow) | Apple on-device (`STTConfig` default) |
| iOS Shortcuts | ~20 watch intents | One intent: Capture Thought (`iosApp/iosApp/PebbleShortcuts.swift`) |
| Platforms | Android + iOS | iOS only |

`server/` holds an optional Node server that speaks the old Nenya API and forwards to Claude, for a
future hosted mode where users don't bring their own key. The app does not use it today.

## Build (iOS)

See upstream's README for prerequisites (Java 17, CocoaPods, Android SDK for the Gradle plugin,
Xcode with the iOS platform). Then:

```bash
cp iosApp/iosApp/GoogleService-Info-dummy.plist iosApp/iosApp/GoogleService-Info.plist
./gradlew podInstall
open iosApp/iosApp.xcworkspace   # set your Team + bundle id, run on a device
```

## Keeping up with upstream

`git fetch upstream && git merge upstream/main`. Jot's edits are kept small and marked with
`// Jot:` comments where they change upstream behaviour, to keep merges manageable.
