# Kartenfieber

Kartenspiel für 2 bis 8 Spieler, nur im lokalen WLAN.

## APK bauen

**Mit PC (Android Studio):** ZIP entpacken, Ordner "Kartenfieber" öffnen, Sync abwarten,
dann Build > Build APK(s). Ergebnis: app/build/outputs/apk/debug/app-debug.apk

**Ohne PC (GitHub):** Neues Repository anlegen, den *Inhalt* des Ordners hochladen
(inklusive .github). Unter "Actions" läuft "APK bauen"; danach die Datei
"Kartenfieber-APK" herunterladen, entpacken und installieren.
Am Handy blendet der Datei-Upload versteckte Ordner oft aus: dann in GitHub
"Add file > Create new file", als Namen .github/workflows/apk.yml eingeben und den Inhalt einfügen.

## Spielen
1. Alle ins selbe WLAN (oder Hotspot eines Handys).
2. Einer tippt "Spiel eröffnen", die anderen "Spiel beitreten".
3. Wird nichts gefunden: die IP aus dem Warteraum eingeben. Gast-WLANs sperren
   Verbindungen zwischen Geräten oft ganz.

## Regeln
- Farbe, Zahl oder Symbol muss passen; ★ und +4 gehen immer.
- Wer nicht legen will, zieht 1 Karte. Passt sie, darf man sie legen oder passen.
- "Letzte!" drücken, BEVOR man die vorletzte Karte legt, sonst +2.
- +2/+4: Der Nächste zieht und setzt aus (kein Stapeln).
- Die App beim Spielen offen lassen.
