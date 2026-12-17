package de.topicelite.admin_panel.discord.services

import de.topicelite.admin_panel.discord.texts.BotTexts
import de.topicelite.admin_panel.i18n.PanelLanguage
import net.dv8tion.jda.api.Permission
import java.time.OffsetDateTime
import java.time.ZoneOffset
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * The pure formatting functions of the Discord logs. An error here lands unchecked in every log
 * channel; above all permission diffs and truncation must be right.
 */
class DiscordLogFormatterTest {

    private val bot = BotTexts.fixed(PanelLanguage.GERMAN)

    private val t0: OffsetDateTime = OffsetDateTime.of(2026, 10, 1, 12, 0, 0, 0, ZoneOffset.UTC)

    // ── auditChangeLines ─────────────────────────────────────────────────────

    @Test
    fun `aenderung alt nach neu mit deutschem Label`() {
        val lines = DiscordLogFormatter.auditChangeLines(bot, mapOf("name" to ("alt" to "neu")))
        assertEquals(listOf("**Name:** alt → neu"), lines)
    }

    @Test
    fun `unveraenderte Werte und id fallen weg`() {
        val lines = DiscordLogFormatter.auditChangeLines(
            bot,
            mapOf("topic" to ("gleich" to "gleich"), "id" to ("1" to "2")),
        )
        assertTrue(lines.isEmpty())
    }

    @Test
    fun `neu angelegt zeigt nur den neuen Wert, entfernt zeigt Strich`() {
        val lines = DiscordLogFormatter.auditChangeLines(
            bot,
            mapOf("name" to (null to "neu"), "topic" to ("weg" to null)),
        )
        assertEquals(listOf("**Name:** neu", "**Thema:** weg → —"), lines)
    }

    @Test
    fun `unbekannter Schluessel erscheint roh`() {
        val lines = DiscordLogFormatter.auditChangeLines(bot, mapOf("foo_bar" to (1 to 2)))
        assertEquals(listOf("**foo_bar:** 1 → 2"), lines)
    }

    @Test
    fun `bekannte Schluessel kommen in fester Reihenfolge`() {
        val lines = DiscordLogFormatter.auditChangeLines(
            bot,
            linkedMapOf("nsfw" to (false to true), "name" to ("a" to "b")),
        )
        assertEquals(listOf("**Name:** a → b", "**NSFW:** nein → ja"), lines)
    }

    @Test
    fun `kanal-ids werden zu Erwaehnungen, Farben zu Hex, Slowmode in Sekunden`() {
        val lines = DiscordLogFormatter.auditChangeLines(
            bot,
            linkedMapOf(
                "parent_id" to ("111" to "222"),
                "color" to (0 to 0x2ECC71),
                "rate_limit_per_user" to (0 to 10),
            ),
        )
        assertEquals(
            listOf("**Kategorie:** <#111> → <#222>", "**Slowmode:** aus → 10 s", "**Farbe:** #000000 → #2ECC71"),
            lines,
        )
    }

    @Test
    fun `rollenlisten aus add und remove werden zu Rollen-Erwaehnungen`() {
        val lines = DiscordLogFormatter.auditChangeLines(
            bot,
            linkedMapOf(
                "\$add" to (null to listOf(mapOf("id" to "5", "name" to "Bürger"))),
                "\$remove" to (null to listOf(mapOf("id" to "6", "name" to "Gast"), mapOf("id" to "7", "name" to "X"))),
            ),
        )
        assertEquals(listOf("**Hinzugefügt:** <@&5>", "**Entfernt:** <@&6>, <@&7>"), lines)
    }

    @Test
    fun `rechte-bitfelder werden als Diff ausgegeben`() {
        val old = Permission.VIEW_CHANNEL.rawValue.toString()
        val new = (Permission.VIEW_CHANNEL.rawValue or Permission.MESSAGE_SEND.rawValue).toString()
        val lines = DiscordLogFormatter.auditChangeLines(bot, mapOf("permissions" to (old to new)))
        assertEquals(listOf("**Rechte:** + Nachrichten senden"), lines)
    }

    @Test
    fun `hash-schluessel zeigen nur geaendert`() {
        val lines = DiscordLogFormatter.auditChangeLines(bot, mapOf("icon_hash" to ("abc" to "def")))
        assertEquals(listOf("**Icon:** geändert"), lines)
    }

    @Test
    fun `lange werte werden auf 300 Zeichen gekuerzt`() {
        val lines = DiscordLogFormatter.auditChangeLines(bot, mapOf("topic" to (null to "x".repeat(500))))
        val value = lines.single().removePrefix("**Thema:** ")
        assertEquals(DiscordLogFormatter.MAX_VALUE, value.length)
        assertTrue(value.endsWith("…"))
    }

    // ── permissionDiff ───────────────────────────────────────────────────────

    @Test
    fun `permissionDiff nennt hinzugefuegte und entfernte Rechte`() {
        val old = Permission.MESSAGE_SEND.rawValue or Permission.KICK_MEMBERS.rawValue
        val new = Permission.MESSAGE_SEND.rawValue or Permission.BAN_MEMBERS.rawValue
        assertEquals(listOf("+ Mitglieder bannen", "− Mitglieder kicken"), DiscordLogFormatter.permissionDiff(bot, old, new))
    }

    @Test
    fun `permissionDiff mit null und gleichen Werten`() {
        assertEquals(listOf("+ Administrator"), DiscordLogFormatter.permissionDiff(bot, null, Permission.ADMINISTRATOR.rawValue))
        assertTrue(DiscordLogFormatter.permissionDiff(bot, 8L, 8L).isEmpty())
        assertTrue(DiscordLogFormatter.permissionDiff(bot, null, null).isEmpty())
    }

    @Test
    fun `permissionDiff nennt Bit 28 nur einmal`() {
        val diff = DiscordLogFormatter.permissionDiff(bot, 0L, Permission.MANAGE_ROLES.rawValue)
        assertEquals(listOf("+ Rollen/Berechtigungen verwalten"), diff)
    }

    // ── duration ─────────────────────────────────────────────────────────────

    @Test
    fun `duration zeigt groesste Einheit plus naechste`() {
        assertEquals("3 Tage 4 Std.", DiscordLogFormatter.duration(bot, t0, t0.plusDays(3).plusHours(4).plusMinutes(5)))
        assertEquals("1 Tag", DiscordLogFormatter.duration(bot, t0, t0.plusDays(1).plusMinutes(5)))
        assertEquals("5 Std. 12 Min.", DiscordLogFormatter.duration(bot, t0, t0.plusHours(5).plusMinutes(12)))
        assertEquals("12 Min.", DiscordLogFormatter.duration(bot, t0, t0.plusMinutes(12)))
        assertEquals("2 Jahre 14 Tage", DiscordLogFormatter.duration(bot, t0, t0.plusDays(2 * 365 + 14)))
    }

    @Test
    fun `duration unter einer Minute und rueckwaerts`() {
        assertEquals("unter 1 Min.", DiscordLogFormatter.duration(bot, t0, t0.plusSeconds(30)))
        assertEquals("2 Std.", DiscordLogFormatter.duration(bot, t0.plusHours(2), t0))
    }

    // ── truncate / codeBlockSafe / quote ─────────────────────────────────────

    @Test
    fun `truncate laesst kurze Texte unveraendert und kuerzt lange mit Ellipse`() {
        assertEquals("abc", DiscordLogFormatter.truncate("abc", 3))
        assertEquals("ab…", DiscordLogFormatter.truncate("abcd", 3))
        assertEquals("…", DiscordLogFormatter.truncate("abcd", 1))
        assertEquals("", DiscordLogFormatter.truncate("abcd", 0))
    }

    @Test
    fun `codeBlockSafe entschaerft dreifache Backticks`() {
        val safe = DiscordLogFormatter.codeBlockSafe("a ```x``` b")
        assertFalse(safe.contains("```"))
        assertEquals("a `", safe.substring(0, 3))
    }

    @Test
    fun `quote setzt jede Zeile als Zitat`() {
        assertEquals("> a\n> b", DiscordLogFormatter.quote(bot, "a\nb"))
        assertEquals("> _leer_", DiscordLogFormatter.quote(bot, "  "))
    }
}
