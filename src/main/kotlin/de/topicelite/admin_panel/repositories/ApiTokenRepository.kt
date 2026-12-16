package de.topicelite.admin_panel.repositories

import de.topicelite.admin_panel.entities.ApiToken
import de.topicelite.admin_panel.entities.ApiTokenChange
import de.topicelite.admin_panel.entities.ApiTokenUsage
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Modifying
import org.springframework.data.jpa.repository.Query
import org.springframework.data.repository.query.Param
import java.time.LocalDateTime

interface ApiTokenRepository : JpaRepository<ApiToken, Long> {
    fun findByTokenHash(tokenHash: String): ApiToken?

    fun findByOwner_IdOrderByCreatedAtDesc(ownerId: Long): List<ApiToken>

    fun findAllByOrderByCreatedAtDesc(): List<ApiToken>

    @Query("SELECT COUNT(t) FROM ApiToken t WHERE t.owner.id = :ownerId AND t.revokedAt IS NULL AND t.expiresAt > :now")
    fun countActive(@Param("ownerId") ownerId: Long, @Param("now") now: LocalDateTime): Long

    /** IDs der noch nicht widerrufenen Tokens — für das Protokoll vor [revokeAllForOwner]. */
    @Query("SELECT t.id FROM ApiToken t WHERE t.owner.id = :ownerId AND t.revokedAt IS NULL")
    fun findUnrevokedIds(@Param("ownerId") ownerId: Long): List<Long>

    @Modifying
    @Query("UPDATE ApiToken t SET t.revokedAt = :now, t.revokeReason = :reason WHERE t.owner.id = :ownerId AND t.revokedAt IS NULL")
    fun revokeAllForOwner(@Param("ownerId") ownerId: Long, @Param("reason") reason: String, @Param("now") now: LocalDateTime): Int

    /** Isoliertes UPDATE: das geladene Entity bleibt unberührt (kein Dirty Checking auf owner/scopes). */
    @Modifying
    @Query("UPDATE ApiToken t SET t.lastUsedAt = :at, t.lastUsedIp = :ip WHERE t.id = :id")
    fun touch(@Param("id") id: Long, @Param("at") at: LocalDateTime, @Param("ip") ip: String?): Int
}

interface ApiTokenChangeRepository : JpaRepository<ApiTokenChange, Long> {
    fun findTop50ByTokenIdOrderByChangedAtDesc(tokenId: Long): List<ApiTokenChange>
}

interface ApiTokenUsageRepository : JpaRepository<ApiTokenUsage, Long> {
    fun findTop50ByTokenIdOrderByCreatedAtDesc(tokenId: Long): List<ApiTokenUsage>

    @Modifying
    @Query("DELETE FROM ApiTokenUsage u WHERE u.createdAt < :before")
    fun deleteOlderThan(@Param("before") before: LocalDateTime): Int
}
