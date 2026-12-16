package de.topicelite.admin_panel.services.fivem

/**
 * Ergebnis eines FiveM-API-Calls, der einen **DB-Fallback** hat.
 *
 * Die übrigen Methoden in [FiveMApiService] geben `Boolean` zurück — dort genügt „hat geklappt
 * oder nicht", weil es keine Alternative gibt. Sobald ein Fallback existiert, reicht das nicht
 * mehr: er darf nur greifen, wenn der Server **nicht erreichbar** war, niemals wenn der Server
 * die Operation **fachlich abgelehnt** hat.
 *
 * Konkreter Fall: ein Multijob-Skript erlaubt nur eine bestimmte Zahl Anstellungen. Wird das
 * überschritten, antwortet die Lua-Route mit HTTP 409 und dem Grund. Käme das als „nicht erreichbar"
 * an, sähe der Nutzer „nichts geändert, Server weg" statt des eigentlichen Grunds.
 */
sealed interface FiveMCallResult {

    /** Der FiveM-Server hat die Operation ausgeführt. */
    data object Ok : FiveMCallResult

    /**
     * Der Server war erreichbar, hat die Operation aber abgelehnt (HTTP 4xx).
     * **Kein Fallback** — die Ablehnung ist das Ergebnis.
     */
    data class Rejected(val reason: String) : FiveMCallResult

    /**
     * Der Server war nicht erreichbar (Timeout, Connection refused, 5xx).
     * Der DB-Fallback darf greifen.
     */
    data object Unreachable : FiveMCallResult
}

/**
 * Ergebnis von `GET /v1/bundle/grant` ([FiveMApiService.bundleGrant]).
 *
 * Bewusst **nicht** [FiveMCallResult]: diese Route **schreibt** (legt ein Item ab). Dort genügt
 * „erreichbar oder nicht" nicht — ein Read-Timeout oder ein 5xx heißt „vielleicht ist das Bundle
 * schon da". Wer das wie `Unreachable` behandelt, legt es offline ein zweites Mal ab.
 */
sealed interface BundleGrantCallResult {

    /** Server hat geantwortet. `online = false` ⇒ Charakter nicht geladen, das Panel legt selbst ab. */
    data class Ok(val online: Boolean, val slot: Int?) : BundleGrantCallResult

    /** Fachlich abgelehnt (HTTP 4xx außer 404) — kein Offline-Weg. */
    data class Rejected(val reason: String) : BundleGrantCallResult

    /**
     * Sicher **nichts** passiert: Verbindungsaufbau gescheitert, oder die Route fehlt (404 —
     * `te_bridge` läuft noch ohne sie). Offline-Weg nur, wenn der Charakter nicht online ist.
     */
    data object Unreachable : BundleGrantCallResult

    /** Ausgang unbekannt (Read-Timeout, 5xx, unlesbare Antwort) — nichts tun, im Spiel prüfen. */
    data class Uncertain(val reason: String) : BundleGrantCallResult
}

/**
 * Ergebnis von `GET /v1/stash/remove-item` ([FiveMApiService.stashRemoveItem]).
 *
 * Die Frage hinter dem Aufruf ist „hält ox_inventory dieses Lager gerade im Speicher?". Nur wenn
 * **nicht**, darf das Panel selbst in die Tabelle `ox_inventory` schreiben — sonst überschreibt
 * der nächste Speicherlauf die Änderung wieder.
 *
 * Deshalb ist HTTP 404 hier **kein** [Unreachable] (anders als bei [BundleGrantCallResult]): der
 * Server läuft, kennt nur die Route nicht, und das Lager kann sehr wohl geladen sein.
 */
sealed interface StashRemoveCallResult {

    /** Das Lager war geladen, ox_inventory hat entfernt. */
    data class Removed(val count: Int) : StashRemoveCallResult

    /** Server erreichbar, Lager nicht im Speicher — das Panel schreibt in die Datenbank. */
    data object NotLoaded : StashRemoveCallResult

    /** Fachlich abgelehnt (HTTP 4xx außer 404), z. B. liegt im Slot inzwischen etwas anderes. */
    data class Rejected(val reason: String) : StashRemoveCallResult

    /** Verbindungsaufbau gescheitert: der Server läuft nicht, im Speicher liegt nichts. */
    data object Unreachable : StashRemoveCallResult

    /** HTTP 404 — die laufende `te_bridge` kennt die Route noch nicht. Kein Datenbank-Weg. */
    data object RouteMissing : StashRemoveCallResult

    /** Ausgang unbekannt (Read-Timeout, 5xx, unlesbare Antwort) — nichts tun, Ansicht neu laden. */
    data class Uncertain(val reason: String) : StashRemoveCallResult
}
