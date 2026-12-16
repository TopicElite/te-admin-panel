package de.topicelite.admin_panel.entities

import de.topicelite.admin_panel.discord.DiscordId
import de.topicelite.admin_panel.discord.discordId
import de.topicelite.admin_panel.enums.DesignAccent
import de.topicelite.admin_panel.enums.DesignCorners
import de.topicelite.admin_panel.enums.DesignDensity
import de.topicelite.admin_panel.enums.DesignTheme
import de.topicelite.admin_panel.services.login.PanelOwners
import jakarta.persistence.CascadeType
import jakarta.persistence.CollectionTable
import jakarta.persistence.Column
import jakarta.persistence.ElementCollection
import jakarta.persistence.Entity
import jakarta.persistence.FetchType
import jakarta.persistence.GeneratedValue
import jakarta.persistence.Id
import jakarta.persistence.JoinColumn
import jakarta.persistence.ManyToOne
import jakarta.persistence.OneToOne
import org.hibernate.annotations.JdbcTypeCode
import org.hibernate.type.SqlTypes
import java.time.LocalDate
import jakarta.persistence.GenerationType

@Entity
data class WebUser(
    @OneToOne
    var user: User = User(),
    var discordAvatarUrl: String = "",
    var webUserActive: Boolean = false,
    var blocked: Boolean = false,
    /**
     * Admin right granted in the panel (column `administrator`). Only owners change it
     * (`AdminGrantService`). Read [administrator] for "is this user an admin".
     */
    @Column(name = "administrator")
    var administratorGranted: Boolean = false,
    @Column(nullable = false)
    var icOnly: Boolean = false,
    /**
     * Discord role IDs of this user that count as team (`RoleBindingPurpose.TEAM`), synced from
     * Discord. Names, colours and order for display: `DiscordTeamRoles` (from the guild).
     */
    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "web_user_discord_roles", joinColumns = [JoinColumn(name = "web_user_id")])
    @Column(name = "discord_role_id", nullable = false)
    var discordRoles: MutableSet<Long> = mutableSetOf(),
    @OneToOne(cascade = [CascadeType.ALL])
    var permissions: WebUserPermissions = WebUserPermissions(),
    @OneToOne(cascade = [CascadeType.ALL])
    var icPermissions: IcPermissions? = null,
    @ManyToOne
    var icPermissionGroup: IcPermissionGroup? = null,
    @ManyToOne
    var toolPermissionGroup: ToolPermissionGroup? = null,
    var teamJoinDate: LocalDate? = null,
    // Design-Einstellungen (Selbstbedienung unter /profile/design). KEINE Rechte — nicht in
    // ToolPermissionGroup spiegeln. SQL-Default wie bei icOnly: ddl-auto=update legt die Spalte
    // sonst als NULL an und Hibernate liest NULL in das non-null-Feld → NPE bei Bestandszeilen.
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(length = 20, nullable = false)
    var designTheme: DesignTheme = DesignTheme.PURE_BLACK,
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(length = 20, nullable = false)
    var designCorners: DesignCorners = DesignCorners.SHARP,
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(length = 20, nullable = false)
    var designAccent: DesignAccent = DesignAccent.PANEL,
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(length = 20, nullable = false)
    var designDensity: DesignDensity = DesignDensity.COMFORTABLE,
    // Höchste bereits gesehene Changelog-id. Ist ein neuerer Eintrag da, feuert das
    // "Neue Änderungen"-Popup. Nur über WebUserRepository.updateLastSeenChangelog() setzen
    // (isoliertes UPDATE) — NIE save(webUser), sonst Cascade-Falle auf permissions.
    @Column(nullable = false)
    var lastSeenChangelogId: Long = 0,
    /**
     * Language of the panel chosen in the profile (`de`, `en`); `null` = the browser decides, then the
     * panel default (`i18n/PanelLocaleResolver`). Only through `WebUserRepository.updateLanguage()`.
     */
    @Column(length = 10)
    var language: String? = null,
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    var id: Long? = null
) {
    /** Owner from the property `panel.owners`, evaluated on every read and never stored. */
    val panelOwner: Boolean get() = PanelOwners.isOwner(DiscordId.orNull(user.discordIdLong))

    /**
     * Effective admin: owner ([panelOwner]) or [administratorGranted]. Not a column — Hibernate uses
     * field access and ignores this getter. Docs: `docs/owner-and-permissions.md`.
     */
    val administrator: Boolean get() = panelOwner || administratorGranted

    /**
     * Counts as active staff in the game (te_staff: `/rank`, IC ban/warn), with the same rule as the panel
     * login: team member ([webUserActive]) or admin; [blocked] stops everyone except owners. Not a column.
     */
    val activeStaff: Boolean get() = (webUserActive || administrator) && (!blocked || panelOwner)

    /**
     * Listed under Team → active (`/webusers`): [activeStaff] or an IC-only account that is not blocked.
     * Owners and admins without team role belong there too, like at the login. Not a column.
     */
    val inTeamList: Boolean get() = activeStaff || (icOnly && !blocked)

    /**
     * Effektive Tool-Rechte (eigene OR Tool-Gruppe, Administrator = alle) als neues, nicht verwaltetes Objekt.
     * `permissions` selbst bleibt unverändert — grantAll()/applyTo() am Entity speicherte Hibernate per
     * Dirty Checking bzw. Cascade dauerhaft nach web_user_permissions. Bewusst kein Getter (Jackson/Thymeleaf).
     * Behält `permissions.id`, damit ein verbotenes save() keine neue Zeile anlegt und den FK nicht umhängt.
     */
    fun effectivePermissions(): WebUserPermissions {
        val effective = WebUserPermissions(id = permissions.id)
        effective.copyFrom(permissions)
        if (administrator) effective.grantAll() else toolPermissionGroup?.applyTo(effective)
        return effective
    }

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is WebUser) return false
        if (id == null) return false
        return id == other.id
    }

    override fun hashCode(): Int {
        return id?.hashCode() ?: 0
    }
}