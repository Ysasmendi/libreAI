# LibreAI

[Guía en español](README.md)

Choose which assistant to open when you press and hold an AirPod with [LibrePods](https://github.com/librepods-org/librepods). LibreAI 0.2.1 runs on Android 11 or later and requests no permissions. The version of LibrePods linked below requires Android 13 or later for this gesture.

## Language

LibreAI follows your Android language preferences. It uses the first supported language in your list, English or Spanish, and defaults to English if neither is listed.

On Android 13 and later, go to **Settings → Apps → LibreAI → Language** to set a language just for LibreAI. Choose **System default** to follow your phone again. The exact path varies by device. On Android 11 and 12, change the language in system settings.

Your assistants, favorites and last command stay in place when you switch languages. Android dialogs and the names and interfaces of other apps may use a different language.

## Install or update

Install one APK. To update LibreAI 0.2.0 and keep your choices, use the same variant and signing key.

- **LibreAI.apk** uses the original One Touch AI package, `dev.pulsavoz.bridge`.
- **LibreAI-Prueba.apk** uses `dev.pulsavoz.bridge.preview`. It can run alongside an older One Touch AI installation signed with another key. It has separate preferences and registers separately for voice commands.

## Set up the gesture

1. In LibreAI, select **Automatic → Choose an app** for direct access. Tap **Test** before saving. To choose on each press, use **Ask every time → Choose favorites**. Leave all entries unchecked to see the full list.
2. In LibrePods, choose **Digital Assistant** for the press-and-hold gesture on one AirPod. You can keep noise control on the other.
3. In LibreAI, tap **Test Android voice command → Continue**. If Android asks, choose **LibreAI**. Selecting **Always** can affect other accessories that send the same command.
4. With your phone unlocked and the camera closed, press and hold the AirPod. Try again with LibrePods in the background and with the assistant already open.

Try **Assistant** and **Voice command** if the app offers both. **Open app** opens the normal app screen. The assistant controls whether it starts listening and which microphone it uses.

## Troubleshooting

| What you see | What to check |
| --- | --- |
| Android sends the command to another app | Open **Connection and settings → Current app settings**. Check defaults and test again. Some devices skip the Android chooser. |
| The play button works but the gesture does nothing | In **Connection and settings**, tap **Clear last command**. Try the gesture and return to LibreAI without running the Android test. If no command appears, check the gesture in LibrePods and Android background restrictions. |
| **Launch requested** | LibreAI asked Android to open the app. Check the assistant to see if it started listening. |
| **Screen off or locked** or a timeout | Unlock your phone and try again. LibreAI discards requests that do not gain focus within five seconds. |
| An option is no longer available | Select a new option. A failed launch leaves the saved choice intact. |

You can keep your current system assistant. To handle Android assistant requests differently from the AirPod gesture, use **Connection and settings → Android assistant → Choose a different app**.

## Privacy and verification

[LibrePods sends](https://github.com/librepods-org/librepods/blob/89356c08cea3db0b6b54792d9329d09a87cc85fa/android/app/src/main/java/me/kavishdevar/librepods/services/AirPodsService.kt#L1187-L1222) `ACTION_VOICE_COMMAND` without identifying the earbud or when it was pressed. Both sides use the same settings. Other compatible senders can also trigger the command.

LibreAI saves choices locally and excludes them from backups. It keeps only the last command, time and result. This record is replaced on the next command and discarded when checked after 24 hours. You can clear it at any time. LibreAI does not record audio.

Build with `./build.sh` or `./build.sh --preview` using JDK 17+, Android SDK Platform 35 and Build Tools 35.0.0. Run `./tests/run.sh` with Java 21 and Maven 3.9 for Android 11, 13, 15 and 16. See the [build and signing instructions in Spanish](README.md#compilación) before publishing.
