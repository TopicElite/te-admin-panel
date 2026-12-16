package de.topicelite.admin_panel.services.faction

import de.topicelite.admin_panel.time.utcNow
import de.topicelite.admin_panel.entities.Faction
import de.topicelite.admin_panel.entities.FactionAuditEntry
import de.topicelite.admin_panel.entities.User
import de.topicelite.admin_panel.repositories.FactionAuditEntryRepository
import de.topicelite.admin_panel.enums.FactionStatus
import de.topicelite.admin_panel.enums.FactionType
import de.topicelite.admin_panel.i18n.PanelMessages
import de.topicelite.admin_panel.i18n.StoredText
import de.topicelite.admin_panel.i18n.Translatable
import de.topicelite.admin_panel.i18n.UiMessage
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.time.LocalDate
import java.time.format.DateTimeFormatter

/**
 * Schreibt und liest den Änderungsverlauf einer Fraktion (Reiter „Verlauf").
 *
 * Aufgerufen wird [record] aus [FactionService] — überall dort, wo der Fraktions-Datensatz
 * selbst verändert wird — und aus `FactionMemberService.dismissAll` („Alle Mitglieder entlassen"). Der Akteur ist ein **`User`** (nicht `WebUser`), wie bei allen anderen
 * Aktions-Historien des Projekts; `null` steht für „automatisch passiert" und erscheint im
 * Verlauf als „System". **Warns, Bündnisse, Dokumentation und Bekanntmachungen laufen bewusst
 * nicht hier durch**: die haben ihre eigene, vollständige Historie samt Autor in ihren Reitern,
 * ein zweiter Eintrag im Verlauf wäre Dopplung.
 */
@Service
@Transactional
class FactionAuditService(
    private val factionAuditEntryRepository: FactionAuditEntryRepository,
    private val messages: PanelMessages,
) {
    /**
     * Hält eine Änderung fest. Gleiche Werte werden **nicht** protokolliert — sonst füllt sich der
     * Verlauf mit „Führung: — → —", sobald jemand ein Feld öffnet und ohne Änderung speichert.
     * Stored language-neutral: the label as a token of the field, dates as ISO, enum values as tokens
     * ([value]); the history shows them in the reader's language ([getForFaction]).
     */
    fun record(faction: Faction, field: String, oldValue: String?, newValue: String?, actor: User?) {
        if (oldValue == newValue) return
        factionAuditEntryRepository.save(
            FactionAuditEntry(
                faction = faction,
                field = field,
                label = StoredText.of(fieldKey(field)),
                oldValue = oldValue,
                newValue = newValue,
                changedBy = actor,
                changedAt = utcNow(),
            )
        )
    }

    @Transactional(readOnly = true)
    fun getForFaction(faction: Faction): List<FactionAuditDto> {
        val datePattern = DateTimeFormatter.ofPattern(messages.get("format.date"))
        return factionAuditEntryRepository.findByFactionWithUser(faction).map {
            FactionAuditDto(
                id = it.id ?: 0L,
                field = it.field,
                // Older rows hold the German label; the field name gives the text in any language
                label = messages.get(UiMessage(fieldKey(it.field), fallback = messages.stored(it.label))),
                oldValue = shown(it.field, it.oldValue, datePattern),
                newValue = shown(it.field, it.newValue, datePattern),
                // null = automatisch passiert -> im Verlauf als „System"
                changedByName = it.changedBy?.username ?: messages.get("faction.history.system"),
                changedAt = it.changedAt,
            )
        }
    }

    /** Value for the history: dates in the reader's pattern, tokens and older German enum names translated. */
    private fun shown(field: String, value: String?, datePattern: DateTimeFormatter): String? {
        if (value == null) return null
        parseDate(value)?.let { return it.format(datePattern) }
        LEGACY_LABELS[field]?.let { names ->
            names.entries.firstOrNull { (german, _) -> value == german || value.startsWith("$german (") }
                ?.let { (german, key) -> return messages.get(key) + value.removePrefix(german) }
        }
        return messages.stored(value)
    }

    /** Einheitliche Speicher-Form für den Verlauf — `null`/leer wird zum Gedankenstrich, ein Datum ISO. */
    fun format(value: Any?): String = when (value) {
        null -> "—"
        is LocalDate -> value.toString()
        is String -> value.ifBlank { "—" }
        else -> value.toString()
    }

    /** An enum value as a token, so the history shows it in the reader's language. */
    fun value(value: Translatable): String = StoredText.of(value.labelKey)

    companion object {
        fun fieldKey(field: String) = "faction.history.field.$field"

        private val GERMAN_DATE: DateTimeFormatter = DateTimeFormatter.ofPattern("dd.MM.yyyy")
        private val DATE = Regex("\\d{4}-\\d{2}-\\d{2}|\\d{2}\\.\\d{2}\\.\\d{4}")

        /** ISO (from now on) or `dd.MM.yyyy` (rows from before); anything else is no date. */
        fun parseDate(value: String): LocalDate? {
            if (!DATE.matches(value)) return null
            return runCatching { if (value.contains('-')) LocalDate.parse(value) else LocalDate.parse(value, GERMAN_DATE) }.getOrNull()
        }

        /** German enum names in rows from before the tokens; a dissolved status may carry " (reason)". */
        private val LEGACY_LABELS: Map<String, Map<String, String>> = mapOf(
            "status" to FactionStatus.entries.associate { it.displayName to it.labelKey },
            "type" to FactionType.entries.associate { it.displayName to it.labelKey },
        )
    }
}
