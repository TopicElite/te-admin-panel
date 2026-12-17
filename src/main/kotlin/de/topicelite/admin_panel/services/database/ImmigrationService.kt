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
 * Immigration with any immigration script: status via the schema mapping (entity `immigration`), events via
 * te_bridge (area `immigration`: exports `immigrationStarted`/`immigrationCompleted`/`immigrationOfficerDuty`,
 * admissions from the panel via the provider). Without a mapping only the te_bridge live list remains.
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

    /** `license:<hash>` of the player behind a character identifier (server format, else character row); empty if unknown. */
    private fun licenseIdOf(identifier: String): String =
        characterIds.playerLicenseHash(identifier)?.let { LicenseIds.PREFIX + it }.orEmpty()

    data class PendingChar(
        val charIdentifier: String,   // character identifier in the server's format
        val licenseId: String,        // "license:hash"
        val firstName: String,
        val lastName: String,
        val activeId: String?,        // FiveM server ID if online
        val discordIdLong: Long?,     // Discord ID if linkable
        val waitingSeconds: Long? = null, // waiting time per te_bridge (live list only)
    )

    data class LiveInfo(
        val immigration: Int,
        val duty: Int,
    )

    /** [errorCode]: te_bridge code (`not_supported`, `target_offline` …) or the script's text; texts in `immigration.error.*`. */
    data class ImmigrationProcessResult(
        val success: Boolean,
        val errorCode: String?,
    )

    private data class WaitingChar(val identifier: String, val licenseId: String, val fullName: String)

    private data class OnlinePlayer(val discordIdLong: Long?, val activeId: String?, val activeChar: String?)

    /**
     * Waiting players, preferably live from te_bridge (the script's list via its provider, else from
     * `immigrationStarted`). Falls back to the DB only if the FiveM server does not deliver it.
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
     * Fallback: characters with status `waiting` per mapping (`immigration`), matched against the panel DB:
     * only online and only the character currently played, otherwise a player with several waiting
     * characters would be listed several times although only one can be admitted. Empty without a mapping.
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

    /** Waiting players + officers on duty, from the same sources as the tables of the immigration page. */
    fun getLiveInfo(): LiveInfo = LiveInfo(
        immigration = getPendingChars().size,
        duty = getOnDutyAdmins().size,
    )

    /**
     * Admits a player via te_bridge (provider of the `immigration` area).
     *
     * The panel does **not** write the log here: the immigration script reports every admission itself, also
     * those from the panel (`immigrationCompleted` → [recordAdmission]); te_bridge marks them as `panel`. An extra
     * panel entry would count each panel admission twice (`getImmigrationCount`).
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
     * Stores an admission reported by te_bridge (`POST /api/fivem/immigration/completed`), for admissions in game
     * **and** from the panel. [source] `panel` | `ingame`. Nothing is stored without a known officer.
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

    /** By the license, reported or taken from the character identifier. */
    private fun playerOf(license: String, character: String): User? =
        (LicenseIds.identifierOf(license) ?: licenseIdOf(character)).takeIf { it.isNotEmpty() }
            ?.let { fiveMUserRepository.findUsersByLicense1Id(it).firstOrNull()?.user }

    /** Name from the game DB (mapping); empty if unknown. */
    private fun storedNameOf(character: String): String =
        CharacterId.parse(character)?.let(characters::find)
            ?.let { "${it.firstName} ${it.lastName}".trim() }.orEmpty()

    fun getRecentLogs(limit: Int = 50): List<ImmigrationLog> {
        return immigrationLogRepository.findTop50ByOrderByTimestampDesc()
    }

    /**
     * Syncs the open immigration duty sessions with the **complete** list of who is on duty: missing ones end,
     * new ones start. te_bridge sends the list on every change and periodically, so a lost request, a panel
     * restart or the weekly rollover heals itself.
     *
     * The list is the **only** source of immigration duty (there are no single events) and therefore goes
     * through the te_bridge queue; [at] is its time in FiveM.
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

    /** Admitted players in the period, from the `ImmigrationLog` (panel and game). */
    fun getImmigrationCount(webUser: WebUser, from: LocalDateTime, to: LocalDateTime): Int {
        return immigrationLogRepository.countByPerformedByAndTimestampBetween(webUser, from, to)
    }
}
