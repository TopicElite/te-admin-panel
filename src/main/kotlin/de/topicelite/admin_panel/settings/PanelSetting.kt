package de.topicelite.admin_panel.settings

import de.topicelite.admin_panel.time.utcNow
import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.GeneratedValue
import jakarta.persistence.GenerationType
import jakarta.persistence.Id
import jakarta.persistence.Index
import jakarta.persistence.Table
import org.hibernate.Length
import org.hibernate.annotations.JdbcTypeCode
import org.hibernate.type.SqlTypes
import org.springframework.data.domain.Pageable
import org.springframework.data.jpa.repository.JpaRepository
import java.time.LocalDateTime

/**
 * Stored value of one [SettingKey]. A missing row means "default". [value] holds the plain text
 * of normal settings and the [SecretCipher] output of secret ones.
 */
@Entity
@Table(name = "panel_setting")
class PanelSetting(
    @Id
    @Column(name = "setting_key", length = 128)
    var key: String = "",
    @Column(name = "setting_value", length = Length.LONG32)
    var value: String? = null,
    @Column(nullable = false)
    var secret: Boolean = false,
    var updatedAt: LocalDateTime = utcNow(),
    var updatedBy: String? = null,
) {
    /** Never prints the value: secrets must not reach a log line. */
    override fun toString(): String = "PanelSetting($key)"

    override fun equals(other: Any?): Boolean = other is PanelSetting && other.key == key
    override fun hashCode(): Int = key.hashCode()
}

interface PanelSettingRepository : JpaRepository<PanelSetting, String>

/**
 * What an audit entry is about: a setting, a module switch, the admin right of a user
 * (subject `administrator:<discordId>`), the first-run setup or a recovery (subject `setup`/`recovery`),
 * a server (subject `<server key>` or `<server key>:<field>`), or the mappings of an integration
 * (subject `<integration>:<mapping>`), a Discord template (subject `<DiscordMessageKind>`), or a login provider
 * (subject `provider:<registration id>[:<field>]`) and a linked login identity (subject `identity:<registration id>:<discordId>`),
 * or rights: tool, IC and FiveM groups and the rights of a member (subjects in `RightsAuditTrail`), or the ticket
 * configuration (subjects in `TicketConfigAuditTrail`), or a change to a character in the game database whose player
 * has no panel user for the note (subject `character:<key>`, `GameDataAuditTrail`).
 */
enum class AuditKind { SETTING, MODULE, ADMIN, SETUP, RECOVERY, DISCORD, SERVER, INTEGRATION, DISCORD_TEMPLATE, LOGIN, RIGHTS, TICKETS, TEAM, GAME_DATA }

/**
 * Read-only audit log of settings, module switches, servers, admin grants, rights, setup and recovery (security
 * measure S13). Secrets are logged as a "changed" marker only, never with a value.
 */
@Entity
@Table(name = "panel_audit_log", indexes = [Index(columnList = "changedAt")])
class PanelAuditEntry(
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(nullable = false, length = 32)
    var kind: AuditKind = AuditKind.SETTING,
    /** Setting key or module key. */
    @Column(nullable = false, length = 128)
    var subject: String = "",
    @Column(length = Length.LONG32)
    var oldValue: String? = null,
    @Column(length = Length.LONG32)
    var newValue: String? = null,
    var changedAt: LocalDateTime = utcNow(),
    var changedBy: String? = null,
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    var id: Long? = null,
) {
    override fun equals(other: Any?): Boolean = other is PanelAuditEntry && id != null && other.id == id
    override fun hashCode(): Int = id?.hashCode() ?: 0
}

interface PanelAuditEntryRepository : JpaRepository<PanelAuditEntry, Long> {
    fun findAllByOrderByChangedAtDescIdDesc(pageable: Pageable): List<PanelAuditEntry>
    fun findAllByKindOrderByChangedAtDescIdDesc(kind: AuditKind, pageable: Pageable): List<PanelAuditEntry>
    fun findAllBySubjectOrderByIdAsc(subject: String): List<PanelAuditEntry>
}
