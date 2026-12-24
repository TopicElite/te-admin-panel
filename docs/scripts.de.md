# Skripte

Neben dem Panel und den Resources, die mit ihm kommen (te_bridge, te_staff, te_jobs, te_world), liegen weitere
Spiel-Resources des Projekts in einem eigenen Repository, **[te-scripts](https://github.com/TopicElite/te-scripts)**.
Sie brauchen te_bridge, aber nicht das Panel. Manche brauchen eine andere davon: te_mechanic braucht te_garage, te_arena
die Karte te_paintball_arena, te_apps braucht te_phone oder te_tablet. Einige haben ein optionales Panel-Modul. Framework,
Inventar, Target, Sprache und die übrigen Skripte des Servers sprechen sie nur über [te_bridge](bridge.de.md) an,
laufen also unter ESX, QBCore und Qbox.

| Paket | Resources | Seite |
|---|---|---|
| Fahrzeuge | `te_garage`, `te_mechanic`, `te_carsteal`, `te_carwax`, `te_transport` | [Fahrzeug-Skripte](vehicle-scripts.de.md) |
| HUD und Funk | `te_hud`, `te_radio` | [HUD und Funk](hud-radio.de.md) |
| Häuser | `te_housing` | [Häuser](housing.de.md) |
| Freizeit | `te_arena`, `te_paintball_arena`, `te_humanelabs`, `te_wildlife` | [Freizeit](leisure.de.md) |
| Handy | `te_phone`, `te_apps`, `te_tablet` | [Handy](phone.de.md) |
| Wirtschaft | `te_economy`, `te_coinshop`, `te_creatorcode`, `te_banking`, `te_sellshop`, `te_crafting` | [Wirtschaft](economy.de.md) |

Jeder Resource-Ordner hat eine `README.md` (englisch) mit der vollständigen Beschreibung, den Items, Exports und
Einstellungen; die Seiten hier sind der Überblick für Betreiber.

## Installieren { #install }

Jede Resource hat eine eigene Version und ein eigenes Release auf der
[Release-Seite von te-scripts](https://github.com/TopicElite/te-scripts/releases): Der Tag heißt
`<resource>-v<version>` (zum Beispiel `te_garage-v0.1.0`), die Datei `<resource>-<version>.zip` mit ihrer `.sha256`.
Solange eine Resource kein Release hat, nimm ihren Ordner aus dem Repository.

1. Das Archiv in den Ordner `resources/` des Spielservers entpacken, neben `te_bridge` (jeder Unterordner wie
   `resources/[te]/` geht). Den Ordnernamen behalten, andere Resources rufen sie unter diesem Namen auf.
2. Nach `oxmysql` und `te_bridge` starten:

   ```cfg
   ensure oxmysql
   ensure te_bridge
   ensure te_garage
   ```

3. Die Tabellen entstehen beim ersten Start.
4. Einstellungen: die Zeilen, die du änderst, aus `config.default.lua` (bei manchen Resources unter `config/`) in
   eine `config.lua` daneben kopieren. te_bridge liest und verbindet beide (Tabellen Schlüssel für Schlüssel, eine
   Liste ersetzt die Vorgabe-Liste ganz). `config.default.lua` selbst nie ändern, jedes Update ersetzt sie; die
   eigene `config.lua` gehört nicht zum Release.
5. Texte gibt es auf Englisch und Deutsch (Einstellung `Locale` bzw. `locale`: `en` oder `de`). Befehle hören in
   jeder Sprache auf ihren englischen Namen; eigene Namen: [Befehlsnamen](bridge.de.md#befehlsnamen).

Zum Aktualisieren den Ordner ersetzen und die eigene `config.lua` behalten.

**te_bridge:** die neueste te_bridge aus den [Panel-Releases](https://github.com/TopicElite/te-admin-panel/releases)
nehmen. Ein Skript, das einen Bereich oder Export von te_bridge nutzt, braucht eine Bridge, die ihn hat; was ein
Skript aufrufen darf, beschreibt die [Bridge-Schnittstelle](bridge-api.de.md).

## Optionale Teile

Bereiche, die ein Skript nutzt, für die auf deinem Server aber kein Skript läuft (Dispatch, Minispiel, HUD,
Lizenz-Skript …), fallen einfach weg: Die Funktion tut nichts, der Rest läuft weiter. Welche Bereiche es gibt und
welche Skripte te_bridge dafür kennt: [te_bridge](bridge.de.md).

## Fehler und Fragen

Probleme mit einem dieser Skripte gehören in die [Issues von te-scripts](https://github.com/TopicElite/te-scripts/issues),
Probleme mit te_bridge oder dem Panel in die [Issues von te-admin-panel](https://github.com/TopicElite/te-admin-panel/issues).
Sicherheitslücken: über die Sicherheitsrichtlinie des Repositorys, in dem das Problem liegt. te-scripts steht wie das
Panel unter der AGPL-3.0-or-later; Fremdbestandteile und ihre Lizenzen stehen in seiner
[THIRD_PARTY_NOTICES.md](https://github.com/TopicElite/te-scripts/blob/main/THIRD_PARTY_NOTICES.md).
