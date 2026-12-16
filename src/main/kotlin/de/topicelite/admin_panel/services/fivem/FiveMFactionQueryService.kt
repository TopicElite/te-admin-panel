package de.topicelite.admin_panel.services.fivem

import de.topicelite.admin_panel.gameschema.CharacterId
import de.topicelite.admin_panel.gameschema.CharacterQueries
import de.topicelite.admin_panel.gameschema.EmploymentQueries
import de.topicelite.admin_panel.gameschema.GameCharacter
import de.topicelite.admin_panel.gameschema.GameCharacterRepository
import de.topicelite.admin_panel.gameschema.GameEmployment
import de.topicelite.admin_panel.gameschema.GameSession
import de.topicelite.admin_panel.gameschema.GameSessions
import de.topicelite.admin_panel.gameschema.JobQueries
import de.topicelite.admin_panel.models.fiveMDatabase.FactionJobMember
import org.springframework.stereotype.Service
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

/**
 * Lesezugriffe auf die FiveM-Game-DB für die Fraktionsverwaltung.
 *
 * **Warum eine eigene Klasse statt Anbau an [FiveMUserService]:** dort arbeitet die
 * Charakter-Suche durchgängig mit `LOWER(u.job) LIKE LOWER('%wert%')`. Für eine
 * Fraktions-Mitgliederliste ist das falsch — `police` würde dann auch `state_police` und
 * `police_academy` einsammeln. Hier wird ausschließlich **exakt** verglichen.
 *
 * **`null` vs. `emptyList()`:** [GameSessions.onPrimary] gibt bei einem SQL-Fehler
 * (DB weg, falsche Zugangsdaten) `null` zurück. Diese Unterscheidung wird hier bewusst nach
 * oben durchgereicht statt mit `?: emptyList()` zu verschlucken — sonst sähe „FiveM-DB nicht
 * erreichbar" in der UI genauso aus wie „Fraktion hat keine Mitglieder".
 *
 * Alles läuft über die Schema-Zuordnung (`gameschema/`): Charaktere über `character`, Anstellungen eines
 * Multijob-Skripts über `employment`.
 */
@Service
class FiveMFactionQueryService(
    private val fiveMMySQLService: FiveMMySQLService,
    private val characters: GameCharacterRepository,
    private val deathStages: EmsDeathStages,
    private val sessions: GameSessions,
) {
    private val dateTimeFormatter: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")

    private companion object {
        const val LINK_SEARCH_LIMIT = 20
    }

    /**
     * All characters that belong to this job — **employment or active job**.
     *
     * With a multijob script a character can be employed by several factions; the framework's job (`character.job`)
     * only says which of them is **active**. Asked only for that, everyone who holds the faction as a second job
     * would be missing. The employments come from the entity `employment` of the schema mapping; without it the list
     * is the active job alone.
     *
     * The list starts from the characters with the active job and adds the employed ones: nobody can drop out because
     * an employment row is missing, only come in. Employments of characters that no longer exist stay out. The grade
     * comes from the employment first, else from the character.
     *
     * @return `null` when the game database cannot be asked; otherwise the (maybe empty) list.
     */
    fun getMembersByJob(jobName: String): List<FactionJobMember>? {
        val found = sessions.onPrimary("Fraktionsmitglieder") { s -> membersOf(s, jobName) } ?: return null
        val byId = found.employments.associateBy { it.characterId }
        return members(found.characters).map { m ->
            val employment = byId[m.identifier]
            val grade = employment?.grade ?: m.jobGrade.takeIf { m.job == jobName } ?: 0
            m.copy(
                job = jobName,
                jobLabel = found.jobLabel ?: jobName,
                jobGrade = grade,
                gradeLabel = found.gradeLabels[grade],
                suspended = employment?.suspended == true,
                fromMultiJob = employment != null,
            )
        }.sortedWith(compareByDescending<FactionJobMember> { it.jobGrade }.thenBy { it.lastName }.thenBy { it.firstName })
    }

    private class JobMembers(
        val characters: List<GameCharacter>,
        val employments: List<GameEmployment>,
        val jobLabel: String?,
        val gradeLabels: Map<Int, String>,
    )

    private fun membersOf(s: GameSession, jobName: String): JobMembers? {
        val active = CharacterQueries.withJobs(s, listOf(jobName)) ?: return null
        val employments = employmentsOf(s, listOf(jobName)) ?: return null
        val activeIds = active.map { it.id.value }.toSet()
        val others = CharacterQueries.findAll(s, employments.filter { it.characterId !in activeIds }.mapNotNull { CharacterId.orNull(it.characterId) }) ?: return null
        return JobMembers(
            characters = active + others,
            employments = employments,
            jobLabel = JobQueries.all(s)?.firstOrNull { it.name == jobName }?.label,
            gradeLabels = JobQueries.grades(s, jobName).orEmpty().filter { it.label.isNotBlank() }.associate { it.grade to it.label },
        )
    }

    /** Employments in [jobs]; empty when the server maps none, `null` when they cannot be read. */
    private fun employmentsOf(s: GameSession, jobs: List<String>): List<GameEmployment>? =
        if (EmploymentQueries.mapped(s.schema)) EmploymentQueries.ofJobs(s, jobs) else emptyList()

    /**
     * Number of members per job — for the overview. Counts by the **same** rule as [getMembersByJob] (employment or
     * active job, each character once per job), so the count in `/factions` matches the list on the detail page.
     */
    fun countMembersByJobs(jobNames: List<String>): Map<String, Int> {
        if (jobNames.isEmpty()) return emptyMap()
        return sessions.onPrimary("Fraktionsmitglieder zählen") { s ->
            val active = CharacterQueries.keysWithJobs(s, jobNames) ?: return@onPrimary null
            val employed = employmentsOf(s, jobNames)?.map { it.characterId to it.job } ?: return@onPrimary null
            (active + employed).distinct().groupingBy { it.second }.eachCount()
        } ?: emptyMap()
    }

    /**
     * Live-Daten zu den manuell verknüpften Charakteren — eine Query für alle, nicht je Mitglied
     * eine. Fehlt ein Identifier im Ergebnis, existiert der Charakter nicht mehr; die UI zeigt
     * dann den gespeicherten Namens-Snapshot mit Hinweis.
     */
    fun getCharactersByIdentifiers(ids: Collection<CharacterId>): Map<String, FactionJobMember> {
        if (ids.isEmpty()) return emptyMap()
        return members(characters.findAll(ids).orEmpty()).associateBy { it.identifier }
    }

    /** Autocomplete im „Mitglied verknüpfen"-Modal und Charakter-Treffer der Suche; über die Schema-Zuordnung. */
    fun searchCharactersForLink(query: String): List<FactionJobMember> {
        val trimmed = query.trim()
        if (trimmed.length < 2) return emptyList()
        return members(characters.searchByNameOrKey(trimmed, LINK_SEARCH_LIMIT).orEmpty())
    }

    /** Prüft, ob es den Charakter überhaupt gibt — verhindert Karteileichen beim Verknüpfen. */
    fun findCharacter(id: CharacterId): FactionJobMember? =
        characters.find(id)?.let { members(listOf(it)).first() }

    /** Charaktere aus der Schema-Zuordnung als Mitglieder; die Stufe am Boden in **einer** Folgeabfrage. */
    private fun members(found: List<GameCharacter>): List<FactionJobMember> {
        val stages = deathStages.of(found.map { it.id.value })
        return found.map { c ->
            val job = c.job.orEmpty()
            FactionJobMember(
                identifier = c.id.value,
                licenseHash = c.licenseHash.orEmpty(),
                charNum = c.slot ?: 1,
                firstName = c.firstName,
                lastName = c.lastName,
                job = job,
                jobLabel = c.jobLabel ?: job,
                jobGrade = c.jobGrade ?: 0,
                gradeLabel = c.jobGradeLabel,
                lastSeen = c.lastSeen?.let { runCatching { LocalDateTime.parse(it.take(19), dateTimeFormatter) }.getOrNull() }?.let(fiveMMySQLService::utc),
                isDead = stages[c.id.value] != null,
                deathStage = stages[c.id.value],
            )
        }
    }
}
