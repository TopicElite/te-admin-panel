package de.topicelite.admin_panel.entities

import de.topicelite.admin_panel.time.utcNow
import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.GeneratedValue
import jakarta.persistence.Id
import jakarta.persistence.ManyToOne
import java.time.LocalDateTime
import jakarta.persistence.GenerationType
import org.hibernate.Length

@Entity
data class SupportWeeklyRecord(
    @ManyToOne var webUser: WebUser = WebUser(),
    var weekStart: LocalDateTime = utcNow(),
    var weekEnd: LocalDateTime = utcNow(),
    var playTimeStart: Long = 0,
    var playTimeEnd: Long = 0,
    var lastGameServerConnection: LocalDateTime? = null,
    @Column(length = Length.LONG32)
    var remark: String = "",
    var voiceSupportCount: Int = 0,
    var ticketMessageCount: Int = 0,
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY) var id: Long? = null
)
