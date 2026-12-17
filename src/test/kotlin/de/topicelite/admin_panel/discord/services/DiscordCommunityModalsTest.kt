package de.topicelite.admin_panel.discord.services

import de.topicelite.admin_panel.discord.enums.DiscordRolePanelMode
import de.topicelite.admin_panel.discord.texts.BotTexts
import de.topicelite.admin_panel.i18n.PanelLanguage
import net.dv8tion.jda.api.components.Component
import net.dv8tion.jda.api.modals.Modal
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Pure modal logic of the community panels (without Spring/JDA connection): which component the
 * selection window takes per mode and role count, the layout of the rules window and the checks.
 */
class DiscordCommunityModalsTest {

    private val bot = BotTexts.fixed(PanelLanguage.GERMAN)

    private fun options(count: Int, held: Set<Int> = emptySet()) =
        (1..count).map { RoleDialogOption(it.toLong(), "Rolle $it", "", it in held) }

    private fun childType(modal: Modal): Component.Type =
        modal.components.single().asLabel().child.type

    @Test
    fun `Dialog bis 10 Rollen nutzt Haken, darueber Auswahlliste`() {
        val ten = DiscordCommunityModals.buildRoleDialog(bot, 1, DiscordRolePanelMode.DIALOG, "Rollen", "", options(10, setOf(2)))
        assertEquals(Component.Type.CHECKBOX_GROUP, childType(ten))
        val eleven = DiscordCommunityModals.buildRoleDialog(bot, 1, DiscordRolePanelMode.DIALOG, "Rollen", "", options(11, setOf(2, 3)))
        assertEquals(Component.Type.STRING_SELECT, childType(eleven))
        assertEquals("discord-admin.dialog.component.checkboxes", DiscordCommunityModals.roleDialogComponent(DiscordRolePanelMode.DIALOG, 10).key)
    }

    @Test
    fun `Dialog nur eine bis 9 Rollen als Optionsfelder mit Keine`() {
        val nine = DiscordCommunityModals.buildRoleDialog(bot, 1, DiscordRolePanelMode.DIALOG_UNIQUE, "Rollen", "", options(9))
        assertEquals(Component.Type.RADIO_GROUP, childType(nine))
        val ten = DiscordCommunityModals.buildRoleDialog(bot, 1, DiscordRolePanelMode.DIALOG_UNIQUE, "Rollen", "", options(10, setOf(4)))
        assertEquals(Component.Type.STRING_SELECT, childType(ten))
    }

    @Test
    fun `Dialog mit 20 Rollen und allen vorab gewaehlt baut`() {
        val all = (1..20).toSet()
        val modal = DiscordCommunityModals.buildRoleDialog(bot, 7, DiscordRolePanelMode.DIALOG, "Rollen", "", options(20, all))
        assertEquals(DiscordCommunityIds.roleDialogModal(7), modal.id)
        assertTrue(modal.id.length <= Modal.MAX_ID_LENGTH)
    }

    @Test
    fun `Regel-Fenster mit Kontrollfrage hat drei Elemente`() {
        val rules = VerificationRules(
            enabled = true, fallback = true, title = "Server-Regeln", text = "1. Respekt",
            checkboxText = "Ich akzeptiere", question = "Was ist verboten?", correctAnswer = "Werbung",
            wrongAnswers = listOf("Nichts", "Alles"),
        )
        val modal = DiscordCommunityModals.buildRulesModal(bot, rules)
        assertEquals(3, modal.components.size)
        assertTrue(modal.components.size <= Modal.MAX_COMPONENTS)
    }

    @Test
    fun `Pruefung meldet zu viele falsche Antworten und doppelte`() {
        val tooMany = DiscordCommunityModals.validateRules(true, "T", "Regeln", "ok", "Frage?", "A", (1..10).map { "F$it" })
        assertTrue(tooMany.any { it.key == "discord-admin.rules.error.wrong-answers" })
        val dup = DiscordCommunityModals.validateRules(true, "T", "Regeln", "ok", "Frage?", "A", listOf("a"))
        assertTrue(dup.any { it.key == "discord-admin.rules.error.answer-duplicate" })
        assertTrue(DiscordCommunityModals.validateRules(false, "T", "", "ok", "", "", emptyList()).isEmpty())
    }

    @Test
    fun `Antwort-Vergleich ignoriert Gross- und Kleinschreibung`() {
        assertTrue(DiscordCommunityModals.isCorrectAnswer(" werbung ", "Werbung"))
        assertEquals(DiscordCommunityModals.answerToken("Werbung"), DiscordCommunityModals.answerToken("werbung "))
    }
}
