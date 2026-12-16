# Live-Map

Die **Live-Map** zeigt alle gerade verbundenen Spieler des Hauptservers auf der Karte: wer wo steht, wer im
Fahrzeug sitzt, wie lange jemand schon spielt. Die Positionen meldet `te_bridge` alle paar Sekunden; das
Abzeichen **Live** oben rechts sagt dir, ob die Verbindung steht.

## Karte bedienen { #controls }

- **Zoomen:** Mausrad über der Karte.
- **Verschieben:** Karte mit gedrückter Maustaste ziehen (erst im gezoomten Zustand nötig).
- **Zurücksetzen:** Doppelklick auf die Karte.
- **Koordinaten abgreifen:** Ein einfacher Klick auf eine Stelle rechnet sie in Spielkoordinaten um und
  kopiert sie in die Zwischenablage. Ein Klick auf die eingeblendete Anzeige kopiert sie erneut.

## Spieler finden { #find }

Links liegt die **Kartensteuerung**. Das Suchfeld findet Spieler über Namen oder ID. Darunter lassen sich
Filter zuschalten; die Zahl im Abzeichen sagt, wie viele aktiv sind, **Filter zurücksetzen** räumt alle ab.

| Filter | Zeigt |
|---|---|
| Kürzlich verbunden | Spieler, die in den letzten 15 Minuten auf den Server gekommen sind |
| Im Fahrzeug | Spieler, die gerade in einem Fahrzeug sitzen |
| Zu Fuß | Spieler außerhalb eines Fahrzeugs |
| Nur Admins | Teammitglieder mit aktivem Panel-Zugang, die gerade im Spiel sind |

Der Schalter **Orte anzeigen** blendet die benannten Orte der Karte ein oder aus. Die Orte legt ein Admin unter
**Einstellungen → Betrieb** fest (Einstellung `livemap.locations`, je Zeile ein Ort als `Name|X|Y`); ohne Orte
zeigt der Schalter nichts.

## Die Spielerliste { #player-list }

Rechts steht die Liste aller sichtbaren Spieler mit **Name**, **Spielzeit** und **Ping**. Ein Klick auf eine
Spaltenüberschrift sortiert, ein Klick auf eine Zeile zoomt auf den Spieler und zentriert ihn. Das Abzeichen
in der Kopfzeile zeigt, wie viele Spieler die Filter übriglassen und wie viele insgesamt online sind. Über
den kleinen Pfeil klappst du die Liste ein, wenn sie die Karte verdeckt.

## Was die Markierungen sagen { #markers }

- Ein **Punkt** ist ein Spieler zu Fuß, ein **Fahrzeug-Symbol** ein Spieler im Fahrzeug.
- Spieler ohne Team-Zugang bleiben weiß. Teammitglieder erscheinen in der Farbe ihrer IC-Menü-Gruppe.
- Mit der Maus über eine Markierung fahren zeigt Namen und Position.

!!! note "Das Live-Abzeichen ist die Statusanzeige"
    Verschwindet es, kommen keine neuen Positionen mehr an und die Karte zeigt einen alten Stand. Wechselst
    du den Browser-Tab, pausiert die Übertragung bewusst und läuft weiter, sobald du zurückkommst.
