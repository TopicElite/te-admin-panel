package de.topicelite.admin_panel.gameschema

import de.topicelite.admin_panel.time.utcNow
import de.topicelite.admin_panel.gameserver.GameServer
import de.topicelite.admin_panel.gameserver.GameServerDeletionListener
import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.GeneratedValue
import jakarta.persistence.GenerationType
import jakarta.persistence.Id
import jakarta.persistence.Table
import jakarta.persistence.UniqueConstraint
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.stereotype.Component
import org.springframework.transaction.annotation.Transactional
import java.time.LocalDateTime

/**
 * Which shipped profiles a server uses. No row, or [framework] `null`, means: the framework the bridge reported,
 * else the one the tables give away. [scriptProfiles] `null` means: every script profile whose tables exist.
 */
@Entity
@Table(name = "game_schema_selection")
class GameSchemaSelection(
    @Id
    @Column(name = "server_id")
    var serverId: Long = 0,
    @Column(length = 40)
    var framework: String? = null,
    /** Comma-separated profile keys; empty string = none at all. */
    @Column(name = "script_profiles", length = 1000)
    var scriptProfiles: String? = null,
    /**
     * Comma-separated keys of script profiles left out although detected, while [scriptProfiles] is `null`
     * (automatic): an owner unticks a guess from the tables, and every other detected profile still comes in.
     */
    @Column(name = "excluded_scripts", length = 1000)
    var excludedScripts: String? = null,
    var updatedAt: LocalDateTime = utcNow(),
    @Column(length = 128)
    var updatedBy: String? = null,
) {
    val scriptKeys: List<String>? get() = scriptProfiles?.split(',')?.map(String::trim)?.filter(String::isNotEmpty)

    val excludedKeys: Set<String> get() = excludedScripts?.split(',')?.map(String::trim)?.filter(String::isNotEmpty)?.toSet().orEmpty()
}

interface GameSchemaSelectionRepository : JpaRepository<GameSchemaSelection, Long>

/**
 * One own adjustment of a server on top of the profiles.
 *
 * | [entity] | [field] | [mappingJson] |
 * |---|---|---|
 * | entity key | field key | `{"column":"vorname"}`, `{"column":"accounts","json":"$.bank"}`, `{"absent":true}` |
 * | entity key | [TABLE_FIELD] | `{"table":"players"}` |
 * | [REFERENCES] | [ReferenceEntry.id] | `{"match":"embedded","role":"own"}` or `{"removed":true}` |
 * | [CHARACTER_ID] | [CHARACTER_ID_FORMAT] | `{"format":"char{slot}:{license}"}` |
 * | [CHARACTER_SLOTS] | [DEFAULT_SLOTS] | `{"default":4}` |
 */
@Entity
@Table(
    name = "game_schema_override",
    uniqueConstraints = [UniqueConstraint(name = "uk_game_schema_override_field", columnNames = ["server_id", "entity", "field"])],
)
class GameSchemaOverride(
    @Column(name = "server_id", nullable = false)
    var serverId: Long = 0,
    @Column(length = 40, nullable = false)
    var entity: String = "",
    @Column(length = 160, nullable = false)
    var field: String = "",
    @Column(name = "mapping_json", length = 1000, nullable = false)
    var mappingJson: String = "{}",
    var updatedAt: LocalDateTime = utcNow(),
    @Column(length = 128)
    var updatedBy: String? = null,
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    var id: Long? = null,
) {
    companion object {
        const val TABLE_FIELD = "@table"
        const val REFERENCES = "@references"
        const val CHARACTER_ID = "@characterId"
        const val CHARACTER_ID_FORMAT = "format"
        const val CHARACTER_SLOTS = "@characterSlots"
        const val DEFAULT_SLOTS = "default"
    }
}

interface GameSchemaOverrideRepository : JpaRepository<GameSchemaOverride, Long> {
    fun findAllByServerIdOrderByEntityAscFieldAsc(serverId: Long): List<GameSchemaOverride>
    fun findByServerIdAndEntityAndField(serverId: Long, entity: String, field: String): GameSchemaOverride?
    fun deleteAllByServerId(serverId: Long)
}

/** Removes the selection and the overrides of a deleted server (the foreign keys would too, Hibernate should know). */
@Component
class GameSchemaCleanup(
    private val selections: GameSchemaSelectionRepository,
    private val overrides: GameSchemaOverrideRepository,
) : GameServerDeletionListener {
    @Transactional
    override fun beforeDelete(server: GameServer) {
        val id = server.id ?: return
        overrides.deleteAllByServerId(id)
        if (selections.existsById(id)) selections.deleteById(id)
    }
}
