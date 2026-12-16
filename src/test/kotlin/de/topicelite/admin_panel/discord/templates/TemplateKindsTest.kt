package de.topicelite.admin_panel.discord.templates

import de.topicelite.admin_panel.i18n.PanelLanguage
import de.topicelite.admin_panel.i18n.PanelMessageSource
import de.topicelite.admin_panel.i18n.TestMessages
import de.topicelite.admin_panel.i18n.UiMessage
import org.junit.jupiter.api.Test
import java.time.Duration
import java.time.ZoneOffset
import java.time.ZonedDateTime
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

/**
 * The registers of Discord messages and game texts: every default valid and neutral in every language, every name
 * unique; the default texts (`discord-templates/defaults*.properties`) complete in every language.
 */
class TemplateKindsTest {

    private val languages = PanelLanguage.entries

    @Test
    fun `every default passes its own check in every language`() {
        val broken = languages.flatMap { language ->
            TemplateKinds.all.map { "${it.name} ($language)" to TemplateRenderer.problems(it.defaults(language), it.placeholderNames) }
        }.filter { it.second.isNotEmpty() }
        assertEquals(emptyList(), broken)
    }

    @Test
    fun `every default renders with the samples in every language`() {
        languages.forEach { language ->
            TemplateKinds.all.forEach { kind ->
                val samples = kind.placeholders.associate { it.name to TemplateTexts.sample(language, it) }
                val message = TemplateRenderer.render(kind.defaults(language), samples)
                assertTrue(message.headline().isNotBlank(), "${kind.name} ($language) renders empty")
                assertTrue(!message.headline().contains("{"), "${kind.name} ($language) leaves a placeholder: ${message.headline()}")
            }
        }
    }

    @Test
    fun `every language has its own default text for every kind`() {
        val missing = languages.flatMap { language ->
            TemplateKinds.all.filter { kind -> FIELDS.none { TemplateTexts.own(language).getProperty("${kind.slug}.$it") != null } }
                .map { "${it.name} ($language)" }
        }
        assertEquals(emptyList(), missing)
    }

    @Test
    fun `the default files have the same keys and no key without a kind`() {
        val english = TemplateTexts.own(PanelLanguage.ENGLISH).stringPropertyNames()
        languages.forEach { language ->
            val own = TemplateTexts.own(language).stringPropertyNames()
            assertEquals(emptyList(), (english - own).sorted(), "missing in ${TemplateTexts.BASE}_${language.tag}.properties")
            assertEquals(emptyList(), (own - english).sorted(), "missing in ${TemplateTexts.BASE}.properties")
        }
        val slugs = TemplateKinds.all.map { it.slug }.toSet()
        val samples = TemplateKinds.all.flatMap { kind -> kind.placeholders.map { it.descriptionKey.removePrefix("template.placeholder.") } }.toSet()
        val stray = english.filterNot { key ->
            key.startsWith("format.") || key.startsWith("value.") ||
                (key.startsWith("sample.") && key.removePrefix("sample.") in samples) ||
                (key.substringBeforeLast('.') in slugs && key.substringAfterLast('.') in FIELDS)
        }
        assertEquals(emptyList(), stray.sorted())
    }

    @Test
    fun `the languages differ and fall back to English`() {
        val warned = DiscordMessageKind.PLAYER_WARNED
        assertEquals("Spieler verwarnt", warned.defaults(PanelLanguage.GERMAN).title)
        assertEquals("Player warned", warned.defaults(PanelLanguage.ENGLISH).title)
        // Color, images and timestamp are the same in every language
        assertEquals(warned.defaults(PanelLanguage.GERMAN).copy(title = "", description = ""), warned.defaults(PanelLanguage.ENGLISH).copy(title = "", description = ""))
        val texts = TemplateKinds.all.count { it.defaults(PanelLanguage.GERMAN).description != it.defaults(PanelLanguage.ENGLISH).description }
        assertTrue(texts > TemplateKinds.all.size / 2, "most texts are translated")
    }

    @Test
    fun `values and dates follow the language`() {
        val time = ZonedDateTime.of(2026, 12, 9, 18, 5, 0, 0, ZoneOffset.UTC)
        assertEquals("09.12.2026", TemplateTexts.date(PanelLanguage.GERMAN, time))
        assertEquals("2026-12-09", TemplateTexts.date(PanelLanguage.ENGLISH, time))
        assertEquals("18:05", TemplateTexts.time(PanelLanguage.ENGLISH, time))
        assertEquals("85,0", TemplateTexts.decimal(PanelLanguage.GERMAN, 85.0))
        assertEquals("85.0", TemplateTexts.decimal(PanelLanguage.ENGLISH, 85.0))
        assertEquals("1T 2h", TemplateTexts.durationShort(PanelLanguage.GERMAN, 26 * 60))
        assertEquals("1d 2h 5m", TemplateTexts.durationShort(PanelLanguage.ENGLISH, 26 * 60 + 5))
        assertEquals("0m", TemplateTexts.durationShort(PanelLanguage.ENGLISH, 0))
        assertEquals("2 Tage, 3 Stunden", TemplateTexts.durationLong(PanelLanguage.GERMAN, Duration.ofHours(51).plusMinutes(10)))
        assertEquals("1 hour", TemplateTexts.durationLong(PanelLanguage.ENGLISH, Duration.ofMinutes(60)))
        assertEquals("30 Minuten", TemplateTexts.durationLong(PanelLanguage.GERMAN, Duration.ofMinutes(30)))
        assertEquals("less than a minute", TemplateTexts.durationLong(PanelLanguage.ENGLISH, Duration.ofSeconds(20)))
        assertEquals("Abgelaufen", TemplateTexts.durationLong(PanelLanguage.GERMAN, Duration.ofMinutes(-1)))
        assertEquals("⚠️ **2** players are still banned by the anti-cheat (see the panel).",
            TemplateTexts.value(PanelLanguage.ENGLISH, "mass-unban.failed", mapOf("count" to "2")))
        assertEquals("verbal verwarnt", TemplateTexts.value(PanelLanguage.GERMAN, "warn.verbal"))
        assertEquals("value.nope", TemplateTexts.value(PanelLanguage.GERMAN, "nope"))
    }

    @Test
    fun `preview samples follow the language`() {
        val reason = Placeholders.REASON.single()
        assertEquals("Beispielgrund", TemplateTexts.sample(PanelLanguage.GERMAN, reason))
        assertEquals("Example reason", TemplateTexts.sample(PanelLanguage.ENGLISH, reason))
        val id = Placeholders.PLAYER.first { it.name == "player.id" }
        assertEquals(id.sample, TemplateTexts.sample(PanelLanguage.ENGLISH, id))
    }

    @Test
    fun `placeholder names are unique per kind`() {
        val duplicates = TemplateKinds.all.associateWith { kind ->
            kind.placeholders.groupBy { it.name }.filterValues { it.size > 1 }.keys
        }.filterValues { it.isNotEmpty() }
        assertEquals(emptyMap(), duplicates)
    }

    @Test
    fun `names are unique across both registers, because they are the stored key`() {
        assertEquals(TemplateKinds.all.size, TemplateKinds.all.map { it.name }.toSet().size)
    }

    @Test
    fun `defaults name no community`() {
        val named = TemplateKinds.all.filter { kind ->
            (languages.flatMap { kind.defaults(it).texts() } + pageTexts(kind)).any(OLD_NAMES::containsMatchIn)
        }
        assertEquals(emptyList(), named)
        val samples = languages.flatMap { language -> TemplateKinds.all.flatMap { kind -> kind.placeholders.map { TemplateTexts.sample(language, it) } } }
        assertEquals(emptyList(), samples.filter(OLD_NAMES::containsMatchIn))
    }

    @Test
    fun `name, hint and placeholder meanings exist in every language`() {
        val missing = TemplateKinds.all.flatMap { kind ->
            (listOf(kind.labelKey, kind.medium.labelKey, kind.group.labelKey) + listOfNotNull(kind.hintKey) + kind.placeholders.map { it.descriptionKey })
                .filter { key -> PanelLanguage.entries.any { source.getMessage(key, null, null, it.locale) == null } }
        }.distinct()
        assertEquals(emptyList(), missing)
    }

    /** What the settings page shows about [kind], in German and English. */
    private fun pageTexts(kind: TemplateKind): List<String> =
        listOf(UiMessage(kind.labelKey)).plus(listOfNotNull(kind.hintKey).map { UiMessage(it) })
            .flatMap { listOf(TestMessages.german(it), TestMessages.english(it)) }

    @Test
    fun `slugs and names lead back to their kind`() {
        TemplateKinds.all.forEach {
            assertEquals(it, TemplateKinds.fromSlug(it.slug))
            assertEquals(it, TemplateKinds.fromName(it.name))
        }
    }

    @Test
    fun `game texts use only their fields`() {
        languages.forEach { language ->
            GameTextKind.entries.filter { it.medium == TemplateMedium.GAME_TEXT }.forEach {
                val defaults = it.defaults(language)
                assertTrue(defaults.title.isBlank() && defaults.authorName.isBlank() && defaults.footerText.isBlank(), "${it.name} ($language)")
            }
            assertTrue(GameTextKind.entries.none { it.defaults(language).thumbnailUrl.isNotBlank() || it.defaults(language).imageUrl.isNotBlank() })
        }
    }

    @Test
    fun `a connect card is the same as plain text`() {
        val values = mapOf("reason" to "Test", "remaining" to "2 Tage")
        val card = GameCard.of(TemplateRenderer.render(GameTextKind.CONNECT_TEMP_BANNED.defaults(PanelLanguage.GERMAN), values))
        assertEquals("SANKTION", card.upperLine)
        assertEquals(
            "SANKTION\nTemporär gesperrt\n\nDu bist vorübergehend vom Server ausgeschlossen.\nVerbleibend: 2 Tage\nGrund: Test\n\n" +
                "Nach Ablauf der Sperre kannst du dich ohne weiteres Zutun wieder verbinden.",
            card.plainText(),
        )
        val english = GameCard.of(TemplateRenderer.render(GameTextKind.CONNECT_TEMP_BANNED.defaults(PanelLanguage.ENGLISH), values))
        assertEquals("SANCTION", english.upperLine)
        assertNotEquals(card.plainText(), english.plainText())
    }

    private companion object {
        val FIELDS = listOf("author", "title", "text", "footer")
        val source = PanelMessageSource()
        val OLD_NAMES = Regex("bl[a]ckleaf|bl[ _-]?admin|bl[ -]staff|\\bBL \\|", RegexOption.IGNORE_CASE)
    }
}
