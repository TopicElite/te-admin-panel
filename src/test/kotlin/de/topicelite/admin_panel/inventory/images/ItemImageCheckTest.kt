package de.topicelite.admin_panel.inventory.images

import de.topicelite.admin_panel.branding.TestImages
import de.topicelite.admin_panel.gameserver.files.LocalFileAccess
import de.topicelite.admin_panel.settings.ItemImageSettings
import de.topicelite.admin_panel.settings.TestSettings
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.net.URI
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ItemImageCheckTest {

    @TempDir
    lateinit var root: Path

    private val png = TestImages.png(4, 4)

    @Test
    fun `web server check loads the test image and reports upload off`() {
        val f = ItemImageFixture(root, ItemImageSettings.SOURCE to ItemImageSettings.WEB, ItemImageSettings.WEB_BASE_URL to "https://items.example.com")
        val asked = mutableListOf<URI>()
        val check = ItemImageCheck(f.images, TestSettings.service()).also { it.download = { uri -> asked += uri; 200 to png } }

        val results = check.run()

        assertEquals(listOf(URI("https://items.example.com/water.png")), asked)
        assertTrue(results.first().success, results.toString())
        assertEquals(false, results.single { it.label.key == "integration.check.item-images.upload" }.success)
    }

    @Test
    fun `web server answering with an error page fails`() {
        val f = ItemImageFixture(root, ItemImageSettings.SOURCE to ItemImageSettings.WEB, ItemImageSettings.WEB_BASE_URL to "https://items.example.com")
        val check = ItemImageCheck(f.images, TestSettings.service()).also { it.download = { 404 to "<html>".toByteArray() } }
        val result = check.run().first()
        assertEquals(false, result.success)
        assertEquals("integration.check.item-images.web.status", result.message.key)
        assertContains(result.message.toString(), "404")
    }

    @Test
    fun `ox check finds the image, the manifest and a misplaced folder`() {
        val f = ItemImageFixture(root, ItemImageSettings.SOURCE to ItemImageSettings.OX_INVENTORY)
        Files.write(f.oxImages.resolve("water.png"), png)
        Files.writeString(f.liveRoot.resolve("[ox]/ox_inventory/fxmanifest.lua"), "files { 'web/images/*.png' }")
        val check = ItemImageCheck(f.images, TestSettings.service())

        val results = check.run()
        assertTrue(results.all { it.success }, results.toString())

        assertEquals(listOf("[ox]/ox_inventory/web/images"), check.findOxFolders(LocalFileAccess(f.liveRoot.toString())))
    }

    @Test
    fun `ox check names the folder it found when the setting is wrong`() {
        val f = ItemImageFixture(root, ItemImageSettings.SOURCE to ItemImageSettings.OX_INVENTORY, ItemImageSettings.OX_FOLDER to "[inv]/ox_inventory/web/images")
        val result = ItemImageCheck(f.images, TestSettings.service()).run().single()
        assertEquals(false, result.success)
        assertEquals("integration.check.item-images.folder.ox.missing", result.message.key)
        assertContains(result.message.toString(), "[ox]/ox_inventory/web/images")
    }

    @Test
    fun `panel check counts the images and gives the cfg line`() {
        val f = ItemImageFixture(root)
        f.images.store("water.png", png)
        val results = ItemImageCheck(f.images, TestSettings.service()).run()
        assertTrue(results.all { it.success }, results.toString())
        assertEquals("integration.check.item-images.game.panel.ok", results.last().message.key)
        assertEquals("https://panel.example.com/item-images", results.last().message.args.first())
    }
}
