package de.topicelite.admin_panel.models.fiveMDatabase

/**
 * A character's "downed" state from the ambulance script (game DB, table `ems_deaths`).
 *
 * While a character is down it has **one** row with `outcome = 'open'`. It stays open on logout
 * (protection against combat logging); `stage` holds the last stage.
 *
 * `users.is_dead` is **not** usable for this: the ambulance script only clears it on the character's
 * next login, so many characters keep `is_dead = 1` without being down.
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

    /** Display text of the stage; `null` while standing. Unknown stages count as downed. */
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
