package de.topicelite.admin_panel.entities

import de.topicelite.admin_panel.time.utcNow
import de.topicelite.admin_panel.enums.ChangelogVisibility
import de.topicelite.admin_panel.enums.DeployCategory
import de.topicelite.admin_panel.enums.DeployChangeType
import de.topicelite.admin_panel.enums.DeployRequestStatus
import de.topicelite.admin_panel.enums.DeployTransferMode
import de.topicelite.admin_panel.gameserver.GameServer
import jakarta.persistence.CollectionTable
import jakarta.persistence.Column
import jakarta.persistence.ElementCollection
import jakarta.persistence.Entity
import jakarta.persistence.FetchType
import jakarta.persistence.GeneratedValue
import jakarta.persistence.Id
import jakarta.persistence.JoinColumn
import jakarta.persistence.ManyToOne
import org.hibernate.annotations.Fetch
import org.hibernate.annotations.FetchMode
import org.hibernate.annotations.JdbcTypeCode
import org.hibernate.type.SqlTypes
import java.time.LocalDateTime
import jakarta.persistence.GenerationType
import org.hibernate.Length

@Entity
data class DeployRequest(
    @ManyToOne
    var createdBy: WebUser = WebUser(),
    @Column(length = Length.LONG32)
    var filePaths: String = "",
    @Column(length = Length.LONG32)
    var changelogMessage: String = "",
    @Column(length = Length.LONG32)
    var devNote: String? = null,
    @JdbcTypeCode(SqlTypes.VARCHAR)
    var category: DeployCategory = DeployCategory.SCRIPT,
    @JdbcTypeCode(SqlTypes.VARCHAR)
    var changeType: DeployChangeType = DeployChangeType.NEW,
    @JdbcTypeCode(SqlTypes.VARCHAR)
    var status: DeployRequestStatus = DeployRequestStatus.PENDING,
    var createdAt: LocalDateTime = utcNow(),
    var deployedAt: LocalDateTime? = null,
    @ManyToOne
    var deployedBy: WebUser? = null,
    var discordMessageId: Long? = null,
    var createdViaBrowser: Boolean = false,
    @JdbcTypeCode(SqlTypes.VARCHAR)
    var transferMode: DeployTransferMode = DeployTransferMode.COPY,
    var transferStartedAt: LocalDateTime? = null,
    var transferCompletedAt: LocalDateTime? = null,
    @Column(length = Length.LONG32)
    var transferLog: String? = null,
    var lastBackupDir: String? = null,
    var rolledBackAt: LocalDateTime? = null,
    @ManyToOne
    var rolledBackBy: WebUser? = null,
    @Column(length = Length.LONG32)
    var rollbackLog: String? = null,
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(length = 16, nullable = false)
    var changelogVisibility: ChangelogVisibility = ChangelogVisibility.PUBLIC,
    @ElementCollection(fetch = FetchType.EAGER)
    @Fetch(FetchMode.SUBSELECT)
    @CollectionTable(name = "deploy_request_plane_ticket", joinColumns = [JoinColumn(name = "deploy_request_id")])
    @Column(name = "ticket_key", length = 40)
    var planeTickets: MutableSet<String> = mutableSetOf(),
    var liveAt: LocalDateTime? = null,
    /** `null` for "delete only" and once the server was deleted; [sourceServerName] stays. */
    @ManyToOne
    var sourceServer: GameServer? = null,
    @Column(length = 60)
    var sourceServerName: String? = null,
    /** `null` once the server was deleted; [targetServerName] stays. */
    @ManyToOne
    var targetServer: GameServer? = null,
    @Column(length = 60)
    var targetServerName: String? = null,
    /** `GameServerFiles.location` of the target when [lastBackupDir] was taken. */
    @Column(length = 600)
    var lastBackupLocation: String? = null,
    /** Über welchen persönlichen API-Token angelegt (`ApiToken.id`, kein FK); null = im Browser. */
    var createdViaTokenId: Long? = null,
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    var id: Long? = null
)
