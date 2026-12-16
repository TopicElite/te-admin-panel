package de.topicelite.admin_panel.entities

import de.topicelite.admin_panel.time.utcNow
import de.topicelite.admin_panel.enums.FiveMCharacterEventType
import de.topicelite.admin_panel.enums.FiveMUserEventType
import jakarta.persistence.Column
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
import org.hibernate.Length

@Entity
@Table(name = "fivem_user_events")
data class FiveMUserEvent(
    @ManyToOne
    @JoinColumn(name = "five_muser_id")
    var fiveMUser: FiveMUser = FiveMUser(),
    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    var eventType: FiveMUserEventType = FiveMUserEventType.JOIN,
    var timestamp: LocalDateTime = utcNow(),
    var playerId: String? = "",
    var playerName: String? = "",
    @Column(length = Length.LONG32)
    var leaveReason: String? = "",
    var leaveResource: String? = "",
    var leaveClientDropReason: String? = "",
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    var id: Long? = null
)
