package de.topicelite.admin_panel.driver.controllers.api.v1

import de.topicelite.admin_panel.entities.ItemDefinition
import de.topicelite.admin_panel.entities.ShopDefinition
import de.topicelite.admin_panel.entities.ShopItem
import de.topicelite.admin_panel.entities.WebUserPermissions
import de.topicelite.admin_panel.enums.ConsumeType
import de.topicelite.admin_panel.i18n.InvalidInputException
import de.topicelite.admin_panel.i18n.UiMessage
import de.topicelite.admin_panel.services.apitoken.ApiPrincipal
import de.topicelite.admin_panel.services.apitoken.ApiRequestException
import java.time.LocalDateTime
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** JSON → the same forms as in the browser: strict types, lines without separators, raw Lua only with the right. */
class ApiV1InventoryFieldsTest {

    private fun principal(p: WebUserPermissions, admin: Boolean = false) = ApiPrincipal(
        1, "Test", "tep_abc", 7, "TE | Test", emptySet(), LocalDateTime.of(2026, 12, 1, 0, 0), p, admin,
    )

    private fun error(block: () -> Unit): ApiRequestException = assertFailsWith<ApiRequestException> { block() }

    @Test
    fun `Item-Formular mit Standardwerten wie eine leere Checkbox`() {
        val f = ApiV1InventoryFields.itemForm(mapOf("name" to " bread ", "label" to "Brot", "consumable" to true, "consumeType" to "food"))
        assertEquals("bread", f.name)
        assertEquals(0, f.weight)
        assertFalse(f.stackable)
        assertEquals(ConsumeType.FOOD, f.consumeType)
    }

    @Test
    fun `Item-Pflichtfelder und Typen`() {
        assertEquals("INVALID_FIELD", error { ApiV1InventoryFields.itemForm(mapOf("name" to "bread")) }.code)
        assertEquals("INVALID_FIELD", error { ApiV1InventoryFields.itemForm(mapOf("name" to "a", "label" to "A", "weight" to "250")) }.code)
        assertEquals("INVALID_FIELD", error { ApiV1InventoryFields.itemForm(mapOf("name" to "a", "label" to "A", "weight" to 2.5)) }.code)
        assertEquals("INVALID_FIELD", error { ApiV1InventoryFields.itemForm(mapOf("name" to "a", "label" to "A", "stackable" to "ja")) }.code)
        assertEquals(250, ApiV1InventoryFields.itemForm(mapOf("name" to "a", "label" to "A", "weight" to 250.0)).weight)
    }

    @Test
    fun `PATCH auf gespeicherte Werte aendert nur das Gesendete`() {
        val item = ItemDefinition(name = "bread", label = "Brot", weight = 100, stackable = true, rawLua = "consume = 0")
        val merged = ApiV1InventoryFields.merge(ApiV1InventoryFields.itemValues(item, withRawLua = false), mapOf("weight" to 250),
            ApiV1InventoryFields.ITEM_FIELDS)
        val f = ApiV1InventoryFields.itemForm(merged)
        assertEquals(250, f.weight)
        assertTrue(f.stackable)
        assertEquals("Brot", f.label)
        // Without the right rawLua is missing from the values → the service keeps the stored value
        assertNull(f.rawLua)
        assertFalse("rawLua" in ApiV1InventoryFields.itemValues(item, withRawLua = false))
        assertEquals("consume = 0", ApiV1InventoryFields.itemValues(item, withRawLua = true)["rawLua"])
    }

    @Test
    fun `leerer oder unbekannter PATCH-Rumpf wird abgewiesen`() {
        val values = ApiV1InventoryFields.itemValues(ItemDefinition(name = "x", label = "X"), false)
        assertEquals("EMPTY_BODY", error { ApiV1InventoryFields.merge(values, emptyMap(), ApiV1InventoryFields.ITEM_FIELDS) }.code)
        assertEquals("UNKNOWN_FIELD",
            error { ApiV1InventoryFields.merge(values, mapOf("publishState" to "PUBLISHED"), ApiV1InventoryFields.ITEM_FIELDS) }.code)
    }

    @Test
    fun `Shop-Zeilen im Format des Zeilen-Editors`() {
        val text = ApiV1InventoryFields.shopItemsText(mapOf("items" to listOf(
            mapOf("item" to "water", "price" to 5),
            mapOf("item" to "weapon_pistol", "price" to 500, "grade" to 2, "metadata" to mapOf("registered" to true, "serial" to "PD")),
            mapOf("item" to "radio", "price" to 50, "extraLua" to "license = 'x' | y"),
        )))
        assertEquals("water|5\nweapon_pistol|500|2|registered=true;serial=PD\nradio|50|||license = 'x' | y", text)
        assertEquals(listOf("license = 'x' | y"), ApiV1InventoryFields.shopExtras(text!!))
    }

    @Test
    fun `Trennzeichen in Zellen verschieben keine Spalten`() {
        assertEquals("INVALID_FIELD", error {
            ApiV1InventoryFields.shopItemsText(mapOf("items" to listOf(mapOf("item" to "a|b", "price" to 1))))
        }.code)
        assertEquals("INVALID_FIELD", error {
            ApiV1InventoryFields.shopItemsText(mapOf("items" to listOf(mapOf("item" to "a", "price" to 1, "metadata" to "x=1|2"))))
        }.code)
        assertEquals("INVALID_FIELD", error {
            ApiV1InventoryFields.shopItemsText(mapOf("items" to listOf(mapOf("item" to "#a", "price" to 1))))
        }.code)
        assertEquals("INVALID_FIELD", error {
            ApiV1InventoryFields.sellItemsText(mapOf("items" to listOf(mapOf("item" to "a", "price" to -1))))
        }.code)
        assertEquals("UNKNOWN_FIELD", error {
            ApiV1InventoryFields.ingredientsText(mapOf("ingredients" to listOf(mapOf("item" to "a", "count" to 1, "amount" to 2))))
        }.code)
    }

    @Test
    fun `Waehrung nur cash oder black`() {
        val base = mapOf("sellKey" to "fisch", "label" to "Fisch")
        assertEquals("black", ApiV1InventoryFields.sellForm(base + ("currency" to "BLACK")).currency)
        assertEquals("INVALID_FIELD", error { ApiV1InventoryFields.sellForm(base + ("currency" to "black_money")) }.code)
    }

    @Test
    fun `Raw-Lua ohne Recht ist 403, mit Recht oder als Admin erlaubt`() {
        val noRaw = principal(WebUserPermissions(canManageItems = true))
        val e = error { ApiV1InventoryFields.requireRawLuaRight(noRaw, sent = true) }
        assertEquals(403, e.status)
        assertEquals("NO_PERMISSION", e.code)
        ApiV1InventoryFields.requireRawLuaRight(noRaw, sent = false)
        ApiV1InventoryFields.requireRawLuaRight(principal(WebUserPermissions(canManageItems = true, canEditItemRawLua = true)), sent = true)
        ApiV1InventoryFields.requireRawLuaRight(principal(WebUserPermissions(), admin = true), sent = true)
    }

    @Test
    fun `Zusatz-Lua ohne Recht nur unveraendert durchreichen`() {
        val noRaw = principal(WebUserPermissions(canManageShops = true))
        val shop = ShopDefinition(shopKey = "ammu", label = "Ammu")
        val rows = listOf(ShopItem(shop = shop, itemName = "radio", price = 50, extraLua = "license = 'x'"))
        val unchanged = ApiV1InventoryFields.shopForm(ApiV1InventoryFields.shopValues(shop, rows, withRawLua = false))
        ApiV1InventoryFields.requireExtraLuaRight(noRaw, unchanged.itemsText, rows.mapNotNull { it.extraLua })

        val changed = ApiV1InventoryFields.shopForm(ApiV1InventoryFields.shopValues(shop, rows, false) +
            ("items" to listOf(mapOf("item" to "radio", "price" to 50, "extraLua" to "os.execute('x')"))))
        assertEquals(403, error { ApiV1InventoryFields.requireExtraLuaRight(noRaw, changed.itemsText, rows.mapNotNull { it.extraLua }) }.status)
        // The same extra Lua twice, only once before → the second line is new
        val doubled = ApiV1InventoryFields.shopItemsText(mapOf("items" to listOf(
            mapOf("item" to "radio", "price" to 50, "extraLua" to "license = 'x'"),
            mapOf("item" to "phone", "price" to 50, "extraLua" to "license = 'x'"),
        )))!!
        assertEquals(403, error { ApiV1InventoryFields.requireExtraLuaRight(noRaw, doubled, listOf("license = 'x'")) }.status)
    }

    @Test
    fun `Service-Pruefungen werden 422 mit der Browser-Meldung`() {
        val e = error { ApiV1InventoryFields.validated { throw InvalidInputException(UiMessage("inventory.check.item-exists", "bread")) } }
        assertEquals(422, e.status)
        assertEquals("VALIDATION_FAILED", e.code)
        assertEquals("Item “bread” already exists.", e.message)
    }

    @Test
    fun `Werkbank-Listen als Liste oder Text`() {
        assertEquals("police\nsheriff", ApiV1InventoryFields.lines(mapOf("jobs" to listOf("police", " sheriff ", "")), "jobs"))
        assertEquals("police\nsheriff", ApiV1InventoryFields.lines(mapOf("jobs" to "police\n\nsheriff"), "jobs"))
        assertNull(ApiV1InventoryFields.lines(mapOf("jobs" to emptyList<String>()), "jobs"))
    }
}
