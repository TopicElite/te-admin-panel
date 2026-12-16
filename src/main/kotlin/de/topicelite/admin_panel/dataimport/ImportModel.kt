package de.topicelite.admin_panel.dataimport

import de.topicelite.admin_panel.i18n.StoredText
import de.topicelite.admin_panel.i18n.Translatable
import de.topicelite.admin_panel.i18n.UiMessage
import de.topicelite.admin_panel.time.SystemTime
import java.time.LocalDate
import java.time.LocalDateTime

/**
 * A problem the import shows to the user: [ui] in the language of the request. The exception message is
 * the key, for the log only.
 */
open class ImportProblem(val ui: UiMessage) : RuntimeException(ui.toString())

/**
 * Where an import comes from. Stored as text in `import_batch.source` and `import_entry.source`.
 * Texts (pages, stored logs, sanction reasons in the system language) come from [labelKey].
 */
enum class ImportSource(val defaultPrefix: String, override val labelKey: String) : Translatable {
    TXADMIN("[Import txAdmin]", "import.source.txadmin"),
    DISCORD("[Import Discord]", "import.source.discord"),
    /**
     * Earlier anti-cheat follow-up import (removed 03.12.2026). Kept only so that older batches still
     * load, show their source and can be undone; nothing creates such a batch any more.
     */
    ANTICHEAT("[Import Anti-Cheat]", "import.source.anticheat"),
    FILE("[Import]", "import.source.file"),
}

/** What one record of a source becomes in the panel. Pages and the stored batch protocol use [labelKey]. */
enum class ImportKind(val sanction: Boolean, override val labelKey: String) : Translatable {
    PLAYER(false, "import.kind.player"),
    BAN(true, "import.kind.ban"),
    TEMP_BAN(true, "import.kind.temp-ban"),
    WARN(true, "import.kind.warn"),
    NOTE(true, "import.kind.note"),
    DISCORD_BAN(true, "import.kind.discord-ban"),
    DISCORD_TIMEOUT(true, "import.kind.discord-timeout"),
}

/** What an import run created or changed; one `import_entry` row each, read back by "undo". */
enum class ImportEntityKind(override val labelKey: String) : Translatable {
    USER("import.entity.user"),
    FIVEM_USER("import.entity.fivem-user"),
    IDENTIFIER("import.entity.identifier"),
    BAN("import.entity.ban"),
    TEMP_BAN("import.entity.temp-ban"),
    WARN("import.entity.warn"),
    NOTE("import.entity.note"),
    DISCORD_SANCTION("import.entity.discord-sanction"),
    ;

    /** "1 temporary ban" / "3 temporary bans": the count with the name in singular or plural (`{0,choice,…}`). */
    val countKey: String get() = labelKey.replace("import.entity.", "import.entity.count.")
}

enum class ImportBatchStatus(val finished: Boolean, override val labelKey: String) : Translatable {
    RUNNING(false, "import.status.running"),

    DONE(true, "import.status.done"),
    FAILED(true, "import.status.failed"),
    UNDONE(true, "import.status.undone"),
}

/** How the preview classifies one record. */
enum class RecordOutcome(override val labelKey: String) : Translatable {
    NEW("import.outcome.new"),
    EXISTING("import.outcome.existing"),
    UNMATCHED("import.outcome.unmatched"),
    /** Identifiers point to different panel users ([IdentityIndex.match]): skipped (stored batches count it as unmatched). */
    CONFLICT("import.outcome.conflict"),
    /** Carries `discord:0` or a negative Discord ID: no Discord account, skipped (stored batches count it as unmatched). */
    INVALID("import.outcome.invalid"),
    FILTERED("import.outcome.filtered"),
}

/**
 * One entry of any source, normalised. [identifiers] carry their prefix (`license:…`, `discord:…`); a
 * player is only ever found through them, never through [playerName].
 */
data class ImportRecord(
    val kind: ImportKind,
    /** Identity in the source (txAdmin action id, Discord user id, file row id). Duplicates are detected by it. */
    val externalId: String,
    val identifiers: List<String>,
    val hardwareIds: List<String> = emptyList(),
    val playerName: String? = null,
    val reason: String? = null,
    /** Author as the source names it; mapped to a panel user through [authorDiscordId] or the txAdmin admins. */
    val author: String? = null,
    val authorDiscordId: Long? = null,
    val createdAt: LocalDateTime? = null,
    val expiresAt: LocalDateTime? = null,
    val revokedAt: LocalDateTime? = null,
    val revokedBy: String? = null,
    val revoked: Boolean = revokedAt != null,
    val playTimeMinutes: Long? = null,
    val firstJoin: LocalDateTime? = null,
    /** Anti-cheat ban id, kept on the ban so that unbanning reaches the anti-cheat. */
    val antiCheatId: String? = null,
    /** Extra line under the reason, e.g. "Auslöser unbekannt" for Discord bans older than the audit log. */
    val remark: String? = null,
) {
    /** The Discord ID among the identifiers; only a positive number is one ([hasInvalidDiscordId]). */
    val discordId: Long? get() = discordNumbers.firstOrNull { it > 0 }

    /** `discord:0` or a negative number: no Discord account can have it, the whole entry is skipped. */
    val hasInvalidDiscordId: Boolean get() = discordNumbers.any { it <= 0 }

    /** `license:` and `discord:` identifiers: one person each. Everything else can be shared ([IdentityIndex.match]). */
    val strongIdentifiers: List<String> get() = identifiers.filter { id -> STRONG_PREFIXES.any { id.startsWith(it) } }

    private val discordNumbers: List<Long>
        get() = identifiers.mapNotNull { id -> id.takeIf { it.startsWith(DISCORD_PREFIX) }?.removePrefix(DISCORD_PREFIX)?.toLongOrNull() }

    fun isActive(now: LocalDateTime): Boolean = !revoked && (expiresAt == null || expiresAt.isAfter(now))

    companion object {
        private const val DISCORD_PREFIX = "discord:"

        /** Length of `import_entry.external_id`; longer ids are cut there and when comparing. */
        const val MAX_EXTERNAL_ID = 191

        /** Prefixes the panel stores at a player (`FiveMUser`); everything else is dropped. */
        val KNOWN_PREFIXES = listOf("license:", "license2:", "discord:", "steam:", "fivem:", "xbl:", "live:")

        /** Identifiers that stand for exactly one person; the others (Steam, Cfx.re, Xbox, Microsoft, `license2`) get shared. */
        val STRONG_PREFIXES = listOf("license:", DISCORD_PREFIX)

        /** Lower-cases the prefix, drops unknown kinds and blanks. */
        fun cleanIdentifiers(values: Collection<String>): List<String> = values.asSequence()
            .map { it.trim() }
            .mapNotNull { id ->
                val prefix = id.substringBefore(':', "").lowercase()
                val value = id.substringAfter(':', "").trim()
                "$prefix:".takeIf { value.isNotEmpty() && it in KNOWN_PREFIXES }?.let { "$it$value" }
            }
            .distinct().toList()
    }
}

/** Options of one run; the same object drives the preview and the run. */
data class ImportOptions(
    val kinds: Set<ImportKind>,
    val onlyActive: Boolean = false,
    val from: LocalDate? = null,
    val to: LocalDate? = null,
    val reasonPrefix: String = "",
    /** Discord id of the panel user who stands in as author when the source author is unknown. */
    val issuerDiscordId: Long? = null,
    /** Take the author from the source when it maps to a panel user. */
    val useSourceAuthor: Boolean = true,
) {
    fun accepts(record: ImportRecord, now: LocalDateTime): Boolean {
        if (record.kind !in kinds) return false
        if (!record.kind.sanction) return true
        if (onlyActive && !record.isActive(now)) return false
        // createdAt is UTC, from/to are days of the system time zone
        val at = record.createdAt?.let(SystemTime::dateOf) ?: return from == null && to == null
        return (from == null || !at.isBefore(from)) && (to == null || !at.isAfter(to))
    }

    /**
     * The reason as stored on the sanction. Discord, the game and every reader see it, so the panel's own
     * words come in the system language ([text], `SystemTexts`); the remark may be a [StoredText] token.
     */
    fun reasonOf(record: ImportRecord, text: (UiMessage) -> String): String {
        val reason = record.reason?.trim().orEmpty().ifEmpty { text(UiMessage("import.reason.none")) }
        val withRemark = record.remark?.let { "$reason\n\n${StoredText.resolve(it, text)}" } ?: reason
        return if (reasonPrefix.isBlank()) withRemark else "${reasonPrefix.trim()} $withRemark"
    }

    /** One line for the batch: [StoredText] tokens, shown in the reader's language. */
    fun describe(): String = buildList {
        add(StoredText.of("import.options.kinds") + " " + kinds.sortedBy { it.ordinal }.joinToString(", ") { StoredText.of(it.labelKey) })
        if (onlyActive) add(StoredText.of("import.options.only-active"))
        if (from != null || to != null) add(StoredText.of("import.options.range", from?.toString() ?: "…", to?.toString() ?: "…"))
        if (reasonPrefix.isNotBlank()) add(StoredText.of("import.options.prefix", reasonPrefix.trim()))
        add(StoredText.of(if (useSourceAuthor) "import.options.author-source" else "import.options.author-issuer"))
    }.joinToString(" · ")
}
