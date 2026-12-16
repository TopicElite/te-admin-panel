package de.topicelite.admin_panel.discord.listeners

import de.topicelite.admin_panel.discord.texts.CommandTexts
import de.topicelite.admin_panel.modules.PanelModules
import de.topicelite.admin_panel.services.plane.TicketPlaneIds
import net.dv8tion.jda.api.interactions.DiscordLocale
import net.dv8tion.jda.api.interactions.commands.Command
import net.dv8tion.jda.api.interactions.commands.build.SlashCommandData
import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Only the commands of active modules are registered with Discord. */
class SlashCommandsTest {

    private fun names(vararg enabled: String) = SlashCommands.forModules { it in enabled }.map { it.name }.toSet()

    @Test
    fun `all modules on registers the full set`() {
        val all = SlashCommands.forModules { true }

        assertEquals(
            setOf("Open in panel", "help", "voice", "ticket", "template-post", "plane", "mod", "Discord sanction", "Add note", "Sanction", "Attach to Plane"),
            all.map { it.name }.toSet(),
        )
        val ticket = all.single { it.name == "ticket" } as SlashCommandData
        assertTrue(ticket.subcommands.any { it.name == "plane" })
    }

    @Test
    fun `switched-off modules register no commands`() {
        assertEquals(setOf("Open in panel", "help"), names())
    }

    @Test
    fun `commands follow their own module`() {
        val tickets = names(PanelModules.TICKETS.key)
        assertTrue("ticket" in tickets)
        assertFalse("plane" in tickets)
        assertFalse("Attach to Plane" in tickets)

        val ticket = SlashCommands.forModules { it == PanelModules.TICKETS.key }.single { it.name == "ticket" } as SlashCommandData
        assertFalse(ticket.subcommands.any { it.name == "plane" }, "/ticket plane needs Plane")

        val sanctions = names(PanelModules.DISCORD_SANCTIONS.key)
        assertTrue("mod" in sanctions && "Discord sanction" in sanctions)
        assertFalse("Add note" in sanctions, "the note menu needs the notes module")
    }

    @Test
    fun `every module that changes the set triggers a new registration`() {
        val withoutEach = SlashCommands.MODULES.map { off -> SlashCommands.forModules { it != off }.size }
        assertTrue(withoutEach.all { it < SlashCommands.forModules { true }.size })
    }

    @Test
    fun `commands carry English base texts and German localizations`() {
        val all = SlashCommands.forModules { true }
        all.filter { it.type == Command.Type.SLASH }.map { it as SlashCommandData }.forEach { command ->
            assertFalse(command.description.startsWith("bot."), "description of /${command.name} is a key")
            assertTrue(command.descriptionLocalizations.get(DiscordLocale.GERMAN) != null, "/${command.name} has no German description")
            command.subcommands.forEach { sub ->
                assertTrue(sub.descriptionLocalizations.get(DiscordLocale.GERMAN) != null, "/${command.name} ${sub.name} has no German description")
            }
        }
        // Context menus: the base name is the English text of the key, German comes as localization
        val menus = all.filter { it.type != Command.Type.SLASH }
        assertEquals(5, menus.size)
        menus.forEach { assertTrue(it.nameLocalizations.get(DiscordLocale.GERMAN) != null, "menu ${it.name} has no German name") }
        assertEquals("Im Panel öffnen", menus.single { it.name == SlashCommands.USER_IN_PANEL }.nameLocalizations.get(DiscordLocale.GERMAN))
        assertEquals(SlashCommands.USER_IN_PANEL, CommandTexts.english("bot.command.menu.in-panel"))
        assertEquals(DiscordModerationContextListener.USER_SANCTION, CommandTexts.english("bot.command.menu.sanction-user"))
        assertEquals(DiscordModerationContextListener.USER_NOTE, CommandTexts.english("bot.command.menu.note"))
        assertEquals(DiscordModerationContextListener.MESSAGE_SANCTION, CommandTexts.english("bot.command.menu.sanction-message"))
        assertEquals(TicketPlaneIds.ATTACH_MENU, CommandTexts.english("bot.command.menu.attach-plane"))

        val ticket = all.single { it.name == "ticket" } as SlashCommandData
        assertEquals("intern", ticket.subcommands.single { it.name == "internal" }.nameLocalizations.get(DiscordLocale.GERMAN))
        val mod = all.single { it.name == "mod" } as SlashCommandData
        assertEquals(setOf("timeout", "timeout-remove", "ban", "unban"), mod.subcommands.map { it.name }.toSet())
        assertEquals("bann", mod.subcommands.single { it.name == "ban" }.nameLocalizations.get(DiscordLocale.GERMAN))
    }
}
