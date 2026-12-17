package de.topicelite.admin_panel.services.fivem

import de.topicelite.admin_panel.discord.DiscordId
import de.topicelite.admin_panel.discord.discordId
import de.topicelite.admin_panel.discord.templates.DiscordTemplateService
import de.topicelite.admin_panel.discord.templates.GameTextKind
import de.topicelite.admin_panel.entities.User
import de.topicelite.admin_panel.entities.UserNote
import de.topicelite.admin_panel.gameschema.CharacterEntity
import de.topicelite.admin_panel.gameschema.CharacterKeyColumns
import de.topicelite.admin_panel.gameschema.GameSchemaService
import de.topicelite.admin_panel.gameschema.LicenseIds
import de.topicelite.admin_panel.gameschema.ReferenceKind
import de.topicelite.admin_panel.gameschema.SqlIdentifier
import de.topicelite.admin_panel.i18n.UiMessage
import de.topicelite.admin_panel.repositories.FiveMUserRepository
import de.topicelite.admin_panel.services.database.UserNoteService
import org.slf4j.LoggerFactory

/**
 * Changes a player's license in **all** text columns of the game database and in the panel. Order (critical):
 * normalize, determine target columns, check conflicts and existence, **only then** kick, rewrite, update the
 * panel, write the note. Built by [FiveMUserService].
 */
internal class CharacterLicenseChange(
    private val mysql: FiveMMySQLService,
    private val gameSchemas: GameSchemaService,
    private val fiveMApiService: FiveMApiService,
    private val templates: DiscordTemplateService,
    private val fiveMUserRepository: FiveMUserRepository,
    private val userNoteService: UserNoteService,
) {
    private val logger = LoggerFactory.getLogger(FiveMUserService::class.java)

    /** A column with the old → new value pairs rewritten there. */
    private data class Target(val table: String, val column: String, val pairs: List<Pair<String, String>>)

    fun change(oldLicense: String, newLicense: String, source: String?, affectedUser: User, fromUser: User): CharacterChangeResult {
        val oldHash = LicenseIds.hashOf(oldLicense)
            ?: return CharacterChangeResult.failed(UiMessage("user.char-change.license-old-invalid"))
        val newHash = LicenseIds.hashOf(newLicense)
            ?: return CharacterChangeResult.failed(UiMessage("user.char-change.license-new-invalid"))
        if (oldHash == newHash) return CharacterChangeResult.failed(UiMessage("user.char-change.license-identical"))

        val targets = targets(oldHash, newHash)
            ?: return CharacterChangeResult.failed(UiMessage("user.char-change.license-schema"))
        conflict(targets)?.let { return CharacterChangeResult.failed(it) }
        if (targets.none { t -> t.pairs.any { countOf(t.table, t.column, it.first) > 0 } }) {
            return CharacterChangeResult.failed(UiMessage("user.char-change.license-not-found"))
        }

        val kicked = fiveMApiService.postKickPlayer(
            source, DiscordId.orNull(affectedUser.discordIdLong), templates.gameText(GameTextKind.KICK_LICENSE_CHANGE), fromUser.username,
        )
        if (!kicked) return CharacterChangeResult.failed(UiMessage("user.char-change.api-unreachable"))

        val (updatedRows, updatedTables) = rewrite(targets)
        addNewLicenseToPanel(oldHash, newHash)
        userNoteService.save(UserNote(affectedUser = affectedUser, fromUser = fromUser, note = """Lizenzänderung:
Alte Lizenz: $oldHash
Neue Lizenz: $newHash
Betroffene Tabellen: ${updatedTables.size}
Betroffene Datensätze: $updatedRows
Tabellen: ${updatedTables.joinToString(", ")}"""))
        return CharacterChangeResult(true, UiMessage("user.char-change.license-done", updatedTables.size, updatedRows))
    }

    /**
     * All text columns (runtime scan) plus the `CHARACTER_ID` references of the schema mapping, minus the excluded
     * ones. Values per column: every character key the server's format builds from the license (none for
     * `{citizenid}`); in the character's license column also the license forms. `null` when the schema is unreadable.
     */
    private fun targets(oldHash: String, newHash: String): List<Target>? {
        val textColumns = mysql.getTextColumns()
        if (textColumns.isEmpty()) return null
        val schema = gameSchemas.forPrimary()
        val format = schema.characterIdFormat
        val keyPairs = format.allFor(oldHash).map { it.value }.zip(format.allFor(newHash).map { it.value })
        val licensePairs = LicenseIds.forms(oldHash).zip(LicenseIds.forms(newHash))
        val licenseColumn = schema.resolve(CharacterEntity.license)?.takeIf { it.json == null }?.let { it.table.name to it.column.name }
        return CharacterKeyColumns.forRename(textColumns, schema.references(ReferenceKind.CHARACTER_ID))
            .map { column ->
                val pairs = if (column == licenseColumn) (keyPairs + licensePairs).distinct() else keyPairs
                Target(column.first, column.second, pairs)
            }
            .filter { it.pairs.isNotEmpty() }
    }

    /** Aborts when a new value already exists somewhere, with count and tables. */
    private fun conflict(targets: List<Target>): UiMessage? {
        var count = 0
        val tables = mutableSetOf<String>()
        for (target in targets) {
            for ((_, newValue) in target.pairs) {
                val found = countOf(target.table, target.column, newValue)
                if (found > 0) {
                    count += found
                    tables.add(target.table)
                }
            }
        }
        return if (count > 0) UiMessage("user.char-change.license-conflict", count, tables.joinToString(", ")) else null
    }

    /** Rewrites every location; an error in one column is logged, the others continue. */
    private fun rewrite(targets: List<Target>): Pair<Int, Set<String>> {
        var updatedRows = 0
        val updatedTables = mutableSetOf<String>()
        for (target in targets) {
            for ((oldValue, newValue) in target.pairs) {
                val count = countOf(target.table, target.column, oldValue)
                if (count == 0) continue
                try {
                    val table = SqlIdentifier.of(target.table).quoted
                    val column = SqlIdentifier.of(target.column).quoted
                    mysql.onUpdatePrepared("UPDATE $table SET $column = ? WHERE $column = ?", newValue, oldValue)
                    updatedRows += count
                    updatedTables.add(target.table)
                    logger.info("[LICENSE-CHANGE] ${target.table}.${target.column} | $oldValue -> $newValue ($count entries)")
                } catch (e: Exception) {
                    logger.warn("[LICENSE-CHANGE] Error at ${target.table}.${target.column}: ${e.message}")
                }
            }
        }
        return updatedRows to updatedTables
    }

    /** Rows with [value]; an incompatible column counts as 0. */
    private fun countOf(table: String, column: String, value: String): Int = try {
        mysql.onQueryPrepared(
            "SELECT COUNT(*) as cnt FROM ${SqlIdentifier.of(table).quoted} WHERE ${SqlIdentifier.of(column).quoted} = ?", value
        ) { rs -> if (rs.next()) rs.getInt("cnt") else 0 } ?: 0
    } catch (e: Exception) {
        0
    }

    /** The panel adds the new license; the old one stays on the player. */
    private fun addNewLicenseToPanel(oldHash: String, newHash: String) {
        val oldValue = LicenseIds.PREFIX + oldHash
        val newValue = LicenseIds.PREFIX + newHash
        fiveMUserRepository.findUsersByLicense1Id(oldValue).forEach { fiveMUser ->
            fiveMUser.licenses1Ids.add(newValue)
            fiveMUserRepository.save(fiveMUser)
            logger.info("[LICENSE-CHANGE-LOCAL] FiveMUser ${fiveMUser.user.discordIdLong}: $newValue added (old: $oldValue is kept)")
        }
    }
}
