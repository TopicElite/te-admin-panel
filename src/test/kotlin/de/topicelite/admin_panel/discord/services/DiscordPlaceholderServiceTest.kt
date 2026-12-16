package de.topicelite.admin_panel.discord.services

import net.dv8tion.jda.api.utils.MarkdownSanitizer
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals

/**
 * `render` ist die reine Platzhalter-Logik hinter Begrüßung, Verifizierungs-Antworten und Panels.
 * Getestet ohne Spring/JDA: jedes Token, unbekannte Tokens, Kontext ohne User und das Escapen von
 * Markdown in frei wählbaren Discord-Namen.
 */
class DiscordPlaceholderServiceTest {

    private val now = 1_800_000_000L

    private val ctx = PlaceholderContext(
        userId = 123456789012345678L,
        userName = "max",
        displayName = "Max Mustermann",
        avatarUrl = "https://cdn.discordapp.com/avatars/1/a.png",
        accountCreatedEpoch = 1_600_000_000L,
        serverName = "Example Roleplay",
        memberCount = 1234,
    )

    private fun render(text: String, c: PlaceholderContext = ctx) = DiscordPlaceholderService.render(text, c, now)

    @Test
    fun `jedes Token wird ersetzt`() {
        assertEquals("<@123456789012345678>", render("{user}"))
        assertEquals("max", render("{user_name}"))
        assertEquals("Max Mustermann", render("{user_display}"))
        assertEquals("123456789012345678", render("{user_id}"))
        assertEquals("https://cdn.discordapp.com/avatars/1/a.png", render("{user_avatar}"))
        assertEquals("Example Roleplay", render("{server}"))
        assertEquals("1234", render("{member_count}"))
        assertEquals("<t:1600000000:R>", render("{account_age}"))
        assertEquals("<t:1600000000:D>", render("{account_created}"))
        assertEquals("<t:1800000000:D>", render("{date}"))
    }

    @Test
    fun `Tokens im Fliesstext und mehrfach`() {
        assertEquals(
            "Willkommen auf Example Roleplay <@123456789012345678>. Du bist Nr. 1234 – <@123456789012345678>!",
            render("Willkommen auf {server} {user}. Du bist Nr. {member_count} – {user}!"),
        )
    }

    @Test
    fun `unbekannte Tokens bleiben stehen`() {
        assertEquals("{unbekannt} und {USER} und {user", render("{unbekannt} und {USER} und {user"))
        assertEquals("Ohne Platzhalter", render("Ohne Platzhalter"))
    }

    @Test
    fun `Kontext ohne User`() {
        val guildOnly = PlaceholderContext(
            userId = null,
            userName = "",
            displayName = "",
            avatarUrl = "https://cdn.discordapp.com/icons/1/i.png",
            accountCreatedEpoch = null,
            serverName = "Example Roleplay",
            memberCount = 10,
        )
        assertEquals("", render("{user}{user_name}{user_display}{user_id}{account_age}{account_created}", guildOnly))
        assertEquals("https://cdn.discordapp.com/icons/1/i.png", render("{user_avatar}", guildOnly))
        assertEquals("Example Roleplay (10)", render("{server} ({member_count})", guildOnly))
    }

    @Test
    fun `ohne ID faellt user auf den Anzeigenamen zurueck`() {
        val noId = ctx.copy(userId = null)
        assertEquals("Max Mustermann", render("{user}", noId))
    }

    @Test
    fun `Markdown in Namen wird escaped`() {
        val markdown = ctx.copy(userName = "**Fett**", displayName = "__Unter__")
        val name = render("{user_name}", markdown)
        val display = render("{user_display}", markdown)
        assertEquals(MarkdownSanitizer.escape("**Fett**"), name)
        assertEquals(MarkdownSanitizer.escape("__Unter__"), display)
        assertNotEquals("**Fett**", name)
        assertNotEquals("__Unter__", display)
    }

    @Test
    fun `Werte werden nicht erneut ersetzt`() {
        // Ein Name, der selbst wie ein Token aussieht, darf nicht zum Servernamen werden
        val sneaky = ctx.copy(userName = "{server}")
        assertEquals("{server}", render("{user_name}", sneaky))
        // "$" im Wert ist kein Regex-Gruppenverweis
        val dollar = ctx.copy(serverName = "Server \$1")
        assertEquals("Server \$1", render("{server}", dollar))
    }

    @Test
    fun `Platzhalterliste deckt alle Tokens ab`() {
        val tokens = DiscordPlaceholderService.PLACEHOLDERS.map { it.first }
        for (token in tokens) {
            assertNotEquals(token, render(token), "Token $token wird nicht ersetzt")
        }
    }
}
