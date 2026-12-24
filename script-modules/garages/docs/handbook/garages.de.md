# Garagen und Flotte

Garagen und die Fraktionsflotte gehören zu den Skript-Modulen **Garagen** und **Flotte** (Resource `te_garage`). Sie erscheinen im Menü unter **FiveM Config**, sobald ein Administrator die Module einschaltet. Garagen laufen über denselben Status-Ablauf wie Items und Shops ([Status-Ablauf](game-content.md#workflow)); die Flotte wirkt sofort.

## Garagen { #garages data-rights="canManageGarages" }

Unter **FiveM Config → Garagen** pflegst du die Garagen-Standorte des Garagen-Skripts. Sie laufen über den
[Status-Ablauf](game-content.md#workflow); nach dem Generieren reicht **Script neu starten**.

| Feld | Hinweis |
|---|---|
| **Garagen-Key** | Kleinbuchstaben, Ziffern, `_`. Nach dem Anlegen fest, weil jedes eingeparkte Fahrzeug ihn trägt. |
| **Anzeigename** | Name im Spiel. |
| **Fahrzeugart** | Auto / Motorrad, Boot oder Flugzeug / Heli. Bestimmt, was hier stehen darf. |
| **Art** | **Öffentlich** = Privatfahrzeuge, **Fraktion** = nur die Flotte, **Impound** = beschlagnahmt. |
| **Standort** | X · Y · Z · NPC-Heading. Hier stehen Blip, Marker und Garagen-NPC. Pflicht. |
| **Ausparkplätze** | X · Y · Z · Heading, mindestens einer. Sind alle belegt, kann niemand ausparken. |
| **Zugriff** | Nur bei „Fraktion“: Job · Mindestrang (0 = alle Mitglieder), mindestens ein Job. |
| **Begehbarer Innenraum** | Nur „Öffentlich“ und „Fraktion“: Halle wählen, dann bietet der NPC „Garage betreten“ an. Dazu optional der **Torpunkt**, an dem man mit dem Auto hineinfährt. |
| **Selten** | Blip (ohne Sprite kein Karteneintrag), Vorschau-Platz, Raw-Lua. |

!!! warning "Key und Löschen"
    Den Key kannst du nicht umbenennen: Lege eine neue Garage an und verlege die Fahrzeuge. Löschen lehnt
    das Panel ab, solange dort noch Flottenfahrzeuge stehen oder die Game-DB für die Prüfung nicht
    erreichbar ist.

Die Fahrzeuge der Fraktionen pflegst du nicht hier, sondern in der [Flotte](#fleet).

## Flotte { #fleet data-rights="canManageFleet" }

Unter **FiveM Config → Flotte** stehen die Fahrzeuge, die einer Fraktion gehören. Ein Eintrag ist genau ein
Fahrzeug mit eigenem Kennzeichen. Dieselbe Tabelle gibt es im Reiter **Flotte** der
[Job-Seite](jobs-world.md#jobs).

!!! danger "Wirkt sofort"
    Anlegen, Ändern, Verlegen und Löschen schreiben direkt in die Fahrzeugtabelle des Servers. Es gibt keinen
    Entwurf und keine Deploy-Anfrage; ein gelöschtes Fahrzeug lässt sich nicht wiederherstellen. Ein
    Neustart ist nicht nötig, die Garagen lesen den Bestand bei jedem Öffnen frisch.

- **Bestand je Fraktion** zeigt oben je Fraktion, wie viele Fahrzeuge eingeparkt, unterwegs oder
  beschlagnahmt sind. Darunter filterst du nach **Fraktion** und **Garage**; die Tabelle ist über die
  Spaltenköpfe sortierbar.
- **+ Fahrzeuge anlegen:** **Garage** (nur Fraktionsgaragen), **Fraktion** (nur Jobs mit Zugriff auf diese
  Garage), **Spawnname des Modells**, **Anzahl**, **Mindestrang**, optional **Kennzeichen-Präfix** (dann
  laufen die Nummern hoch, z. B. `LSPD001`, sonst 8 Zufallsbuchstaben), **Bezeichnung** und
  **Fahrzeugklasse**.
- **Bearbeiten:** Mindestrang und Bezeichnung.
- **Verlegen** in eine andere Fraktionsgarage mit passender Fahrzeugart, auf die die Fraktion Zugriff hat.
- **Löschen** entfernt das Fahrzeug endgültig.

Verlegen und Löschen gehen nur bei **eingeparkten** Fahrzeugen; sonst steht in der Zeile „nur bei
eingeparkt“. Kennzeichen werden nie wiederverwendet. Steht eine Garage rot als Rohwert, gibt es sie in der
Konfiguration nicht (mehr), und das Fahrzeug ist im Spiel nicht auffindbar: verlegen.

## Reiter Flotte auf der Job-Seite { #job-fleet data-rights="canManageFleet" }

Mit dem Flotten-Modul bekommt die Job-Seite den Reiter **Flotte**: die Fahrzeuge des Jobs — anlegen, Mindestrang und
Bezeichnung ändern, verlegen, löschen — genau wie unter [Flotte](#fleet), nur auf diesen Job gefiltert. Mindestrang 0 =
alle Mitglieder. Angelegt werden kann nur an Garagen, an denen der Job hängt. Unter **Standorte** zeigt die Job-Seite die
Fraktionsgaragen, auf die der Job Zugriff hat (nur Ansicht).

## Rechte { #rights }

| Gruppe | Recht | Bezeichnung | Erklärung |
|---|---|---|---|
| Garagen & Flotte | `canManageGarages` | Garagen verwalten | Garagen-Definitionen über Entwurf und Veröffentlichung pflegen |
| Garagen & Flotte | `canManageFleet` | Fraktionsflotte verwalten (wirkt sofort live) | Fraktionsfahrzeuge anlegen, ändern, verlegen und löschen, **sofort** in der Spieldatenbank |

| Seite (Menüweg) | Pfad | Recht |
|---|---|---|
| **FiveM Config → Garagen** | `/fivem/garages` | `canManageGarages` |
| **FiveM Config → Flotte** | `/fivem/fleet` | `canManageFleet` |
