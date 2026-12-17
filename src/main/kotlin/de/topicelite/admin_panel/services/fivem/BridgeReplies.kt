package de.topicelite.admin_panel.services.fivem

import com.fasterxml.jackson.databind.JsonNode
import com.fasterxml.jackson.databind.ObjectMapper
import de.topicelite.admin_panel.enums.AntiCheatUnbanStatus
import org.apache.hc.client5.http.ConnectTimeoutException
import java.net.ConnectException
import java.net.NoRouteToHostException
import java.net.UnknownHostException

/** Parses the replies of `te_bridge` for [FiveMApiService]. Pure functions without transport. */
internal object BridgeReplies {

    /** Maximum number of characters of a foreign reply that end up in a log or message. */
    const val PREVIEW_LENGTH = 200

    /** Error text of `te_staff:anticheatUnban` when `WaveShield:unbanPlayer` returns false (unknown ID). */
    const val UNBAN_RETURNED_FALSE = "WaveShield unbanPlayer returned false"

    const val UNREADABLE = "Antwort des FiveM-Servers nicht lesbar."
    const val NO_ANSWER = "Keine Antwort vom FiveM-Server."
    const val REQUEST_FAILED = "Fehler bei der Anfrage an den FiveM-Server."
    const val DEFAULT_REJECTION = "Vom FiveM-Server abgelehnt."

    private val objectMapper = ObjectMapper()

    fun serverErrorText(status: Int) = "FiveM-Server meldet einen Fehler (HTTP $status)."

    /** Extracts `{"error":"…"}` from an error body; falls back to the raw text. */
    fun errorReason(body: String?): String {
        if (body.isNullOrBlank()) return DEFAULT_REJECTION
        return runCatching { objectMapper.readTree(body).get("error")?.asText() }
            .getOrNull()?.takeIf { it.isNotBlank() } ?: body.take(PREVIEW_LENGTH)
    }

    /**
     * te_staff always answers `/v1/anticheat/unban` with HTTP 200; whether WaveShield unbanned is only in the
     * body (`success`, `error`).
     */
    fun antiCheatUnban(body: String?): FiveMApiService.AntiCheatUnbanResult {
        val json = parse(body)
        val success = json?.get("success")?.asBoolean(false) ?: false
        val error = json?.get("error")?.takeIf { !it.isNull }?.asText()?.takeIf { it.isNotBlank() }
        return when {
            success -> FiveMApiService.AntiCheatUnbanResult(AntiCheatUnbanStatus.OK)
            error == UNBAN_RETURNED_FALSE -> FiveMApiService.AntiCheatUnbanResult(AntiCheatUnbanStatus.NOT_FOUND, error)
            json == null -> FiveMApiService.AntiCheatUnbanResult(
                AntiCheatUnbanStatus.FAILED, "Unlesbare Antwort: ${body?.take(PREVIEW_LENGTH)}"
            )
            else -> FiveMApiService.AntiCheatUnbanResult(AntiCheatUnbanStatus.FAILED, error ?: "success=false")
        }
    }

    /** Reply of `/v1/bundle/grant`; `null` = unreadable or without `success = true`. */
    fun bundleGrant(body: String?): BundleGrantCallResult.Ok? {
        val node = successful(body) ?: return null
        return BundleGrantCallResult.Ok(
            online = node.get("online")?.asBoolean() == true,
            slot = node.get("slot")?.takeIf { it.isIntegralNumber }?.asInt(),
        )
    }

    /**
     * Reply of `/v1/stash/remove-item`; `null` = unreadable or without `success = true`.
     * Without `removed`, the requested amount [requested] counts.
     */
    fun stashRemove(body: String?, requested: Int): StashRemoveCallResult? {
        val node = successful(body) ?: return null
        return if (node.get("loaded")?.asBoolean() == true)
            StashRemoveCallResult.Removed(node.get("removed")?.asInt() ?: requested)
        else StashRemoveCallResult.NotLoaded
    }

    /** Limit of the multijob script from the answer of `/v1/multijob/limit`; `null` when it is missing. */
    fun maxJobs(body: String?): Int? = body?.let { objectMapper.readTree(it).get("maxJobs") }?.takeIf { it.isNumber }?.asInt()

    /**
     * `true` only when the connection was **never established**: then the server cannot have seen the request.
     * A read timeout (`SocketTimeoutException`) does not count.
     */
    fun isConnectFailure(e: Throwable): Boolean =
        generateSequence(e) { it.cause }.any {
            it is ConnectException || it is ConnectTimeoutException ||
                it is UnknownHostException || it is NoRouteToHostException
        }

    private fun parse(body: String?): JsonNode? = runCatching { objectMapper.readTree(body) }.getOrNull()

    private fun successful(body: String?): JsonNode? =
        parse(body)?.takeIf { it.get("success")?.asBoolean() == true }
}
