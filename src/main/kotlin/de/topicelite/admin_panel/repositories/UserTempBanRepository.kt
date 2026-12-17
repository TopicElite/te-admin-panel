package de.topicelite.admin_panel.repositories

import de.topicelite.admin_panel.entities.User
import de.topicelite.admin_panel.entities.UserTempBan
import org.springframework.data.domain.Page
import org.springframework.data.domain.Pageable
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Query

interface UserTempBanRepository: JpaRepository<UserTempBan, Long> {

    fun findByAffectedUserOrderByTimeStampDesc(affectedUser: User): MutableList<UserTempBan>

    fun findByFromUserOrderByTimeStampDesc(fromUser: User): MutableList<UserTempBan>

    fun findByTxAdminId(txAdminId: String): MutableList<UserTempBan>

    @Query("""
        SELECT t FROM UserTempBan t
        LEFT JOIN FETCH t.affectedUser
        LEFT JOIN FETCH t.fromUser
        ORDER BY t.timeStamp DESC
    """,
    countQuery = "SELECT COUNT(t) FROM UserTempBan t")
    fun findAllPaged(pageable: Pageable): Page<UserTempBan>

    // Ban evasion: is there already a copy of this original temp ban for the user?
    fun findByAffectedUserAndCopiedFromBan(affectedUser: User, copiedFromBan: UserTempBan): UserTempBan?

    // Ban evasion: all copies of an original temp ban (cascade revoke)
    fun findByCopiedFromBan(copiedFromBan: UserTempBan): List<UserTempBan>

    // Ban evasion: does any copy point at this ban? (decides whether "revoke linked bans" is offered)
    fun existsByCopiedFromBan(copiedFromBan: UserTempBan): Boolean

    @Query("""
        SELECT t FROM UserTempBan t
        WHERE t.affectedUser = :affectedUser
        AND t.revoked = false
        AND t.endTimeStamp > :now
    """)
    fun findActiveTempBans(affectedUser: User, now: java.time.LocalDateTime): List<UserTempBan>

    @Query("""
        SELECT CASE WHEN COUNT(t) > 0 THEN true ELSE false END
        FROM UserTempBan t
        WHERE t.affectedUser = :affectedUser
        AND t.revoked = false
        AND t.endTimeStamp > :now
    """)
    fun existsActiveTempBan(affectedUser: User, now: java.time.LocalDateTime): Boolean

    // LIMIT 1 avoids NonUniqueResultException on duplicates
    @Query("""
        SELECT t FROM UserTempBan t
        WHERE t.affectedUser = :affectedUser
        AND t.revoked = false
        AND t.endTimeStamp > :now
        ORDER BY t.endTimeStamp DESC
        LIMIT 1
    """)
    fun findFirstActiveTempBan(affectedUser: User, now: java.time.LocalDateTime): UserTempBan?
}
