package de.topicelite.admin_panel.twitch.repositories

import de.topicelite.admin_panel.twitch.entities.TwitchStreamer
import de.topicelite.admin_panel.entities.User
import org.springframework.data.domain.Pageable
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Query
import java.util.Optional

interface TwitchStreamerRepository : JpaRepository<TwitchStreamer, Long> {

    fun findByLoginNameIgnoreCase(loginName: String): Optional<TwitchStreamer>

    fun findByTwitchUserId(twitchUserId: String): Optional<TwitchStreamer>

    fun findByEnabledTrue(): List<TwitchStreamer>

    fun findAllByOrderByLoginNameAsc(): List<TwitchStreamer>

    fun findByUser(user: User): List<TwitchStreamer>

    @Query("SELECT s FROM TwitchStreamer s LEFT JOIN FETCH s.user ORDER BY s.loginName ASC")
    fun findAllWithUser(): List<TwitchStreamer>

    /**
     * Fetches `user` eagerly: open-in-view is off, so rendering the Discord link would otherwise throw
     * a `LazyInitializationException`.
     */
    @Query("SELECT s FROM TwitchStreamer s LEFT JOIN FETCH s.user WHERE s.id = :id")
    fun findByIdWithUser(id: Long): Optional<TwitchStreamer>

    /**
     * User search for linking a streamer. Lives here rather than in `/api/users` because it is guarded
     * by `canManageTwitchStreamers`, not `canViewUser`.
     */
    @Query(
        """
        SELECT u FROM User u
        WHERE LOWER(u.username) LIKE LOWER(CONCAT('%', :search, '%'))
           OR LOWER(u.discordTag) LIKE LOWER(CONCAT('%', :search, '%'))
           OR CAST(u.discordIdLong AS string) LIKE CONCAT('%', :search, '%')
        ORDER BY u.username ASC
        """
    )
    fun searchUsers(search: String, pageable: Pageable): List<User>
}
