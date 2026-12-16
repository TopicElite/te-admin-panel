package de.topicelite.admin_panel.discord.services

import de.topicelite.admin_panel.discord.gateway.DiscordGateway
import de.topicelite.admin_panel.i18n.UiMessage
import de.topicelite.admin_panel.utils.HexColor
import de.topicelite.admin_panel.utils.logger
import net.dv8tion.jda.api.entities.Guild
import net.dv8tion.jda.api.entities.channel.middleman.StandardGuildMessageChannel
import org.springframework.stereotype.Service
import java.util.concurrent.atomic.AtomicReference

/** Eintrag einer Kanal-/Kategorie-Auswahl. */
data class DiscordOption(val id: Long, val label: String)

/**
 * Eintrag einer Rollen-Auswahl. [assignable] = false → im `<select>` deaktiviert anzeigen,
 * [hint] ist dann der Grund (erste Meldung aus `DiscordRoleCheckService`), bei Warnungen der Warntext.
 */
data class DiscordRoleOption(val id: Long, val name: String, val colorHex: String?, val assignable: Boolean, val hint: UiMessage?)

/** Server-Emoji für die Emoji-Auswahl; [formatted] = `<:name:id>` bzw. `<a:name:id>`. */
data class DiscordEmojiOption(val formatted: String, val name: String, val imageUrl: String)

/**
 * Auswahllisten für die Discord-Seiten im Panel, serverseitig gerendert (keine JSON-Endpunkte —
 * Snowflakes würden in JS an Genauigkeit verlieren). Liest den JDA-Cache; nur [customEmojis]
 * fragt Discord direkt.
 */
@Service
class DiscordGuildOptionsService(
    private val discordGateway: DiscordGateway,
    private val roleCheckService: DiscordRoleCheckService,
) {
    private val guild: Guild get() = discordGateway.requireGuild()

    private val logger = logger()

    private class EmojiCache(val loadedAt: Long, val emojis: List<DiscordEmojiOption>)

    private val emojiCache = AtomicReference<EmojiCache?>(null)

    /**
     * Text- und Ankündigungskanäle, sortiert wie in Discord (Kategorie, dann Position); Label `DiscordChoiceLabels.textChannel`.
     * Ohne verschleierte Kanäle (`isObfuscated`): die sieht der Bot nicht, ihr Name
     * im Cache ist nicht der echte — und posten könnte er dort ohnehin nicht.
     */
    fun textChannels(): List<DiscordOption> {
        val channels: List<StandardGuildMessageChannel> = (guild.textChannels + guild.newsChannels)
            .filterNot { it.isObfuscated }
        return channels
            .sortedWith(
                compareBy<StandardGuildMessageChannel>(
                    { it.parentCategory?.positionRaw ?: -1 },
                    { it.parentCategory?.idLong ?: 0L },
                    { it.positionRaw },
                    { it.idLong },
                )
            )
            .map { channel ->
                DiscordOption(channel.idLong, DiscordChoiceLabels.textChannel(channel.name, channel.parentCategory?.name))
            }
    }

    fun categories(): List<DiscordOption> =
        guild.categories
            .filterNot { it.isObfuscated }
            .sortedWith(compareBy({ it.positionRaw }, { it.idLong }))
            .map { DiscordOption(it.idLong, DiscordChoiceLabels.category(it.name)) }

    /** Alle Rollen außer @everyone, höchste zuerst; Vergebbarkeit nach den Regeln für Self-Roles/Auto-Rollen. */
    fun roles(): List<DiscordRoleOption> =
        guild.roles
            .filter { !it.isPublicRole }
            .sortedByDescending { it.positionRaw }
            .map { role ->
                val issues = roleCheckService.checkRole(role, RolePurpose.SELF_ROLE)
                val colors = role.colors
                DiscordRoleOption(
                    id = role.idLong,
                    name = role.name,
                    colorHex = if (colors.isDefault) null else HexColor.of(colors.primaryRaw),
                    assignable = issues.none { it.level != IssueLevel.WARNING },
                    hint = issues.firstOrNull()?.message,
                )
            }

    /**
     * Eigene Emojis des Servers (für Buttons). `CacheFlag.EMOJI` ist aus, deshalb per
     * `retrieveEmojis().complete()` mit 10 Minuten Zwischenspeicher.
     *
     * ⚠️ Blockiert — **nur aus HTTP-Threads** (Controller) aufrufen, nie aus Listenern/dem
     * JDA-Event-Thread. Fehler ergeben die zuletzt geladene oder eine leere Liste.
     */
    fun customEmojis(): List<DiscordEmojiOption> {
        val cached = emojiCache.get()
        if (cached != null && System.currentTimeMillis() - cached.loadedAt < EMOJI_CACHE_MILLIS) return cached.emojis
        return try {
            val emojis = guild.retrieveEmojis().complete()
                .filter { it.isAvailable }
                .sortedBy { it.name.lowercase() }
                .map { DiscordEmojiOption(it.formatted, it.name, it.imageUrl) }
            emojiCache.set(EmojiCache(System.currentTimeMillis(), emojis))
            emojis
        } catch (e: Exception) {
            logger.warn("Server emojis could not be loaded: {}", e.message)
            cached?.emojis ?: emptyList()
        }
    }

    /** Rollen-ID → Name (alle Rollen inkl. @everyone), für Tabellen und Hinweise. */
    fun roleNames(): Map<Long, String> = guild.roles.associate { it.idLong to it.name }

    /** Kanal-ID → Name **ohne** „#" (alle Kanäle inkl. Kategorien und Sprachkanäle). */
    fun channelNames(): Map<Long, String> = guild.channels.associate { it.idLong to it.name }

    /** Servername für die Vorschau (`{server}`). */
    fun serverName(): String = guild.name

    /** Mitgliederzahl für die Vorschau (`{member_count}`). */
    fun memberCount(): Int = guild.memberCount

    companion object {
        private const val EMOJI_CACHE_MILLIS = 10 * 60 * 1000L
    }
}
