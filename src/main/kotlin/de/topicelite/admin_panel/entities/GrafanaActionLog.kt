package de.topicelite.admin_panel.entities

import de.topicelite.admin_panel.time.utcNow
import de.topicelite.admin_panel.enums.GrafanaActionType
import de.topicelite.admin_panel.i18n.UiMessage
import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.GeneratedValue
import jakarta.persistence.Id
import jakarta.persistence.Index
import jakarta.persistence.ManyToOne
import jakarta.persistence.Table
import java.time.LocalDateTime
import jakarta.persistence.GenerationType
import org.hibernate.Length

@Entity
@Table(indexes = [Index(columnList = "discordIdLong, createdAt"), Index(columnList = "logGroupId, createdAt")])
data class GrafanaActionLog(
    var discordIdLong: Long = 0L,
    @Column(length = 64)
    var action: String = "",
    @Column(length = Length.LONG32)
    var detail: String? = null,
    var success: Boolean = true,
    @ManyToOne
    var createdBy: User? = null,
    var createdAt: LocalDateTime = utcNow(),
    /** Gesetzt bei Aktionen einer Grafana-Gruppe (`GrafanaLogGroup`); `discordIdLong` ist dann 0 oder das betroffene Mitglied. */
    var logGroupId: Long? = null,
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    var id: Long? = null,
) {
    /** Name of [action] for the page (`${@panelMessages.get(l.actionLabel)}`); unknown values show as stored. */
    val actionLabel: UiMessage
        get() = GrafanaActionType.entries.firstOrNull { it.name == action }?.let { UiMessage(it.labelKey, fallback = action) }
            ?: UiMessage("team.grafana.action.unknown", action, fallback = action)

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is GrafanaActionLog) return false
        if (id == null) return false
        return id == other.id
    }

    override fun hashCode(): Int = id?.hashCode() ?: 0

    override fun toString(): String = "GrafanaActionLog(id=$id, action=$action)"
}
