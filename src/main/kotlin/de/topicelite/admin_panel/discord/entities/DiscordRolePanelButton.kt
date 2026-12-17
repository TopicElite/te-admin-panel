package de.topicelite.admin_panel.discord.entities

import de.topicelite.admin_panel.discord.enums.DiscordButtonStyle
import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.FetchType
import jakarta.persistence.GeneratedValue
import jakarta.persistence.Id
import jakarta.persistence.JoinColumn
import jakarta.persistence.ManyToOne
import jakarta.persistence.Table
import org.hibernate.annotations.JdbcTypeCode
import org.hibernate.type.SqlTypes
import jakarta.persistence.GenerationType

/**
 * A button of a [DiscordRolePanel]. The custom id holds this button's **row id** (`te_cm_role-{id}`), not the role,
 * so changes apply without resending and a deleted button answers "no longer active".
 *
 * [panel] is LAZY and `open-in-view` is off: outside a transaction load it only through
 * `DiscordRolePanelButtonRepository.findWithPanel`.
 */
@Entity
@Table(name = "discord_role_panel_button")
class DiscordRolePanelButton(
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "panel_id", nullable = false)
    var panel: DiscordRolePanel,

    var roleId: Long = 0L,

    @Column(length = 80)
    var label: String = "",

    /** Unicode emoji or `<:name:id>` / `<a:name:id>`; empty = no emoji. */
    @Column(length = 100)
    var emoji: String = "",

    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(length = 32, nullable = false)
    var style: DiscordButtonStyle = DiscordButtonStyle.SECONDARY,

    var sortOrder: Int = 0,

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    var id: Long? = null,
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is DiscordRolePanelButton) return false
        if (id == null) return false
        return id == other.id
    }

    override fun hashCode(): Int = id?.hashCode() ?: 0
}
