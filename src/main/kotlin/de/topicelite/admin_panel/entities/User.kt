package de.topicelite.admin_panel.entities

import de.topicelite.admin_panel.discord.enums.DiscordUserRoles
import jakarta.persistence.CascadeType
import jakarta.persistence.Column
import jakarta.persistence.ElementCollection
import jakarta.persistence.Entity
import jakarta.persistence.FetchType
import jakarta.persistence.GeneratedValue
import jakarta.persistence.Id
import jakarta.persistence.OneToOne
import jakarta.persistence.Table
import java.time.LocalDateTime
import jakarta.persistence.GenerationType

@Entity
@Table(name = "users")
data class User(
    var username: String = "",
    @Column(unique = true)
    var discordIdLong: Long = 0L,
    var discordTag: String = "",
    var observation: Boolean = false,
    var observationAnalyse: Boolean = false,
    @ElementCollection(fetch = FetchType.LAZY)
    var userRoles: MutableSet<DiscordUserRoles> = mutableSetOf(),
    @ElementCollection(fetch = FetchType.LAZY)
    var discordLeaveDate: MutableSet<LocalDateTime> = mutableSetOf(),
    @ElementCollection(fetch = FetchType.LAZY)
    var discordJoinDate: MutableSet<LocalDateTime> = mutableSetOf(),
    var discordCreatedAt: LocalDateTime? = null,
    @OneToOne(mappedBy = "user", cascade = [CascadeType.ALL], fetch = FetchType.LAZY)
    var fiveMUser: FiveMUser? = null,
    @OneToOne(mappedBy = "user", cascade = [CascadeType.ALL], fetch = FetchType.LAZY)
    var webUser: WebUser? = null,
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    var id: Long? = null,
    /** Discord bot or system account. Never created by the member sync; older rows only carry the mark. */
    var bot: Boolean = false,
) {
    fun getLastJoinDate(): LocalDateTime? = discordJoinDate.maxOrNull()
    fun getLastLeaveDate(): LocalDateTime? = discordLeaveDate.maxOrNull()

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is User) return false
        if (id == null) return false
        return id == other.id
    }

    override fun hashCode(): Int {
        return id?.hashCode() ?: 0
    }
}
