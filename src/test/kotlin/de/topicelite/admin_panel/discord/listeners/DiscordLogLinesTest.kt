package de.topicelite.admin_panel.discord.listeners

import de.topicelite.admin_panel.discord.entities.DiscordCachedMessage
import de.topicelite.admin_panel.discord.enums.DiscordLogEventType
import de.topicelite.admin_panel.discord.texts.BotTexts
import de.topicelite.admin_panel.i18n.PanelLanguage
import net.dv8tion.jda.api.audit.ActionType
import net.dv8tion.jda.api.entities.channel.ChannelType
import java.time.LocalDateTime
import kotlin.test.Test
import kotlin.test.assertEquals

/** Die reinen Zeilen- und Titel-Funktionen der Discord-Logs aus Gateway und Audit-Log. */
class DiscordLogLinesTest {

    private val bot = BotTexts.fixed(PanelLanguage.GERMAN)

    @Test
    fun `geloescht von nennt Verfasser, Fremden oder unbekannt`() {
        assertEquals("**Gelöscht von:** Verfasser selbst oder unbekannt", GatewayLogLines.deleterLine(bot, null, 5))
        assertEquals("**Gelöscht von:** Verfasser selbst", GatewayLogLines.deleterLine(bot, 5, 5))
        assertEquals("**Gelöscht von:** <@7>", GatewayLogLines.deleterLine(bot, 7, 5))
    }

    @Test
    fun `massenloeschung zeigt hoechstens 15 Nachrichten und zaehlt den Rest`() {
        val start = LocalDateTime.of(2026, 12, 1, 12, 0)
        val cached = (1..20).map { i ->
            DiscordCachedMessage(messageId = i.toLong(), authorName = "a$i", content = "text $i", createdAt = start.plusMinutes(i.toLong()))
        }
        val lines = GatewayLogLines.bulkDeleteLines(bot, channelId = 9, total = 25, cached = cached)

        assertEquals("**Kanal:** <#9>", lines.first())
        assertEquals("**Anzahl:** 25 Nachrichten (20 im Cache)", lines[1])
        assertEquals(2 + GatewayLogLines.BULK_SHOWN_MAX + 1, lines.size)
        assertEquals("**a1:** text 1", lines[2])
        assertEquals("+10 weitere", lines.last())
    }

    @Test
    fun `vorher nachher mit Ersatztext`() {
        assertEquals(listOf("**Vorher:** —", "**Nachher:** neu"), GatewayLogLines.beforeAfter(bot, null, "neu", "—"))
    }

    @Test
    fun `titel des Timeouts haengt am Ereignis`() {
        assertEquals("Timeout vergeben", AuditLogTitles.title(bot, ActionType.MEMBER_UPDATE, DiscordLogEventType.MEMBER_TIMEOUT))
        assertEquals("Timeout aufgehoben", AuditLogTitles.title(bot, ActionType.MEMBER_UPDATE, DiscordLogEventType.MEMBER_TIMEOUT_REMOVED))
        assertEquals("Mitglied gebannt", AuditLogTitles.title(bot, ActionType.BAN, DiscordLogEventType.MEMBER_BAN))
    }

    @Test
    fun `kanaltyp wird lesbar`() {
        val changes: Map<String, Pair<Any?, Any?>> = mapOf("type" to (ChannelType.TEXT.id to ChannelType.VOICE.id), "name" to ("a" to "b"))
        val named = AuditLogTitles.withChannelTypeNames(bot, changes)
        assertEquals("Text" to "Sprache", named["type"])
        assertEquals("a" to "b", named["name"])
    }
}
