package de.topicelite.admin_panel.discord.services

import de.topicelite.admin_panel.i18n.UiMessage
import de.topicelite.admin_panel.discord.gateway.DiscordGateway
import net.dv8tion.jda.api.entities.Guild
import net.dv8tion.jda.api.entities.Member
import net.dv8tion.jda.api.entities.User
import net.dv8tion.jda.api.utils.MarkdownSanitizer
import org.springframework.stereotype.Service
import java.time.Instant

/**
 * Werte für die Platzhalter einer Nachricht. Ohne User (Panels, [DiscordPlaceholderService.guildContext])
 * sind [userId]/[accountCreatedEpoch] `null` und die Namen leer.
 */
data class PlaceholderContext(
    val userId: Long?,
    val userName: String,
    val displayName: String,
    val avatarUrl: String,
    val accountCreatedEpoch: Long?,
    val serverName: String,
    val memberCount: Int,
)

/**
 * Ersetzt `{user}`, `{server}` & Co. in Begrüßung, Verifizierungs-Antworten und Panels.
 * Die Logik steckt rein in [render] (Companion) — testbar ohne Spring und JDA-Mocks.
 */
@Service
class DiscordPlaceholderService(
    private val discordGateway: DiscordGateway,
) {
    private val guild: Guild get() = discordGateway.requireGuild()

    fun contextFor(member: Member): PlaceholderContext = PlaceholderContext(
        userId = member.idLong,
        userName = member.user.name,
        displayName = member.effectiveName,
        avatarUrl = member.effectiveAvatarUrl,
        accountCreatedEpoch = member.user.timeCreated.toEpochSecond(),
        serverName = member.guild.name,
        memberCount = member.guild.memberCount,
    )

    /** Für den Abschied — das Mitglied ist dann schon weg, es bleibt nur der User. */
    fun contextFor(user: User): PlaceholderContext = PlaceholderContext(
        userId = user.idLong,
        userName = user.name,
        displayName = user.effectiveName,
        avatarUrl = user.effectiveAvatarUrl,
        accountCreatedEpoch = user.timeCreated.toEpochSecond(),
        serverName = guild.name,
        memberCount = guild.memberCount,
    )

    /** Ohne User (Panels): `{user_avatar}` wird zum Server-Icon, damit ein Thumbnail nicht leer bleibt. */
    fun guildContext(): PlaceholderContext = PlaceholderContext(
        userId = null,
        userName = "",
        displayName = "",
        avatarUrl = guild.iconUrl ?: "",
        accountCreatedEpoch = null,
        serverName = guild.name,
        memberCount = guild.memberCount,
    )

    fun apply(text: String, ctx: PlaceholderContext): String = render(text, ctx)

    companion object {
        /** Token + Beschreibung für die Platzhalter-Tabelle im Panel. */
        val PLACEHOLDERS: List<Pair<String, UiMessage>> = listOf(
            "{user}" to UiMessage("discord-admin.placeholder.user"),
            "{user_name}" to UiMessage("discord-admin.placeholder.user-name"),
            "{user_display}" to UiMessage("discord-admin.placeholder.user-display"),
            "{user_id}" to UiMessage("discord-admin.placeholder.user-id"),
            "{user_avatar}" to UiMessage("discord-admin.placeholder.user-avatar"),
            "{server}" to UiMessage("discord-admin.placeholder.server"),
            "{member_count}" to UiMessage("discord-admin.placeholder.member-count"),
            "{account_age}" to UiMessage("discord-admin.placeholder.account-age"),
            "{account_created}" to UiMessage("discord-admin.placeholder.account-created"),
            "{date}" to UiMessage("discord-admin.placeholder.date"),
        )

        private val TOKEN = Regex("\\{([a-z_]+)}")

        /**
         * Ersetzt alle bekannten Tokens in **einem** Durchgang — ein Name wie „{server}" wird also
         * nicht noch einmal ersetzt. Unbekannte Tokens bleiben stehen. Namen werden
         * Markdown-escaped, damit „**Fett**" im Namen nichts formatiert.
         */
        fun render(text: String, ctx: PlaceholderContext, nowEpoch: Long = Instant.now().epochSecond): String {
            if (!text.contains('{')) return text
            return TOKEN.replace(text) { match ->
                when (match.groupValues[1]) {
                    "user" -> ctx.userId?.let { "<@$it>" } ?: escape(ctx.displayName)
                    "user_name" -> escape(ctx.userName)
                    "user_display" -> escape(ctx.displayName)
                    "user_id" -> ctx.userId?.toString() ?: ""
                    "user_avatar" -> ctx.avatarUrl
                    "server" -> ctx.serverName
                    "member_count" -> ctx.memberCount.toString()
                    "account_age" -> ctx.accountCreatedEpoch?.let { "<t:$it:R>" } ?: ""
                    "account_created" -> ctx.accountCreatedEpoch?.let { "<t:$it:D>" } ?: ""
                    "date" -> "<t:$nowEpoch:D>"
                    else -> match.value
                }
            }
        }

        private fun escape(value: String): String = if (value.isEmpty()) value else MarkdownSanitizer.escape(value)
    }
}
