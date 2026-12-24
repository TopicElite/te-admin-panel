package de.topicelite.admin_panel.scriptmodules.creatorcodes

import de.topicelite.admin_panel.time.utcNow
import de.topicelite.admin_panel.entities.User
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

/**
 * One row per successful change of creator codes or rewards from the panel
 * (`/twitch/creator-codes`, streamer page). `action` is text rather than an enum column,
 * so no CHECK constraint is created. Same pattern as [CoinshopActionLog].
 */
@Entity
@Table(indexes = [Index(columnList = "createdAt")])
data class CreatorCodeActionLog(
    @Column(length = 64)
    var action: String = "",
    @Column(length = Length.LONG32)
    var target: String = "",
    @Column(length = Length.LONG32)
    var detail: String? = null,
    @ManyToOne
    var createdBy: User? = null,
    var createdAt: LocalDateTime = utcNow(),
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    var id: Long? = null,
) {
    /** Message key of the action's name; `null` for an unknown stored value (the page shows it as it is). */
    val actionKey: String?
        get() = CreatorCodeActionType.entries.firstOrNull { it.name == action }?.labelKey

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is CreatorCodeActionLog) return false
        if (id == null) return false
        return id == other.id
    }

    override fun hashCode(): Int = id?.hashCode() ?: 0

    override fun toString(): String = "CreatorCodeActionLog(id=$id, action=$action)"
}
