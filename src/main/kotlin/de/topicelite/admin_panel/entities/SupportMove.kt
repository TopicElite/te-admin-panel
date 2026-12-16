package de.topicelite.admin_panel.entities

import de.topicelite.admin_panel.time.utcNow
import de.topicelite.admin_panel.enums.SupportMoveType
import jakarta.persistence.Entity
import jakarta.persistence.EnumType
import jakarta.persistence.Enumerated
import jakarta.persistence.GeneratedValue
import jakarta.persistence.Id
import jakarta.persistence.ManyToOne
import org.hibernate.annotations.JdbcTypeCode
import org.hibernate.type.SqlTypes
import java.time.LocalDateTime
import jakarta.persistence.GenerationType

@Entity
data class SupportMove(
    @ManyToOne var webUser: WebUser = WebUser(),
    var timestamp: LocalDateTime = utcNow(),
    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    var moveType: SupportMoveType = SupportMoveType.TAKEN_FROM_WAITING,
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY) var id: Long? = null
)
