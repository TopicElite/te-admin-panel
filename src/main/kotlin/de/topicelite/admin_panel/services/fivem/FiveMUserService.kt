package de.topicelite.admin_panel.services.fivem

import de.topicelite.admin_panel.discord.DiscordId
import de.topicelite.admin_panel.discord.discordId
import de.topicelite.admin_panel.time.SystemTime
import de.topicelite.admin_panel.time.utcNow
import de.topicelite.admin_panel.gameschema.LicenseIds
import de.topicelite.admin_panel.gameschema.CharacterIds
import de.topicelite.admin_panel.discord.templates.DiscordTemplateService
import de.topicelite.admin_panel.configs.MainConfig
import de.topicelite.admin_panel.entities.AnticheatMedia
import de.topicelite.admin_panel.entities.FiveMUser
import de.topicelite.admin_panel.entities.FiveMUserEvent
import de.topicelite.admin_panel.models.ActivePlayerList
import de.topicelite.admin_panel.models.PlayerDrop
import de.topicelite.admin_panel.gameschema.CharacterFilter
import de.topicelite.admin_panel.gameschema.CharacterId
import de.topicelite.admin_panel.gameschema.GameSchemaService
import de.topicelite.admin_panel.gameschema.GameCharacter
import de.topicelite.admin_panel.gameschema.GameCharacterRepository
import de.topicelite.admin_panel.models.fiveMDatabase.Account
import de.topicelite.admin_panel.models.fiveMDatabase.CharacterDetailModel
import de.topicelite.admin_panel.models.fiveMDatabase.CharacterListItem
import de.topicelite.admin_panel.models.fiveMDatabase.EmsDeathStage
import de.topicelite.admin_panel.models.fiveMDatabase.User
import de.topicelite.admin_panel.repositories.FiveMUserEventRepository
import de.topicelite.admin_panel.repositories.FiveMUserRepository
import de.topicelite.admin_panel.services.database.UserNoteService
import de.topicelite.admin_panel.services.database.UserService
import de.topicelite.admin_panel.i18n.UiMessage
import org.slf4j.LoggerFactory
import org.springframework.context.ApplicationEventPublisher
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.time.LocalDate
import de.topicelite.admin_panel.utils.Paging
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

@Service
@Transactional
class FiveMUserService(
    private val fiveMUserRepository: FiveMUserRepository,
    private val fiveMUserEventRepository: FiveMUserEventRepository,
    private val fiveMMySQLService: FiveMMySQLService,
    private val mainConfig: MainConfig,
    private val fiveMCharacterEventService: FiveMCharacterEventService,
    private val userService: UserService,
    private val userNoteService: UserNoteService,
    private val fiveMApiService: FiveMApiService,
    private val fiveMCharacterService: FiveMCharacterService,
    private val characters: GameCharacterRepository,
    private val deathStages: EmsDeathStages,
    private val gameSchemas: GameSchemaService,
    private val eventPublisher: ApplicationEventPublisher,
    private val characterChangeNoteService: CharacterChangeNoteService,
    private val templates: DiscordTemplateService,
    private val characterIds: CharacterIds,
) {

    private val dateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")
    private val logger = LoggerFactory.getLogger(this::class.java)

    private val idLookup = FiveMUserIdLookup(fiveMUserRepository, userService)

    private val sessions = PlayerSessionSync(
        fiveMUserRepository, fiveMCharacterEventService, userService, eventPublisher, ::slotOfCharacter,
    )

    private val licenseChange = CharacterLicenseChange(
        fiveMMySQLService, gameSchemas, fiveMApiService, templates, fiveMUserRepository, userNoteService,
    )

    fun save(fiveMUser: FiveMUser): FiveMUser {
        return fiveMUserRepository.save(fiveMUser)
    }

    fun addScreenshot(fiveMUser: FiveMUser, url: String, capturedAt: LocalDateTime = utcNow()) {
        fiveMUser.anticheatScreenshots.add(AnticheatMedia(url = url, capturedAt = capturedAt))
        save(fiveMUser)
    }

    fun addVideo(fiveMUser: FiveMUser, url: String, capturedAt: LocalDateTime = utcNow()) {
        fiveMUser.anticheatVideos.add(AnticheatMedia(url = url, capturedAt = capturedAt))
        save(fiveMUser)
    }

    fun removeScreenshot(fiveMUser: FiveMUser, url: String) {
        fiveMUser.anticheatScreenshots.removeIf { it.url == url }
        save(fiveMUser)
    }

    fun removeVideo(fiveMUser: FiveMUser, url: String) {
        fiveMUser.anticheatVideos.removeIf { it.url == url }
        save(fiveMUser)
    }

    fun countAllOnlineFiveMUsers(): Long {
        return fiveMUserRepository.countByActiveIdNotNull()
    }

    data class CharacterSearchResult(
        val identifier: String,
        val licenseId: String,
        val firstName: String,
        val lastName: String,
        val job: String,
        val gang: String?
    )

    fun searchCharactersByFilter(firstName: String?, lastName: String?, job: String?, gang: String?): List<CharacterSearchResult> {
        // Gang filter: no gang source on this server yet (opcrime_players is missing)
        val filter = CharacterFilter(firstName = firstName, lastName = lastName, job = job)
        if (filter.isEmpty) return emptyList()
        return characters.search(filter, limit = SEARCH_LIMIT).orEmpty().map { c ->
            CharacterSearchResult(
                identifier = c.id.value,
                licenseId = c.licenseHash?.let { LicenseIds.PREFIX + it }.orEmpty(),
                firstName = c.firstName,
                lastName = c.lastName,
                job = c.job.orEmpty(),
                gang = null,
            )
        }
    }

    fun searchCharactersPaged(
        page: Int, size: Int,
        firstName: String?, lastName: String?, job: String?, gang: String?,
        licenseHash: String?
    ): Pair<List<CharacterListItem>, Long> {
        // Gang filter: no gang source on this server yet (opcrime_players is missing)
        val filter = CharacterFilter(firstName = firstName, lastName = lastName, job = job, licenseHash = licenseHash)
        val total = characters.count(filter) ?: 0L
        val rows = characters.search(filter, limit = size, offset = Paging.offset(page, size)).orEmpty()
        val stages = deathStages.of(rows.map { it.id.value })
        val items = rows.map { c ->
            val identifier = c.id.value
            val rawJob = c.job.orEmpty()
            CharacterListItem(
                identifier = identifier,
                charNum = c.slot,
                firstName = c.firstName,
                lastName = c.lastName,
                job = rawJob,
                jobLabel = c.jobLabel ?: rawJob,
                gang = null,
                lastSeen = parseLastSeen(c.lastSeen),
                isDead = stages[identifier] != null,
                deathStage = stages[identifier],
            )
        }
        return Pair(items, total)
    }

    fun getCharacterDetail(id: CharacterId): CharacterDetailModel? {
        val c = characters.find(id) ?: return null
        val stage = deathStages.of(listOf(id.value))[id.value]
        val char = CharacterDetailModel(
            identifier = id.value,
            licenseHash = c.licenseHash,
            charNum = c.slot,
            firstName = c.firstName,
            lastName = c.lastName,
            dateOfBirth = birthDateOf(c),
            phoneNumber = c.phoneNumber,
            job = c.job.orEmpty(),
            jobLabel = c.jobLabel,
            jobGrade = c.jobGrade ?: 0,
            jobGradeLabel = c.jobGradeLabel,
            gang = null,
            gangRank = null,
            lastSeen = parseLastSeen(c.lastSeen),
            isDead = stage != null,
            deathStage = stage,
            account = c.account(),
        )
        val (inventory, vehicles) = fiveMCharacterService.getInventoryAndVehicles(id)
        val isOnline = fiveMCharacterService.isCharOnline(id)
        return char.copy(inventory = inventory, vehicles = vehicles, isOnline = isOnline)
    }

    /**
     * License hash of the player behind [id]: from the key where its format holds one, else from the character
     * row (QBCore `players.license`). `null` when neither has one; the user file of such a player is not found.
     */
    fun licenseHashOf(id: CharacterId): String? = characterIds.playerLicenseHash(id.value)

    fun getCharInformationByLicenses1(licenses: Set<String>): List<User> {
        return licenses.map { it.removePrefix("license:") }
            .filter { HEX_ID.matches(it) } // hex only: the value ends up in a LIKE pattern ("%" / "_" would be wildcards)
            .flatMap { id -> characters.findByLicenseHash(id).orEmpty().map(::toUser) }
    }

    fun getLicenses1IdsByFiveMUserId(fiveMUserId: Long): Set<String> {
        return fiveMUserRepository.findById(fiveMUserId)
            .map { it.licenses1Ids.toSet() }
            .orElse(emptySet())
    }

    fun getByActiveId(activeId: String): MutableList<FiveMUser> {
        if(activeId == "") return mutableListOf()
        return fiveMUserRepository.findByActiveId(activeId)
    }

    fun getAllFiveMUserEventsByTimeStampAfter(timestamp: LocalDateTime): MutableList<FiveMUserEvent> {
        return fiveMUserEventRepository.findByTimestampAfter(timestamp)
    }

    /**
     * Erstellt oder aktualisiert einen FiveMUser mit den übergebenen IDs.
     * Wird verwendet, wenn ein User über Discord ID erstellt wird und die anderen IDs eingetragen werden sollen.
     */
    fun createOrUpdateFiveMUserWithIds(
        user: de.topicelite.admin_panel.entities.User,
        ids: List<String>,
        playerName: String?,
        hardwareIds: List<String> = emptyList()
    ) {
        val fiveMUser = fiveMUserRepository.findByUserId(user.id!!) ?: FiveMUser(user)
        ids.forEach { id -> FiveMIdKind.of(id)?.ids(fiveMUser)?.add(id) }
        if (hardwareIds.isNotEmpty()) {
            fiveMUser.hardwareIds.addAll(hardwareIds)
        }
        if (!playerName.isNullOrBlank()) {
            fiveMUser.fivemUserNames.add(playerName)
        }
        save(fiveMUser)
    }

    fun checkMultipleIdsByFiveMUser(fiveMUser: FiveMUser): String? = idLookup.multipleIdsSummary(fiveMUser)

    fun findAllUsersWithMultipleIds(): List<FiveMUser> = fiveMUserRepository.findUsersWithMultipleIds()

    fun findUsersWithSharedLicenses1(): List<FiveMUser> = fiveMUserRepository.findUsersWithSharedLicenses1()

    fun findUsersWithSharedLicenses2(): List<FiveMUser> = fiveMUserRepository.findUsersWithSharedLicenses2()

    fun findUsersWithSharedSteamIds(): List<FiveMUser> = fiveMUserRepository.findUsersWithSharedSteamIds()

    fun findUsersWithAnySharedIds(): List<FiveMUser> = fiveMUserRepository.findUsersWithAnySharedIds()

    fun countUsersWithMultipleIds(): Long = fiveMUserRepository.countUsersWithMultipleIds()

    fun countUsersWithAnySharedIds(): Long = fiveMUserRepository.countUsersWithAnySharedIds()

    /** @param filter ID-Art (`license1`, `license2`, `steam`, `live`, `xbl`, `fivem`); leer = alle */
    fun findUsersWithMultipleIdsPaginated(page: Int, size: Int, filter: String? = null): Pair<List<FiveMUser>, Long> =
        idLookup.usersWithMultipleIds(page, size, filter)

    fun findUsersWithSharedIdsPaginated(page: Int, size: Int): Pair<List<FiveMUser>, Long> =
        idLookup.usersWithSharedIds(page, size)

    fun findSharedLicenses1WithUsers(): Map<String, List<FiveMUser>> =
        idLookup.sharedWithUsers(FiveMIdKind.LICENSE1, fiveMUserRepository.findUsersWithSharedLicenses1())

    fun findSharedLicenses2WithUsers(): Map<String, List<FiveMUser>> =
        idLookup.sharedWithUsers(FiveMIdKind.LICENSE2, fiveMUserRepository.findUsersWithSharedLicenses2())

    fun findSharedSteamIdsWithUsers(): Map<String, List<FiveMUser>> =
        idLookup.sharedWithUsers(FiveMIdKind.STEAM, fiveMUserRepository.findUsersWithSharedSteamIds())

    /**
     * Findet alle User, deren FiveMUser eine der übergebenen IDs enthält.
     * Die IDs werden mit Prefix erwartet (z.B. "steam:123", "license:abc").
     * Hardware-IDs werden separat übergeben (z.B. "0:abc123...", "1:xyz789...").
     */
    fun findUsersByIds(ids: List<String>, hardwareIds: List<String> = emptyList()): Set<de.topicelite.admin_panel.entities.User> =
        idLookup.usersByIds(ids, hardwareIds)

    fun findSharedIdsForUser(fiveMUser: FiveMUser): Map<String, Map<String, List<FiveMUser>>> = idLookup.sharedIdsOf(fiveMUser)

    /**
     * @param now echter Zeitpunkt des Leaves (bei nachgelieferten Ereignissen aus der Warteschlange
     *   von te_bridge in der Vergangenheit) — Spielzeit und Charakter-Leave rechnen damit
     * @param live `false` = nachgeliefert: kein SSE-Push
     */
    fun saveAPIPlayerDropInformation(playerDrop: PlayerDrop, now: LocalDateTime = utcNow(), live: Boolean = true): Boolean =
        sessions.drop(playerDrop, now, live)

    /**
     * Gleicht die Spielerliste des Servers mit den im Panel als online geführten Spielern ab: wer fehlt,
     * bekommt ein Leave, wer neu ist, ein Join, bei allen übrigen werden Server-ID, Name und Charakter
     * nachgezogen.
     */
    fun syncActivePlayers(activePlayers: List<ActivePlayerList>) = sessions.sync(activePlayers)

    fun validateLicense(input: String): Boolean {
        val license = input.trim().lowercase()
        return license.startsWith(LicenseIds.PREFIX) && REAL_LICENSE_HASH.matches(license.removePrefix(LicenseIds.PREFIX))
    }

    /**
     * A character key the panel may write to: it has the server's format ([CharacterIds]), and where the format
     * holds a license, that is a real one (40 hex, not one repeated digit).
     */
    fun validateIdentifier(input: String): Boolean {
        val value = input.trim()
        if (CharacterId.fromUrlToken(value)?.value != value) return false
        val format = characterIds.format()
        if (!format.matches(value)) return false
        val hash = format.licenseHash(value) ?: return true
        return REAL_LICENSE_HASH.matches(hash)
    }

    fun changeCharacterName(id: CharacterId, firstName: String, lastName: String, source: String?, discordId: DiscordId?, fromUser: de.topicelite.admin_panel.entities.User): CharacterChangeResult {
        refusedBeforeRelog(id, source, discordId, "Änderung des Charakter Namens durch einen Admin. Warte bitte 2 Minuten!")
            ?.let { return it }
        val old = charNameAndBirth(id)
        characters.updateName(id, firstName, lastName)
        characterChangeNoteService.note(
            licenseHashOf(id), id, "$firstName $lastName", fromUser,
            "Charakter-Name geändert: ${old?.first ?: "—"} → $firstName $lastName",
        )
        return CharacterChangeResult(true, UiMessage("user.char-change.name-changed", "$firstName $lastName"))
    }

    fun changeCharacterBirthdate(id: CharacterId, birthDate: LocalDate, source: String?, discordId: DiscordId?, fromUser: de.topicelite.admin_panel.entities.User): CharacterChangeResult {
        refusedBeforeRelog(id, source, discordId, "Änderung des Charakter Geburtstags durch einen Admin. Warte bitte 2 Minuten!")
            ?.let { return it }
        val old = charNameAndBirth(id)
        // Format laut Schema-Zuordnung (ESX dd/MM/yyyy, QBCore yyyy-MM-dd)
        val birthDateString = characters.updateDateOfBirth(id, birthDate)
            ?: return CharacterChangeResult.failed(UiMessage("user.char-change.birthdate-not-written"))
        val tinderRows = updateTinderBirthdate(id, birthDate)
        val tinderNote = if (tinderRows > 0) " (Tinder-Profil mitgezogen)" else ""
        characterChangeNoteService.note(
            licenseHashOf(id), id, old?.first, fromUser,
            "Geburtsdatum geändert: ${old?.second ?: "—"} → $birthDateString$tinderNote",
        )
        return CharacterChangeResult(true, UiMessage(if (tinderRows > 0) "user.char-change.birthdate-changed-tinder" else "user.char-change.birthdate-changed", birthDateString))
    }

    /**
     * Prüft die Kennung **vor** dem Relog — ein ungültiger Aufruf darf nichts auslösen — und schickt den
     * Spieler dann in den Relog. `null` = weiter mit der Änderung.
     */
    private fun refusedBeforeRelog(id: CharacterId, source: String?, discordId: DiscordId?, reason: String): CharacterChangeResult? {
        if (!validateIdentifier(id.value)) return CharacterChangeResult.failed(UiMessage("user.char-change.invalid-identifier"))
        if (!fiveMApiService.postRelogPlayer(source, discordId, reason)) {
            return CharacterChangeResult.failed(UiMessage("user.char-change.api-unreachable"))
        }
        return null
    }

    /**
     * LB-Phone führt das Geburtsdatum im Tinder-Profil getrennt (eins je Nummer) — mitziehen, sonst
     * zeigt die App weiter das alte Alter. `last_seen` trägt `ON UPDATE current_timestamp()`:
     * Selbstzuweisung, sonst wirkte das Profil frisch aktiv.
     *
     * @return geänderte Profile; negativ bei einem DB-Fehler
     */
    private fun updateTinderBirthdate(id: CharacterId, birthDate: LocalDate): Int {
        // without LB-Phone (QBCore/Qbox, ESX without the phone) there is nothing to carry along — no failing statement
        if (!gameSchemas.primaryHasTable(TINDER_TABLE)) return 0
        val rows = fiveMMySQLService.onUpdatePreparedCount(
            """
            UPDATE $TINDER_TABLE t JOIN phone_phones p ON p.phone_number = t.phone_number
            SET t.dob = ?, t.last_seen = t.last_seen
            WHERE p.owner_id = ?
            """.trimIndent(),
            java.sql.Date.valueOf(birthDate), id.value,
        )
        if (rows < 0) logger.warn("[BIRTHDATE] Tinder birth date for {} not updated (DB error)", id)
        return rows
    }

    /** Name („Vorname Nachname") und Geburtsdatum wie in `users` gespeichert — für die Notiz „alt → neu". */
    private fun charNameAndBirth(id: CharacterId): Pair<String, String?>? =
        characters.find(id)?.let { "${it.firstName} ${it.lastName}".trim() to it.dateOfBirth }

    /**
     * Ändert eine Lizenz in **allen** Text-Spalten der Game-DB und im Panel ([CharacterLicenseChange]).
     *
     * @param oldLicense alte Lizenz, Hash mit oder ohne `license:`
     * @param newLicense neue Lizenz, Hash mit oder ohne `license:`
     * @param source FiveM-Server-ID des Spielers (optional), für den Kick vor dem Umschreiben
     */
    fun changeCharacterLicenses(
        oldLicense: String,
        newLicense: String,
        source: String?,
        affectedUser: de.topicelite.admin_panel.entities.User,
        fromUser: de.topicelite.admin_panel.entities.User
    ): CharacterChangeResult = licenseChange.change(oldLicense, newLicense, source, affectedUser, fromUser)

    private fun toUser(c: GameCharacter): User = User(
        identifier = c.id.value,
        firstName = c.firstName,
        lastName = c.lastName,
        dateOfBirth = birthDateOf(c),
        phoneNumber = c.phoneNumber,
        job = c.job.orEmpty(),
        jobLabel = c.jobLabel,
        jobGrade = c.jobGrade ?: 0,
        gang = null,
        gangRank = null,
        lastLogin = parseLastSeen(c.lastSeen),
        account = c.account(),
        slot = c.slot,
    )

    private fun GameCharacter.account() = Account(bank = bank ?: 0, money = cash ?: 0, blackMoney = blackMoney)

    private fun parseLastSeen(value: String?): LocalDateTime? =
        value?.let { runCatching { LocalDateTime.parse(it.take(LAST_SEEN_LENGTH), dateTimeFormatter) }.getOrNull() }
            ?.let(fiveMMySQLService::utc)


    /** Geburtsdatum im Format der Zuordnung; nicht lesbar → heute (wie bisher), mit Warnung im Log. */
    private fun birthDateOf(c: GameCharacter): LocalDate {
        c.birthDate?.let { return it }
        if (!c.dateOfBirth.isNullOrBlank()) {
            logger.warn("[FiveMUserService] Could not read birth date: '{}', using current date", c.dateOfBirth)
        }
        return SystemTime.today()
    }

    /**
     * Slot of a character key: from the key where the format has one, else from the character row (QBCore `cid`,
     * one read), else 1 on servers with one character per player; `null` when none of them knows it.
     */
    fun slotOfCharacter(raw: String?): Int? {
        val id = CharacterId.parse(raw) ?: return null
        return characterIds.slot(id) ?: characterIds.slotOf(id, characters.find(id)?.slot)
    }

    companion object {
        /** Höchstens so viele Treffer liefert die Charaktersuche ohne Blättern. */
        private const val SEARCH_LIMIT = 200
        /** LB-Phone's dating profile, which keeps its own copy of the date of birth. */
        private const val TINDER_TABLE = "phone_tinder_accounts"
        /** `yyyy-MM-dd HH:mm:ss`; MariaDB adds fractions to a TIMESTAMP(n) column, which the format does not know. */
        private const val LAST_SEEN_LENGTH = 19
        /** Lizenz-Hash ohne Prefix — Filter vor dem LIKE-Muster in [getCharInformationByLicenses1]. */
        private val HEX_ID = Regex("^[a-fA-F0-9]{1,64}$")
        /** 40 hex, not one repeated digit (placeholder licenses of test accounts). */
        private val REAL_LICENSE_HASH = Regex("^(?!([a-f0-9])\\1{39}$)[a-f0-9]{40}$")
    }
}

/**
 * Outcome of a character change (name, date of birth, license): [ok] decides the banner colour, [message]
 * is shown in the language of the request (`user.char-change.*`, `PanelMessages`).
 */
data class CharacterChangeResult(val ok: Boolean, val message: UiMessage) {
    companion object {
        fun failed(message: UiMessage) = CharacterChangeResult(false, message)
    }
}