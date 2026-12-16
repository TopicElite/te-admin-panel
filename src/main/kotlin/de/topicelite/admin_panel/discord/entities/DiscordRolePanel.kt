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
 * Rollenvergabe-Panel („Self-Roles"): eine Components-V2-Nachricht mit bis zu
 * `DiscordRolePanelService.MAX_BUTTONS` Buttons (`te_cm_role-{buttonId}`).
 *
 * [messageChannelId]/[messageId] setzt nur der Publisher (`updateMessageRef`); `save()` behält sie.
 * [buttons] ist die **einzige** Liste (Bag) der Entity — eine zweite EAGER-Liste würde eine
 * `MultipleBagFetchException` auslösen. Die Collections werden per eigenem SELECT geladen,
 * damit Buttons × Pflichtrollen kein kartesisches Produkt ergeben.
 */
@Entity
@Table(name = "discord_role_panel")
class DiscordRolePanel(
    /** Interner Name — nur im Panel sichtbar. */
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

    /** Wer klicken darf: mindestens eine dieser Rollen nötig. Leer = alle. */
    @ElementCollection(fetch = FetchType.EAGER)
    @Fetch(FetchMode.SELECT)
    @CollectionTable(name = "discord_role_panel_required_role", joinColumns = [JoinColumn(name = "discord_role_panel_id")])
    @Column(name = "role_id")
    var requiredRoleIds: MutableSet<Long> = mutableSetOf(),

    @OneToMany(mappedBy = "panel", cascade = [CascadeType.ALL], orphanRemoval = true, fetch = FetchType.EAGER)
    @Fetch(FetchMode.SELECT)
    @OrderBy("sortOrder ASC, id ASC")
    var buttons: MutableList<DiscordRolePanelButton> = mutableListOf(),

    // Nur für die Dialog-Modi (`mode.dialog`)

    /** Beschriftung des einen Buttons, der das Auswahl-Fenster öffnet. */
    @Column(length = 80, nullable = false)
    var dialogButtonLabel: String = "Rollen anpassen",

    /** Unicode-Emoji oder `<:name:id>` / `<a:name:id>`; leer = ohne Emoji. */
    @Column(length = 100, nullable = false)
    var dialogButtonEmoji: String = "",

    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(length = 32, nullable = false)
    var dialogButtonStyle: DiscordButtonStyle = DiscordButtonStyle.PRIMARY,

    /** Titel des Fensters (Discord: höchstens 45 Zeichen). */
    @Column(length = 45, nullable = false)
    var dialogTitle: String = "Rollen anpassen",

    /** Hinweis unter der Feldbeschriftung (höchstens 100 Zeichen); leer = Standardtext. */
    @Column(length = 100, nullable = false)
    var dialogDescription: String = "",

    /** Zweiter Button „Als Buttons anzeigen“ für Discord-Apps, die das Fenster nicht darstellen. */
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
