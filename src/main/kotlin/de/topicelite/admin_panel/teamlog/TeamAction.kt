package de.topicelite.admin_panel.teamlog

import de.topicelite.admin_panel.time.utcNow
import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.GeneratedValue
import jakarta.persistence.GenerationType
import jakarta.persistence.Id
import jakarta.persistence.Table
import org.hibernate.Length
import org.springframework.data.domain.Pageable
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Modifying
import org.springframework.data.jpa.repository.Query
import org.springframework.data.repository.query.Param
import java.time.LocalDateTime

/**
 * One action of a team member in the game (admin menu, admin command, dev tools, job and world editor), as te_bridge
 * reports it through its event queue. Kept for the retention of [TeamActionSettings.RETENTION_DAYS], then deleted by
 * [TeamActionService.cleanup]. [serverId] and [webUserId] are plain ids with `SET NULL` foreign keys: a deleted server
 * or web user keeps its entries ([serverName], [actorDiscordId] still say who and where).
 */
@Entity
@Table(name = "team_action")
class TeamAction(
    /** Time in the game (UTC), not the arrival. */
    @Column(nullable = false)
    var occurredAt: LocalDateTime = utcNow(),
    @Column(nullable = false)
    var receivedAt: LocalDateTime = utcNow(),
    var serverId: Long? = null,
    @Column(length = 60)
    var serverName: String? = null,
    /** menu, command, devtools, jobs, world, bundle or the category another resource sets ([TeamActionReport.category]). */
    @Column(length = 32, nullable = false)
    var category: String = "",
    @Column(name = "event_name", length = 64, nullable = false)
    var event: String = "",
    @Column(name = "log_level", length = 8, nullable = false)
    var level: String = "info",
    @Column(name = "resource_name", length = 64)
    var resource: String? = null,
    var actorDiscordId: Long? = null,
    var actorServerId: Int? = null,
    @Column(length = 64)
    var actorCharacterId: String? = null,
    @Column(length = 128)
    var actorName: String? = null,
    /** Web user of [actorDiscordId] when there is one at arrival. */
    var webUserId: Long? = null,
    var targetDiscordId: Long? = null,
    var targetServerId: Int? = null,
    @Column(length = 64)
    var targetCharacterId: String? = null,
    @Column(length = 128)
    var targetName: String? = null,
    /** JSON object with the details of the resource, at most [TeamActions.MAX_DETAILS] characters. */
    @Column(name = "details", length = Length.LONG32)
    var details: String? = null,
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    var id: Long? = null,
) {
    override fun equals(other: Any?): Boolean = other is TeamAction && id != null && other.id == id
    override fun hashCode(): Int = id?.hashCode() ?: 0
    override fun toString(): String = "TeamAction($id, $category/$event)"
}

interface TeamActionRepository : JpaRepository<TeamAction, Long> {
    /** Actions a web user took, newest first (index `idx_team_action_web_user`). */
    fun findByWebUserIdOrderByOccurredAtDescIdDesc(webUserId: Long, page: Pageable): List<TeamAction>

    /** Actions by a Discord account, also from before it had a web user. */
    fun findByActorDiscordIdOrderByOccurredAtDescIdDesc(discordId: Long, page: Pageable): List<TeamAction>

    /** Actions a character took (team member playing that character). */
    fun findByActorCharacterIdOrderByOccurredAtDescIdDesc(characterId: String, page: Pageable): List<TeamAction>

    /** Actions on a character (the target). */
    fun findByTargetCharacterIdOrderByOccurredAtDescIdDesc(characterId: String, page: Pageable): List<TeamAction>

    /** Actions on a player by Discord account. */
    fun findByTargetDiscordIdOrderByOccurredAtDescIdDesc(discordId: Long, page: Pageable): List<TeamAction>

    @Modifying
    @Query("DELETE FROM TeamAction t WHERE t.occurredAt < :before")
    fun deleteOccurredBefore(@Param("before") before: LocalDateTime): Int
}
