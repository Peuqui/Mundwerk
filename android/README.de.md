# Mundwerk für Android

[English](README.md)

Ein schwebender Diktier-Knopf: Er erscheint, solange ein Textfeld aktiv ist. Kurzer Druck nimmt auf, erneuter Druck
lässt die STT-Suite transkribieren und schreibt den Text an die Schreibmarke. Langer Druck (ohne Bewegung losgelassen) holt oder versteckt die
Tastatur; ob sie sonst erscheint, ist eine Einstellung. Ein Doppeltipp zeigt den Verlauf neben dem Knopf:
Antippen schreibt den Eintrag ins Feld (ohne Enter; ohne Feld wird er kopiert), ein Tipp daneben schließt die Liste.
Lang drücken und dann ziehen verschiebt den Knopf; er lässt sich frei verschieben und bleibt, wo man ihn loslässt. Start und Ende klingen wie in der Windows-App (`assets/sounds/`, in der
Medienlautstärke).

Während der Aufnahme steht neben dem Knopf ein ✕, das sie verwirft. Konnte die STT-Suite eine
Aufnahme nicht transkribieren, steht dort ↻ und sendet sie erneut; fand ein Text kein Feld, fügt der Knopf daneben ihn
ein (beides abschaltbar). Wie in der Windows-App einstellbar: längste
Aufnahme und Ende nach Stille (ab Werk aus), Töne (klangvoll oder Sinus, wie in Agent-Orc) und ihre Lautstärke, Enter nach dem Text (ab Android 11), die
Wartezeit je Adresse und die Größe des Verlaufs; der Verlauf steht auch in der App, dort kopiert Antippen.

Stand: frühe Fassung, auf einem Handy mit Android 13 erprobt: Diktat und langer Druck für die Tastatur.
Android 10 ist noch nicht erprobt. Ab Android 10; ab Android 13 schreibt die App wie eine Tastatur,
darunter setzt sie den ganzen Feldtext neu.

Oben in der App steht, ob Mundwerk an ist. **Pause** lässt den Dienst geladen, aber er hört auf nichts und zeigt keinen
Knopf; *Fortsetzen* holt ihn zurück. **Ganz beenden** schaltet die Bedienungshilfe ab; wieder einschalten lässt sie sich
nur in den Bedienungshilfen von Android, das erlaubt Android keiner App selbst.

Die Oberfläche der App ist Deutsch oder Englisch: ab Werk nach der Sprache des Handys, in der App auch fest wählbar. Die
Diktiersprache ist eine eigene Auswahl und steht ab Werk auf automatischer Erkennung; fest wählbar sind Deutsch,
Englisch und weitere Sprachen.

## Was du brauchst

- **Eine laufende [STT-Suite](https://github.com/Peuqui/STT-Suite)** auf einem eigenen Rechner. Die App transkribiert
  nicht selbst und nutzt keinen fremden Dienst; ohne die Suite kann sie nichts. Die Suite muss im Netz erreichbar sein
  (nicht nur auf `127.0.0.1`), und du brauchst ihr Token.
- **Einen Reverse-Proxy mit HTTPS** davor, mit einem Zertifikat, dem Android vertraut (selbst signierte nimmt die App
  nicht an). Die App spricht nur HTTPS. Für unterwegs muss der Proxy von außen erreichbar sein.

## Zugang über den Reverse-Proxy

Die App ist kein Browser und kann eine Anmeldeseite des Proxys nicht ausfüllen. Dafür bekommt sie zwei eigene Pfade ohne
Anmeldung, die an die Netzwerkadresse des Rechners gehen, nicht an `127.0.0.1`. So verlangt die STT-Suite bei jeder
Anfrage ihr Token (über Loopback täte sie das nicht). Beispiel für nginx (bei einem Proxy ohne Anmeldung entfällt
`auth_request off`):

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

In der App ist die Adresse dann `https://<Domain>/stt-suite-app`. Nach dem Einrichten prüfen: Ohne Token muss
`/stt-suite-app/status` mit 401 antworten.

## Installieren

1. Die APK von der [Release-Seite](https://github.com/Peuqui/Mundwerk/releases) auf das Handy laden.
2. In einem **Dateimanager** antippen und das Installieren aus dieser Quelle erlauben. Direkt aus dem Browser heraus
   blockiert Play Protect die Installation womöglich. Mit dem Rechner geht auch `adb install <Datei>.apk`.
3. Mundwerk öffnen, Adresse der STT-Suite und Token eintragen, speichern, Mikrofon erlauben.
4. Den Dienst in den Bedienungshilfen einschalten. Sperrt Android das für selbst installierte Apps: App-Info, Menü,
   „Eingeschränkte Einstellungen zulassen“.
5. Die Akku-Optimierung für Mundwerk ausschalten.
6. Die „Mundwerk-Verknüpfung“ in den Bedienungshilfen aus lassen: Sie ist ein Knopf des Systems, immer sichtbar, und
   schaltet nur den Dienst.

Der Dienst liest, welches Textfeld den Fokus hat und was darin steht, um an der Schreibmarke einzufügen. Gesendet wird
nur die Aufnahme, an die eingetragene STT-Suite.

## Bauen

Braucht JDK 17 und das Android-SDK (Plattform 37):

```bash
JAVA_HOME=~/Android/jdk-17 ANDROID_HOME=~/Android/Sdk ./gradlew assembleDebug testDebugUnitTest lintDebug
```

Die APK liegt unter `app/build/outputs/apk/debug/`. Der Test gegen eine laufende Suite braucht `MUNDWERK_LIVE_URL`,
`MUNDWERK_LIVE_TOKEN_FILE` und `MUNDWERK_LIVE_WAV`, sonst wird er übersprungen.

`assembleRelease` signiert mit dem Schlüssel aus `~/.config/mundwerk-android/signing.properties` (`storeFile`,
`storePassword`, `keyAlias`); ohne die Datei entsteht eine unsignierte APK.

Abzeichen und App-Symbol kommen aus `STT-Suite/ui/badge/` (`scripts/sync_ui.py`, dort nicht die Kopien ändern).
