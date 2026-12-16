package de.topicelite.admin_panel.discord.services

import de.topicelite.admin_panel.discord.texts.BotTexts
import de.topicelite.admin_panel.i18n.PanelLanguage
import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class DiscordSanctionModalsTest {

    private val english = BotTexts.fixed(PanelLanguage.ENGLISH)
    private val german = BotTexts.fixed(PanelLanguage.GERMAN)

    @Test
    fun `the reason starts with the template label in the system language`() {
        assertEquals("Insult: in the general chat", DiscordSanctionModals.resolveReason(english, "insult", "in the general chat").getOrThrow())
        assertEquals("Beleidigung", DiscordSanctionModals.resolveReason(german, "insult", null).getOrThrow())
        assertEquals("only free text", DiscordSanctionModals.resolveReason(english, DiscordSanctionModals.TEMPLATE_OTHER, "only free text").getOrThrow())
    }

    @Test
    fun `other needs a free text and unknown templates are refused`() {
        val other = DiscordSanctionModals.resolveReason(german, DiscordSanctionModals.TEMPLATE_OTHER, null)
        assertTrue(other.isFailure)
        assertEquals("Bei „Sonstiges“ bitte den Grund unter „Details“ eintragen.", other.exceptionOrNull()?.message)
        assertTrue(DiscordSanctionModals.resolveReason(english, "Beleidigung", null).isFailure)
    }

    @Test
    fun `every template, duration, delete option and result has a text in both languages`() {
        listOf(english, german).forEach { bot ->
            val texts = DiscordSanctionModals.REASON_TEMPLATES.flatMap { listOf("bot.mod.template.$it", "bot.mod.template.$it.description") } +
                DiscordSanctionModals.DURATIONS.map { "bot.mod.duration.$it" } +
                DiscordSanctionModals.DELETE_MESSAGE_OPTIONS.map { "bot.mod.delete.$it" } +
                DiscordSanctionService.Result.entries.map { "bot.mod.result.${it.code}" }
            texts.forEach { key -> assertFalse(bot.get(key).startsWith("??"), "$key missing (${bot.locale()})") }
            // Labels stay short enough for "<template>: <free text>" to fit
            DiscordSanctionModals.REASON_TEMPLATES.forEach { id ->
                assertTrue(DiscordSanctionModals.templateText(bot, id).length + 2 <= DiscordSanctionModals.REASON_MAX - DiscordSanctionModals.FREE_TEXT_MAX)
            }
        }
    }

    @Test
    fun `durations outside the list are given in minutes`() {
        assertEquals("7 Tage", DiscordSanctionModals.durationLabel(german, 10080))
        assertEquals("15 minutes", DiscordSanctionModals.durationLabel(english, 15))
    }
}
