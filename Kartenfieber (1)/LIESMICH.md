# Kartenfieber

Kartenspiel für 2 bis 8 Spieler, nur im lokalen WLAN.

## Hochladen
Alles in den Repository-Ordner kopieren, dann:

    git add -A
    git commit -m "Kartenfieber"
    git push

Unter Actions wird gebaut, die APK liegt danach unter Releases. Das Repository muss
öffentlich sein, sonst findet die App keine Updates. Eine ältere Version vorher deinstallieren.
Jeder weitere Push auf main/master erzeugt ein Update.

Hinweis: app/key.p12 ist der Signaturschlüssel und liegt offen im Repository.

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
