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

    // Ban-Evasion: Prüft ob bereits ein kopierter Ban von einem bestimmten Original-Ban existiert
    fun findByAffectedUserAndCopiedFromBan(affectedUser: User, copiedFromBan: UserBan): UserBan?

    // Ban-Evasion: Findet alle Kopien eines Original-Bans (für Cascade-Revoke)
    fun findByCopiedFromBan(copiedFromBan: UserBan): List<UserBan>

    // Ban evasion: does any copy point at this ban? (decides whether "revoke linked bans" is offered)
    fun existsByCopiedFromBan(copiedFromBan: UserBan): Boolean

    // Findet alle aktiven (nicht revoked) Bans eines Users
    fun findByAffectedUserAndRevokedFalse(affectedUser: User): List<UserBan>

    // Schnelle Prüfung ob User einen aktiven Ban hat
    fun existsByAffectedUserAndRevokedFalse(affectedUser: User): Boolean

    // Findet den ersten aktiven Ban eines Users
    fun findFirstByAffectedUserAndRevokedFalseOrderByTimeStampDesc(affectedUser: User): UserBan?

    // Prüft ob ein aktiver Security-Ban existiert
    fun existsByAffectedUserAndSecurityBanTrueAndRevokedFalse(affectedUser: User): Boolean

    fun existsByAntiCheatId(antiCheatId: String): Boolean

    fun findByAntiCheatId(antiCheatId: String): List<UserBan>

    /** Massen-Entbannung: alle Banns im Zeitfenster, Nutzer gleich mitgeladen (Klassifizierung + Anzeige). */
    @Query("""
        SELECT b FROM UserBan b
        LEFT JOIN FETCH b.affectedUser
        LEFT JOIN FETCH b.fromUser
        LEFT JOIN FETCH b.copiedFromBan
        WHERE b.timeStamp >= :from AND b.timeStamp < :to
        ORDER BY b.timeStamp
    """)
    fun findInWindow(@Param("from") from: LocalDateTime, @Param("to") to: LocalDateTime): List<UserBan>

    /** Aktive Banns der genannten Nutzer — für „hat zusätzlich einen Staff-Ban“. */
    @Query("SELECT b FROM UserBan b WHERE b.revoked = false AND b.affectedUser.id IN :userIds")
    fun findActiveByUserIds(@Param("userIds") userIds: Collection<Long>): List<UserBan>

    /** Wie viele Anti-Cheat-Banns hatte der Nutzer **vor** [before]? (Hinweis „früher schon N AC-Banns“) */
    @Query("""
        SELECT b.affectedUser.id, COUNT(b) FROM UserBan b
        WHERE b.affectedUser.id IN :userIds AND b.timeStamp < :before
          AND b.reason LIKE '%Durchgeführt vom AntiCheat%'
        GROUP BY b.affectedUser.id
    """)
    fun countEarlierAntiCheatBans(@Param("userIds") userIds: Collection<Long>, @Param("before") before: LocalDateTime): List<Array<Any>>
}
