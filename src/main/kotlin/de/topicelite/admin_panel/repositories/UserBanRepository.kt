package de.topicelite.admin_panel.repositories

import de.topicelite.admin_panel.entities.User
import de.topicelite.admin_panel.entities.UserBan
import org.springframework.data.domain.Page
import org.springframework.data.domain.Pageable
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Query
import org.springframework.data.repository.query.Param
import java.time.LocalDateTime

interface UserBanRepository: JpaRepository<UserBan, Long> {

    fun findByAffectedUserOrderByTimeStampDesc(affectedUser: User): MutableList<UserBan>

    fun findByFromUserOrderByTimeStampDesc(fromUser: User): MutableList<UserBan>

    fun findByTxAdminId(txAdminId: String): MutableList<UserBan>

    @Query("""
        SELECT b FROM UserBan b
        LEFT JOIN FETCH b.affectedUser
        LEFT JOIN FETCH b.fromUser
        ORDER BY b.timeStamp DESC
    """,
    countQuery = "SELECT COUNT(b) FROM UserBan b")
    fun findAllPaged(pageable: Pageable): Page<UserBan>

    // Ban evasion: is there already a copy of this original ban for the user?
    fun findByAffectedUserAndCopiedFromBan(affectedUser: User, copiedFromBan: UserBan): UserBan?

    // Ban evasion: all copies of an original ban (cascade revoke)
    fun findByCopiedFromBan(copiedFromBan: UserBan): List<UserBan>

    // Ban evasion: does any copy point at this ban? (decides whether "revoke linked bans" is offered)
    fun existsByCopiedFromBan(copiedFromBan: UserBan): Boolean

    fun findByAffectedUserAndRevokedFalse(affectedUser: User): List<UserBan>

    fun existsByAffectedUserAndRevokedFalse(affectedUser: User): Boolean

    fun findFirstByAffectedUserAndRevokedFalseOrderByTimeStampDesc(affectedUser: User): UserBan?

    fun existsByAffectedUserAndSecurityBanTrueAndRevokedFalse(affectedUser: User): Boolean

    fun existsByAntiCheatId(antiCheatId: String): Boolean

    fun findByAntiCheatId(antiCheatId: String): List<UserBan>

    /** Mass unban: all bans in the time window, users loaded along (classification + display). */
    @Query("""
        SELECT b FROM UserBan b
        LEFT JOIN FETCH b.affectedUser
        LEFT JOIN FETCH b.fromUser
        LEFT JOIN FETCH b.copiedFromBan
        WHERE b.timeStamp >= :from AND b.timeStamp < :to
        ORDER BY b.timeStamp
    """)
    fun findInWindow(@Param("from") from: LocalDateTime, @Param("to") to: LocalDateTime): List<UserBan>

    /** Active bans of the given users, for "also has a staff ban". */
    @Query("SELECT b FROM UserBan b WHERE b.revoked = false AND b.affectedUser.id IN :userIds")
    fun findActiveByUserIds(@Param("userIds") userIds: Collection<Long>): List<UserBan>

    /** How many anti-cheat bans did the user have **before** [before]? (hint "N earlier AC bans") */
    @Query("""
        SELECT b.affectedUser.id, COUNT(b) FROM UserBan b
        WHERE b.affectedUser.id IN :userIds AND b.timeStamp < :before
          AND b.reason LIKE '%Durchgeführt vom AntiCheat%'
        GROUP BY b.affectedUser.id
    """)
    fun countEarlierAntiCheatBans(@Param("userIds") userIds: Collection<Long>, @Param("before") before: LocalDateTime): List<Array<Any>>
}
