package de.topicelite.admin_panel.entities

import de.topicelite.admin_panel.time.utcNow
import de.topicelite.admin_panel.gameserver.GameServer
import jakarta.persistence.CollectionTable
import jakarta.persistence.Column
import jakarta.persistence.ElementCollection
import jakarta.persistence.Entity
import jakarta.persistence.FetchType
import jakarta.persistence.GeneratedValue
import jakarta.persistence.Id
import jakarta.persistence.JoinColumn
import jakarta.persistence.JoinTable
import jakarta.persistence.ManyToMany
import jakarta.persistence.ManyToOne
import jakarta.persistence.Table
import jakarta.persistence.UniqueConstraint
import java.time.LocalDateTime
import jakarta.persistence.GenerationType

/**
 * Eine `.cfg` im Datenordner eines FXServers, die das Panel bearbeiten darf (Bereich „Configs" auf
 * `/fivem/txadmin`). [path] ist relativ zum Datenordner: `server.cfg` oder `configs/<name>.cfg` —
 * andere Pfade legt `TxAdminConfigService` nie an.
 *
 * Zugriff (sehen = bearbeiten): Admins und `canManageTxAdminConfigs<Test|Live>` immer, sonst nur, wer in
 * einer der [groups] (Tool-Gruppe) ist oder eine der [discordRoleIds] trägt. Leer = nur die Ersteren.
 * Die Zeile entsteht automatisch, sobald das Panel die Datei auf der Platte findet.
 */
@Entity
@Table(uniqueConstraints = [UniqueConstraint(columnNames = ["server_id", "path"])])
data class TxAdminConfigFile(
    @ManyToOne(optional = false)
    var server: GameServer = GameServer(),
    @Column(length = 80)
    var path: String = "",
    @Column(length = 200)
    var description: String = "",
    // EAGER: eine Handvoll Zeilen; die Rechteprüfung läuft auch außerhalb einer Transaktion.
    @ManyToMany(fetch = FetchType.EAGER)
    @JoinTable(
        name = "tx_admin_config_file_groups",
        joinColumns = [JoinColumn(name = "config_file_id")],
        inverseJoinColumns = [JoinColumn(name = "tool_permission_group_id")]
    )
    var groups: MutableSet<ToolPermissionGroup> = mutableSetOf(),
    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "tx_admin_config_file_roles", joinColumns = [JoinColumn(name = "config_file_id")])
    @Column(name = "discord_role_id")
    var discordRoleIds: MutableSet<Long> = mutableSetOf(),
    @ManyToOne
    var createdBy: User? = null,
    var createdAt: LocalDateTime = utcNow(),
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    var id: Long? = null,
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is TxAdminConfigFile) return false
        if (id == null) return false
        return id == other.id
    }

    override fun hashCode(): Int = id?.hashCode() ?: 0

    override fun toString(): String = "TxAdminConfigFile(id=$id, server=$server, path=$path)"
}
