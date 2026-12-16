package de.topicelite.admin_panel.services.apitoken

import de.topicelite.admin_panel.time.utcNow
import de.topicelite.admin_panel.modules.BelongsToModule
import de.topicelite.admin_panel.entities.ApiToken
import de.topicelite.admin_panel.entities.ApiTokenChange
import de.topicelite.admin_panel.entities.ApiTokenUsage
import de.topicelite.admin_panel.entities.WebUser
import de.topicelite.admin_panel.entities.WebUserPermissions
import de.topicelite.admin_panel.enums.ApiTokenScope
import de.topicelite.admin_panel.i18n.Translatable
import de.topicelite.admin_panel.i18n.UiMessage
import de.topicelite.admin_panel.repositories.ApiTokenChangeRepository
import de.topicelite.admin_panel.repositories.ApiTokenRepository
import de.topicelite.admin_panel.repositories.ApiTokenUsageRepository
import de.topicelite.admin_panel.repositories.WebUserRepository
import org.slf4j.LoggerFactory
import org.springframework.scheduling.annotation.Scheduled
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.security.MessageDigest
import java.security.SecureRandom
import java.time.Instant
import java.time.LocalDateTime
import java.util.HexFormat
import java.util.concurrent.ConcurrentHashMap

/** Fachlicher Fehler beim Erstellen/Ändern/Widerrufen — [userMessage] geht übersetzt an den Nutzer (`PanelMessages`). */
class ApiTokenException(val userMessage: UiMessage) : RuntimeException(userMessage.toString())

/**
 * Persönliche API-Tokens: Erzeugen (Klartext genau einmal), Prüfen je Anfrage, Widerrufen, Protokoll.
 * Tiefe: `docs/api.md`.
 *
 * ⚠️ Speichert **nie** den Klartext und schreibt ihn nie ins Log — nur Hash und [ApiToken.displayPrefix].
 */
@Service
class ApiTokenService(
    private val tokenRepository: ApiTokenRepository,
    private val usageRepository: ApiTokenUsageRepository,
    private val webUserRepository: WebUserRepository,
    private val changeRepository: ApiTokenChangeRepository,
) {
    private val log = LoggerFactory.getLogger(ApiTokenService::class.java)

    private val lastTouch = ConcurrentHashMap<Long, Instant>()

    sealed interface AuthResult {
        data class Ok(val principal: ApiPrincipal) : AuthResult
        data class Denied(val status: Int, val code: String, val message: String, val tokenId: Long?) : AuthResult
    }

    data class CreatedToken(val token: ApiToken, val plaintext: String)

    /** Text: `api-token.state.<name>`. */
    enum class TokenState : Translatable {
        ACTIVE,
        DORMANT,
        EXPIRED,
        REVOKED,
        ;

        override val labelKey: String get() = "api-token.state." + name.lowercase()
    }

    /**
     * [owner] = WebUser aus `DiscordOAuth2Service.getWebUser` (Kopie mit **effektiven** Rechten).
     * Nur Scopes, deren Recht der Besitzer jetzt hat. [allowedIps] = Freitext ([ApiTokenIpAllowList.normalize]),
     * **Pflicht für jeden Token**.
     */
    @Transactional
    fun create(
        owner: WebUser, name: String, scopes: Set<ApiTokenScope>, validityDays: Int, allowedIps: String? = null,
    ): CreatedToken {
        val ownerId = owner.id ?: throw ApiTokenException(UiMessage("api-token.error.unknown-user"))
        val permissions = owner.permissions
        if (!permissions.canUseApiTokens) throw ApiTokenException(UiMessage("api-token.error.no-right-create"))
        val trimmedName = name.trim()
        if (trimmedName.isEmpty() || trimmedName.length > MAX_NAME_LENGTH) {
            throw ApiTokenException(UiMessage("api-token.error.name-length", MAX_NAME_LENGTH))
        }
        if (validityDays !in VALIDITY_DAYS) throw ApiTokenException(UiMessage("api-token.error.validity", VALIDITY_DAYS.joinToString("/")))
        requireAllowedScopes(scopes, permissions, owner.administrator)
        val ips = requireIps(allowedIps)
        val now = utcNow()
        if (tokenRepository.countActive(ownerId, now) >= MAX_ACTIVE_PER_USER) {
            throw ApiTokenException(UiMessage("api-token.error.too-many", MAX_ACTIVE_PER_USER))
        }

        val raw = generateRaw()
        val token = tokenRepository.save(
            ApiToken(
                // Das geladene Entity, nicht die Kopie mit effektiven Rechten aus getWebUser
                owner = webUserRepository.findById(ownerId).orElseThrow { ApiTokenException(UiMessage("api-token.error.unknown-user")) },
                name = trimmedName,
                tokenHash = hash(raw),
                displayPrefix = raw.take(DISPLAY_PREFIX_LENGTH),
                scopes = scopes.toMutableSet(),
                createdAt = now,
                expiresAt = now.plusDays(validityDays.toLong()),
                allowedIps = ips,
            )
        )
        val tokenId = token.id!!
        usageRepository.save(
            ApiTokenUsage(
                tokenId = tokenId, method = "TOKEN_CREATED", path = PROFILE_PATH, statusCode = 0,
                detail = ("Scopes: ${scopes.joinToString(", ") { it.key }}, gültig $validityDays Tage" +
                    ", IP: $ips").take(MAX_DETAIL_LENGTH),
                createdAt = now,
            )
        )
        log.info("API token {} ({}) created for WebUser {}, scopes {}, valid until {}",
            tokenId, token.displayPrefix, ownerId, scopes.map { it.key }, token.expiresAt)
        return CreatedToken(token, raw)
    }

    /**
     * Scopes und IP-Bindung eines bestehenden Tokens ändern; Hash, Präfix, Name und Ablauf bleiben. **Nur der
     * Besitzer** — Administratoren widerrufen fremde Tokens, ändern sie aber nicht. Dieselben Regeln wie [create].
     * [actor] = WebUser aus `getWebUser` (effektive Rechte). Gibt `false` zurück, wenn sich nichts ändert.
     */
    @Transactional
    fun update(tokenId: Long, actor: WebUser, scopes: Set<ApiTokenScope>, allowedIps: String?, actorIp: String? = null): Boolean {
        val token = tokenRepository.findById(tokenId).orElse(null)
        // Fremde Tokens wie unbekannte behandeln: verrät nicht, dass es die ID gibt
        if (token == null || actor.id == null || token.owner.id != actor.id) throw ApiTokenException(UiMessage("api-token.error.not-found"))
        val now = utcNow()
        if (token.revokedAt != null) throw ApiTokenException(UiMessage("api-token.error.revoked-not-editable"))
        if (!token.expiresAt.isAfter(now)) throw ApiTokenException(UiMessage("api-token.error.expired-not-editable"))
        val permissions = actor.permissions
        if (!permissions.canUseApiTokens) throw ApiTokenException(UiMessage("api-token.error.no-right-edit"))
        requireAllowedScopes(scopes, permissions, actor.administrator)
        val ips = requireIps(allowedIps)

        val oldScopes = token.scopes.toSet()
        val oldIps = token.allowedIps
        if (oldScopes == scopes && oldIps == ips) return false

        // Dieselbe Collection-Instanz behalten: Hibernate gleicht api_token_scope dann sauber ab
        token.scopes.clear()
        token.scopes.addAll(scopes)
        token.allowedIps = ips
        tokenRepository.save(token)

        changeRepository.save(
            ApiTokenChange(
                tokenId = tokenId, changedBy = actor.user, changedAt = now, ip = actorIp?.take(MAX_IP_LENGTH),
                oldScopes = scopeKeys(oldScopes), newScopes = scopeKeys(scopes), oldIps = oldIps, newIps = ips,
            )
        )
        usageRepository.save(
            ApiTokenUsage(tokenId = tokenId, method = "TOKEN_EDITED", path = PROFILE_PATH, statusCode = 0,
                ip = actorIp?.take(MAX_IP_LENGTH), detail = "${actor.user.username}: ${changeSummary(oldScopes, scopes, oldIps, ips)}".take(MAX_DETAIL_LENGTH),
                createdAt = now)
        )
        log.info("API token {} ({}) changed by WebUser {}: scopes {} → {}, IP {} → {}",
            tokenId, token.displayPrefix, actor.id, oldScopes.map { it.key }, scopes.map { it.key }, oldIps, ips)
        return true
    }

    /** Besitzer widerruft den eigenen, ein Administrator jeden. */
    @Transactional
    fun revoke(tokenId: Long, actor: WebUser, reason: String?) {
        val token = tokenRepository.findById(tokenId).orElseThrow { ApiTokenException(UiMessage("api-token.error.not-found")) }
        val isOwner = token.owner.id == actor.id
        if (!isOwner && !actor.administrator) throw ApiTokenException(UiMessage("api-token.error.revoke-not-allowed"))
        if (token.revokedAt != null) return
        val now = utcNow()
        token.revokedAt = now
        token.revokedBy = actor.user
        token.revokeReason = reason?.trim()?.takeIf { it.isNotEmpty() }?.take(MAX_DETAIL_LENGTH)
            ?: if (isOwner) "Vom Besitzer widerrufen" else "Von einem Administrator widerrufen"
        tokenRepository.save(token)
        usageRepository.save(
            ApiTokenUsage(tokenId = tokenId, method = "TOKEN_REVOKED", path = "-", statusCode = 0,
                detail = "${actor.user.username}: ${token.revokeReason}".take(MAX_DETAIL_LENGTH), createdAt = now)
        )
        log.info("API token {} ({}) revoked by WebUser {}: {}", tokenId, token.displayPrefix, actor.id, token.revokeReason)
    }

    /** Sperre des Besitzers: alle Tokens endgültig widerrufen. Entsperren holt sie nicht zurück. */
    @Transactional
    fun revokeAllForOwner(ownerId: Long, reason: String) {
        val ids = tokenRepository.findUnrevokedIds(ownerId)
        if (ids.isEmpty()) return
        val now = utcNow()
        tokenRepository.revokeAllForOwner(ownerId, reason.take(MAX_DETAIL_LENGTH), now)
        ids.forEach { id ->
            usageRepository.save(ApiTokenUsage(tokenId = id, method = "TOKEN_REVOKED", path = "-", statusCode = 0,
                detail = reason.take(MAX_DETAIL_LENGTH), createdAt = now))
        }
        log.info("{} API token(s) of WebUser {} revoked: {}", ids.size, ownerId, reason)
    }

    /**
     * Prüfung je Anfrage (`ApiTokenAuthenticationFilter`). Lädt Token und Besitzer frisch aus der DB, damit
     * Widerruf, Sperre, Team-Rolle und Rechteentzug **sofort** wirken.
     */
    @Transactional(readOnly = true)
    fun authenticate(raw: String?, ip: String? = null): AuthResult {
        if (!looksLikeToken(raw)) return AuthResult.Denied(401, "INVALID_TOKEN", "Token fehlt oder hat das falsche Format (tep_…).", null)
        val token = tokenRepository.findByTokenHash(hash(raw!!))
            ?: return AuthResult.Denied(401, "INVALID_TOKEN", "Token unbekannt.", null)
        val tokenId = token.id!!
        refusal(token, tokenId, ip)?.let { return it }

        val owner = token.owner
        if (!ownerUsable(owner)) {
            return AuthResult.Denied(403, "USER_INACTIVE", "Dein Panel-Konto ist gesperrt oder nicht aktiv.", tokenId)
        }
        val permissions = owner.effectivePermissions()
        if (!permissions.canUseApiTokens) {
            return AuthResult.Denied(403, "NO_API_PERMISSION", "Dir fehlt das Recht für API-Tokens.", tokenId)
        }
        return AuthResult.Ok(principalOf(token, tokenId, owner, permissions))
    }

    /** Widerruf, Ablauf und IP-Bindung des Tokens selbst. Ohne gültige Bindung gilt er nirgends (fail-closed). */
    private fun refusal(token: ApiToken, tokenId: Long, ip: String?): AuthResult.Denied? {
        if (token.revokedAt != null) return AuthResult.Denied(401, "TOKEN_REVOKED", "Token wurde widerrufen.", tokenId)
        if (!token.expiresAt.isAfter(utcNow())) return AuthResult.Denied(401, "TOKEN_EXPIRED", "Token ist abgelaufen.", tokenId)
        if (token.allowedIps.isNullOrBlank()) {
            return AuthResult.Denied(403, "IP_BINDING_MISSING",
                "Für diesen Token ist keine IP-Adresse hinterlegt. Trag unter Profil → API-Tokens → Bearbeiten deine IP ein.", tokenId)
        }
        if (!ApiTokenIpAllowList.matches(token.allowedIps, ip)) {
            return AuthResult.Denied(403, "IP_NOT_ALLOWED",
                "Dieser Token gilt nur für hinterlegte IP-Adressen. Deine Anfrage kam von ${ip ?: "unbekannt"}.", tokenId)
        }
        return null
    }

    private fun principalOf(token: ApiToken, tokenId: Long, owner: WebUser, permissions: WebUserPermissions) = ApiPrincipal(
        tokenId = tokenId,
        tokenName = token.name,
        displayPrefix = token.displayPrefix,
        webUserId = owner.id!!,
        username = owner.user.username,
        scopes = effectiveScopes(token.scopes, permissions, owner.administrator),
        expiresAt = token.expiresAt,
        permissions = permissions,
        administrator = owner.administrator,
    )

    /** Für die Listen: aktiv, ruhend (Besitzer darf gerade nicht), abgelaufen, widerrufen. */
    fun stateOf(token: ApiToken, now: LocalDateTime = utcNow()): TokenState = when {
        token.revokedAt != null -> TokenState.REVOKED
        !token.expiresAt.isAfter(now) -> TokenState.EXPIRED
        !ownerUsable(token.owner) -> TokenState.DORMANT
        token.allowedIps.isNullOrBlank() -> TokenState.DORMANT
        else -> {
            val permissions = token.owner.effectivePermissions()
            if (permissions.canUseApiTokens && effectiveScopes(token.scopes, permissions, token.owner.administrator).isNotEmpty()) TokenState.ACTIVE
            else TokenState.DORMANT
        }
    }

    fun listOwn(ownerId: Long): List<ApiToken> = tokenRepository.findByOwner_IdOrderByCreatedAtDesc(ownerId)

    fun listAll(): List<ApiToken> = tokenRepository.findAllByOrderByCreatedAtDesc()

    fun findById(id: Long): ApiToken? = tokenRepository.findById(id).orElse(null)

    fun recentUsage(tokenId: Long): List<ApiTokenUsage> = usageRepository.findTop50ByTokenIdOrderByCreatedAtDesc(tokenId)

    fun recentChanges(tokenId: Long): List<ApiTokenChange> = changeRepository.findTop50ByTokenIdOrderByChangedAtDesc(tokenId)

    @Transactional
    fun touch(tokenId: Long, ip: String?) {
        val nowInstant = Instant.now()
        val previous = lastTouch[tokenId]
        if (previous != null && previous.isAfter(nowInstant.minusSeconds(TOUCH_INTERVAL_SECONDS))) return
        lastTouch[tokenId] = nowInstant
        tokenRepository.touch(tokenId, utcNow(), ip?.take(MAX_IP_LENGTH))
    }

    @Transactional
    fun recordUsage(
        tokenId: Long, method: String, path: String, statusCode: Int, ip: String?, userAgent: String?,
        targetId: Long? = null, detail: String? = null,
    ) {
        usageRepository.save(
            ApiTokenUsage(
                tokenId = tokenId, method = method.take(MAX_METHOD_LENGTH), path = path.take(MAX_PATH_LENGTH), statusCode = statusCode,
                ip = ip?.take(MAX_IP_LENGTH), userAgent = userAgent?.take(MAX_DETAIL_LENGTH), targetId = targetId,
                detail = detail?.take(MAX_DETAIL_LENGTH),
                createdAt = utcNow(),
            )
        )
    }

    @BelongsToModule("api-tokens", runsWhenOff = true)
    @Scheduled(cron = "0 40 4 * * *")
    @Transactional
    fun cleanupUsage() {
        val removed = usageRepository.deleteOlderThan(utcNow().minusDays(USAGE_RETENTION_DAYS))
        if (removed > 0) log.info("API token log: deleted {} rows older than {} days", removed, USAGE_RETENTION_DAYS)
    }

    /**
     * Strenger als der Browser-Login: ein Token braucht die Team-Rolle **auch bei Admins**. Nur Owner aus
     * `panel.owners` brauchen keine.
     */
    private fun ownerUsable(owner: WebUser): Boolean =
        owner.panelOwner || (!owner.blocked && !owner.icOnly && owner.webUserActive)

    private fun requireAllowedScopes(scopes: Set<ApiTokenScope>, permissions: WebUserPermissions, administrator: Boolean) {
        if (scopes.isEmpty()) throw ApiTokenException(UiMessage("api-token.error.no-scope"))
        scopes.firstOrNull { !it.allowedFor(permissions, administrator) }?.let {
            throw ApiTokenException(UiMessage("api-token.error.scope-not-allowed", UiMessage(it.labelKey), UiMessage(it.requiredRightKey)))
        }
    }

    private fun requireIps(allowedIps: String?): String =
        ApiTokenIpAllowList.normalize(allowedIps) ?: throw ApiTokenException(UiMessage("api-token.error.ip-required"))

    companion object {
        const val TOKEN_PREFIX = "tep_"
        const val RANDOM_LENGTH = 40
        const val DISPLAY_PREFIX_LENGTH = 12
        const val MAX_NAME_LENGTH = 60
        const val MAX_ACTIVE_PER_USER = 5
        const val DEFAULT_VALIDITY_DAYS = 30
        const val USAGE_RETENTION_DAYS = 90L
        val VALIDITY_DAYS = listOf(7, 30, 90)

        private const val PROFILE_PATH = "/profile/api-tokens"
        private const val TOUCH_INTERVAL_SECONDS = 60L
        private const val MAX_DETAIL_LENGTH = 200
        private const val MAX_IP_LENGTH = 64
        private const val MAX_METHOD_LENGTH = 16
        private const val MAX_PATH_LENGTH = 120

        private const val ALPHABET = "0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz"
        private val TOKEN_REGEX = Regex("^${TOKEN_PREFIX}[0-9A-Za-z]{$RANDOM_LENGTH}$")
        private val secureRandom = SecureRandom()

        /** `tep_` + 40 Zeichen Base62 (≈ 238 Bit). `nextInt(62)` ist gleichverteilt, kein Modulo-Bias. */
        fun generateRaw(random: SecureRandom = secureRandom): String =
            TOKEN_PREFIX + (1..RANDOM_LENGTH).map { ALPHABET[random.nextInt(ALPHABET.length)] }.joinToString("")

        /** SHA-256, hex. Bei 238 Bit Zufall genügt ein schneller Hash; bcrypt kostete jede Anfrage Zeit. */
        fun hash(raw: String): String =
            HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(raw.toByteArray(Charsets.UTF_8)))

        fun looksLikeToken(raw: String?): Boolean = raw != null && TOKEN_REGEX.matches(raw)

        /** Gespeicherte Scopes ∩ Scopes, deren Recht der Besitzer **jetzt** hat. */
        fun effectiveScopes(stored: Set<ApiTokenScope>, permissions: WebUserPermissions, administrator: Boolean): Set<ApiTokenScope> =
            stored.filter { it.allowedFor(permissions, administrator) }.toSet()

        /** Keys in Katalog-Reihenfolge, kommagetrennt — für [ApiTokenChange]. */
        fun scopeKeys(scopes: Set<ApiTokenScope>): String =
            ApiTokenScope.entries.filter { it in scopes }.joinToString(",") { it.key }

        /** Kurzfassung für `api_token_usage.detail`: „Scopes +a −b; IP x → y“. Voll steht es in [ApiTokenChange]. */
        fun changeSummary(oldScopes: Set<ApiTokenScope>, newScopes: Set<ApiTokenScope>, oldIps: String?, newIps: String?): String {
            val parts = mutableListOf<String>()
            val added = ApiTokenScope.entries.filter { it in newScopes && it !in oldScopes }
            val removed = ApiTokenScope.entries.filter { it in oldScopes && it !in newScopes }
            if (added.isNotEmpty() || removed.isNotEmpty()) {
                parts += "Scopes " + (added.map { "+${it.key}" } + removed.map { "−${it.key}" }).joinToString(" ")
            }
            if (oldIps != newIps) parts += "IP ${oldIps ?: "keine"} → ${newIps ?: "keine"}"
            return parts.joinToString("; ").ifEmpty { "keine Änderung" }
        }
    }
}
