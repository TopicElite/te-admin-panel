package de.topicelite.admin_panel.inventory.images

import de.topicelite.admin_panel.branding.TestImages
import de.topicelite.admin_panel.gameserver.files.FileAccessException
import de.topicelite.admin_panel.settings.ItemImageSettings
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.assertContains
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ItemImagesTest {

    @TempDir
    lateinit var root: Path

    private val png = TestImages.png(4, 4)

    private fun panel(domain: String = "https://panel.example.com") = ItemImageFixture(root, domain = domain)

    private fun web(vararg extra: Pair<de.topicelite.admin_panel.settings.SettingKey<*>, String>) = ItemImageFixture(
        root,
        ItemImageSettings.SOURCE to ItemImageSettings.WEB,
        ItemImageSettings.WEB_BASE_URL to "https://items.example.com/img/",
        *extra,
    )

    private fun ox(vararg extra: Pair<de.topicelite.admin_panel.settings.SettingKey<*>, String>) =
        ItemImageFixture(root, ItemImageSettings.SOURCE to ItemImageSettings.OX_INVENTORY, *extra)

    @Test
    fun `panel is the default and keeps its own route`() {
        val f = panel()
        assertEquals(ItemImageSource.PANEL, f.images.source())
        assertEquals("/item-images/", f.images.displayBase())
        assertEquals("https://panel.example.com/item-images/", f.images.gameBase())
        assertEquals("setr inventory:imagepath \"https://panel.example.com/item-images\"", f.images.status().imagePathCommand)
        assertNull(f.images.uploadProblem())
    }

    @Test
    fun `without a public address the game cannot find panel images`() {
        val f = panel(domain = "")
        assertNull(f.images.gameBase())
        assertContains(f.images.status().imagePathCommand, "<panel-url>/item-images")
    }

    @Test
    fun `panel upload lands directly in the data folder`() {
        val f = panel()
        f.images.store("bread.png", png)
        assertContentEquals(png, Files.readAllBytes(f.dataDir.itemImages.resolve("bread.png")))
        assertNotNull(f.images.panelFile("bread.png"))
    }

    @Test
    fun `only png files with a plain name are stored`() {
        val f = panel()
        assertFailsWith<IllegalArgumentException> { f.images.store("../bread.png", png) }
        assertFailsWith<IllegalArgumentException> { f.images.store("bread.jpg", TestImages.jpeg(2, 2)) }
        assertFailsWith<IllegalArgumentException> { f.images.store("bread.png", TestImages.jpeg(2, 2)) }
        assertFalse(Files.exists(root.resolve("bread.png")))
    }

    @Test
    fun `panel files outside the pattern or the folder are not found`() {
        val f = panel()
        Files.createDirectories(f.dataDir.itemImages)
        Files.write(f.dataDir.itemImages.resolve("WEAPON_PISTOL.png"), png)
        Files.write(root.resolve("panel/secret.png"), png)
        Files.createDirectories(f.dataDir.itemImages.resolve("folder.png"))
        Files.createSymbolicLink(f.dataDir.itemImages.resolve("link.png"), root.resolve("panel/secret.png"))

        assertNotNull(f.images.panelFile("WEAPON_PISTOL.png"))
        listOf(
            "missing.png", "../secret.png", "..%2Fsecret.png", "/etc/passwd", "sub/bread.png", "sub\\bread.png",
            ".png", ".hidden.png", "bread.png.txt", "bread", "bread.svg", "", "folder.png", "link.png",
        ).forEach { assertNull(f.images.panelFile(it), it) }
    }

    @Test
    fun `web server images load from the base address, without write path upload is off`() {
        val f = web()
        assertEquals("https://items.example.com/img/", f.images.displayBase())
        assertEquals("https://items.example.com/img/", f.images.gameBase())
        val problem = assertNotNull(f.images.uploadProblem())
        assertEquals("item-images.problem.read-only", problem.key)
        assertFailsWith<FileAccessException> { f.images.store("bread.png", png) }
    }

    @Test
    fun `web upload writes into the data folder of the chosen server`() {
        val f = web(ItemImageSettings.WEB_UPLOAD_SERVER to "live", ItemImageSettings.WEB_UPLOAD_FOLDER to "web/items")
        val target = Files.createDirectories(root.resolve("live/web/items"))
        assertNull(f.images.uploadProblem())

        f.images.store("bread.png", png)

        assertContentEquals(png, Files.readAllBytes(target.resolve("bread.png")))
        assertFalse(Files.exists(f.dataDir.itemImages.resolve("bread.png")), "nothing in the panel folder")
    }

    @Test
    fun `web upload refuses a missing folder and a server without file access`() {
        assertFailsWith<FileAccessException> {
            web(ItemImageSettings.WEB_UPLOAD_SERVER to "live", ItemImageSettings.WEB_UPLOAD_FOLDER to "web/items").images.store("bread.png", png)
        }
        val noAccess = web(ItemImageSettings.WEB_UPLOAD_SERVER to "test", ItemImageSettings.WEB_UPLOAD_FOLDER to "web/items")
        assertEquals("item-images.problem.no-file-access", noAccess.images.uploadProblem()?.key)
    }

    @Test
    fun `ox_inventory images go to the main server and to the game as nui`() {
        val f = ox()
        assertEquals("/item-images/", f.images.displayBase())
        assertEquals("nui://ox_inventory/web/images/", f.images.gameBase())
        assertEquals("live", f.images.oxFolder()!!.server.key)

        f.images.store("bread.png", png)

        assertContentEquals(png, Files.readAllBytes(f.oxImages.resolve("bread.png")))
    }

    @Test
    fun `ox_inventory images are read from the server and cached`() {
        val f = ox()
        Files.write(f.oxImages.resolve("water.png"), png)
        Files.write(f.oxImages.resolve("notes.png"), "no image".toByteArray())

        assertContentEquals(png, f.images.fetch("water.png"))
        Files.delete(f.oxImages.resolve("water.png"))
        assertContentEquals(png, f.images.fetch("water.png"), "second read from the cache")
        assertNull(f.images.fetch("notes.png"), "only real images")
        assertNull(f.images.fetch("missing.png"))
        assertNull(f.images.fetch("../../fxmanifest.lua"))
    }

    @Test
    fun `an unknown or unreachable ox server blocks the upload`() {
        assertEquals("item-images.problem.no-server", ox(ItemImageSettings.OX_SERVER to "gone").images.uploadProblem()?.key)
        assertEquals("item-images.problem.no-file-access", ox(ItemImageSettings.OX_SERVER to "test").images.uploadProblem()?.key)
        assertNull(ox(ItemImageSettings.OX_SERVER to "test").images.fetch("water.png"))
    }

    @Test
    fun `ox folder must exist before an upload`() {
        val f = ox(ItemImageSettings.OX_FOLDER to "[inv]/ox_inventory/web/images")
        assertFailsWith<FileAccessException> { f.images.store("bread.png", png) }
        assertFalse(Files.exists(f.liveRoot.resolve("[inv]")))
    }

    @Test
    fun `nui address skips category folders`() {
        assertEquals("nui://ox_inventory/web/images/", ServerFolder.nuiBase("[ox]/ox_inventory/web/images"))
        assertEquals("nui://ox_inventory/web/images/", ServerFolder.nuiBase("[a]/[b]/ox_inventory/web/images"))
        assertEquals("nui://my_inv/img/", ServerFolder.nuiBase("my_inv/img"))
        assertNull(ServerFolder.nuiBase("[ox]"))
        assertNull(ServerFolder.nuiBase("../x"))
    }

    @Test
    fun `file names keep the case of the item and nothing else`() {
        assertEquals("WEAPON_PISTOL.png", ItemImageNames.pngOf("WEAPON_PISTOL"))
        assertNull(ItemImageNames.pngOf("../x"))
        assertNull(ItemImageNames.pngOf("a b"))
        assertTrue(ItemImageNames.isFile("water.png"))
        assertFalse(ItemImageNames.isFile(".water.png"))
    }
}
