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
 * Persönlicher API-Token (`/api/v1/…`, `Authorization: Bearer tep_…`). Gespeichert wird **nur** der
 * SHA-256 des Tokens; der Klartext wird beim Erstellen genau einmal angezeigt. [displayPrefix] = die
 * ersten 12 Zeichen, damit Besitzer und Admins den Token wiedererkennen. Siehe `docs/api.md`.
 *
 * Nie löschen, nur widerrufen ([revokedAt]) — das Nutzungsprotokoll verweist über die ID darauf.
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
    /** Wer widerrufen hat; null = automatisch (Sperre des Besitzers). */
    @ManyToOne
    var revokedBy: User? = null,
    @Column(length = 200)
    var revokeReason: String? = null,
    /**
     * Erlaubte Quell-IPs bzw. Netze, kommagetrennt und normalisiert (`ApiTokenIpAllowList`). Pflicht für jeden Token;
     * null/leer = Token gilt nirgends (fail-closed). Der Besitzer kann sie jederzeit ändern (`ApiTokenService.update`).
     */
    @Column(length = 400)
    var allowedIps: String? = null,
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    var id: Long? = null,
)

/**
 * Eine Änderung an Scopes oder IP-Bindung eines bestehenden Tokens, alt → neu (`ApiTokenService.update`).
 * Anders als [ApiTokenUsage] ohne Aufbewahrungsfrist: Wer einem Token wann was gegeben hat, bleibt nachvollziehbar.
 * Scopes als kommagetrennte Keys (`deploy:create,…`), IPs normalisiert wie [ApiToken.allowedIps].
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
    /** IP, von der aus geändert wurde (Browser). */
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
 * Eine Zeile je Anfrage mit erkanntem Token, auch abgewiesene (401/403/429), dazu `TOKEN_CREATED`,
 * `TOKEN_EDITED` (Kurzfassung, voll in [ApiTokenChange]) und `TOKEN_REVOKED` als [method]. Kein Fremdschlüssel (Muster `ChangelogEntry.deployRequestId`).
 * Aufbewahrung 90 Tage (`ApiTokenService.cleanupUsage`).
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
    /** z. B. die ID der angelegten Deploy-Anfrage. */
    var targetId: Long? = null,
    @Column(length = 200)
    var detail: String? = null,
    @Column(name = "created_at")
    var createdAt: LocalDateTime = utcNow(),
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    var id: Long? = null,
)
