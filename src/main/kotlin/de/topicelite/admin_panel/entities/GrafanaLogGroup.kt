package de.topicelite.admin_panel.entities

import de.topicelite.admin_panel.time.utcNow
import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.FetchType
import jakarta.persistence.GeneratedValue
import jakarta.persistence.Id
import jakarta.persistence.JoinColumn
import jakarta.persistence.JoinTable
import jakarta.persistence.ManyToMany
import jakarta.persistence.Table
import java.time.LocalDateTime
import jakarta.persistence.GenerationType
import org.hibernate.Length

/**
 * Grafana-Gruppe: eine eigene Grafana-Organisation mit einer Loki-Datenquelle, die über
 * den Log-Filter des Panels läuft (`GrafanaLokiProxyFilter`). Die Filterwerte sind kommagetrennte Listen;
 * `jobs` leer heißt: der Filter lässt **nichts** durch. Tiefe: `docs/integrations.md` → "Log groups and the log filter".
 */
@Entity
@Table(name = "grafana_log_group")
class GrafanaLogGroup(
    @Column(length = 60, nullable = false)
    var name: String = "",
    /** Grafana-Organisation; nie die Main Org (`GrafanaConfig.mainOrgId`). */
    var orgId: Long? = null,
    @Column(length = 64)
    var datasourceUid: String? = null,
    /** SHA-256 (hex) des Schlüssels, den die Datenquelle als `X-Panel-Loki-Key` mitschickt. Klartext steht nur in Grafana. */
    @Column(length = 64)
    var tokenHash: String? = null,
    @Column(length = Length.LONG32)
    var jobs: String = "",
    @Column(length = Length.LONG32)
    var categories: String = "",
    @Column(length = Length.LONG32)
    var resources: String = "",
    @Column(length = Length.LONG32)
    var levels: String = "",
    /** UIDs der Dashboards aus der Main Org, die in die Gruppe kopiert werden. */
    @Column(length = Length.LONG32)
    var dashboardUids: String = "",
    /** Rolle, die der Abgleich vergibt (Viewer/Editor). */
    @Column(length = 16)
    var memberRole: String = "Viewer",
    @ManyToMany(fetch = FetchType.EAGER)
    @JoinTable(
        name = "grafana_log_group_tool_groups",
        joinColumns = [JoinColumn(name = "grafana_log_group_id")],
        inverseJoinColumns = [JoinColumn(name = "tool_permission_group_id")]
    )
    var toolGroups: MutableSet<ToolPermissionGroup> = mutableSetOf(),
    var createdAt: LocalDateTime = utcNow(),
    var updatedAt: LocalDateTime = utcNow(),
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    var id: Long? = null,
) {
    val jobList: List<String> get() = split(jobs)
    val categoryList: List<String> get() = split(categories)
    val resourceList: List<String> get() = split(resources)
    val levelList: List<String> get() = split(levels)
    val dashboardUidList: List<String> get() = split(dashboardUids)
    val toolGroupIds: List<Long> get() = toolGroups.mapNotNull { it.id }.sorted()

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is GrafanaLogGroup) return false
        if (id == null) return false
        return id == other.id
    }

    override fun hashCode(): Int = id?.hashCode() ?: 0

    override fun toString(): String = "GrafanaLogGroup(id=$id, name=$name, orgId=$orgId)"

    companion object {
        fun split(value: String): List<String> = value.split(',').map { it.trim() }.filter { it.isNotEmpty() }.distinct()
    }
}
