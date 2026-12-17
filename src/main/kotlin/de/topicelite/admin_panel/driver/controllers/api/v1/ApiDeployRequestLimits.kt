package de.topicelite.admin_panel.driver.controllers.api.v1

import de.topicelite.admin_panel.enums.DeployRequestStatus
import de.topicelite.admin_panel.repositories.DeployRequestRepository
import de.topicelite.admin_panel.services.apitoken.ApiPrincipal
import de.topicelite.admin_panel.services.apitoken.ApiRequestException
import de.topicelite.admin_panel.services.apitoken.ApiTokenRateLimiter

/**
 * Limits for deploy requests created with a token, shared by `POST /deploy-requests` and `POST /inventory/publish`:
 * [ApiTokenRateLimiter.CREATES_PER_HOUR] per hour and token (one counter for both routes), at most
 * [MAX_OPEN_API_REQUESTS] pending requests from tokens per owner.
 */
class ApiDeployRequestLimits(
    private val rateLimiter: ApiTokenRateLimiter,
    private val deployRequestRepository: DeployRequestRepository,
) {

    /** [newRequests] names the counted items in the 429 text, e.g. "new requests". */
    fun check(principal: ApiPrincipal, newRequests: String) {
        rateLimiter.tryAcquire("create:${principal.tokenId}", ApiTokenRateLimiter.CREATES_PER_HOUR, ApiV1.HOUR_SECONDS)?.let { retry ->
            throw ApiV1.rateLimited(retry,
                "Höchstens ${ApiTokenRateLimiter.CREATES_PER_HOUR} $newRequests je Stunde und Token. In $retry s erneut versuchen.")
        }
        val open = deployRequestRepository.countByCreatedBy_IdAndStatusAndCreatedViaTokenIdIsNotNull(
            principal.webUserId, DeployRequestStatus.PENDING,
        )
        if (open >= MAX_OPEN_API_REQUESTS) {
            throw ApiRequestException(409, "TOO_MANY_OPEN",
                "Du hast schon $open offene Anfragen über API-Tokens (höchstens $MAX_OPEN_API_REQUESTS). Warte auf die Freigabe oder ziehe im Panel welche zurück.")
        }
    }

    companion object {
        const val MAX_OPEN_API_REQUESTS = 20
    }
}
