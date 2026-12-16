package de.topicelite.admin_panel.entities

import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.GeneratedValue
import jakarta.persistence.Id
import jakarta.persistence.JoinColumn
import jakarta.persistence.ManyToOne
import jakarta.persistence.Table
import java.time.LocalDateTime
import jakarta.persistence.GenerationType
import org.hibernate.Length

/**
 * Singleton-Konfiguration des Wartungsmodus (eine Zeile, `findFirst()`).
 * Ist [active] true, kommen nur Spieler auf den Server, die über
 * ConfigMaintenanceBypassRole oder ConfigMaintenanceBypassUser freigeschaltet sind —
 * alle anderen bleiben im Deferral-Bildschirm in der Warteschlange stehen.
 */
@Entity
@Table(name = "config_maintenance")
class ConfigMaintenance(
    var active: Boolean = false,

    var title: String = "Server-Wartung",

    @Column(length = Length.LONG32)
    var message: String = "Der Server befindet sich aktuell in der Wartung.\nDu wirst automatisch verbunden, sobald wir wieder freigeben.",

    var activatedAt: LocalDateTime? = null,

    @ManyToOne
    @JoinColumn(name = "activated_by_id")
    var activatedBy: WebUser? = null,

    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    var id: Long? = null,
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is ConfigMaintenance) return false
        if (id == null) return false
        return id == other.id
    }

    override fun hashCode(): Int = id?.hashCode() ?: 0
}
