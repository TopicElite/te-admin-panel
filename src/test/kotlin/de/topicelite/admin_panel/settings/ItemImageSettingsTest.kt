package de.topicelite.admin_panel.settings

import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ItemImageSettingsTest {

    @Test
    fun `the source is one of three choices`() {
        listOf("panel", "web", "ox-inventory").forEach { assertEquals(it, ItemImageSettings.SOURCE.parse(it).getOrThrow()) }
        assertTrue(ItemImageSettings.SOURCE.parse("ftp").isFailure)
        assertNotNull(TestSettings.service().update(ItemImageSettings.SOURCE, "elsewhere", "Test"))
    }

    @Test
    fun `the web server address is https without extras`() {
        assertNull(ItemImageSettings.httpsBase("https://items.example.com"))
        assertNull(ItemImageSettings.httpsBase("https://cdn.example.com/items/"))
        listOf(
            "http://items.example.com", "javascript:alert(1)", "https://user:pw@items.example.com", "https://items.example.com/?x=1",
            "https://items.example.com/#a", "//items.example.com", "nui://ox_inventory/web/images", "https://",
        ).forEach { assertNotNull(ItemImageSettings.httpsBase(it), it) }
    }

    @Test
    fun `folders stay below their root`() {
        assertNull(ItemImageSettings.relativeFolder("[ox]/ox_inventory/web/images"))
        assertNull(ItemImageSettings.relativeFolder("web/items"))
        listOf("../web", "/var/www", "web/../../etc", "C:/www", "a\\b").forEach { assertNotNull(ItemImageSettings.relativeFolder(it), it) }
    }

    @Test
    fun `server keys look like server keys`() {
        assertNull(ItemImageSettings.serverKey("live-1"))
        listOf("Live", "../x", "a b", "-x").forEach { assertNotNull(ItemImageSettings.serverKey(it), it) }
    }

    @Test
    fun `the item image settings have their own tab`() {
        assertEquals(ItemImageSettings.all, SettingsRegistry.inCategory(SettingCategory.ITEM_IMAGES))
    }
}
