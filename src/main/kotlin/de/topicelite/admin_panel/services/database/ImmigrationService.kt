package de.topicelite.admin_panel.services.database

import de.topicelite.admin_panel.discord.DiscordId
import de.topicelite.admin_panel.time.utcNow
import de.topicelite.admin_panel.gameschema.LicenseIds
import de.topicelite.admin_panel.gameschema.CharacterIds
import de.topicelite.admin_panel.entities.ImmigrationDutySession
import de.topicelite.admin_panel.entities.ImmigrationLog
import de.topicelite.admin_panel.entities.User
import de.topicelite.admin_panel.entities.WebUser
import java.time.LocalDateTime
import de.topicelite.admin_panel.repositories.ImmigrationDutySessionRepository
import de.topicelite.admin_panel.repositories.ImmigrationLogRepository
import de.topicelite.admin_panel.repositories.FiveMUserRepository
import de.topicelite.admin_panel.repositories.UserRepository
import de.topicelite.admin_panel.repositories.WebUserRepository
import de.topicelite.admin_panel.services.fivem.FiveMApiService
import de.topicelite.admin_panel.gameschema.CharacterId
import de.topicelite.admin_panel.gameschema.GameCharacterRepository
import de.topicelite.admin_panel.gameschema.GameImmigrationRepository
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.time.temporal.ChronoUnit

/**
 * Einreise mit jedem Einreise-Skript: Status über die Schema-Zuordnung (Entität `immigration`), Ereignisse über
 * te_bridge (Bereich `immigration`: Exports `immigrationStarted`/`immigrationCompleted`/`immigrationOfficerDuty`,
 * Einreisen aus dem Panel über den Anbieter). Ohne Zuordnung bleibt nur die Live-Liste von te_bridge.
 */
@Service
@Transactional
class ImmigrationService(
    private val immigrationLogRepository: ImmigrationLogRepository,
    private val immigrationDutySessionRepository: ImmigrationDutySessionRepository,
    private val immigrations: GameImmigrationRepository,
    private val characters: GameCharacterRepository,
    private val fiveMUserRepository: FiveMUserRepository,
    private val userRepository: UserRepository,
    private val webUserRepository: WebUserRepository,
    private val fiveMApiService: FiveMApiService,
    private val characterIds: CharacterIds,
) {
    private companion object {
        const val SOURCE_PANEL = "panel"
        const val SOURCE_INGAME = "ingame"
        const val ERROR_OFFICER_OFFLINE = "officer_offline"
        const val ERROR_UNREACHABLE = "unreachable"
    }

    private val logger = LoggerFactory.getLogger(ImmigrationService::class.java)

    /** `license:<hash>` des Spielers hinter einer Charakter-Kennung (Format des Servers, sonst Charakter-Zeile); leer, wenn unbekannt. */
    private fun licenseIdOf(identifier: String): String =
        characterIds.playerLicenseHash(identifier)?.let { LicenseIds.PREFIX + it }.orEmpty()

    data class PendingChar(
        val charIdentifier: String,   // Charakter-Kennung im Format des Servers
        val licenseId: String,        // "license:hash"
        val firstName: String,
        val lastName: String,
        val activeId: String?,        // FiveM Server-ID falls online
        val discordIdLong: Long?,     // Discord-ID falls verknüpfbar
        val waitingSeconds: Long? = null, // Wartezeit laut te_bridge (nur Live-Liste)
    )

    data class LiveInfo(
        val immigration: Int,
        val duty: Int,
    )

    /** [errorCode]: Code aus te_bridge (`not_supported`, `target_offline` …) oder Text des Skripts; Texte in `immigration.error.*`. */
    data class ImmigrationProcessResult(
        val success: Boolean,
        val errorCode: String?,
    )

    private data class WaitingChar(val identifier: String, val licenseId: String, val fullName: String)

    private data class OnlinePlayer(val discordIdLong: Long?, val activeId: String?, val activeChar: String?)

    /**
     * Wartende Spieler -- bevorzugt live aus te_bridge (Liste des Einreise-Skripts über seinen Anbieter, sonst
     * aus `immigrationStarted`). Nur wenn der FiveM-Server die nicht liefert, Rückfall auf die DB.
     */
    fun getPendingChars(): List<PendingChar> {
        val live = fiveMApiService.fetchImmigrationWaiting() ?: return getPendingCharsFromDatabase()
        return live.map { p ->
            val identifier = p.identifier.orEmpty()
            pendingChar(
                identifier = identifier,
                licenseId = licenseIdOf(identifier),
                fullName = p.characterName,
                activeId = p.id.toString(),
                discordIdLong = p.discord?.toLongOrNull(),
                waitingSeconds = p.sessionSeconds,
            )
        }
    }

    private fun pendingChar(
        identifier: String,
        licenseId: String,
        fullName: String,
        activeId: String?,
        discordIdLong: Long?,
        waitingSeconds: Long? = null,
    ): PendingChar {
        val nameParts = fullName.trim().split(" ", limit = 2)
        return PendingChar(
            charIdentifier = identifier,
            licenseId = licenseId,
            firstName = nameParts.getOrElse(0) { "" },
            lastName = nameParts.getOrElse(1) { "" },
            activeId = activeId,
            discordIdLong = discordIdLong,
            waitingSeconds = waitingSeconds,
        )
    }

    /**
     * Rückfall: Charaktere mit Status `waiting` laut Zuordnung (`immigration`), abgeglichen mit der Panel-DB:
     * nur online und nur der gerade gespielte Charakter — sonst stünde ein Spieler mit mehreren nicht
     * eingereisten Charakteren mehrfach in der Liste, obwohl nur einer einreisen kann. Ohne Zuordnung leer.
     */
    private fun getPendingCharsFromDatabase(): List<PendingChar> {
        val waiting = immigrations.waitingCharacters().orEmpty()
            .map { WaitingChar(it.characterId, licenseIdOf(it.characterId), "${it.firstName} ${it.lastName}") }
        if (waiting.isEmpty()) return emptyList()

        val playersByLicense = onlinePlayersByLicense(waiting.map { it.licenseId }.filter { it.isNotEmpty() }.distinct())
        return waiting.mapNotNull { char ->
            val player = playersByLicense[char.licenseId] ?: return@mapNotNull null
            if (player.activeId == null || player.activeChar != char.identifier) return@mapNotNull null
            pendingChar(char.identifier, char.licenseId, char.fullName, player.activeId, player.discordIdLong)
        }
    }

    private fun onlinePlayersByLicense(licenseIds: List<String>): Map<String, OnlinePlayer> {
        if (licenseIds.isEmpty()) return emptyMap()
        val byLicense = mutableMapOf<String, OnlinePlayer>()
        fiveMUserRepository.findWithUserByLicense1Ids(licenseIds).forEach { fm ->
            fm.licenses1Ids.forEach { lic ->
                byLicense[lic] = OnlinePlayer(fm.user.discordIdLong, fm.activeId, fm.activeChar)
            }
        }
        return byLicense
    }

    fun getOnDutyAdmins(): List<WebUser> {
        return immigrationDutySessionRepository.findByEndedAtIsNull()
            .mapNotNull { it.webUser }
    }

    /** Wartende Spieler + Beamte im Dienst, aus denselben Quellen wie die Tabellen der Einreise-Seite. */
    fun getLiveInfo(): LiveInfo = LiveInfo(
        immigration = getPendingChars().size,
        duty = getOnDutyAdmins().size,
    )

    /**
     * Lässt einen Spieler über te_bridge einreisen (Anbieter des Bereichs `immigration`).
     *
     * Das Log schreibt hier **nicht** das Panel: das Einreise-Skript meldet jede Einreise -- auch die aus dem
     * Panel -- selbst (`immigrationCompleted` → [recordAdmission]); te_bridge kennzeichnet sie als `panel`. Ein
     * zusätzlicher Panel-Eintrag hätte jede Panel-Einreise doppelt gezählt (`getImmigrationCount`).
     */
    fun triggerImmigration(webUser: WebUser, targetSrc: String, note: String): ImmigrationProcessResult {
        val officerSrc = webUser.user.fiveMUser?.activeId
            ?: return ImmigrationProcessResult(success = false, errorCode = ERROR_OFFICER_OFFLINE)

        val result = try {
            fiveMApiService.admitImmigration(officerSrc = officerSrc, targetSrc = targetSrc, note = note)
        } catch (e: Exception) {
            logger.error("[Immigration] triggerImmigration failed: ${e.message}")
            return ImmigrationProcessResult(success = false, errorCode = ERROR_UNREACHABLE)
        }
        return result?.let { ImmigrationProcessResult(success = it.success, errorCode = it.error) }
            ?: ImmigrationProcessResult(success = false, errorCode = ERROR_UNREACHABLE)
    }

    /**
     * Speichert eine Einreise, die te_bridge meldet (`POST /api/fivem/immigration/completed`) -- für Einreisen im
     * Spiel **und** aus dem Panel. [source] `panel` | `ingame`. Ohne bekannten Beamten wird nichts gespeichert.
     */
    fun recordAdmission(
        officerDiscordId: DiscordId,
        character: String,
        characterName: String,
        license: String,
        note: String,
        source: String = SOURCE_INGAME,
        at: LocalDateTime = utcNow(),
    ) {
        val officer = webUserOf(officerDiscordId)
        if (officer == null) {
            logger.warn("[Immigration] Officer not found for discordId: $officerDiscordId")
            return
        }

        immigrationLogRepository.save(
            ImmigrationLog(
                performedBy = officer,
                targetUser = playerOf(license, character),
                charIdentifier = character,
                charName = storedNameOf(character).ifBlank { characterName },
                note = note,
                source = if (source == SOURCE_PANEL) SOURCE_PANEL else SOURCE_INGAME,
                timestamp = at,
            )
        )
    }

    private fun webUserOf(discordId: DiscordId): WebUser? =
        userRepository.findByDiscordIdLong(discordId.value).orElse(null)
            ?.let { webUserRepository.findByUser(it).orElse(null) }

    /** Über die Lizenz, gemeldet oder aus der Charakter-Kennung. */
    private fun playerOf(license: String, character: String): User? =
        (LicenseIds.identifierOf(license) ?: licenseIdOf(character)).takeIf { it.isNotEmpty() }
            ?.let { fiveMUserRepository.findUsersByLicense1Id(it).firstOrNull()?.user }

    /** Name aus der Game-DB (Zuordnung); leer, wenn unbekannt. */
    private fun storedNameOf(character: String): String =
        CharacterId.parse(character)?.let(characters::find)
            ?.let { "${it.firstName} ${it.lastName}".trim() }.orEmpty()

    fun getRecentLogs(limit: Int = 50): List<ImmigrationLog> {
        return immigrationLogRepository.findTop50ByOrderByTimestampDesc()
    }

    /**
     * Gleicht die offenen Einreise-Dienst-Sessions mit der **vollständigen** Liste ab, wer gerade im
     * Einreise-Dienst ist: Wer fehlt, dessen Session endet; wer neu ist, bekommt eine. te_bridge schickt die
     * Liste bei jeder Änderung und zusätzlich regelmäßig -- dadurch heilt sich ein verlorener Request, ein
     * Panel-Neustart oder der Wochen-Rollover von selbst.
     *
     * Die Liste ist die **einzige** Quelle des Einreise-Dienstes (es gibt keine Einzelmeldungen) und
     * läuft deshalb durch die Warteschlange von te_bridge; [at] ist ihr Zeitpunkt in FiveM.
     */
    fun syncDuty(discordIds: Collection<DiscordId>, at: LocalDateTime = utcNow()) {
        val onDuty = discordIds.toSet().mapNotNull { webUserOf(it) }.associateBy { it.id }

        val open = immigrationDutySessionRepository.findByEndedAtIsNull()
        open.filter { it.webUser.id !in onDuty.keys }.forEach {
            it.endedAt = maxOf(at, it.startedAt)
            immigrationDutySessionRepository.save(it)
        }
        val alreadyOpen = open.map { it.webUser.id }.toSet()
        onDuty.values.filter { it.id !in alreadyOpen }.forEach {
            immigrationDutySessionRepository.save(ImmigrationDutySession(webUser = it, startedAt = at))
        }
    }

    fun closeAllOpenSessions(closedAt: LocalDateTime) {
        immigrationDutySessionRepository.findByEndedAtIsNull().forEach {
            it.endedAt = closedAt
            immigrationDutySessionRepository.save(it)
        }
    }

    fun getTotalDutySeconds(webUser: WebUser, from: LocalDateTime, to: LocalDateTime): Long {
        return immigrationDutySessionRepository.findByWebUserAndStartedAtBetween(webUser, from, to)
            .filter { it.endedAt != null }
            .sumOf { session -> ChronoUnit.SECONDS.between(session.startedAt, session.endedAt) }
    }

    fun getDutySessionCount(webUser: WebUser, from: LocalDateTime, to: LocalDateTime): Int {
        return immigrationDutySessionRepository.findByWebUserAndStartedAtBetween(webUser, from, to).size
    }

    /** Eingereiste Spieler im Zeitraum, aus dem `ImmigrationLog` (Panel und Spiel). */
    fun getImmigrationCount(webUser: WebUser, from: LocalDateTime, to: LocalDateTime): Int {
        return immigrationLogRepository.countByPerformedByAndTimestampBetween(webUser, from, to)
    }
}
