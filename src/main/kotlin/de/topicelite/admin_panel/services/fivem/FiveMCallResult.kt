package de.topicelite.admin_panel.services.fivem

/**
 * Result of a FiveM API call that has a **database fallback**.
 *
 * The fallback may only apply when the server was **not reachable**, never when it **refused** the
 * operation on business grounds (e.g. multijob limit reached → HTTP 409 with a reason); otherwise
 * the user would see "server gone" instead of the actual reason.
 */
sealed interface FiveMCallResult {

    data object Ok : FiveMCallResult

    /**
     * The server was reachable but refused (HTTP 4xx). **No fallback**: the refusal is the result.
     */
    data class Rejected(val reason: String) : FiveMCallResult

    /**
     * The server was not reachable (timeout, connection refused, 5xx). The fallback may apply.
     */
    data object Unreachable : FiveMCallResult
}

/**
 * Result of `GET /v1/bundle/grant` ([FiveMApiService.bundleGrant]).
 *
 * Deliberately **not** [FiveMCallResult]: this route **writes**. A read timeout or 5xx means "the
 * bundle may already be there"; treating that as `Unreachable` would grant it a second time offline.
 */
sealed interface BundleGrantCallResult {

    /** `online = false`: character not loaded, the panel grants offline itself. */
    data class Ok(val online: Boolean, val slot: Int?) : BundleGrantCallResult

    /** Refused (HTTP 4xx except 404): no offline path. */
    data class Rejected(val reason: String) : BundleGrantCallResult

    /**
     * Certainly **nothing** happened: connecting failed, or the route is missing (404). Offline path
     * only if the character is not online.
     */
    data object Unreachable : BundleGrantCallResult

    /** Outcome unknown (read timeout, 5xx, unreadable reply): do nothing, check in game. */
    data class Uncertain(val reason: String) : BundleGrantCallResult
}

/**
 * Result of `GET /v1/stash/remove-item` ([FiveMApiService.stashRemoveItem]).
 *
 * The question behind the call is "does ox_inventory hold this stash in memory right now?". Only if
 * **not** may the panel write the `ox_inventory` table itself; otherwise the next save overwrites it.
 *
 * Hence HTTP 404 is **not** [Unreachable] here (unlike [BundleGrantCallResult]): the server runs,
 * it only lacks the route, and the stash may well be loaded.
 */
sealed interface StashRemoveCallResult {

    /** The stash was loaded and ox_inventory removed the item. */
    data class Removed(val count: Int) : StashRemoveCallResult

    /** Server reachable, stash not in memory: the panel writes the database. */
    data object NotLoaded : StashRemoveCallResult

    /** Refused (HTTP 4xx except 404), e.g. the slot now holds something else. */
    data class Rejected(val reason: String) : StashRemoveCallResult

    /** Connecting failed: the server is not running, nothing is in memory. */
    data object Unreachable : StashRemoveCallResult

    /** HTTP 404: the running `te_bridge` does not know the route. No database path. */
    data object RouteMissing : StashRemoveCallResult

    /** Outcome unknown (read timeout, 5xx, unreadable reply): do nothing, reload the view. */
    data class Uncertain(val reason: String) : StashRemoveCallResult
}
