package de.topicelite.admin_panel.discord.services

import de.topicelite.admin_panel.discord.gateway.DiscordGateway
import de.topicelite.admin_panel.i18n.UiMessage
import de.topicelite.admin_panel.utils.HexColor
import de.topicelite.admin_panel.utils.logger
import net.dv8tion.jda.api.entities.Guild
import net.dv8tion.jda.api.entities.channel.middleman.StandardGuildMessageChannel
import org.springframework.stereotype.Service
import java.util.concurrent.atomic.AtomicReference

/** Entry of a channel/category select. */
data class DiscordOption(val id: Long, val label: String)

/**
 * Entry of a role select. [assignable] = false → shown disabled in the `<select>`, [hint] is then
 * the reason (first message from `DiscordRoleCheckService`), for warnings the warning text.
 */
data class DiscordRoleOption(val id: Long, val name: String, val colorHex: String?, val assignable: Boolean, val hint: UiMessage?)

/** Server emoji for the emoji picker; [formatted] = `<:name:id>` or `<a:name:id>`. */
data class DiscordEmojiOption(val formatted: String, val name: String, val imageUrl: String)

/**
 * Select options for the Discord pages of the panel, rendered server-side (no JSON endpoints:
 * snowflakes would lose precision in JS). Reads the JDA cache; only [customEmojis] asks Discord directly.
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
     * Text and announcement channels, sorted as in Discord (category, then position); label `DiscordChoiceLabels.textChannel`.
     * Without obfuscated channels (`isObfuscated`): the bot cannot see them, their cached name is not
     * the real one, and it could not post there anyway.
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

    /** All roles except @everyone, highest first; assignability by the rules for self-roles/auto-roles. */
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
     * The server's custom emojis (for buttons). `CacheFlag.EMOJI` is off, hence
     * `retrieveEmojis().complete()` with a 10-minute cache.
     *
     * ⚠️ Blocks: call **only from HTTP threads** (controllers), never from listeners or the JDA
     * event thread. Errors yield the last loaded or an empty list.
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

    /** Role ID → name (all roles including @everyone), for tables and hints. */
    fun roleNames(): Map<Long, String> = guild.roles.associate { it.idLong to it.name }

    /** Channel ID → name **without** "#" (all channels including categories and voice channels). */
    fun channelNames(): Map<Long, String> = guild.channels.associate { it.idLong to it.name }

    /** Server name for the preview (`{server}`). */
    fun serverName(): String = guild.name

    /** Member count for the preview (`{member_count}`). */
    fun memberCount(): Int = guild.memberCount

    companion object {
        private const val EMOJI_CACHE_MILLIS = 10 * 60 * 1000L
    }
}
