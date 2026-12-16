package de.topicelite.admin_panel.services.fivem

import de.topicelite.admin_panel.gameserver.ServerKey
import org.springframework.stereotype.Component
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.abs

/**
 * Refuses a signed bridge request a second time: the timestamp must lie within
 * [BridgeSignature.WINDOW_SECONDS] of the panel clock, and every nonce counts once per server while it
 * could still be valid (twice the window).
 */
@Component
class BridgeReplayGuard {
    enum class Verdict { FRESH, CLOCK_SKEW, REPLAY }

    private val seen = ConcurrentHashMap<String, Long>()

    fun check(serverKey: ServerKey, timestamp: Long, nonce: String, nowSeconds: Long): Verdict {
        if (abs(nowSeconds - timestamp) > BridgeSignature.WINDOW_SECONDS) return Verdict.CLOCK_SKEW
        forgetExpired(nowSeconds)
        val expires = nowSeconds + 2 * BridgeSignature.WINDOW_SECONDS
        return if (seen.putIfAbsent("$serverKey:$nonce", expires) == null) Verdict.FRESH else Verdict.REPLAY
    }

    private fun forgetExpired(nowSeconds: Long) {
        if (seen.size < PURGE_THRESHOLD) return
        seen.entries.removeIf { it.value < nowSeconds }
    }

    private companion object {
        const val PURGE_THRESHOLD = 1_000
    }
}
