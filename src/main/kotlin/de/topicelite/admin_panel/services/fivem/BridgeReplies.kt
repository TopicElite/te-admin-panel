package de.topicelite.admin_panel.services.fivem

import com.fasterxml.jackson.databind.JsonNode
import com.fasterxml.jackson.databind.ObjectMapper
import de.topicelite.admin_panel.enums.AntiCheatUnbanStatus
import org.apache.hc.client5.http.ConnectTimeoutException
import java.net.ConnectException
import java.net.NoRouteToHostException
import java.net.UnknownHostException

/** Liest die Antworten von `te_bridge` für [FiveMApiService]. Reine Funktionen ohne Transport. */
internal object BridgeReplies {

    /** So viele Zeichen einer fremden Antwort landen höchstens in Log oder Meldung. */
    const val PREVIEW_LENGTH = 200

    /** Fehlertext von `te_staff:anticheatUnban`, wenn `WaveShield:unbanPlayer` false liefert (ID unbekannt). */
    const val UNBAN_RETURNED_FALSE = "WaveShield unbanPlayer returned false"

    const val UNREADABLE = "Antwort des FiveM-Servers nicht lesbar."
    const val NO_ANSWER = "Keine Antwort vom FiveM-Server."
    const val REQUEST_FAILED = "Fehler bei der Anfrage an den FiveM-Server."
    const val DEFAULT_REJECTION = "Vom FiveM-Server abgelehnt."

    private val objectMapper = ObjectMapper()

    fun serverErrorText(status: Int) = "FiveM-Server meldet einen Fehler (HTTP $status)."

    /** Zieht `{"error":"…"}` aus einem Fehler-Body; fällt auf den Rohtext zurück. */
    fun errorReason(body: String?): String {
        if (body.isNullOrBlank()) return DEFAULT_REJECTION
        return runCatching { objectMapper.readTree(body).get("error")?.asText() }
            .getOrNull()?.takeIf { it.isNotBlank() } ?: body.take(PREVIEW_LENGTH)
    }

    /**
     * te_staff antwortet auf `/v1/anticheat/unban` immer mit HTTP 200; ob WaveShield entbannt hat,
     * steht nur im Body (`success`, `error`).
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

    /** Antwort von `/v1/bundle/grant`; `null` = nicht lesbar oder ohne `success = true`. */
    fun bundleGrant(body: String?): BundleGrantCallResult.Ok? {
        val node = successful(body) ?: return null
        return BundleGrantCallResult.Ok(
            online = node.get("online")?.asBoolean() == true,
            slot = node.get("slot")?.takeIf { it.isIntegralNumber }?.asInt(),
        )
    }

    /**
     * Antwort von `/v1/stash/remove-item`; `null` = nicht lesbar oder ohne `success = true`.
     * Fehlt `removed`, gilt die angefragte Menge [requested].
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
     * `true` nur, wenn die Verbindung **gar nicht erst zustande kam** — dann kann der Server die
     * Anfrage nicht gesehen haben. Ein Read-Timeout (`SocketTimeoutException`) zählt nicht dazu.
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
