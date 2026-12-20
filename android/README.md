# Mundwerk for Android

[Deutsch](README.de.md)

A floating dictation button: it appears while a text field is active. A short press records, another press has your
STT-Suite transcribe it and writes the text at the cursor. A long press (released without moving) brings or hides the keyboard (with the keyboard hidden it is held down from the start, so it does not pop up first); a double tap shows the history beside the button, where a tap writes the entry into the field (without Enter; without a field it is copied) and a tap elsewhere closes the list; pressing long and then moving drags the button; whether it shows up
otherwise is a setting. The button can be dragged anywhere and stays where you leave it. Start and end sound like in the Windows app (`assets/sounds/`, at the
media volume).

While it records, a ✕ next to the button discards the recording. If the STT-Suite could not transcribe a recording,
a ↻ there sends it again; if a text found no field, the button beside the badge inserts it (both can be switched off). Adjustable as in the Windows app: longest recording and
end after silence (off by default), tones (melodic or sine) and their volume, Enter after the text (from Android 11),
the waiting time per address and the size of the history; the history is also in the app, where a tap copies an entry.

State: early version, tried on a phone with Android 13: dictation and the long press for the keyboard. Android 10 has not
been tried yet. Runs from Android 10; from Android 13 the app writes like a keyboard and sees fields the keyboard is told about (Firefox), below that it sets the whole text
of the field anew.

The top of the app says whether Mundwerk is on. **Pause** keeps the service loaded, but it listens to nothing and shows
no button; *Resume* brings it back. **Quit altogether** switches the accessibility service off; only Android's
accessibility settings switch it on again, Android lets no app do that itself.

The app's own texts are German or English: by default following the phone, or chosen in the app. The language you dictate
in is a separate choice and is detected automatically by default; German, English and further languages can be set.

## What you need

- **A running [STT-Suite](https://github.com/Peuqui/STT-Suite)** on a computer of your own. The app does not transcribe
  by itself and uses no third-party service; without the suite it can do nothing. The suite has to be reachable in the
  network (not only on `127.0.0.1`), and you need its token.
- **A reverse proxy with HTTPS** in front of it, with a certificate Android trusts (the app does not accept self-signed
  ones). The app speaks HTTPS only. To use it away from home, the proxy has to be reachable from outside.

## Access through the reverse proxy

The app is no browser and cannot fill in a proxy's login page. It therefore gets two paths of its own without that login,
which go to the computer's network address, not to `127.0.0.1`. That way the STT-Suite asks for its token on every
request (over loopback it would not). Example for nginx (leave out `auth_request off` if the proxy has no login):

```nginx
location = /stt-suite-app/transcribe {
    auth_request off;
    proxy_pass http://<network address>:5080/transcribe;
    client_max_body_size 100M;
    proxy_read_timeout 600s;
}
location = /stt-suite-app/status {
    auth_request off;
    proxy_pass http://<network address>:5080/status;
}
```

The address in the app is then `https://<domain>/stt-suite-app`. Check after setting it up: without a token,
`/stt-suite-app/status` has to answer with 401.

## Installation

1. Download the APK from the [releases page](https://github.com/Peuqui/Mundwerk/releases) to the phone.
2. Tap it in a **file manager** and allow installing from that source. Straight from the browser, Play Protect may block
   the installation. With a computer, `adb install <file>.apk` works too.
3. Open Mundwerk, enter the STT-Suite's address and token, save, allow the microphone.
4. Switch the service on in the accessibility settings. If Android refuses that for sideloaded apps: app info, menu,
   "Allow restricted settings".
5. Switch battery optimisation off for Mundwerk.
6. Leave the "Mundwerk shortcut" in the accessibility settings off: it is a button of the system, always visible, and only
   toggles the service.

The service reads which text field has the focus and what is in it, to insert at the cursor. Only the recording is sent,
to the STT-Suite you entered.

## Building

Needs JDK 17 and the Android SDK (platform 37):

```bash
JAVA_HOME=~/Android/jdk-17 ANDROID_HOME=~/Android/Sdk ./gradlew assembleDebug testDebugUnitTest lintDebug
```

The APK is in `app/build/outputs/apk/debug/`. The test against a running suite needs `MUNDWERK_LIVE_URL`,
`MUNDWERK_LIVE_TOKEN_FILE` and `MUNDWERK_LIVE_WAV`, otherwise it is skipped.

`assembleRelease` signs with the key named in `~/.config/mundwerk-android/signing.properties` (`storeFile`,
`storePassword`, `keyAlias`); without that file the APK is unsigned.

Badge and app icon come from `STT-Suite/ui/badge/` (`scripts/sync_ui.py`; do not edit the copies there).
