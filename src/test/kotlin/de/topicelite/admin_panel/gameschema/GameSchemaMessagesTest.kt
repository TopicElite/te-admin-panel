package de.topicelite.admin_panel.gameschema

import de.topicelite.admin_panel.i18n.TestMessages
import de.topicelite.admin_panel.i18n.UiMessage
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Entities and fields are objects, not enums, so `MessageBundleTest` does not find their names: every entity and
 * every field of [GameEntities] has its `game-schema.entity.*` / `game-schema.field.*` text in both languages.
 * The same holds for the name and the notes of every published profile (core and script modules on the classpath).
 */
class GameSchemaMessagesTest {
    private val published = SchemaProfiles.load(listOf(SchemaProfiles.PUBLIC))

    @Test
    fun `every entity and field has a name in both languages`() {
        val keys = GameEntities.all.flatMap { entity -> listOf(entity.labelKey) + entity.fields.map { it.labelKey } }
        assertEquals(emptyList(), missing(keys))
    }

    @Test
    fun `every published profile has its name and notes in both languages`() {
        assertTrue(published.any { it.key == "esx" })
        val keys = published.flatMap { profile ->
            listOf(SchemaLayer.labelKey(profile.key)) + profile.references.mapNotNull { it.noteKey }
        }
        assertEquals(emptyList(), missing(keys))
        assertEquals(emptyList(), published.flatMap { p -> p.references.filter { it.note != null && it.noteKey == null }.map { "${p.key} ${it.id}" } })
    }

    @Test
    fun `notes of shipped profiles are translated, a typed note stays as it is`() {
        val esx = published.first { it.key == "esx" }
        val entry = esx.references.first { it.id == "PHONE_NUMBER:users.phone_number" }
        assertEquals("game-schema.profile.esx.note.phone-number.users.phone_number", entry.noteKey)
        assertEquals("von ESX in diesem Aufbau nicht gepflegt", TestMessages.german(entry.noteText!!))
        assertEquals("not kept up by ESX in this setup", TestMessages.english(entry.noteText!!))
        assertNull(entry.copy(noteKey = null).noteText, "a note typed on the page has no key")
        assertEquals("Drogenverkauf (plt)", TestMessages.german(published.first { it.key == "plt_drugselling" }.labelText))
        val unknown = SchemaLayer("own", "My script", LayerKind.SCRIPT)
        assertEquals("My script", TestMessages.german(unknown.labelText), "a profile without a key keeps its label")
    }

    private fun missing(keys: List<String>): List<String> = keys.filter { key ->
        listOf(TestMessages.german(UiMessage(key)), TestMessages.english(UiMessage(key))).any { it.startsWith("??") }
    }
}
