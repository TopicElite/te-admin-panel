package de.topicelite.admin_panel.models.fiveMDatabase

/**
 * Zustand „am Boden" eines Charakters aus `ina_bl_ambulance` (Game-DB, Tabelle `ems_deaths`).
 *
 * Solange ein Charakter liegt, hat er dort **eine** Zeile mit `outcome = 'open'`. Sie bleibt auch
 * beim Ausloggen offen (Schutz vor Combat-Log), `stage` hält die letzte Stufe.
 *
 * `users.is_dead` ist dafür **nicht** brauchbar: Die Spalte stammt aus der Sky-Zeit, und
 * `ina_bl_ambulance` räumt sie erst beim nächsten Login des Charakters auf. Am 20.11.2026 standen
 * auf Prod 139 Charaktere auf `is_dead = 1` bei null offenen Einträgen.
 */
object EmsDeathStage {
    const val TABLE = "ems_deaths"

    /**
     * Open stage per character for [count] character keys as parameters: rows `(identifier, stage)`, newest first,
     * so the first row per character is its stage. Used where the character comes from the schema mapping
     * (`GameCharacterRepository`).
     */
    fun openStagesSql(count: Int): String =
        "SELECT d.identifier, d.stage FROM $TABLE d WHERE d.outcome = 'open' AND d.identifier IN (" +
            List(count) { "?" }.joinToString(",") + ") ORDER BY d.id DESC"

    /** Anzeigetext der Stufe; `null`, wenn der Charakter steht. Unbekannte Stufen gelten als „Am Boden". */
    fun label(stage: String?): String? = when (stage) {
        null, "" -> null
        "downed" -> "Am Boden"
        "unconscious" -> "Bewusstlos"
        "cardiac_arrest" -> "Herzstillstand"
        "dead" -> "Tot"
        else -> "Am Boden"
    }

    /** Message key of the stage for pages in the user's language (`user.death-stage.*`); `null` while standing. */
    fun labelKey(stage: String?): String? = when (stage) {
        null, "" -> null
        "unconscious" -> "user.death-stage.unconscious"
        "cardiac_arrest" -> "user.death-stage.cardiac-arrest"
        "dead" -> "user.death-stage.dead"
        else -> "user.death-stage.downed"
    }
}
