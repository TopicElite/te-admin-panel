package de.topicelite.admin_panel.services.apitoken

/**
 * API revision (`/api/v1/…`) for AI tools. Every response carries the header [HEADER] with [REVISION], every
 * error response also the field `apiRevision`, and `GET /api/v1/me` names the revision and the latest change.
 * A tool that knows an older revision fetches only what is new with `GET /api/v1/changes?since=<revision>`.
 *
 * **Whoever changes something in the API that callers notice** (new route, new field, new limit, changed
 * behaviour) appends an entry here and increments [REVISION]. The AI guide (`templates/profile/api-guide.md`)
 * names the revision itself via `{{API_REVISION}}`.
 */
object ApiChanges {
    const val HEADER = "X-TE-API-Revision"

    data class Change(val revision: Int, val date: String, val panelVersion: String, val title: String, val details: List<String>)

    val CHANGES: List<Change> = listOf(
        Change(
            1, "2026-11-19", "1.96.1", "Ausgangsstand",
            listOf("Alle Routen bis Panel 1.96.1, beschrieben in der KI-Anleitung (/profile/api-tokens/anleitung.md)."),
        ),
        Change(
            2, "2026-11-20", "1.97.0", "Changelog-Texte mit mehreren Punkten, API-Stand",
            listOf(
                "changelogMessage (deploy-requests) und text (changelog-entries) nehmen mehrere Punkte an: " +
                    "einen Text mit Zeilenumbrüchen oder eine Liste von Texten. Jeder Punkt wird im Changelog eine eigene Zeile.",
                "Grenzen: höchstens 10 Punkte, je Punkt höchstens 200 Zeichen (vorher 500 Zeichen in einer Zeile). " +
                    "Ein unveränderter Alttext darf länger bleiben.",
                "Ein vorangestelltes „- “ oder „• “ je Punkt wird entfernt, leere Zeilen fallen weg.",
                "Antworten liefern zusätzlich changelogPoints (deploy-requests) bzw. points (changelog-entries) als Liste.",
                "Jede Antwort trägt den Header X-TE-API-Revision, Fehlerantworten zusätzlich das Feld apiRevision.",
                "GET /api/v1/me liefert api.revision und die letzte Änderung, GET /api/v1/changes?since=<Stand> alle neueren.",
            ),
        ),
        Change(
            3, "2026-11-20", "1.98.0", "Inventar: Items, Shops, Ankauf und Crafting",
            listOf(
                "Neue Routen /items, /shops, /sellshops, /crafting/categories, /crafting/recipes, /crafting/workbenches: " +
                    "lesen (GET), anlegen (POST), ändern (PATCH, nur gesendete Felder), löschen (DELETE). Alles wird Entwurf (DRAFT).",
                "GET /inventory/status zeigt je Bereich, was auf DRAFT, TESTING und REVIEW steht.",
                "POST /inventory/generate-dev = „Auf Dev generieren“ (nur Testserver, nur im Live-Panel, 6 je Stunde).",
                "POST /inventory/publish {area, changelogMessage, …} = „Veröffentlichen“: TESTING → REVIEW plus Deploy-Anfrage.",
                "Neue Scopes items:read/write, shops:read/write, crafting:read/write, inventory:generate-dev, inventory:publish. " +
                    "Bestehende Tokens bekommen sie nicht von selbst: unter Profil → API-Tokens → Bearbeiten anhaken.",
                "Raw-Lua (rawLua, items[].extraLua) nur mit dem Recht „Raw-Lua bearbeiten“, sonst 403 NO_PERMISSION.",
                "Prüffehler der Services kommen als 422 VALIDATION_FAILED mit der Meldung aus dem Browser.",
            ),
        ),
        Change(
            4, "2026-11-30", "0.1.0", "MDT-Routen entfernt",
            listOf(
                "Die Routen /mdt/dev/… und /mdt/live/… und die Scopes mdt-dev:* und mdt-live:* gibt es nicht mehr.",
                "Damit wirkt kein Scope mehr auf dem Live-Server.",
            ),
        ),
        Change(
            5, "2026-11-30", "0.1.0", "Englische Werte und Adressen",
            listOf(
                "Deploy-Anfragen: category nimmt SCRIPT, MAPS, VEHICLE, CLOTHING (vorher SKRIPT, MAPS, FAHRZEUG, KLEIDUNG), " +
                    "changeType nimmt NEW, CHANGED, FIX, REMOVED (vorher NEU, GEAENDERT, FIX, ENTFERNT). Antworten liefern die neuen Werte.",
                "Die KI-Anleitung liegt jetzt unter /profile/api-tokens/guide.md (vorher /profile/api-tokens/anleitung.md).",
            ),
        ),
        Change(
            6, "2026-12-01", "0.1.0", "txAdmin: beliebig viele Testserver",
            listOf(
                "Die Routen /txadmin/dev/… heißen jetzt /txadmin/{server}/…, {server} = key aus GET /txadmin/servers. " +
                    "Live-Server und unbekannte Server antworten mit 404 UNKNOWN_SERVER.",
                "Die Scopes txadmin-dev:* heißen txadmin-test:* und gelten für alle Testserver. Bestehende Tokens behalten sie.",
                "confirmName beim Stoppen und Neustarten ist der Name des Servers (name aus GET /txadmin/servers).",
            ),
        ),
        Change(
            7, "2026-12-02", "0.1.0", "Deploy-Anfragen mit Quell- und Zielserver",
            listOf(
                "POST und PATCH /deploy-requests nehmen sourceServer und targetServer (key). Ohne sie gilt die Vorauswahl des Panels.",
                "Die Quelle ist immer ein Testserver, sonst 422 UNKNOWN_SERVER. Antworten enthalten sourceServer und targetServer (Namen).",
                "Neu: GET /deploy-servers listet Quellen, Ziele und die Vorauswahl. GET /dev-files nimmt server=<key>.",
                "pathsChecked ist immer true: geprüft wird stets auf der Quelle.",
            ),
        ),
        Change(
            8, "2026-12-02", "0.1.0", "Generieren ohne Live-Panel-Sperre",
            listOf(
                "POST /inventory/generate-dev schreibt auf den Arbeitsserver des Panels. Ohne ihn 422 NOT_CONFIGURED (vorher 422 USE_LIVE_PANEL).",
                "GET /inventory/status: generateDevAvailable sagt, ob ein Arbeitsserver mit Dateizugriff eingerichtet ist.",
            ),
        ),
        Change(
            9, "2026-12-02", "0.1.0", "Items über die Datenbank (te_bridge)",
            listOf(
                "Nutzt der Arbeitsserver für Items den Datenbank-Weg, schreibt POST /inventory/generate-dev die Item-Datei nicht, " +
                    "sondern veröffentlicht die Items in seine Game-DB; die Meldung nennt die Revision.",
                "Nutzt das Standard-Ziel den Datenbank-Weg, enthält die Deploy-Anfrage von POST /inventory/publish (area ITEMS) " +
                    "die Item-Datei nicht.",
                "Die Item-Datei des Datei-Wegs heißt standardmäßig ox_inventory/data/te_panel_items.lua (vorher data/items.lua).",
                "generate-dev überspringt Dateien, deren Resource auf dem Server fehlt, und bricht ab (nichts geschrieben), wenn eine " +
                    "vorhandene Resource die Datei nicht lädt.",
            ),
        ),
        Change(
            10, "2026-12-08", "0.1.0", "Projektkürzel TE in Header und Token",
            listOf(
                "Der Header mit dem API-Stand heißt X-TE-API-Revision.",
                "Neue Tokens beginnen mit tep_. Tokens mit dem früheren Präfix werden nicht mehr angenommen: neu anlegen.",
            ),
        ),
        Change(
            11, "2026-12-09", "0.1.0", "Zeitangaben in UTC",
            listOf(
                "Zeitpunkte in Antworten sind ISO-8601 in UTC mit Z (2026-12-08T09:30:00Z), vorher mit dem Versatz der deutschen Zeit. " +
                    "Derselbe Zeitpunkt, nur anders geschrieben.",
                "Zeiten ohne Versatz, die ein Werkzeug schickt, gelten als Ortszeit der Systemzeitzone des Panels (Einstellung general.time-zone).",
            ),
        ),
        Change(
            12, "2026-12-15", "0.1.0", "Inventar: keine leeren Deploy-Anfragen, Dateipfade je Server",
            listOf(
                "POST /inventory/publish legt keine Deploy-Anfrage ohne Pfade mehr an. Items auf dem Datenbank-Weg ohne weitere " +
                    "Dateien: 409 DATABASE_ROUTE (die Items gehen im Panel über „Items in der Game-DB“), nichts wird REVIEW.",
                "Ohne Dateipfad für den Bereich auf dem Quellserver (Einstellungen → Server → Inventar; Ankauf und Crafting haben " +
                    "keinen Standard): 422 NOT_CONFIGURED, nichts wird REVIEW.",
                "POST /inventory/generate-dev meldet written nur, wenn wirklich eine Datei geschrieben oder die Items in die Game-DB " +
                    "veröffentlicht wurden; sonst 422 GENERATE_FAILED mit dem Grund je übersprungener Datei.",
            ),
        ),
        Change(
            13, "2026-12-15", "0.1.0", "Deploy-Anfragen: Quelle und Ziel nie derselbe Ordner",
            listOf(
                "Anlegen und Ändern einer Deploy-Anfrage lehnen zwei Server ab, deren resources/ derselbe Ordner ist oder " +
                    "ineinander liegt: 422 UNKNOWN_SERVER mit dem Ordner im Text (POST /inventory/publish: 422 NOT_CONFIGURED). " +
                    "Vorher scheiterte erst der Transfer.",
            ),
        ),
        Change(
            14, "2026-12-15", "0.1.0", "Inventar: Art der Deploy-Anfrage beim Veröffentlichen von Items",
            listOf(
                "POST /inventory/publish mit area ITEMS legt die Deploy-Anfrage als NEW an, wenn nur Items veröffentlicht werden, " +
                    "die noch nie an eine Deploy-Anfrage übergeben wurden; als REMOVED, wenn nur Löschungen anstehen; sonst wie bisher CHANGED. " +
                    "Die übrigen Bereiche bleiben CHANGED.",
            ),
        ),
        Change(
            15, "2026-12-15", "0.1.0", "txAdmin: Konsole ohne Konsolenrecht des txAdmin-Kontos",
            listOf(
                "POST /txadmin/{server}/console antwortet mit 422 TXADMIN_REJECTED, wenn das txAdmin-Konto des Panels auf dem Server " +
                    "kein Recht „Console: Write“ hat. Vorher kam success = true, txAdmin verwarf den Befehl aber ohne Antwort.",
            ),
        ),
        Change(
            16, "2026-12-17", "1.1.0", "Panel-Changelog in mehreren Sprachen",
            listOf(
                "Antworten von /panel-changelog tragen zusätzlich translations: je Sprachkürzel (z. B. de) ein Objekt {title, body}. " +
                    "Einträge aus den Release-Notes haben title/body auf Englisch und die Übersetzungen dort; von Hand angelegte meist keine.",
                "POST und PATCH ändern wie bisher nur title/body (die Grundfassung, Rückfall für jede Sprache); Übersetzungen bleiben unverändert.",
            ),
        ),
        Change(
            17, "2026-12-22", "1.2.0", "Fehlertexte und Hinweise auf Englisch",
            listOf(
                "message ist in jeder Fehlerantwort englisch, unabhängig von der Sprache des Besitzers und des Panels (vorher deutsch). " +
                    "code, HTTP-Status und Feldnamen bleiben gleich: auf code prüfen, nie auf den Text.",
                "Ebenso die Hinweise in hint, nextStep, warnings, workflow und message erfolgreicher Antworten. " +
                    "Meldungen von txAdmin selbst kommen weiter wörtlich.",
                "Diese Liste und die KI-Anleitung bleiben deutsch.",
            ),
        ),
    )

    val REVISION: Int = CHANGES.maxOf { it.revision }

    fun since(revision: Int): List<Change> = CHANGES.filter { it.revision > revision }

    fun dto(c: Change): Map<String, Any?> = linkedMapOf(
        "revision" to c.revision,
        "date" to c.date,
        "panelVersion" to c.panelVersion,
        "title" to c.title,
        "details" to c.details,
    )
}
