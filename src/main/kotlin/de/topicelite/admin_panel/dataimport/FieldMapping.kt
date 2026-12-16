package de.topicelite.admin_panel.dataimport

import de.topicelite.admin_panel.i18n.Translatable
import de.topicelite.admin_panel.i18n.UiMessage
import de.topicelite.admin_panel.time.SystemTime
import com.fasterxml.jackson.databind.DeserializationFeature
import com.fasterxml.jackson.databind.node.ObjectNode
import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper
import com.fasterxml.jackson.module.kotlin.readValue
import java.security.MessageDigest
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.OffsetDateTime
import java.time.format.DateTimeFormatter

/** A panel field a file column can be mapped to. */
enum class ImportField(override val labelKey: String, val identifierPrefix: String? = null) : Translatable {
    EXTERNAL_ID("import.field.external-id"),
    IDENTIFIERS("import.field.identifiers"),
    LICENSE("import.field.license", "license:"),
    LICENSE2("import.field.license2", "license2:"),
    DISCORD("import.field.discord", "discord:"),
    STEAM("import.field.steam", "steam:"),
    FIVEM("import.field.fivem", "fivem:"),
    XBL("import.field.xbl", "xbl:"),
    LIVE("import.field.live", "live:"),
    PLAYER_NAME("import.field.player-name"),
    REASON("import.field.reason"),
    AUTHOR("import.field.author"),
    AUTHOR_DISCORD("import.field.author-discord"),
    CREATED_AT("import.field.created-at"),
    EXPIRES_AT("import.field.expires-at"),
    REVOKED("import.field.revoked"),
    REVOKED_AT("import.field.revoked-at"),
    ANTICHEAT_ID("import.field.anticheat-id"),
}

/**
 * Column → field of a CSV/JSON file. [kind] is [ImportKind.BAN], [ImportKind.WARN] or [ImportKind.NOTE];
 * a ban row with an expiry becomes a temporary ban. [sourceName] prefixes the external ids, so two
 * systems with the same row ids do not collide.
 */
data class FieldMapping(
    val kind: ImportKind = ImportKind.BAN,
    val sourceName: String = "datei",
    val columns: Map<ImportField, String> = emptyMap(),
) {
    fun problems(table: ImportTable? = null): List<UiMessage> = buildList {
        if (kind !in FILE_KINDS) add(UiMessage("import.problem.kind"))
        if (!SOURCE_NAME.matches(sourceName)) add(UiMessage("import.problem.source-name"))
        if (columns.keys.none { it.identifierPrefix != null || it == ImportField.IDENTIFIERS }) add(UiMessage("import.problem.identifiers"))
        if (table != null) columns.filterValues { it !in table.columns }.forEach { (field, column) ->
            add(UiMessage("import.problem.missing-column", UiMessage(field.labelKey), column))
        }
    }

    fun toRecords(table: ImportTable): List<ImportRecord> = table.rows.map { toRecord(it) }

    fun toRecord(row: Map<String, String>): ImportRecord {
        fun value(field: ImportField): String? = columns[field]?.let { row[it] }?.trim()?.takeIf { it.isNotEmpty() }
        val identifiers = buildList {
            value(ImportField.IDENTIFIERS)?.let { addAll(it.split(',', ';', '|', ' ', '\n')) }
            ImportField.entries.filter { it.identifierPrefix != null }.forEach { field ->
                value(field)?.let { add(if (it.contains(':')) it else field.identifierPrefix + it) }
            }
        }
        val expires = value(ImportField.EXPIRES_AT)?.let(::parseTime)
        val revokedAt = value(ImportField.REVOKED_AT)?.let(::parseTime)
        val recordKind = if (kind == ImportKind.BAN && expires != null) ImportKind.TEMP_BAN else kind
        return ImportRecord(
            kind = recordKind,
            externalId = "$sourceName:" + (value(ImportField.EXTERNAL_ID) ?: fingerprint(row)),
            identifiers = ImportRecord.cleanIdentifiers(identifiers),
            playerName = value(ImportField.PLAYER_NAME),
            reason = value(ImportField.REASON),
            author = value(ImportField.AUTHOR),
            authorDiscordId = value(ImportField.AUTHOR_DISCORD)?.removePrefix("discord:")?.toLongOrNull(),
            createdAt = value(ImportField.CREATED_AT)?.let(::parseTime),
            expiresAt = expires,
            revokedAt = revokedAt,
            revoked = revokedAt != null || value(ImportField.REVOKED)?.lowercase() in TRUE_VALUES,
            antiCheatId = value(ImportField.ANTICHEAT_ID),
        )
    }

    /** Rows without an id column are told apart by their content: the same row twice is the same entry. */
    private fun fingerprint(row: Map<String, String>): String {
        val content = columns.values.sorted().joinToString("\u0000") { "$it=${row[it].orEmpty().trim()}" }
        return MessageDigest.getInstance("SHA-256").digest(content.toByteArray()).take(16).joinToString("") { "%02x".format(it) }
    }

    fun toJson(): String = mapper.writeValueAsString(this)

    /** The file "Download" hands out: the mapping plus its [name], so loading the file back needs no name typed. */
    fun toExportJson(name: String): String {
        val tree = mapper.createObjectNode().put(EXPORT_NAME, name)
        tree.setAll<ObjectNode>(mapper.valueToTree<ObjectNode>(this))
        return mapper.writerWithDefaultPrettyPrinter().writeValueAsString(tree)
    }

    companion object {
        val FILE_KINDS = setOf(ImportKind.BAN, ImportKind.WARN, ImportKind.NOTE)
        private const val EXPORT_NAME = "name"
        private val SOURCE_NAME = Regex("[A-Za-z0-9_-]{1,40}")
        private val TRUE_VALUES = setOf("1", "true", "yes", "ja", "x", "y", "j", "revoked", "aufgehoben")
        private val mapper = jacksonObjectMapper().configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false)
        private val LOCAL_FORMATS = listOf(
            "yyyy-MM-dd HH:mm:ss", "yyyy-MM-dd HH:mm", "dd.MM.yyyy HH:mm:ss", "dd.MM.yyyy HH:mm", "dd/MM/yyyy HH:mm:ss", "dd/MM/yyyy HH:mm",
        ).map(DateTimeFormatter::ofPattern)
        private val DATE_FORMATS = listOf("yyyy-MM-dd", "dd.MM.yyyy", "dd/MM/yyyy").map(DateTimeFormatter::ofPattern)

        /** Column names that usually mean a field, lower case, for a first suggestion. */
        private val HINTS: Map<ImportField, List<String>> = mapOf(
            ImportField.EXTERNAL_ID to listOf("id", "ban_id", "banid", "action_id", "uuid"),
            ImportField.IDENTIFIERS to listOf("identifiers", "ids", "kennungen"),
            ImportField.LICENSE to listOf("license", "license1", "rockstar"),
            ImportField.LICENSE2 to listOf("license2"),
            ImportField.DISCORD to listOf("discord", "discord_id", "discordid"),
            ImportField.STEAM to listOf("steam", "steam_id", "steamid", "steamhex"),
            ImportField.FIVEM to listOf("fivem", "cfx", "fivem_id"),
            ImportField.XBL to listOf("xbl"),
            ImportField.LIVE to listOf("live"),
            ImportField.PLAYER_NAME to listOf("name", "player", "playername", "player_name", "spieler"),
            ImportField.REASON to listOf("reason", "grund", "text", "note", "notiz", "message"),
            ImportField.AUTHOR to listOf("author", "admin", "staff", "banned_by", "autor"),
            ImportField.AUTHOR_DISCORD to listOf("author_discord", "admin_discord", "staff_discord"),
            ImportField.CREATED_AT to listOf("timestamp", "date", "created", "created_at", "time", "datum", "zeitpunkt"),
            ImportField.EXPIRES_AT to listOf("expires", "expiration", "expires_at", "until", "ablauf", "bis"),
            ImportField.REVOKED to listOf("revoked", "unbanned", "aufgehoben", "active_revoked"),
            ImportField.REVOKED_AT to listOf("revoked_at", "unbanned_at"),
            ImportField.ANTICHEAT_ID to listOf("anticheat_id", "ac_id"),
        )

        /** First suggestion: columns whose name matches a [HINTS] entry; each column at most once. */
        fun guess(columns: List<String>): Map<ImportField, String> {
            val used = mutableSetOf<String>()
            return HINTS.mapNotNull { (field, names) ->
                columns.firstOrNull { it !in used && it.trim().lowercase() in names }?.let { used += it; field to it }
            }.toMap()
        }

        /** The name an exported file carries ([toExportJson]); `null` for older exports and pasted mappings without one. */
        fun nameIn(json: String): String? = runCatching { mapper.readTree(json)?.get(EXPORT_NAME)?.asText() }
            .getOrNull()?.trim()?.takeIf { it.isNotEmpty() }

        fun fromJson(json: String): FieldMapping = try {
            mapper.readValue(json)
        } catch (e: Exception) {
            throw ImportProblem(UiMessage("import.error.invalid-mapping", e.message?.lineSequence()?.firstOrNull().orEmpty()))
        }

        /**
         * Epoch seconds or milliseconds, ISO with or without offset, and the usual German/English
         * formats. Times without offset are wall clock of the system time zone; the result is UTC (`docs/development.md#times`). `null` = not readable.
         */
        fun parseTime(value: String): LocalDateTime? {
            val text = value.trim()
            text.toLongOrNull()?.let { number ->
                val instant = if (number > 100_000_000_000L) Instant.ofEpochMilli(number) else Instant.ofEpochSecond(number)
                return SystemTime.fromInstant(instant)
            }
            runCatching { return OffsetDateTime.parse(text).atZoneSameInstant(SystemTime.UTC).toLocalDateTime() }
            runCatching { return SystemTime.fromInstant(Instant.parse(text)) }
            runCatching { return SystemTime.toUtc(LocalDateTime.parse(text)) }
            LOCAL_FORMATS.forEach { format -> runCatching { return SystemTime.toUtc(LocalDateTime.parse(text, format)) } }
            DATE_FORMATS.forEach { format -> runCatching { return SystemTime.startOfDayUtc(LocalDate.parse(text, format)) } }
            return null
        }
    }
}
