package de.topicelite.admin_panel.configchannel

import de.topicelite.admin_panel.i18n.Translatable
import de.topicelite.admin_panel.time.utcNow
import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.GeneratedValue
import jakarta.persistence.GenerationType
import jakarta.persistence.Id
import jakarta.persistence.Table
import jakarta.persistence.UniqueConstraint
import org.hibernate.Length
import org.hibernate.annotations.JdbcTypeCode
import org.hibernate.type.SqlTypes
import org.springframework.data.jpa.repository.JpaRepository
import java.time.LocalDateTime

/** How a revision came about. */
enum class ConfigPublicationKind(override val labelKey: String) : Translatable {
    /** The working state of the panel to a test server. */
    PUBLISH("config.kind.publish"),
    /** The last revision of a test server to a live server. */
    PROMOTE("config.kind.promote"),
    /** The working state straight to a live server, only owners and admins. */
    EMERGENCY("config.kind.emergency"),
    /** An earlier revision of the same server again. */
    ROLLBACK("config.kind.rollback"),
    /** Back to the file of the resource (revision without snapshot). */
    FILE("config.kind.file"),
}

/** One publication of a config block into the game database of a server; [snapshot] is the whole block. */
@Entity
@Table(
    name = "config_publication",
    uniqueConstraints = [UniqueConstraint(name = "uk_config_publication_revision", columnNames = ["server_id", "block_key", "revision"])],
)
class ConfigPublication(
    @Column(name = "server_id", nullable = false)
    var serverId: Long = 0,
    @Column(name = "block_key", nullable = false, length = 130)
    var blockKey: String = "",
    @Column(nullable = false)
    var revision: Int = 0,
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(nullable = false, length = 16)
    var kind: ConfigPublicationKind = ConfigPublicationKind.PUBLISH,
    /** `null` for [ConfigPublicationKind.FILE]. */
    @Column(length = Length.LONG32)
    var snapshot: String? = null,
    @Column(length = 64)
    var checksum: String? = null,
    /** Test server and revision a [ConfigPublicationKind.PROMOTE] came from. */
    var sourceServerId: Long? = null,
    var sourceRevision: Int? = null,
    var rollbackOf: Int? = null,
    @Column(length = 500)
    var comment: String? = null,
    /** Id of the notice `config.changed` in `te_bridge_actions`. */
    var actionId: Int? = null,
    var createdAt: LocalDateTime = utcNow(),
    @Column(length = 128)
    var createdBy: String? = null,
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    var id: Long? = null,
)

interface ConfigPublicationRepository : JpaRepository<ConfigPublication, Long> {
    fun findTop20ByServerIdAndBlockKeyOrderByRevisionDesc(serverId: Long, blockKey: String): List<ConfigPublication>
    fun findFirstByServerIdAndBlockKeyOrderByRevisionDesc(serverId: Long, blockKey: String): ConfigPublication?
    fun findByServerIdAndBlockKeyAndRevision(serverId: Long, blockKey: String, revision: Int): ConfigPublication?
    fun deleteAllByServerId(serverId: Long)
}
