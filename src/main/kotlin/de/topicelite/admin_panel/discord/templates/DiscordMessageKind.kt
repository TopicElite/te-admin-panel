package de.topicelite.admin_panel.discord.templates

import de.topicelite.admin_panel.discord.templates.Placeholders.GLOBAL
import de.topicelite.admin_panel.discord.templates.Placeholders.PING
import de.topicelite.admin_panel.discord.templates.Placeholders.PLAYER
import de.topicelite.admin_panel.discord.templates.Placeholders.REASON
import de.topicelite.admin_panel.discord.templates.Placeholders.STAFF
import de.topicelite.admin_panel.discord.templates.Placeholders.UNTIL
import de.topicelite.admin_panel.discord.templates.Placeholders.of

/**
 * Register of the Discord messages with a template: placeholders and look of the neutral default per kind
 * ([TemplateKind]); the default texts per language are in `discord-templates/defaults*.properties` ([TemplateTexts]).
 */
enum class DiscordMessageKind(
    override val group: TemplateGroup,
    override val hinted: Boolean,
    ownPlaceholders: List<TemplatePlaceholder>,
    override val style: MessageTemplate,
) : TemplateKind {
    CHANGELOG(
        TemplateGroup.CHANGELOG_DEPLOY, hinted = true,
        of("changelog.date", "02.12.2026 / 14 Uhr") +
            of("ping", "<@&123456789012345678>", variant = "changelog"),
        look("#00b600", thumbnailUrl = "{panel.logo}", footerTimestamp = false),
    ),
    DEPLOY_REQUEST(
        TemplateGroup.CHANGELOG_DEPLOY, hinted = true,
        of("author.name", "beispiel_dev") +
            of("category", "📜 Script") +
            of("category.emoji", "📜") +
            of("change.type", "🆕 Hinzugefügt") +
            of("changelog.lines", "- Neue Funktion\n- Fehler behoben"),
        look("#5865f2"),
    ),
    MAINTENANCE_ON(
        TemplateGroup.OPERATIONS, hinted = false,
        STAFF + of("info", "Wir sind gleich zurück."),
        look("#f59e0b"),
    ),
    MAINTENANCE_OFF(
        TemplateGroup.OPERATIONS, hinted = false, STAFF,
        look("#22c55e"),
    ),
    PLAYER_BANNED(
        TemplateGroup.SANCTIONS, hinted = true,
        PLAYER + STAFF + REASON + DELAYED,
        look("#dc2626"),
    ),
    PLAYER_TEMP_BANNED(
        TemplateGroup.SANCTIONS, hinted = true,
        PLAYER + STAFF + REASON + UNTIL + DELAYED,
        look("#dc2626"),
    ),
    PLAYER_WARNED(
        TemplateGroup.SANCTIONS, hinted = true,
        PLAYER + STAFF + REASON,
        look("#e69138"),
    ),
    DISCORD_TIMEOUT(
        TemplateGroup.SANCTIONS, hinted = true,
        DISCORD_SANCTION_PLACEHOLDERS,
        look("#e69138"),
    ),
    DISCORD_BAN(
        TemplateGroup.SANCTIONS, hinted = true,
        DISCORD_SANCTION_PLACEHOLDERS,
        look("#dc2626"),
    ),
    DISCORD_SANCTION_REVOKED(
        TemplateGroup.SANCTIONS, hinted = false,
        PLAYER + STAFF + REASON + of("sanction", "Discord-Timeout"),
        look("#16a34a"),
    ),
    MASS_UNBAN(
        TemplateGroup.SANCTIONS, hinted = true,
        MASS_UNBAN_PLACEHOLDERS + REASON + of("detections", "Beispiel-Erkennung") +
            of("players", "12") +
            of("failed", "⚠️ **2** Spieler sind beim Anti-Cheat noch gebannt (siehe Panel)."),
        look("#2ecc71"),
    ),
    MASS_UNBAN_UNDONE(
        TemplateGroup.SANCTIONS, hinted = false, MASS_UNBAN_PLACEHOLDERS,
        look("#dc2626"),
    ),
    NOTICE_WARN(
        TemplateGroup.PLAYER_NOTICES, hinted = true,
        PLAYER + REASON + of("warn.type", "verwarnt"),
        look("#ffa600", footerTimestamp = false),
    ),
    NOTICE_TEMP_BAN(
        TemplateGroup.PLAYER_NOTICES, hinted = true,
        PLAYER + REASON + UNTIL,
        look("#ff0000", footerTimestamp = false),
    ),
    NOTICE_BAN(
        TemplateGroup.PLAYER_NOTICES, hinted = true, PLAYER + REASON,
        look("#ff0000", footerTimestamp = false),
    ),
    NOTICE_UNBAN(
        TemplateGroup.PLAYER_NOTICES, hinted = true,
        PLAYER + REASON,
        look("#2ecc71", footerTimestamp = false),
    ),
    NOTICE_TICKET_REPLY(
        TemplateGroup.PLAYER_NOTICES, hinted = true,
        PLAYER + of("ticket.number", "42") + of("message", "Dein Fehler ist behoben.") +
            of("staff.name", "beispiel_admin", variant = "notice-ticket-reply"),
        look("#2ecc71", footerTimestamp = false),
    ),
    SECURITY_BAN(
        TemplateGroup.SECURITY, hinted = true,
        PLAYER + REASON + of("details", "**Erkannte Server:** 2"),
        look("#ff9900", footerTimestamp = false),
    ),
    PLAYER_FLAGGED(
        TemplateGroup.SECURITY, hinted = false, PLAYER + FINDINGS,
        look("#ffcc00"),
    ),
    PLAYER_BLOCKED(
        TemplateGroup.SECURITY, hinted = false, PLAYER + FINDINGS,
        look("#ff6600"),
    ),
    OBSERVATION_STARTED(
        TemplateGroup.SECURITY, hinted = false, PLAYER + STAFF + REASON + PING,
        look("#3498db"),
    ),
    OBSERVATION_ONLINE(
        TemplateGroup.SECURITY, hinted = false,
        PLAYER + PING + of("fivem.id", "17"),
        look("#eb4f09"),
    ),
    CHEATERSTATS_TOKEN_EXPIRED(
        TemplateGroup.SECURITY, hinted = false, emptyList(),
        look("#ff0000"),
    ),
    CHEATERSTATS_TOKEN_EXPIRING(
        TemplateGroup.SECURITY, hinted = false, of("days", "7"),
        look("#ff8000"),
    ),
    CHEATERSTATS_QUOTA(
        TemplateGroup.SECURITY, hinted = true,
        of("state", "wird knapp") + of("usage", "85,0 % (850 / 1000)") +
            of("remaining", "150") + of("reset", "01.01.2027"),
        look("#ff8000"),
    ),
    CHEATERSTATS_UNAVAILABLE(
        TemplateGroup.SECURITY, hinted = false, emptyList(),
        look("#ff8000"),
    ),
    CHEATERSTATS_RESTORED(
        TemplateGroup.SECURITY, hinted = false, emptyList(),
        look("#2ecc71"),
    ),
    CHEATERSTATS_API_ERROR(
        TemplateGroup.SECURITY, hinted = true,
        of("details", "**Endpunkt:** Spieler (`/players`)\n**Fehler:** Zeitüberschreitung", variant = "cheaterstats-api-error") +
            of("hint", "Prüfe den Token in den Einstellungen."),
        look("#dc2626"),
    ),
    VOICE_SUPPORT_WAITING(
        TemplateGroup.SUPPORT, hinted = true,
        VOICE_PLACEHOLDERS,
        look("#00ff00", thumbnailUrl = "{player.avatar}", footerTimestamp = false),
    ),
    VOICE_SUPPORT_REMINDER(
        TemplateGroup.SUPPORT, hinted = true,
        VOICE_PLACEHOLDERS + of("minutes", "5"),
        look("#ffa500", thumbnailUrl = "{player.avatar}", footerTimestamp = false),
    ),
    TICKET_OPENED(
        TemplateGroup.SUPPORT, hinted = true,
        of("ticket.number", "0042", variant = "ticket-opened") + of("category", "Allgemeiner Support", variant = "ticket-opened") +
            of("player.mention", "<@123456789012345678>", variant = "ticket-opened"),
        look("#3498db", footerTimestamp = false),
    ),
    TICKET_CLOSED(
        TemplateGroup.SUPPORT, hinted = true,
        of("staff.mention", "<@123456789012345678>", variant = "ticket-closed") + REASON,
        look("#e74c3c", footerTimestamp = false),
    ),
    TICKET_CLOSE_REQUEST(
        TemplateGroup.SUPPORT, hinted = true,
        of("player.mention", "<@123456789012345678>", variant = "ticket-opened") + REASON,
        look("#e67e22", footerTimestamp = false),
    ),
    TICKET_REOPENED(
        TemplateGroup.TICKET_FLOW, hinted = false, REASON,
        look("#2ecc71", footerTimestamp = false),
    ),
    TICKET_CLAIMED(
        TemplateGroup.TICKET_FLOW, hinted = false,
        of("staff.mention", "<@123456789012345678>", variant = "ticket-claimed") + REASON,
        look("#3498db", footerTimestamp = false),
    ),
    TICKET_UNCLAIMED(
        TemplateGroup.TICKET_FLOW, hinted = false, emptyList(),
        look("#95a5a6", footerTimestamp = false),
    ),
    TICKET_MEMBER_ADDED(
        TemplateGroup.TICKET_FLOW, hinted = false, TICKET_TARGET,
        look("#2ecc71", footerTimestamp = false),
    ),
    TICKET_MEMBER_REMOVED(
        TemplateGroup.TICKET_FLOW, hinted = false, TICKET_TARGET,
        look("#e74c3c", footerTimestamp = false),
    ),
    TICKET_TRANSFERRED(
        TemplateGroup.TICKET_FLOW, hinted = false,
        of("category", "Allgemeiner Support", variant = "ticket-transferred") +
            of("ping", "<@&123456789012345678>", variant = "ticket-transferred"),
        look("#1ae4eb", footerTimestamp = false),
    ),
    TICKET_AUTOCLOSE_PLANNED(
        TemplateGroup.TICKET_FLOW, hinted = false, CLOSE_AT,
        look("#e67e22", footerTimestamp = false),
    ),
    TICKET_AUTOCLOSE_CANCELLED(
        TemplateGroup.TICKET_FLOW, hinted = false, emptyList(),
        look("#2ecc71", footerTimestamp = false),
    ),
    TICKET_AUTOCLOSE_REMINDER(
        TemplateGroup.TICKET_FLOW, hinted = true,
        CREATOR + CLOSE_AT,
        look("#e67e22", footerTimestamp = false),
    ),
    TICKET_AUTOCLOSE_SOON(
        TemplateGroup.TICKET_FLOW, hinted = true, CREATOR + REMAINING,
        look("#e67e22", footerTimestamp = false),
    ),
    TICKET_AUTOCLOSE_URGENT(
        TemplateGroup.TICKET_FLOW, hinted = true, CREATOR + REMAINING,
        look("#e74c3c", footerTimestamp = false),
    ),
    TICKET_CLOSE_REQUEST_CANCELLED(
        TemplateGroup.TICKET_FLOW, hinted = false, emptyList(),
        look("#2ecc71", footerTimestamp = false),
    ),
    TICKET_CLOSE_REQUEST_REJECTED(
        TemplateGroup.TICKET_FLOW, hinted = true,
        CREATOR + of("open.points", "> Mein Auto fehlt noch"),
        look("#e67e22", footerTimestamp = false),
    ),
    TICKET_DELETING(
        TemplateGroup.TICKET_FLOW, hinted = false, REASON,
        look("#e74c3c", footerTimestamp = false),
    ),
    RATING_TICKET(
        TemplateGroup.SUPPORT, hinted = true,
        CREATOR + of("ticket.label", "#0042 (Allgemeiner Support)") + SUPPORTERS + DEADLINE,
        look("#f1c40f", footerTimestamp = false),
    ),
    RATING_VOICE(
        TemplateGroup.SUPPORT, hinted = true,
        CREATOR + SUPPORTERS + DEADLINE,
        look("#f1c40f", footerTimestamp = false),
    ),
    HELP(
        TemplateGroup.SUPPORT, hinted = true, emptyList(),
        look("#5865f2", footerTimestamp = false),
    ),
    PLANE_HANDOVER(
        TemplateGroup.INTEGRATIONS, hinted = true,
        CREATOR + of("staff.name", "beispiel_admin", variant = "plane-handover"),
        look("#5865f2", footerTimestamp = false),
    ),
    PLANE_REPLY(
        TemplateGroup.INTEGRATIONS, hinted = true,
        CREATOR + of("message", "Ich habe den Fehler behoben.", variant = "plane-reply") + of("staff.name", "beispiel_admin", variant = "plane-reply"),
        look("#2ecc71", footerTimestamp = false),
    ),
    REPORT_SNAPSHOT(
        TemplateGroup.INTEGRATIONS, hinted = true,
        of("report.id", "17") + of("reporter", "Max Mustermann (ID 12) · beispiel (`123456789012345678`)") +
            of("topic", "VDM am Würfelpark") + of("report.time", "02.12.2026 20:15 · Hauptserver") +
            of("area", "50 m · Bucket 0 · 4 Spieler erfasst") + of("position", "x 120 · y -830 · z 30"),
        look("#f0b232", footerTimestamp = false),
    ),
    TWITCH_LIVE(
        TemplateGroup.INTEGRATIONS, hinted = true,
        of("streamer.name", "Beispiel") + of("streamer.login", "beispiel") +
            of("streamer.avatar", "https://static-cdn.jtvnw.net/jtv_user_pictures/x-profile_image-300x300.png") +
            of("stream.title", "Abendrunde") + of("stream.game", "Grand Theft Auto V") +
            of("stream.viewers", "42") + of("stream.url", "https://twitch.tv/beispiel") +
            of("stream.preview", "https://static-cdn.jtvnw.net/previews-ttv/live_user_beispiel-1280x720.jpg"),
        look("#5f10f5", thumbnailUrl = "{streamer.avatar}", imageUrl = "{stream.preview}"),
    ),

    // Drafts of the faction announcements: the panel fills title and text into the announcement dialog, the team can
    // still change them before saving; the colour of the post comes from the kind of announcement.
    FACTION_WARN(
        TemplateGroup.FACTIONS, hinted = true,
        FACTION + of("warn.label", "3. Fraktionswarn") + REASON + of("warn.days", "14") + of("warn.until", "16.12.2026"),
        look("#e69138", footerTimestamp = false),
    ),
    FACTION_DISSOLUTION(
        TemplateGroup.FACTIONS, hinted = true,
        FACTION + REASON,
        look("#dc2626", footerTimestamp = false),
    ),
    FACTION_FOUNDING(
        TemplateGroup.FACTIONS, hinted = true,
        FACTION + of("trial.days", "14") + of("protection.until", "09.12.2026"),
        look("#16a34a", footerTimestamp = false),
    ),
    FACTION_ALLIANCE(
        TemplateGroup.FACTIONS, hinted = true,
        of("faction.a", "Ballas") + of("faction.b", "Vagos") +
            of("alliance.state", "eingereicht **01.12.2026** · genehmigt **03.12.2026**") +
            of("conditions", "Gegenseitige Unterstützung bei Gebietskonflikten") + REASON,
        look("#5865f2", footerTimestamp = false),
    ),
    ;

    override val medium: TemplateMedium get() = TemplateMedium.DISCORD

    override val placeholders: List<TemplatePlaceholder> = GLOBAL + ownPlaceholders
}

private val FACTION = of("faction.name", "Ballas")

private val DELAYED = of("delayed", "Nachgeliefert, eigentlich um <t:1767225600:f> (Panel war nicht erreichbar)")

private val FINDINGS = of("findings", "- Konto jünger als 30 Tage")

private val DISCORD_SANCTION_PLACEHOLDERS = PLAYER + STAFF + REASON + UNTIL +
    of("source", "Panel") +
    of("details", "", variant = "discord-sanction")

private val MASS_UNBAN_PLACEHOLDERS = STAFF + of("action.id", "7") + of("bans", "15")

private val VOICE_PLACEHOLDERS = PING +
    of("player.mention", "<@123456789012345678>", variant = "voice") +
    of("player.id", "123456789012345678", variant = "voice") +
    of("player.name", "Beispiel", variant = "voice") +
    of("player.avatar", "https://cdn.discordapp.com/embed/avatars/0.png") +
    of("player.joined", "01.01.2026") +
    of("channel.name", "Support-Warteraum") +
    of("channel.mention", "<#123456789012345678>")

private val CREATOR = of("player.mention", "<@123456789012345678>", variant = "creator")

private val TICKET_TARGET = of("target", "<@123456789012345678>")

private val CLOSE_AT = of("close.at", "05.12.2026 18:00:00")

private val REMAINING = of("remaining", "3 Stunden", variant = "ticket")

private val SUPPORTERS = of("supporters", "beispiel_admin")

private val DEADLINE = of("deadline", "<t:1767225600:R>")

