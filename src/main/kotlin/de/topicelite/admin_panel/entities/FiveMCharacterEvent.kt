package de.topicelite.admin_panel.entities

import de.topicelite.admin_panel.time.utcNow
import de.topicelite.admin_panel.enums.FiveMCharacterEventType
import jakarta.persistence.Entity
import jakarta.persistence.EnumType
import jakarta.persistence.Enumerated
import jakarta.persistence.GeneratedValue
import jakarta.persistence.Id
import jakarta.persistence.JoinColumn
import jakarta.persistence.ManyToOne
import jakarta.persistence.Table
import org.hibernate.annotations.JdbcTypeCode
import org.hibernate.type.SqlTypes
import java.time.LocalDateTime
import jakarta.persistence.GenerationType

@Entity
@Table(name = "fivem_character_events")
data class FiveMCharacterEvent(
    @ManyToOne
    @JoinColumn(name = "five_muser_id")
    var fiveMUser: FiveMUser = FiveMUser(),
    var charId: Int = 0,
    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    var eventType: FiveMCharacterEventType = FiveMCharacterEventType.JOIN,
    var timestamp: LocalDateTime = utcNow(),
    var playerName: String? = "",
    var playerId: String? = "",
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    var id: Long? = null
)
