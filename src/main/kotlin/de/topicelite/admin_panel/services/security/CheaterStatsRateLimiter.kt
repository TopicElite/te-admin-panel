package de.topicelite.admin_panel.services.security

import de.topicelite.admin_panel.discord.DiscordId
import de.topicelite.admin_panel.enums.CheaterStatsEndpoint
import de.topicelite.admin_panel.exceptions.CheaterStatsRateLimitExceededException
import de.topicelite.admin_panel.i18n.UiMessage
import org.springframework.stereotype.Component
import java.time.Instant
import java.util.concurrent.ConcurrentHashMap

/**
 * Bremst **manuelle** CheaterStats-Prüfungen aus dem Panel; jeder Klick kostet Tokens aus dem
 * gekauften Kontingent. Zwei unabhängige Grenzen, beide müssen passieren:
 * 1. **Je Person**: [PER_USER_LIMIT] Prüfungen in [PER_USER_WINDOW_SECONDS] s.
 * 2. **Je (Person, Spieler, Endpunkt)**: höchstens eine alle [PER_TARGET_COOLDOWN_SECONDS] s —
 *    dieselbe Prüfung liefert ohnehin dasselbe, kostet aber erneut.
 *
 * In-Memory, also je laufender Instanz; für einen Kostenschutz genügt das.
 */
@Component
class CheaterStatsRateLimiter {

    private val perUser = ConcurrentHashMap<Long, ArrayDeque<Instant>>()
    private val perTarget = ConcurrentHashMap<String, Instant>()

    /** Wirft [CheaterStatsRateLimitExceededException] mit einem Text, der direkt als Fehlerbanner taugt. */
    fun checkAndRecord(webUserId: Long, targetDiscordId: DiscordId, endpoint: CheaterStatsEndpoint) {
        val now = Instant.now()

        val targetKey = "$webUserId:$targetDiscordId:${endpoint.name}"
        val lastForTarget = perTarget[targetKey]
        if (lastForTarget != null && lastForTarget.isAfter(now.minusSeconds(PER_TARGET_COOLDOWN_SECONDS))) {
            val waitSeconds = PER_TARGET_COOLDOWN_SECONDS - (now.epochSecond - lastForTarget.epochSecond)
            throw CheaterStatsRateLimitExceededException(
                UiMessage("user.cs.rate.target", waitSeconds, endpoint.tokenCost)
            )
        }

        val queue = perUser.getOrPut(webUserId) { ArrayDeque() }
        synchronized(queue) {
            val cutoff = now.minusSeconds(PER_USER_WINDOW_SECONDS)
            while (queue.isNotEmpty() && queue.first() < cutoff) queue.removeFirst()
            if (queue.size >= PER_USER_LIMIT) {
                throw CheaterStatsRateLimitExceededException(
                    UiMessage("user.cs.rate.user", PER_USER_LIMIT, PER_USER_WINDOW_SECONDS / 60)
                )
            }
            queue.addLast(now)
        }

        // Erst nach der Personen-Grenze vermerken: sonst blockierte ein abgelehnter Aufruf den
        // Ziel-Cooldown, ohne dass je eine Prüfung gelaufen wäre.
        perTarget[targetKey] = now
    }

    companion object {
        const val PER_USER_LIMIT = 10
        const val PER_USER_WINDOW_SECONDS = 300L
        const val PER_TARGET_COOLDOWN_SECONDS = 60L
    }
}
