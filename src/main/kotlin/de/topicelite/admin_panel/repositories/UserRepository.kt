package de.topicelite.admin_panel.repositories

import de.topicelite.admin_panel.entities.User
import de.topicelite.admin_panel.discord.enums.DiscordUserRoles
import org.springframework.data.domain.Page
import org.springframework.data.domain.Pageable
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Query
import java.util.Optional

interface UserRepository: JpaRepository<User, Long> {

    fun findByDiscordIdLong(discordIdLong: Long): Optional<User>

    fun findByDiscordIdLongIn(discordIdLongs: List<Long>): List<User>

    fun countByObservation(observation: Boolean): Long

    fun countByObservationAnalyse(observationAnalyse: Boolean): Long

    @Query("""
        SELECT DISTINCT u FROM User u
        LEFT JOIN FETCH u.userRoles
        WHERE u.discordIdLong = :discordIdLong
    """)
    fun findByDiscordIdLongWithRoles(discordIdLong: Long): Optional<User>

    @Query("""
        SELECT DISTINCT u FROM User u
        LEFT JOIN FETCH u.userRoles
    """)
    fun findAllWithRoles(): List<User>

    fun existsByDiscordIdLong(discordIdLong: Long): Boolean

    /** Typeahead über Name, Discord-Tag und Discord-ID (Wartungs-Bypass-Picker). */
    @Query(
        """
        SELECT u FROM User u
        WHERE LOWER(u.username) LIKE LOWER(CONCAT('%', :search, '%'))
           OR LOWER(u.discordTag) LIKE LOWER(CONCAT('%', :search, '%'))
           OR CAST(u.discordIdLong AS string) LIKE CONCAT('%', :search, '%')
        ORDER BY u.username ASC
        """
    )
    fun searchUsersByNameOrDiscord(search: String, pageable: Pageable): List<User>

    // Step 1: Paginated query to get user IDs only (no JOIN = real database pagination)
    // licenseUserIds: listOf(-1L) = kein Filter (Sentinel: -1 IN :licenseUserIds → immer true)
    //                 listOf(0L)  = Filter aktiv, aber keine Treffer → zeigt nichts
    //                 [id1, id2]  = Filter aktiv, nur diese IDs
    @Query(
        value = """
            SELECT u.id FROM User u
            LEFT JOIN u.fiveMUser f
            WHERE (:search IS NULL OR :search = '' OR
                   LOWER(u.username) LIKE LOWER(CONCAT('%', :search, '%')) OR
                   CAST(u.discordIdLong AS string) LIKE CONCAT('%', :search, '%') OR
                   LOWER(u.discordTag) LIKE LOWER(CONCAT('%', :search, '%'))
                   OR u.id IN :fivemUserIds)
            AND (u.id IN :licenseUserIds OR -1 IN :licenseUserIds)
            AND (:role IS NULL OR :role MEMBER OF u.userRoles)
            AND (:online IS NULL OR (:online = true AND f.activeId IS NOT NULL) OR (:online = false AND (f.activeId IS NULL OR f IS NULL)))
            AND (:observation IS NULL OR u.observation = :observation)
            AND (:observationAnalyse IS NULL OR u.observationAnalyse = :observationAnalyse)
        """,
        countQuery = """
            SELECT COUNT(u.id) FROM User u
            LEFT JOIN u.fiveMUser f
            WHERE (:search IS NULL OR :search = '' OR
                   LOWER(u.username) LIKE LOWER(CONCAT('%', :search, '%')) OR
                   CAST(u.discordIdLong AS string) LIKE CONCAT('%', :search, '%') OR
                   LOWER(u.discordTag) LIKE LOWER(CONCAT('%', :search, '%'))
                   OR u.id IN :fivemUserIds)
            AND (u.id IN :licenseUserIds OR -1 IN :licenseUserIds)
            AND (:role IS NULL OR :role MEMBER OF u.userRoles)
            AND (:online IS NULL OR (:online = true AND f.activeId IS NOT NULL) OR (:online = false AND (f.activeId IS NULL OR f IS NULL)))
            AND (:observation IS NULL OR u.observation = :observation)
            AND (:observationAnalyse IS NULL OR u.observationAnalyse = :observationAnalyse)
        """
    )
    fun findUserIdsPageable(
        search: String?,
        fivemUserIds: List<Long>,
        licenseUserIds: List<Long>,
        role: DiscordUserRoles?,
        online: Boolean?,
        observation: Boolean?,
        observationAnalyse: Boolean?,
        pageable: Pageable
    ): Page<Long>

    // Step 2: Fetch users with roles for specific IDs (FiveMUser wird separat geladen)
    @Query("""
        SELECT DISTINCT u FROM User u
        LEFT JOIN FETCH u.userRoles
        WHERE u.id IN :ids
    """)
    fun findByIdsWithRoles(ids: List<Long>): List<User>

}
