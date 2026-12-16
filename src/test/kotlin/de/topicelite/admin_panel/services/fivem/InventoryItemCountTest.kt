package de.topicelite.admin_panel.services.fivem

import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

/** Amounts of inventory entries in the formats of the supported inventories. */
class InventoryItemCountTest {
    private val json = jacksonObjectMapper()

    private fun count(entry: String) = inventoryItemCount(json.readTree(entry))

    @Test
    fun `ox_inventory and ESX store count`() {
        assertEquals(379, count("""{"name":"bread","count":379,"slot":1}"""))
    }

    @Test
    fun `qb-inventory stores amount`() {
        assertEquals(12, count("""{"name":"bread","amount":12,"info":{},"type":"item","slot":1}"""))
    }

    @Test
    fun `without an amount the entry is one item`() {
        assertEquals(1, count("""{"name":"phone","slot":2}"""))
        assertEquals(1, count("""{"name":"phone","amount":null}"""))
    }
}
