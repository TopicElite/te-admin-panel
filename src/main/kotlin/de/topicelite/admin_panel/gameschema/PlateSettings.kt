package de.topicelite.admin_panel.gameschema

import de.topicelite.admin_panel.gameserver.GameServer
import de.topicelite.admin_panel.gameserver.GameServerDeletionListener
import de.topicelite.admin_panel.gameserver.PrimaryServer
import de.topicelite.admin_panel.i18n.UiMessage
import de.topicelite.admin_panel.settings.AuditKind
import de.topicelite.admin_panel.settings.PanelAuditEntry
import de.topicelite.admin_panel.settings.PanelAuditEntryRepository
import de.topicelite.admin_panel.time.utcNow
import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.Id
import jakarta.persistence.Table
import org.hibernate.Length
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.stereotype.Component
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.time.LocalDateTime

/**
 * The plate settings of one server; no row = [PlateRules.DEFAULT], the behaviour from before the settings existed.
 * [keptColumns]: `table.column` per line, the places a plate change leaves on the old plate.
 */
@Entity
@Table(name = "plate_setting")
class PlateSetting(
    @Id
    @Column(name = "server_id")
    var serverId: Long = 0,
    @Column(name = "ignore_case", nullable = false)
    var ignoreCase: Boolean = PlateComparison.DEFAULT.ignoreCase,
    @Column(name = "trim_edges", nullable = false)
    var trimEdges: Boolean = PlateComparison.DEFAULT.trimEdges,
    @Column(name = "format_pattern", length = 8)
    var formatPattern: String? = null,
    @Column(name = "max_length")
    var maxLength: Int? = null,
    @Column(name = "kept_columns", length = Length.LONG32)
    var keptColumns: String? = null,
    var updatedAt: LocalDateTime = utcNow(),
    @Column(length = 128)
    var updatedBy: String? = null,
)

interface PlateSettingRepository : JpaRepository<PlateSetting, Long>

/**
 * What one server does with plates: how they are compared, which places a plate change rewrites, and the format
 * te_staff uses for "Add to database" (German "In DB geben"). [keptColumns] never holds the vehicle row or a `record` reference: those always
 * move ([PlateSettings.saveKeptColumns] does not check that, the plate change ignores such an entry).
 */
data class PlateRules(
    val comparison: PlateComparison = PlateComparison.DEFAULT,
    val format: PlateFormat = PlateFormat.DEFAULT,
    val keptColumns: Set<String> = emptySet(),
) {
    /**
     * Whether a plate change rewrites [label] (`table.column`): [forced] labels (vehicle row, `record` references)
     * always move, [foreign] ones (references with role `foreign`) never — the reference list decides for those.
     */
    fun rewrites(label: String, forced: Set<String>, foreign: Set<String> = emptySet()): Boolean =
        label in forced || (label !in keptColumns && label !in foreign)

    companion object {
        val DEFAULT = PlateRules()
    }
}

/**
 * Reads and stores [PlateRules] per server (Settings → Servers → Database → Plates). Every change is in the audit log
 * (kind `SERVER`, subject `<server>:plates.<part>`). Only administrators reach the page; the controller checks that.
 */
@Service
class PlateSettings(
    private val repository: PlateSettingRepository,
    private val auditRepository: PanelAuditEntryRepository,
    private val primary: PrimaryServer,
) {
    fun of(server: GameServer?): PlateRules {
        val row = server?.id?.let { repository.findById(it).orElse(null) } ?: return PlateRules.DEFAULT
        return PlateRules(
            comparison = PlateComparison(row.ignoreCase, row.trimEdges),
            format = PlateFormat.orNull(row.formatPattern, row.maxLength) ?: PlateFormat.DEFAULT,
            keptColumns = labelsOf(row.keptColumns),
        )
    }

    /** The rules of the main server, whose game database the vehicle pages work on. */
    fun forPrimary(): PlateRules = of(primary.get())

    @Transactional
    fun saveComparison(server: GameServer, comparison: PlateComparison, actor: String) =
        change(server, "comparison", actor, { describe(PlateComparison(it.ignoreCase, it.trimEdges)) }) {
            it.ignoreCase = comparison.ignoreCase
            it.trimEdges = comparison.trimEdges
        }

    /** [format] `null` = back to the default. */
    @Transactional
    fun saveFormat(server: GameServer, format: PlateFormat?, actor: String) =
        change(server, "format", actor, { describe(PlateFormat.orNull(it.formatPattern, it.maxLength) ?: PlateFormat.DEFAULT) }) {
            it.formatPattern = format?.pattern
            it.maxLength = format?.maxLength
        }

    /** The places a plate change leaves alone; each one a `table.column` of valid names, at most [MAX_KEPT]. */
    @Transactional
    fun saveKeptColumns(server: GameServer, labels: Set<String>, actor: String) {
        if (labels.size > MAX_KEPT) throw SchemaInputException(UiMessage("game-schema.plates.columns.error.too-many", MAX_KEPT))
        labels.firstOrNull { !isLabel(it) }?.let { throw SchemaInputException(UiMessage("game-schema.plates.columns.error.label", it)) }
        change(server, "columns", actor, { labelsOf(it.keptColumns).sorted().joinToString(", ").ifEmpty { "—" } }) {
            it.keptColumns = labels.sorted().joinToString("\n").ifEmpty { null }
        }
    }

    private fun change(server: GameServer, part: String, actor: String, describe: (PlateSetting) -> String, apply: (PlateSetting) -> Unit) {
        val id = requireNotNull(server.id)
        val row = repository.findById(id).orElse(null) ?: PlateSetting(serverId = id)
        val before = describe(row)
        apply(row)
        val after = describe(row)
        if (before == after) return
        row.updatedAt = utcNow()
        row.updatedBy = actor.take(128)
        repository.save(row)
        auditRepository.save(
            PanelAuditEntry(kind = AuditKind.SERVER, subject = "${server.key}:plates.$part".take(128), oldValue = before, newValue = after, changedBy = actor)
        )
    }

    private fun describe(comparison: PlateComparison) = "ignoreCase=${comparison.ignoreCase}, trimEdges=${comparison.trimEdges}"

    private fun describe(format: PlateFormat) = "pattern=${format.pattern}, maxLength=${format.maxLength}"

    companion object {
        const val MAX_KEPT = 500

        private fun isLabel(label: String): Boolean {
            val table = label.substringBefore('.', "")
            val column = label.substringAfter('.', "")
            return SqlIdentifier.isValid(table) && SqlIdentifier.isValid(column)
        }

        private fun labelsOf(text: String?): Set<String> =
            text?.lines()?.map(String::trim)?.filter { it.isNotEmpty() && isLabel(it) }?.toSet().orEmpty()
    }
}

/** The row of a deleted server (the foreign key cascades too; Hibernate should know). */
@Component
class PlateSettingsCleanup(private val repository: PlateSettingRepository) : GameServerDeletionListener {
    @Transactional
    override fun beforeDelete(server: GameServer) {
        val id = server.id ?: return
        if (repository.existsById(id)) repository.deleteById(id)
    }
}
