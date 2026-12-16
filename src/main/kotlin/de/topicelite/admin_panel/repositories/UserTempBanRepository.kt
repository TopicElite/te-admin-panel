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

    // Ban-Evasion: Prüft ob bereits ein kopierter TempBan von einem bestimmten Original-Ban existiert
    fun findByAffectedUserAndCopiedFromBan(affectedUser: User, copiedFromBan: UserTempBan): UserTempBan?

    // Ban-Evasion: Findet alle Kopien eines Original-TempBans (für Cascade-Revoke)
    fun findByCopiedFromBan(copiedFromBan: UserTempBan): List<UserTempBan>

    // Ban evasion: does any copy point at this ban? (decides whether "revoke linked bans" is offered)
    fun existsByCopiedFromBan(copiedFromBan: UserTempBan): Boolean

    // Findet alle aktiven (nicht revoked und nicht abgelaufen) TempBans eines Users
    @Query("""
        SELECT t FROM UserTempBan t
        WHERE t.affectedUser = :affectedUser
        AND t.revoked = false
        AND t.endTimeStamp > :now
    """)
    fun findActiveTempBans(affectedUser: User, now: java.time.LocalDateTime): List<UserTempBan>

    // Schnelle Prüfung ob User einen aktiven TempBan hat
    @Query("""
        SELECT CASE WHEN COUNT(t) > 0 THEN true ELSE false END
        FROM UserTempBan t
        WHERE t.affectedUser = :affectedUser
        AND t.revoked = false
        AND t.endTimeStamp > :now
    """)
    fun existsActiveTempBan(affectedUser: User, now: java.time.LocalDateTime): Boolean

    // Findet den ersten aktiven TempBan eines Users (LIMIT 1 verhindert NonUniqueResultException bei Duplikaten)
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
