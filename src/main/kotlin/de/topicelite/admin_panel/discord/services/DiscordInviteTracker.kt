package de.topicelite.admin_panel.discord.services

import de.topicelite.admin_panel.modules.BelongsToModule
import de.topicelite.admin_panel.discord.gateway.DiscordGateway
import de.topicelite.admin_panel.discord.listeners.JdaReadyCallback
import de.topicelite.admin_panel.discord.texts.BotTexts
import de.topicelite.admin_panel.utils.logger
import jakarta.annotation.PreDestroy
import net.dv8tion.jda.api.Permission
import net.dv8tion.jda.api.entities.Guild
import net.dv8tion.jda.api.entities.Invite
import net.dv8tion.jda.api.exceptions.ErrorResponseException
import net.dv8tion.jda.api.exceptions.InsufficientPermissionException
import net.dv8tion.jda.api.requests.ErrorResponse
import org.springframework.stereotype.Component
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Erkennt die beim Beitritt genutzte Einladung — Discord sagt es nicht, erkennbar nur am Vergleich
 * der Nutzungszahlen vorher/nachher. Braucht das Bot-Recht **„Server verwalten"** (sonst [disabled]).
 * Nur `queue()`.
 */
@BelongsToModule("discord-logs")
@Component
class DiscordInviteTracker(
    private val discordGateway: DiscordGateway,
    private val bot: BotTexts,
) : JdaReadyCallback {
    private val guild: Guild get() = discordGateway.requireGuild()

    private val logger = logger()

    private data class CachedInvite(val code: String, val uses: Int, val maxUses: Int, val inviterId: Long?, val inviterName: String?)

    private val cache = ConcurrentHashMap<String, CachedInvite>()

    /** Gerade gelöschte Einladungen — eine Einmal-Einladung verschwindet beim Einlösen, oft vor dem Join-Event. */
    private val recentlyDeleted = ConcurrentHashMap<String, Pair<CachedInvite, Long>>()

    @Volatile
    private var disabledFlag = false

    /** `true`, wenn dem Bot „Server verwalten" fehlt und Einladungen nicht lesbar sind. */
    val disabled: Boolean get() = disabledFlag

    private val timer = Executors.newSingleThreadScheduledExecutor { r ->
        Thread(r, "discord-invite-tracker").apply { isDaemon = true }
    }

    companion object {
        private const val TIMEOUT_MS = 3000L
        private const val DELETED_WINDOW_MS = 15_000L
    }

    override fun onJdaReady() {
        if (!discordGateway.sendsToDiscord()) return
        seed()
    }

    @PreDestroy
    fun shutdown() {
        timer.shutdownNow()
    }

    private fun seed() {
        if (!guild.selfMember.hasPermission(Permission.MANAGE_SERVER)) {
            disable()
            return
        }
        try {
            guild.retrieveInvites().queue(
                { invites ->
                    disabledFlag = false
                    cache.clear()
                    invites.forEach { cache[it.code] = toCached(it) }
                    logger.info("Invite tracker: {} invites loaded", invites.size)
                },
                { e -> handleError(e) },
            )
        } catch (e: InsufficientPermissionException) {
            disable()
        }
    }

    fun onInviteCreated(invite: Invite) {
        cache[invite.code] = toCached(invite)
    }

    fun onInviteDeleted(code: String) {
        val removed = cache.remove(code) ?: return
        recentlyDeleted[code] = removed to System.currentTimeMillis()
    }

    /**
     * Ermittelt die beim letzten Beitritt genutzte Einladung und ruft [callback] mit einer
     * Beschreibung (Systemsprache) auf — oder mit `null` (unbekannt, Tracker aus, Fehler, 3 s Timeout).
     * Der Callback kommt genau einmal, auf einem JDA- oder Tracker-Thread.
     */
    fun resolveJoin(callback: (String?) -> Unit) {
        val finish = onceOnly(callback)
        if (!discordGateway.sendsToDiscord()) {
            finish(null)
            return
        }
        if (disabledFlag) {
            // Recht inzwischen nachgetragen? Dann für die nächsten Beitritte neu einlesen.
            if (guild.selfMember.hasPermission(Permission.MANAGE_SERVER)) seed()
            finish(bot.get("bot.logs.invite.no-permission"))
            return
        }
        timer.schedule(Runnable { finish(null) }, TIMEOUT_MS, TimeUnit.MILLISECONDS)
        try {
            guild.retrieveInvites().queue(
                { invites -> finish(diff(invites)) },
                { e ->
                    handleError(e)
                    finish(null)
                },
            )
        } catch (e: InsufficientPermissionException) {
            disable()
            finish(null)
        }
    }

    private fun onceOnly(callback: (String?) -> Unit): (String?) -> Unit {
        val done = AtomicBoolean(false)
        return { result ->
            if (done.compareAndSet(false, true)) {
                try {
                    callback(result)
                } catch (e: Exception) {
                    logger.warn("Invite callback failed: {}", e.message)
                }
            }
        }
    }

    /** Vergleicht mit dem Cache, aktualisiert ihn und beschreibt den Treffer. */
    @Synchronized
    private fun diff(invites: List<Invite>): String? {
        val now = System.currentTimeMillis()
        recentlyDeleted.entries.removeIf { now - it.value.second > DELETED_WINDOW_MS }

        val currentCodes = invites.map { it.code }.toSet()
        val used = updateAndFindUsed(invites).toMutableList()
        val vanished = cache.values.filter { it.code !in currentCodes } +
            recentlyDeleted.values.map { it.first }.filter { it.code !in currentCodes }
        cache.keys.removeIf { it !in currentCodes }
        if (used.isEmpty()) consumedSingleUse(vanished)?.let { used += it }

        return when {
            used.size == 1 -> describe(used.first())
            used.size > 1 -> bot.get("bot.logs.invite.ambiguous", used.joinToString(", ") { "`${it.code}`" })
            else -> guild.vanityCode?.let { bot.get("bot.logs.invite.vanity", it) }
        }
    }

    /** Schreibt die neuen Nutzungszahlen in den Cache; zurück kommen die Einladungen mit mehr Nutzungen. */
    private fun updateAndFindUsed(invites: List<Invite>): List<CachedInvite> = invites.mapNotNull { invite ->
        val before = cache[invite.code]
        val after = toCached(invite)
        cache[invite.code] = after
        after.takeIf { (before == null && it.uses > 0) || (before != null && it.uses > before.uses) }
    }

    /** Eine verschwundene Einmal-Einladung, die genau eine Nutzung vor dem Limit stand — eingelöst. */
    private fun consumedSingleUse(vanished: List<CachedInvite>): CachedInvite? =
        vanished.filter { it.maxUses > 0 && it.uses + 1 >= it.maxUses }
            .distinctBy { it.code }
            .singleOrNull()
            ?.let {
                recentlyDeleted.remove(it.code)
                it.copy(uses = it.uses + 1)
            }

    private fun describe(invite: CachedInvite): String = buildString {
        append("`").append(invite.code).append("`")
        if (invite.inviterId != null) {
            append(" ").append(bot.get("bot.logs.invite.by", "<@${invite.inviterId}>"))
            invite.inviterName?.let { append(" (").append(it).append(")") }
        }
        val uses = if (invite.maxUses > 0) "${invite.uses}/${invite.maxUses}" else invite.uses.toString()
        append(" · ").append(bot.get("bot.logs.invite.uses", uses))
    }

    /** Nutzungszahlen gibt es nur bei „expandierten" Einladungen (Gateway-Create und Server-Liste sind es). */
    private fun toCached(invite: Invite) = CachedInvite(
        code = invite.code,
        uses = if (invite.isExpanded) invite.uses else 0,
        maxUses = if (invite.isExpanded) invite.maxUses else 0,
        inviterId = invite.inviter?.idLong,
        inviterName = invite.inviter?.name,
    )

    private fun handleError(e: Throwable) {
        if (e is InsufficientPermissionException ||
            (e is ErrorResponseException && e.errorResponse in setOf(ErrorResponse.MISSING_PERMISSIONS, ErrorResponse.MISSING_ACCESS))
        ) {
            disable()
        } else {
            logger.warn("Invites not retrievable: {}", e.message)
        }
    }

    private fun disable() {
        if (!disabledFlag) logger.warn("Invite tracker off: bot lacks the permission 'Manage Server'")
        disabledFlag = true
    }
}
