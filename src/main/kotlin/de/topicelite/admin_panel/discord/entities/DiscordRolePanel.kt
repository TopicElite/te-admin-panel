package de.topicelite.admin_panel.discord.entities

import de.topicelite.admin_panel.discord.enums.DiscordButtonStyle
import de.topicelite.admin_panel.discord.enums.DiscordRolePanelMode
import jakarta.persistence.CascadeType
import jakarta.persistence.CollectionTable
import jakarta.persistence.Column
import jakarta.persistence.ElementCollection
import jakarta.persistence.Embedded
import jakarta.persistence.Entity
import jakarta.persistence.FetchType
import jakarta.persistence.GeneratedValue
import jakarta.persistence.Id
import jakarta.persistence.JoinColumn
import jakarta.persistence.OneToMany
import jakarta.persistence.OrderBy
import jakarta.persistence.Table
import org.hibernate.annotations.Fetch
import org.hibernate.annotations.FetchMode
import org.hibernate.annotations.JdbcTypeCode
import org.hibernate.type.SqlTypes
import java.time.LocalDateTime
import jakarta.persistence.GenerationType

/**
 * Role panel ("self roles"): a Components V2 message with up to `DiscordRolePanelService.MAX_BUTTONS` buttons
 * (`te_cm_role-{buttonId}`).
 *
 * Only the publisher sets [messageChannelId]/[messageId] (`updateMessageRef`); `save()` keeps them. [buttons] is
 * the **only** list (bag) of the entity: a second EAGER list would throw `MultipleBagFetchException`. The
 * collections load with separate SELECTs so that buttons × required roles form no Cartesian product.
 */
@Entity
@Table(name = "discord_role_panel")
class DiscordRolePanel(
    /** Internal name, only visible in the panel. */
    @Column(length = 100)
    var name: String = "",

    var enabled: Boolean = true,

    var channelId: Long = 0L,

    var messageChannelId: Long = 0L,

    var messageId: Long = 0L,

    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(length = 32, nullable = false)
    var mode: DiscordRolePanelMode = DiscordRolePanelMode.TOGGLE,

    var sortOrder: Int = 0,

    @Embedded
    var design: DiscordMessageDesign = DiscordMessageDesign(),

    /** Who may click: at least one of these roles is required. Empty = everyone. */
    @ElementCollection(fetch = FetchType.EAGER)
    @Fetch(FetchMode.SELECT)
    @CollectionTable(name = "discord_role_panel_required_role", joinColumns = [JoinColumn(name = "discord_role_panel_id")])
    @Column(name = "role_id")
    var requiredRoleIds: MutableSet<Long> = mutableSetOf(),

    @OneToMany(mappedBy = "panel", cascade = [CascadeType.ALL], orphanRemoval = true, fetch = FetchType.EAGER)
    @Fetch(FetchMode.SELECT)
    @OrderBy("sortOrder ASC, id ASC")
    var buttons: MutableList<DiscordRolePanelButton> = mutableListOf(),

    // Dialog modes only (`mode.dialog`)

    /** Label of the single button that opens the selection dialog. */
    @Column(length = 80, nullable = false)
    var dialogButtonLabel: String = "Rollen anpassen",

    /** Unicode emoji or `<:name:id>` / `<a:name:id>`; empty = no emoji. */
    @Column(length = 100, nullable = false)
    var dialogButtonEmoji: String = "",

    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(length = 32, nullable = false)
    var dialogButtonStyle: DiscordButtonStyle = DiscordButtonStyle.PRIMARY,

    /** Dialog title (Discord: at most 45 characters). */
    @Column(length = 45, nullable = false)
    var dialogTitle: String = "Rollen anpassen",

    /** Hint below the field label (at most 100 characters); empty = default text. */
    @Column(length = 100, nullable = false)
    var dialogDescription: String = "",

    /** Second button "Show as buttons" for Discord apps that cannot render the dialog. */
    @Column(nullable = false)
    var dialogFallback: Boolean = true,

    var updatedAt: LocalDateTime? = null,

    @Column(length = 100)
    var updatedBy: String? = null,

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    var id: Long? = null,
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is DiscordRolePanel) return false
        if (id == null) return false
        return id == other.id
    }

    override fun hashCode(): Int = id?.hashCode() ?: 0
}
