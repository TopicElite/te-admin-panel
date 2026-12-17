package de.topicelite.admin_panel.entities

import de.topicelite.admin_panel.time.utcNow
import de.topicelite.admin_panel.enums.ChangelogEntryStatus
import de.topicelite.admin_panel.enums.ChangelogVisibility
import de.topicelite.admin_panel.enums.DeployCategory
import de.topicelite.admin_panel.enums.DeployChangeType
import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.GeneratedValue
import jakarta.persistence.Id
import jakarta.persistence.Index
import jakarta.persistence.Table
import org.hibernate.annotations.JdbcTypeCode
import org.hibernate.type.SqlTypes
import java.time.LocalDateTime
import jakarta.persistence.GenerationType
import org.hibernate.Length

/**
 * A changelog line, decoupled from the deploy request. A request has 0 to n lines, and a line may exist
 * without a request. The request ID is a plain number, not a foreign key: withdrawn requests are deleted and
 * the service removes their lines too.
 */
@Entity
@Table(indexes = [Index(columnList = "status"), Index(columnList = "deployRequestId")])
data class ChangelogEntry(
    @Column(length = Length.LONG32)
    var text: String = "",
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(length = 32)
    var category: DeployCategory = DeployCategory.SCRIPT,
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(length = 32)
    var changeType: DeployChangeType = DeployChangeType.NEW,
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(length = 16)
    var visibility: ChangelogVisibility = ChangelogVisibility.PUBLIC,
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(length = 16)
    var status: ChangelogEntryStatus = ChangelogEntryStatus.PENDING,
    @Column(length = 500)
    var ticketKeys: String = "",
    var deployRequestId: Long? = null,
    var changelogPostId: Long? = null,
    var createdAt: LocalDateTime = utcNow(),
    var createdBy: String? = null,
    var publishedAt: LocalDateTime? = null,
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    var id: Long? = null,
) {
    val tickets: List<String> get() = ticketKeys.split(',').map { it.trim() }.filter { it.isNotBlank() }
}
