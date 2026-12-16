# Mundwerk für Android

Ein schwebender Diktier-Knopf: Er erscheint, solange ein Textfeld aktiv ist. Kurzer Druck nimmt auf, erneuter Druck
lässt die STT-Suite transkribieren und schreibt den Text an die Schreibmarke. Langer Druck holt oder versteckt die
Tastatur; ob sie sonst erscheint, ist eine Einstellung. Der Knopf lässt sich verschieben. Start und Ende klingen wie in der Windows-App (`assets/sounds/`, in der
Medienlautstärke).

Während der Aufnahme steht neben dem Knopf ein ✕, das sie verwirft. Wie in der Windows-App einstellbar: längste
Aufnahme und Ende nach Stille (ab Werk aus), Töne (klangvoll oder Sinus, wie in Agent-Orc) und ihre Lautstärke, Enter nach dem Text (ab Android 11), die
Wartezeit je Adresse und die Größe des Verlaufs; der Verlauf steht in der App, Antippen kopiert.

Stand: erste Fassung, auf einem Handy mit Android 13 erprobt: Diktat und langer Druck für die Tastatur.
Android 10 ist noch nicht erprobt. Ab Android 10; ab Android 13 schreibt die App wie eine Tastatur,
darunter setzt sie den ganzen Feldtext neu.

## Bauen

Braucht JDK 17 und das Android-SDK (Plattform 37):

```bash
JAVA_HOME=~/Android/jdk-17 ANDROID_HOME=~/Android/Sdk ./gradlew assembleDebug testDebugUnitTest lintDebug
```

Die APK liegt unter `app/build/outputs/apk/debug/`. Der Test gegen eine laufende Suite braucht `MUNDWERK_LIVE_URL`,
`MUNDWERK_LIVE_TOKEN_FILE` und `MUNDWERK_LIVE_WAV`, sonst wird er übersprungen.

## Zugang über den Reverse-Proxy

Die App spricht nur HTTPS. Sie ist kein Browser und kann eine Anmeldeseite des Proxys nicht ausfüllen; dafür bekommt sie
zwei eigene Pfade ohne Anmeldung, die an die Netzwerkadresse des Rechners gehen, nicht an `127.0.0.1`. So verlangt die
STT-Suite bei jeder Anfrage ihr Token (über Loopback täte sie das nicht).

```nginx
location = /stt-suite-app/transcribe {
    auth_request off;
    proxy_pass http://<Netzwerkadresse>:5080/transcribe;
    client_max_body_size 100M;
    proxy_read_timeout 600s;
}
location = /stt-suite-app/status {
    auth_request off;
    proxy_pass http://<Netzwerkadresse>:5080/status;
}
```

In der App ist die Adresse dann `https://<Domain>/stt-suite-app`. Nach dem Einrichten prüfen: ohne Token muss
`/stt-suite-app/status` mit 401 antworten.

## Einrichten auf dem Gerät

1. `adb install app-debug.apk` (aus dem Browser heraus blockiert Play Protect die Installation)
2. In Mundwerk Adresse der STT-Suite und Token eintragen, speichern, Mikrofon erlauben.
3. Den Dienst in den Bedienungshilfen einschalten. Sperrt Android das für selbst installierte Apps: App-Info, Menü,
   „Eingeschränkte Einstellungen zulassen“.
4. Die Akku-Optimierung für Mundwerk ausschalten.
5. Die „Mundwerk-Verknüpfung“ in den Bedienungshilfen aus lassen: Sie ist ein Knopf des Systems, immer sichtbar, und
   schaltet nur den Dienst.

Abzeichen und App-Symbol kommen aus `STT-Suite/ui/badge/` (`scripts/sync_ui.py`, dort nicht die Kopien ändern).
