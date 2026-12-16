package de.topicelite.admin_panel.inventory

import de.topicelite.admin_panel.entities.ItemDefinition
import de.topicelite.admin_panel.enums.ConsumeType
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** [ItemDefinition] → `te_items` row, the same fields the generator writes into `items.lua`. */
class BridgeItemMapperTest {
    @Test
    fun `columns and plain raw Lua become a row`() {
        val item = ItemDefinition(
            name = "burger", label = "Burger", weight = 220, stackable = true, closeOnUse = false,
            description = "Lecker", degradeMinutes = 60, image = "burger_alt.png",
            rawLua = "consume = 0.5,\nclient = { status = { hunger = 200000 }, usetime = 2500 },",
        )
        val mapped = assertIs<BridgeItemMapper.Mapped.Ok>(BridgeItemMapper.map(item)).item
        assertEquals("Burger", mapped.label)
        assertEquals(220, mapped.weight)
        assertEquals(false, mapped.closeOnUse)
        assertEquals(60, mapped.degrade)
        assertEquals("burger_alt.png", mapped.image)
        assertEquals(0.5, mapped.data.get("consume").asDouble())
        assertEquals(200000, mapped.data.at("/client/status/hunger").asInt())
        assertNull(mapped.data.at("/client/image").textValue(), "the image is a column, not part of data")
    }

    @Test
    fun `the default image file is not stored`() {
        val mapped = assertIs<BridgeItemMapper.Mapped.Ok>(BridgeItemMapper.map(ItemDefinition(name = "water", label = "Wasser", image = "water.png"))).item
        assertNull(mapped.image)
        assertTrue(mapped.data.isEmpty)
    }

    @Test
    fun `raw Lua wins over the columns, rawOnly has no columns`() {
        val over = BridgeItemMapper.map(ItemDefinition(name = "a", label = "A", weight = 1, rawLua = "weight = 5, stack = false"))
        assertEquals(5, assertIs<BridgeItemMapper.Mapped.Ok>(over).item.weight)
        assertEquals(false, over.item.stackable)

        val rawOnly = BridgeItemMapper.map(ItemDefinition(name = "b", label = "ignored", weight = 9, rawOnly = true, rawLua = "label = 'B', weight = 3"))
        val b = assertIs<BridgeItemMapper.Mapped.Ok>(rawOnly).item
        assertEquals("B", b.label)
        assertEquals(3, b.weight)
    }

    @Test
    fun `an item with code goes with its data part and a note when code is not allowed`() {
        val item = ItemDefinition(name = "phone", label = "Handy", rawLua = "client = { export = 'x.y' }, buttons = { { label = 'A', action = function() end } }")
        val result = assertIs<BridgeItemMapper.Mapped.Ok>(BridgeItemMapper.map(item))
        assertNull(result.item.code)
        assertEquals("x.y", result.item.data.at("/client/export").asText())
        assertTrue(result.item.data.get("buttons") == null, "the code field stays out")
        assertTrue("buttons" in result.note!!)
    }

    @Test
    fun `an item with code keeps its code fields when the server allows it`() {
        val item = ItemDefinition(name = "phone", label = "Handy", rawLua = "client = { export = 'x.y' }, buttons = { { label = 'A', action = function() end } }")
        val result = assertIs<BridgeItemMapper.Mapped.Ok>(BridgeItemMapper.map(item, ItemOutputOptions(consumeViaOx = false, allowCode = true)))
        assertNull(result.note)
        assertTrue(result.item.code!!.startsWith("buttons = {"))
        assertEquals("x.y", result.item.data.at("/client/export").asText())
    }

    @Test
    fun `invalid raw Lua is skipped with the reason`() {
        val result = BridgeItemMapper.map(ItemDefinition(name = "bad", label = "Bad", rawLua = "buttons = { function( }"))
        assertTrue("Raw-Lua" in assertIs<BridgeItemMapper.Mapped.Skipped>(result).skipped.reason)
    }

    @Test
    fun `consumption through ox_inventory becomes its own client fields`() {
        val item = ItemDefinition(name = "cola", label = "Cola", consumable = true, consumeType = ConsumeType.DRINK, consumeStatus = 150000, consumeRemove = false)
        val plain = assertIs<BridgeItemMapper.Mapped.Ok>(BridgeItemMapper.map(item)).item
        assertNull(plain.data.get("client"), "without the extension nothing is added")

        val ox = assertIs<BridgeItemMapper.Mapped.Ok>(BridgeItemMapper.map(item, ItemOutputOptions(consumeViaOx = true, allowCode = false))).item
        assertEquals(150000, ox.data.at("/client/status/thirst").asInt())
        assertEquals("mp_player_intdrink", ox.data.at("/client/anim/dict").asText())
        assertEquals(0, ox.data.get("consume").asInt(), "the item stays when consumeRemove is off")
    }

    @Test
    fun `same content compares equal after a round trip through JSON`() {
        val mapped = assertIs<BridgeItemMapper.Mapped.Ok>(BridgeItemMapper.map(ItemDefinition(name = "x", label = "X", rawLua = "consume = 1, client = { prop = { pos = vec3(1, 2, 3) } }"))).item
        val back = BridgeItemJson.readSnapshot(BridgeItemJson.writeSnapshot(listOf(mapped))).single()
        assertTrue(mapped.sameAs(back))
        val stored = mapped.copy(data = BridgeItemJson.readObject(mapped.dataJson()))
        assertTrue(mapped.sameAs(stored))
        assertTrue(!mapped.sameAs(mapped.copy(weight = 2)))
    }
}
