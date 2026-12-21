# JARVIS X

JARVIS X is a voice-first Android assistant prototype built with Kotlin, Jetpack Compose, Material 3, Android speech recognition and TextToSpeech, Room, and the OpenAI Responses API. Its primary screen is an assistant status and voice visualizer, not a chat transcript.

## What works

- Tap-to-speak through Android's installed speech-recognition provider, with runtime microphone permission handling.
- Spoken responses through Android TextToSpeech.
- Encrypted local OpenAI key storage using an AES-GCM key held in Android Keystore.
- Responses API requests with function definitions and a small in-memory conversation context.
- Confirm-before-launch Android actions: open apps, dialler prefill, SMS draft, website/search, alarm UI, calendar event form, and supported settings screens.
- Date/time and basic Android device information.
- Room storage for preferences and custom commands, with a screen to inspect, edit/add, and delete them. Custom commands are matched by exact phrase.
- Push-to-main and manually-triggered GitHub Actions build that uploads a debug APK.

## Not implemented

- **Wake phrase detection is not implemented.** JARVIS X does not detect “Hey JARVIS”, does not keep the microphone open, and has no microphone foreground service or always-on notification. No offline engine is bundled; continuous and lock-screen listening are therefore unavailable.
- Conversation summaries are not currently generated or stored. The database includes a summary table, but saving summaries is not exposed until opt-in summarization is implemented.
- Device-specific OEM behavior for intents and speech providers has not been validated on physical devices.

Listening is explicit and foreground-only: the user taps the microphone, Android starts its speech input UI, and the app handles one recognition result. Audio handling is performed by the configured Android speech provider; its privacy behavior depends on the device/provider. JARVIS X itself does not upload raw audio to OpenAI.

Actions that could affect the device or user require a confirmation in JARVIS X first. Calls are never placed directly, SMS messages are only opened as drafts, and alarm/calendar forms are left for the user to review and save. Android may not have a handler installed for every intent; unavailable actions return an error instead of being reported as successful.

## Configure an OpenAI API key

1. Install and open JARVIS X, tap **Settings**, and enter your OpenAI API key.
2. The app encrypts the key with AES-GCM and stores only ciphertext in private app preferences; the encryption key is held by Android Keystore. The key is never written to Room or application logs.
3. Use **Remove key** to delete the stored key.

A key embedded in a client-side Android app can be extracted from an APK or at runtime. Local Keystore encryption reduces exposure at rest, but does not make a client-side key secret from a device owner. Use a protected backend proxy before distributing the app broadly. The API client is isolated in `ai/` so it can be redirected to such a proxy later. OpenAI API requests send recognized text, not microphone audio.

## Build

Requirements: JDK 17, Android SDK Platform 35, and Gradle 8.9 or use the GitHub Actions workflow.

```sh
gradle --no-daemon testDebugUnitTest lintDebug assembleDebug
```

The debug APK is written to `app/build/outputs/apk/debug/app-debug.apk`. The workflow runs on pushes to `main` and via **Actions → Build Android APK → Run workflow**, then publishes the APK as the `jarvis-x-debug-apk` artifact for 14 days. The artifact is an unsigned debug build; install it on a test device with Android 8.0 (API 26) or newer. Do not use it as a production release.

## Permissions and limits

- `RECORD_AUDIO`: requested when the user taps the microphone; needed for tap-to-speak.
- `INTERNET`: needed for OpenAI Responses API calls.
- No contacts, SMS-sending, call-placement, calendar-write, or Accessibility permissions are used.
- Speech recognition requires a compatible recognition provider installed on the Android device.
- This project has not been device-tested or published as a production app.
