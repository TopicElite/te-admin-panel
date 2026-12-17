package de.topicelite.admin_panel.entities

import de.topicelite.admin_panel.time.utcNow
import de.topicelite.admin_panel.enums.ApiTokenScope
import jakarta.persistence.CollectionTable
import jakarta.persistence.Column
import jakarta.persistence.ElementCollection
import jakarta.persistence.Entity
import jakarta.persistence.EnumType
import jakarta.persistence.Enumerated
import jakarta.persistence.FetchType
import jakarta.persistence.GeneratedValue
import jakarta.persistence.Id
import jakarta.persistence.Index
import jakarta.persistence.JoinColumn
import jakarta.persistence.ManyToOne
import jakarta.persistence.Table
import org.hibernate.annotations.JdbcTypeCode
import org.hibernate.type.SqlTypes
import java.time.LocalDateTime
import jakarta.persistence.GenerationType

/**
 * Personal API token (`/api/v1/…`, `Authorization: Bearer tep_…`). Only the SHA-256 of the token is
 * stored; the plain text is shown exactly once on creation. [displayPrefix] = the first 12 characters so
 * owner and admins recognize the token. See `docs/api.md`.
 *
 * Never delete, only revoke ([revokedAt]): the usage log references it by ID.
 */
@Entity
@Table(name = "api_token", indexes = [Index(name = "idx_api_token_owner", columnList = "owner_id")])
class ApiToken(
    @ManyToOne(optional = false)
    var owner: WebUser = WebUser(),
    @Column(length = 60, nullable = false)
    var name: String = "",
    @Column(length = 64, nullable = false, unique = true)
    var tokenHash: String = "",
    @Column(length = 16, nullable = false)
    var displayPrefix: String = "",
    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "api_token_scope", joinColumns = [JoinColumn(name = "api_token_id")])
    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(name = "scope", length = 32)
    var scopes: MutableSet<ApiTokenScope> = mutableSetOf(),
    var createdAt: LocalDateTime = utcNow(),
    @Column(nullable = false)
    var expiresAt: LocalDateTime = utcNow(),
    var lastUsedAt: LocalDateTime? = null,
    @Column(length = 64)
    var lastUsedIp: String? = null,
    var revokedAt: LocalDateTime? = null,
    /** Who revoked it; null = automatic (owner blocked). */
    @ManyToOne
    var revokedBy: User? = null,
    @Column(length = 200)
    var revokeReason: String? = null,
    /**
     * Allowed source IPs or networks, comma-separated and normalized (`ApiTokenIpAllowList`). Required for
     * every token; null/empty = token valid nowhere (fail-closed). The owner can change them at any time
     * (`ApiTokenService.update`).
     */
    @Column(length = 400)
    var allowedIps: String? = null,
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    var id: Long? = null,
)

/**
 * A change to scopes or IP binding of an existing token, old → new (`ApiTokenService.update`). Unlike
 * [ApiTokenUsage] kept without retention limit, so who granted what to a token stays traceable.
 * Scopes as comma-separated keys (`deploy:create,…`), IPs normalized like [ApiToken.allowedIps].
 */
@Entity
@Table(name = "api_token_change", indexes = [Index(name = "idx_api_token_change_token", columnList = "token_id, changed_at")])
class ApiTokenChange(
    @Column(name = "token_id", nullable = false)
    var tokenId: Long = 0,
    @ManyToOne(optional = false)
    var changedBy: User = User(),
    @Column(name = "changed_at", nullable = false)
    var changedAt: LocalDateTime = utcNow(),
    /** IP the change was made from (browser). */
    @Column(length = 64)
    var ip: String? = null,
    @Column(length = 1000, nullable = false)
    var oldScopes: String = "",
    @Column(length = 1000, nullable = false)
    var newScopes: String = "",
    @Column(length = 400)
    var oldIps: String? = null,
    @Column(length = 400)
    var newIps: String? = null,
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    var id: Long? = null,
)

/**
 * One row per request with a recognized token, including rejected ones (401/403/429), plus `TOKEN_CREATED`,
 * `TOKEN_EDITED` (short form, full in [ApiTokenChange]) and `TOKEN_REVOKED` as [method]. No foreign key
 * (pattern of `ChangelogEntry.deployRequestId`). Retention 90 days (`ApiTokenService.cleanupUsage`).
 */
@Entity
@Table(name = "api_token_usage", indexes = [Index(name = "idx_api_token_usage_token", columnList = "token_id, created_at")])
class ApiTokenUsage(
    @Column(name = "token_id", nullable = false)
    var tokenId: Long = 0,
    @Column(length = 16, nullable = false)
    var method: String = "",
    @Column(length = 120, nullable = false)
    var path: String = "",
    var statusCode: Int = 0,
    @Column(length = 64)
    var ip: String? = null,
    @Column(length = 200)
    var userAgent: String? = null,
    /** E.g. the ID of the created deploy request. */
    var targetId: Long? = null,
    @Column(length = 200)
    var detail: String? = null,
    @Column(name = "created_at")
    var createdAt: LocalDateTime = utcNow(),
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    var id: Long? = null,
)
