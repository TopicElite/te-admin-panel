package de.topicelite.admin_panel.dataimport

import de.topicelite.admin_panel.i18n.UiMessage
import de.topicelite.admin_panel.i18n.StoredText
import de.topicelite.admin_panel.discord.services.DiscordSanctionService
import de.topicelite.admin_panel.entities.FiveMUser
import de.topicelite.admin_panel.entities.User
import de.topicelite.admin_panel.enums.DiscordSanctionType
import de.topicelite.admin_panel.repositories.FiveMUserRepository
import de.topicelite.admin_panel.repositories.UserRepository
import de.topicelite.admin_panel.services.database.UserBanService
import de.topicelite.admin_panel.services.database.UserNoteService
import de.topicelite.admin_panel.services.database.UserTempBanService
import de.topicelite.admin_panel.services.database.UserWarnService
import org.springframework.stereotype.Component
import java.time.LocalDateTime

/**
 * State of one run: what the panel has, grown by everything the run writes. [issuerId] is the panel
 * user that stands in for unknown authors.
 */
class ImportRun(
    val batchId: Long,
    val source: ImportSource,
    val options: ImportOptions,
    val issuerId: Long,
    val index: IdentityIndex,
    val known: KnownEntries,
    val now: LocalDateTime,
    /** The panel's own words in sanction reasons, in the system language (`SystemTexts`). */
    val text: (UiMessage) -> String = { it.key },
) {
    val planner = ImportPlanner(index, known, now)
    val messages = mutableListOf<String>()
    /** Unmatched entries named in the log so far; past [ImportWriter.MAX_UNMATCHED_LINES] one line says the rest is left out. */
    var unmatchedLogged = 0
}

/**
 * Writes one [ImportRecord] into the panel, inside the caller's transaction, and notes every created
 * row in the ledger (`import_entry`). Never sends anything to Discord or the game server.
 */
@Component
class ImportWriter(
    private val users: UserRepository,
    private val players: FiveMUserRepository,
    private val bans: UserBanService,
    private val tempBans: UserTempBanService,
    private val warns: UserWarnService,
    private val notes: UserNoteService,
    private val discordSanctions: DiscordSanctionService,
    private val txAdminAdmins: TxAdminAdminRepository,
    private val entries: ImportEntryRepository,
    private val batches: ImportBatchRepository,
) {
    fun write(run: ImportRun, record: ImportRecord): RecordOutcome {
        val planned = run.planner.classify(record, run.options)
        return when {
            planned == RecordOutcome.INVALID -> planned.also {
                run.messages += StoredText.of("import.log.invalid-discord-id", record.externalId)
            }
            planned == RecordOutcome.CONFLICT -> planned.also {
                run.messages += StoredText.of(record.kind.labelKey) + " " + StoredText.of("import.log.conflict", record.externalId)
            }
            planned == RecordOutcome.UNMATCHED -> planned.also { logUnmatched(run, record) }
            planned == RecordOutcome.FILTERED -> planned
            record.kind == ImportKind.PLAYER -> writePlayer(run, record)
            planned == RecordOutcome.EXISTING -> planned
            else -> writeSanction(run, record)
        }
    }

    // ── players ─────────────────────────────────────────────────────────────────────────────

    /** A new player becomes a panel user; a known one gets the identifiers it was missing. */
    private fun writePlayer(run: ImportRun, record: ImportRecord): RecordOutcome {
        val target = when (val match = run.index.match(record)) {
            is Match.User -> match.id
            is Match.Conflict -> return RecordOutcome.CONFLICT
            Match.None -> {
                val discordId = record.discordId ?: return RecordOutcome.UNMATCHED.also { logUnmatched(run, record) }
                createPlayer(run, record, discordId)
                return RecordOutcome.NEW
            }
        }
        val user = users.findById(target).orElse(null) ?: return RecordOutcome.EXISTING
        val existing = players.findByUserId(target)
        val player = existing ?: players.save(FiveMUser(user)).also {
            user.fiveMUser = it
            ledger(run, record, ImportEntityKind.FIVEM_USER, it.id!!)
        }
        val added = addIdentifiers(player, record)
        if (existing != null) added.forEach { ledger(run, record, ImportEntityKind.IDENTIFIER, player.id!!, it) }
        mergeDetails(player, record)
        players.save(player)
        run.index.register(target, record.identifiers)
        return RecordOutcome.EXISTING
    }

    private fun createPlayer(run: ImportRun, record: ImportRecord, discordId: Long): User {
        require(discordId > 0) { "no Discord account: $discordId" }
        val name = record.playerName?.trim()?.take(MAX_NAME)?.ifEmpty { null } ?: discordId.toString()
        val user = users.save(User(username = name, discordIdLong = discordId, discordTag = name))
        ledger(run, record, ImportEntityKind.USER, user.id!!)
        val player = FiveMUser(user)
        addIdentifiers(player, record)
        mergeDetails(player, record)
        user.fiveMUser = players.save(player)
        run.index.register(user.id!!, record.identifiers + "discord:$discordId")
        return user
    }

    /** @return what was added: identifiers as they are, hardware ids as `hw:<id>`. */
    private fun addIdentifiers(player: FiveMUser, record: ImportRecord): List<String> = buildList {
        record.identifiers.forEach { id -> if (collectionOf(player, id)?.add(id) == true) add(id) }
        record.hardwareIds.filter { it.isNotBlank() }.forEach { if (player.hardwareIds.add(it)) add(HARDWARE_PREFIX + it) }
    }

    /** Name, play time (the higher one) and first join (the earlier one); undo does not reset these. */
    private fun mergeDetails(player: FiveMUser, record: ImportRecord) {
        record.playerName?.trim()?.takeIf { it.isNotEmpty() }?.let { player.fivemUserNames.add(it.take(MAX_NAME)) }
        record.playTimeMinutes?.let { player.playTime = maxOf(player.playTime, it) }
        record.firstJoin?.let { joined -> player.firstJoin = player.firstJoin?.let { minOf(it, joined) } ?: joined }
    }

    // ── sanctions ───────────────────────────────────────────────────────────────────────────

    private fun writeSanction(run: ImportRun, record: ImportRecord): RecordOutcome {
        val affected = affectedUsers(run, record)
        if (affected.isEmpty()) return RecordOutcome.UNMATCHED.also { logUnmatched(run, record) }
        val issuer = users.getReferenceById(run.issuerId)
        val author = authorOf(run, record.author, record.authorDiscordId)
        val source = run.text(UiMessage(run.source.labelKey))
        val authorRemark = record.author?.takeIf { author == null }?.let { "\n\n" + run.text(UiMessage("import.reason.author", source, it)) }.orEmpty()
        val reason = run.options.reasonOf(record, run.text) + authorRemark
        val at = record.createdAt ?: run.now
        val revocation = if (record.revoked) ImportedRevocation(
            at = record.revokedAt,
            by = authorOf(run, record.revokedBy, null) ?: issuer,
            reason = run.text(record.revokedBy?.let { UiMessage("import.reason.revoked-by", source, it) } ?: UiMessage("import.reason.revoked", source)),
        ) else null
        val txAdminId = record.externalId.takeIf { run.source == ImportSource.TXADMIN }
        var written = 0
        affected.forEach { user ->
            val sanction = ImportedSanction(user, author ?: issuer, reason, at, revocation)
            val created: Pair<ImportEntityKind, Long>? = when (record.kind) {
                ImportKind.BAN -> ImportEntityKind.BAN to bans.createImported(sanction, txAdminId, record.antiCheatId).id!!
                ImportKind.TEMP_BAN -> ImportEntityKind.TEMP_BAN to tempBans.createImported(sanction, record.expiresAt ?: at, txAdminId, record.antiCheatId).id!!
                ImportKind.WARN -> ImportEntityKind.WARN to warns.createImported(sanction, txAdminId).id!!
                ImportKind.NOTE -> if (hasLegacyTxAdminNote(run, user)) null
                    else ImportEntityKind.NOTE to notes.createImported(user, author ?: issuer, reason, at).id!!
                ImportKind.DISCORD_BAN -> ImportEntityKind.DISCORD_SANCTION to
                    discordSanctions.recordImported(user, author ?: issuer, DiscordSanctionType.BAN, reason, null).id!!
                ImportKind.DISCORD_TIMEOUT -> ImportEntityKind.DISCORD_SANCTION to
                    discordSanctions.recordImported(user, author ?: issuer, DiscordSanctionType.TIMEOUT, reason, record.expiresAt).id!!
                ImportKind.PLAYER -> null
            }
            created?.let { (kind, id) -> ledger(run, record, kind, id); written++ }
        }
        run.known.add(record)
        return if (written > 0) RecordOutcome.NEW else RecordOutcome.EXISTING
    }

    /**
     * The one matching panel user ([IdentityIndex.match]); without a match a record with a Discord id creates
     * its player. Never several: a shared identifier must not put one sanction on two players.
     */
    private fun affectedUsers(run: ImportRun, record: ImportRecord): List<User> = when (val match = run.index.match(record)) {
        is Match.User -> listOf(users.getReferenceById(match.id))
        is Match.Conflict -> emptyList()
        Match.None -> record.discordId?.let { listOf(createPlayer(run, record, it)) }.orEmpty()
    }

    /**
     * The author as a panel user: by Discord id, for txAdmin also by admin name through `admins.json`.
     * Never creates a user — an unknown author falls back to the issuer, named in the reason.
     */
    private fun authorOf(run: ImportRun, name: String?, discordId: Long?): User? {
        if (!run.options.useSourceAuthor) return null
        val id = discordId
            ?: name?.trim()?.takeIf { run.source == ImportSource.TXADMIN && it.isNotEmpty() }?.let { txAdminAdmins.findByNameIgnoreCase(it)?.discordId }
            ?: return null
        return run.index.userOfDiscord(id)?.let { users.getReferenceById(it) }
    }

    /**
     * Names an entry no panel player could be found for (no known license/Discord id, and no Discord id to create
     * the player with), with the identifiers it carries, so the operator can find the row in the source.
     */
    private fun logUnmatched(run: ImportRun, record: ImportRecord) {
        run.unmatchedLogged++
        when {
            run.unmatchedLogged <= MAX_UNMATCHED_LINES -> {
                val ids = record.identifiers.take(UNMATCHED_IDENTIFIERS).joinToString(", ").ifEmpty { "—" }
                run.messages += StoredText.of(record.kind.labelKey) + " " +
                    StoredText.of("import.log.unmatched", record.externalId, record.playerName ?: "—", ids)
            }
            run.unmatchedLogged == MAX_UNMATCHED_LINES + 1 -> run.messages += StoredText.of("import.log.unmatched-more", MAX_UNMATCHED_LINES)
        }
    }

    /** The old dashboard import wrote txAdmin notes with this prefix and no ledger entry. */
    private fun hasLegacyTxAdminNote(run: ImportRun, user: User): Boolean =
        run.source == ImportSource.TXADMIN && notes.getAllByAffectedUserAndNoteStartingWith(user, LEGACY_NOTE_PREFIX).isNotEmpty()

    private fun ledger(run: ImportRun, record: ImportRecord, kind: ImportEntityKind, entityId: Long, detail: String? = null) {
        entries.save(ImportEntry(
            batch = batches.getReferenceById(run.batchId),
            source = run.source,
            externalId = record.externalId.take(ImportRecord.MAX_EXTERNAL_ID),
            kind = kind,
            entityId = entityId,
            detail = detail?.take(MAX_DETAIL),
        ))
    }

    companion object {
        const val HARDWARE_PREFIX = "hw:"
        const val LEGACY_NOTE_PREFIX = "TxAdmin Import Notiz:"
        private const val MAX_NAME = 255
        private const val MAX_DETAIL = 255
        const val MAX_UNMATCHED_LINES = 100
        private const val UNMATCHED_IDENTIFIERS = 3

        /** The identifier set of [player] that holds [identifier], `null` for unknown prefixes. */
        fun collectionOf(player: FiveMUser, identifier: String): MutableSet<String>? = when (identifier.substringBefore(':') + ":") {
            "license:" -> player.licenses1Ids
            "license2:" -> player.licenses2Ids
            "steam:" -> player.steamIds
            "fivem:" -> player.fiveMIds
            "xbl:" -> player.xblIds
            "live:" -> player.liveIds
            else -> null
        }
    }
}
