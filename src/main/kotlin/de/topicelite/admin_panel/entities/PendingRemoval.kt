package de.topicelite.admin_panel.entities

import de.topicelite.admin_panel.time.utcNow
import de.topicelite.admin_panel.enums.PublishState
import de.topicelite.admin_panel.enums.RemovalScope
import jakarta.persistence.Entity
import jakarta.persistence.GeneratedValue
import jakarta.persistence.Id
import jakarta.persistence.Table
import org.hibernate.annotations.JdbcTypeCode
import org.hibernate.type.SqlTypes
import java.time.LocalDateTime
import jakarta.persistence.GenerationType

/**
 * Eine gelöschte Panel-Definition (Item/Shop/Crafting/Garage), deren Löschung noch nicht live ist.
 *
 * Eine Löschung entfernt die Zeile — danach gibt es nichts mehr, das auf TESTING stehen und
 * „Veröffentlichen" freischalten könnte. Dieser Platzhalter läuft deshalb denselben Workflow wie
 * eine Änderung: DRAFT (gelöscht) → TESTING (Dev neu generiert) → REVIEW (Deploy-Anfrage) →
 * nach dem Prod-Transfer entfernt. Zustände nur über `PendingRemovalService`.
 */
@Entity
@Table(name = "pending_removals")
data class PendingRemoval(
    @JdbcTypeCode(SqlTypes.VARCHAR)
    var scope: RemovalScope = RemovalScope.ITEM,
    /** Schlüssel des gelöschten Eintrags (Item-Name, Shop-Key, garageKey, …) — nur zur Anzeige. */
    var entryKey: String = "",
    @JdbcTypeCode(SqlTypes.VARCHAR)
    var publishState: PublishState = PublishState.DRAFT,
    var removedAt: LocalDateTime = utcNow(),
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    var id: Long? = null,
)
