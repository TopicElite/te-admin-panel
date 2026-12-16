package de.topicelite.admin_panel.twitch.services

import de.topicelite.admin_panel.discord.templates.DiscordMessageKind
import de.topicelite.admin_panel.discord.templates.DiscordTemplateService
import de.topicelite.admin_panel.twitch.entities.TwitchStreamer
import net.dv8tion.jda.api.entities.MessageEmbed
import org.springframework.stereotype.Service
import java.time.Instant

/** Presentation only — knows no state and no Discord channels. The embed comes from the template `TWITCH_LIVE`. */
@Service
class TwitchEmbedService(private val templates: DiscordTemplateService) {

    fun streamUrl(streamer: TwitchStreamer): String = "https://twitch.tv/${streamer.loginName}"

    fun buildEmbed(streamer: TwitchStreamer, snapshot: TwitchStreamSnapshot): MessageEmbed {
        val name = streamer.displayName.ifBlank { streamer.loginName }
        val url = streamUrl(streamer)
        val values = mapOf(
            "streamer.name" to name,
            "streamer.login" to streamer.loginName,
            "streamer.avatar" to streamer.profileImageUrl,
            "stream.title" to snapshot.title.ifBlank { "$name ist live" },
            "stream.game" to snapshot.gameName,
            "stream.viewers" to snapshot.viewerCount.toString(),
            "stream.url" to url,
            "stream.preview" to previewUrl(snapshot),
        )
        return templates.embed(DiscordMessageKind.TWITCH_LIVE, values, url)
    }

    /**
     * Twitch serves an updated preview under the same address, but Discord caches it — without the
     * cache buster the preview freezes at its first state.
     */
    private fun previewUrl(snapshot: TwitchStreamSnapshot): String {
        if (snapshot.thumbnailUrl.isBlank()) return ""
        val separator = if (snapshot.thumbnailUrl.contains('?')) "&" else "?"
        return "${snapshot.thumbnailUrl}${separator}t=${Instant.now().epochSecond}"
    }

    /** Placeholders: `{displayName}`, `{loginName}`, `{title}`, `{game}`, `{url}`, `{viewers}`. */
    fun renderTemplate(
        template: String,
        streamer: TwitchStreamer,
        snapshot: TwitchStreamSnapshot,
    ): String = template
        .replace("{displayName}", streamer.displayName.ifBlank { streamer.loginName })
        .replace("{loginName}", streamer.loginName)
        .replace("{title}", snapshot.title)
        .replace("{game}", snapshot.gameName)
        .replace("{url}", streamUrl(streamer))
        .replace("{viewers}", snapshot.viewerCount.toString())
}
