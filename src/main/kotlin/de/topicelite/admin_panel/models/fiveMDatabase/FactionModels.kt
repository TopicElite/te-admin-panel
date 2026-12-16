package de.topicelite.admin_panel.models.fiveMDatabase

import de.topicelite.admin_panel.gameschema.CharacterLinks
import java.time.LocalDateTime

/**
 * Ein Charakter aus der FiveM-Game-DB, wie ihn die Fraktions-Mitgliederliste braucht.
 *
 * Bewusst nicht [CharacterListItem] wiederverwendet: dort fehlen `jobGrade` und `gradeLabel`,
 * die für die Rangfolge innerhalb einer Fraktion die eigentliche Information sind.
 */
data class FactionJobMember(
    /** `users.identifier`, Format `char{n}:{hash}`. */
    val identifier: String,
    /** Hash ohne `char{n}:`-Prefix — Teil der Charakter-Detail-URL. */
    val licenseHash: String,
    val charNum: Int,
    val firstName: String,
    val lastName: String,
    val job: String,
    val jobLabel: String,
    val jobGrade: Int,
    /** Rang-Label aus `job_grades` — `null`, wenn der Grade dort nicht gepflegt ist. */
    val gradeLabel: String?,
    val lastSeen: LocalDateTime?,
    /** Am Boden laut `ina_bl_ambulance` (offener Eintrag in `ems_deaths`), siehe [EmsDeathStage]. */
    val isDead: Boolean,
    /** Stufe am Boden, `null` = steht. */
    val deathStage: String? = null,
    /**
     * Anstellung suspendiert (Feld `employment.suspended`) — der Charakter kann mit diesem Job nicht
     * in den Dienst. Read-only im Panel; gesetzt wird das ausschließlich im Multijob-Skript.
     */
    val suspended: Boolean = false,
    /**
     * Die Zugehörigkeit kommt aus einer Anstellung (Entität `employment`) und nicht nur aus
     * dem aktiven Job des Charakters.
     *
     * Aktuell nicht angezeigt — die Entscheidung war, Zweitjob-Mitglieder gleichberechtigt zu
     * listen. Das Feld fällt beim Zusammenführen ohnehin ab und erspart eine zweite Abfrage, falls die
     * Unterscheidung später doch gewünscht wird.
     */
    val fromMultiJob: Boolean = false,
) {
    val fullName: String get() = "$firstName $lastName".trim()
    val characterPath: String? get() = CharacterLinks.view(identifier)
}
