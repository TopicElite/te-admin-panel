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
 * Ein Button eines [DiscordRolePanel]. Die Custom-ID enthält die **Zeilen-ID** dieses Buttons
 * (`te_cm_role-{id}`), nicht die Rolle — Änderungen greifen so ohne Neu-Senden, und ein gelöschter
 * Button antwortet „nicht mehr aktiv".
 *
 * [panel] ist LAZY und `open-in-view` ist aus: außerhalb einer Transaktion nur über
 * `DiscordRolePanelButtonRepository.findWithPanel` laden.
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

    /** Unicode-Emoji oder `<:name:id>` / `<a:name:id>`; leer = ohne Emoji. */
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
