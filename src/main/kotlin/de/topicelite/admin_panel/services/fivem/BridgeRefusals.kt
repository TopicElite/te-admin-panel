package de.topicelite.admin_panel.services.fivem

import de.topicelite.admin_panel.gameserver.GameServerChangedEvent
import de.topicelite.admin_panel.i18n.Translatable
import de.topicelite.admin_panel.time.utcNow
import org.springframework.stereotype.Component
import org.springframework.transaction.event.TransactionalEventListener
import java.io.Serializable
import java.time.Duration
import java.time.LocalDateTime
import java.util.concurrent.ConcurrentHashMap

/** Why [FiveMApiKeyFilterService] refused a signed request of a bridge. Texts: `bridge.refusal.<name>`. */
enum class BridgeRefusalReason : Translatable {
    /** Signed with the key of a server, but sent from an address that is neither its bridge host nor an allowed sender. */
    ORIGIN,
    /** Timestamp outside the window: the clocks of panel and game server disagree. */
    CLOCK_SKEW,
    /** Nonce already seen. */
    REPLAY,
    /** A valid request of a server that is not the main server (expected for test servers). */
    NOT_MAIN_SERVER,
    /** Signed with a key that belongs to no configured server. */
    UNKNOWN_KEY;

    override val labelKey: String get() = "bridge.refusal." + name.lowercase().replace('_', '-')
}

/** A refused request: when, from which address (as the panel sees it), why and for which path. */
data class BridgeRefusal(val at: LocalDateTime, val address: String, val reason: BridgeRefusalReason, val path: String) : Serializable

/** The last request of a bridge the panel admitted. */
data class BridgeContact(val at: LocalDateTime, val address: String) : Serializable

/** A refusal that still stands (nothing admitted since), for the dashboard card. [serverKey] `null` = unknown key. */
data class OpenBridgeRefusal(val serverKey: String?, val refusal: BridgeRefusal)

/**
 * What the panel last refused and last admitted from each bridge, in memory only (a restart forgets it;
 * te_bridge repeats a refused report every few seconds, so it is back at once). Shown on the server page,
 * in "Test connection" and as a dashboard card, so a refusal is visible without the panel log.
 *
 * Only requests with a valid signature are attributed to a server: nobody without a bridge key can put an
 * address here. [UNKNOWN_KEY][BridgeRefusalReason.UNKNOWN_KEY] keeps a single entry for all servers.
 */
@Component
class BridgeRefusals {
    private val refused = ConcurrentHashMap<String, BridgeRefusal>()
    private val admitted = ConcurrentHashMap<String, BridgeContact>()

    @Volatile private var unknownKey: BridgeRefusal? = null

    fun refused(serverKey: String, address: String, reason: BridgeRefusalReason, path: String) {
        refused[serverKey] = BridgeRefusal(utcNow(), address, reason, path.take(MAX_PATH))
    }

    fun refusedUnknownKey(address: String, path: String) {
        unknownKey = BridgeRefusal(utcNow(), address, BridgeRefusalReason.UNKNOWN_KEY, path.take(MAX_PATH))
    }

    fun admitted(serverKey: String, address: String) {
        admitted[serverKey] = BridgeContact(utcNow(), address)
    }

    fun lastRefusal(serverKey: String): BridgeRefusal? = refused[serverKey]

    fun lastAdmitted(serverKey: String): BridgeContact? = admitted[serverKey]

    fun lastUnknownKey(): BridgeRefusal? = unknownKey

    /**
     * The refused address of [serverKey] when its last refusal was [ORIGIN][BridgeRefusalReason.ORIGIN] and
     * nothing was admitted since: the only address "Allow this sender" accepts.
     */
    fun openOriginRefusal(serverKey: String): BridgeRefusal? =
        lastRefusal(serverKey)?.takeIf { it.reason == BridgeRefusalReason.ORIGIN && stillOpen(serverKey, it) }

    /**
     * Refusals of the last [RECENT] that need a person: not answered by an admitted request since, and not
     * [NOT_MAIN_SERVER][BridgeRefusalReason.NOT_MAIN_SERVER] (a test server's bridge is expected to get it).
     */
    fun open(): List<OpenBridgeRefusal> {
        val since = utcNow().minus(RECENT)
        val perServer = refused.entries
            .filter { (key, refusal) -> refusal.reason != BridgeRefusalReason.NOT_MAIN_SERVER && refusal.at.isAfter(since) && stillOpen(key, refusal) }
            .map { (key, refusal) -> OpenBridgeRefusal(key, refusal) }
        val unknown = unknownKey?.takeIf { it.at.isAfter(since) }?.let { OpenBridgeRefusal(null, it) }
        return (perServer + listOfNotNull(unknown)).sortedByDescending { it.refusal.at }
    }

    /** A changed server (allowed senders, address, key) starts over: the old refusal may no longer apply. */
    @TransactionalEventListener(fallbackExecution = true)
    fun onServerChanged(event: GameServerChangedEvent) {
        refused.remove(event.serverKey.value)
        if (event.deleted) admitted.remove(event.serverKey.value)
        unknownKey = null
    }

    private fun stillOpen(serverKey: String, refusal: BridgeRefusal): Boolean =
        admitted[serverKey]?.at?.isBefore(refusal.at) ?: true

    private companion object {
        const val MAX_PATH = 200
        val RECENT: Duration = Duration.ofHours(24)
    }
}
