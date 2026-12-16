package de.topicelite.admin_panel.services.fivem

import de.topicelite.admin_panel.entities.ItemDefinition
import de.topicelite.admin_panel.entities.WebUser
import de.topicelite.admin_panel.enums.ConsumeType
import de.topicelite.admin_panel.inventory.extensions.ItemEditorSection
import de.topicelite.admin_panel.repositories.ItemDefinitionRepository
import org.mockito.Mockito
import org.mockito.Mockito.doAnswer
import org.mockito.Mockito.mock
import java.util.Optional
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Saving from the editor: values of sections the editor did not show (switched-off extensions) stay; raw Lua is
 * checked for its syntax ([LuaSyntax]) and may contain code, whether it goes out is decided per server.
 */
class ItemDefinitionServiceSectionsTest {
    private val stored = ItemDefinition(
        name = "beer", label = "Bier", weight = 500, id = 7,
        consumable = true, consumeType = ConsumeType.DRINK, consumeStatus = 100000, consumeAnimOverride = "anim = { name = 'x' },",
        devcoreEnabled = true, devcoreType = "DRINK", devcoreAlcohol = 0.3,
    )
    private val repository = mock(ItemDefinitionRepository::class.java).also { repo ->
        Mockito.`when`(repo.findById(7L)).thenReturn(Optional.of(stored))
        doAnswer { inv -> inv.getArgument<ItemDefinition>(0) }.`when`(repo).save(Mockito.any(ItemDefinition::class.java) ?: stored)
    }
    private val service = ItemDefinitionService(repository, mock(PendingRemovalService::class.java))

    private fun form(sections: Set<ItemEditorSection>?, rawLua: String? = null) = ItemForm(
        name = "beer", label = "Bier", weight = 500, stackable = true, closeOnUse = true, description = null, degradeMinutes = null,
        rawLua = rawLua, consumable = true, consumeType = ConsumeType.DRINK, consumeStatus = 120000, consumeProp = null,
        consumeRemove = true, consumeAnimOverride = null, sections = sections,
    )

    @Test
    fun `hidden sections keep their stored values`() {
        val saved = service.update(7, form(setOf(ItemEditorSection.CONSUME)), WebUser(), canEditRawLua = false)
        assertEquals(120000, saved.consumeStatus, "the shown section is saved")
        assertEquals("anim = { name = 'x' },", saved.consumeAnimOverride, "esx_basicneeds is off: its override stays")
        assertTrue(saved.devcoreEnabled, "devcore_needs is off: its values stay")
        assertEquals(0.3, saved.devcoreAlcohol)
    }

    @Test
    fun `without sections (API, import) every section is taken from the form`() {
        val saved = service.update(7, form(null), WebUser(), canEditRawLua = false)
        assertNull(saved.consumeAnimOverride)
        assertEquals(false, saved.devcoreEnabled)
    }

    @Test
    fun `raw Lua with functions is valid, broken Lua is refused with the line`() {
        val withCode = "buttons = { { label = 'A', action = function(slot) print(slot) end } },"
        assertEquals(withCode, service.update(7, form(null, withCode), WebUser(), canEditRawLua = true).rawLua)
        val e = assertFailsWith<IllegalArgumentException> {
            service.update(7, form(null, "weight = 1,\nbuttons = { function( },"), WebUser(), canEditRawLua = true)
        }
        assertContains(e.message!!, "line 2")
    }
}
