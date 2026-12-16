package de.topicelite.admin_panel.sso

import de.topicelite.admin_panel.time.utcNow
import de.topicelite.admin_panel.entities.User
import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.GeneratedValue
import jakarta.persistence.GenerationType
import jakarta.persistence.Id
import jakarta.persistence.JoinColumn
import jakarta.persistence.ManyToOne
import jakarta.persistence.Table
import org.springframework.data.jpa.repository.JpaRepository
import java.time.LocalDateTime

/**
 * An identity at a login provider ([provider] = `LoginProvider.registrationId`, [subject] = its stable ID)
 * linked to a panel user, and so to a Discord ID. Unique per provider and subject and per user and
 * provider: a Discord account cannot be taken over by a second identity of the same provider.
 */
@Entity
@Table(name = "user_login_identity")
class UserLoginIdentity(
    @ManyToOne(optional = false)
    @JoinColumn(name = "user_id", nullable = false)
    var user: User = User(),
    @Column(length = 32, nullable = false)
    var provider: String = "",
    @Column(length = 255, nullable = false)
    var subject: String = "",
    /** In the team group at the last login through the provider; counts only with `TeamSource.SSO_GROUP`. */
    @Column(nullable = false)
    var teamMember: Boolean = false,
    @Column(nullable = false)
    var linkedAt: LocalDateTime = utcNow(),
    var lastLoginAt: LocalDateTime? = null,
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    var id: Long? = null,
) {
    override fun equals(other: Any?): Boolean = other is UserLoginIdentity && id != null && other.id == id
    override fun hashCode(): Int = id?.hashCode() ?: 0
    override fun toString(): String = "UserLoginIdentity($provider)"
}

interface UserLoginIdentityRepository : JpaRepository<UserLoginIdentity, Long> {
    fun findByProviderAndSubject(provider: String, subject: String): UserLoginIdentity?
    fun findByUserIdAndProvider(userId: Long, provider: String): UserLoginIdentity?
    fun findAllByProviderOrderByLinkedAtDesc(provider: String): List<UserLoginIdentity>
    fun findAllByProviderInAndTeamMemberTrue(providers: Collection<String>): List<UserLoginIdentity>
    fun countByProvider(provider: String): Long
    fun deleteAllByProvider(provider: String)
}
