package de.topicelite.admin_panel.driver.controllers

import de.topicelite.admin_panel.branding.TestImages
import de.topicelite.admin_panel.inventory.images.ItemImageFixture
import de.topicelite.admin_panel.settings.ItemImageSettings
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import org.springframework.http.HttpStatus
import org.springframework.http.MediaType
import org.springframework.mock.web.MockHttpServletRequest
import java.net.URI
import java.nio.file.Files
import java.nio.file.Path
import java.security.Principal
import kotlin.test.assertContains
import kotlin.test.assertEquals

class ItemImageControllerTest {

    @TempDir
    lateinit var root: Path

    private val png = TestImages.png(4, 4)
    private val anonymous = MockHttpServletRequest()
    private val signedIn = MockHttpServletRequest().also { it.userPrincipal = Principal { "admin" } }

    @Test
    fun `panel images are served to everybody with their type`() {
        val f = ItemImageFixture(root)
        f.images.store("bread.png", png)
        val response = ItemImageController(f.images).image("bread.png", anonymous)
        assertEquals(HttpStatus.OK, response.statusCode)
        assertEquals(MediaType.IMAGE_PNG, response.headers.contentType)
        assertEquals("nosniff", response.headers.getFirst("X-Content-Type-Options"))
    }

    @Test
    fun `names outside the pattern are not found`() {
        val controller = ItemImageController(ItemImageFixture(root).images)
        listOf("missing.png", "../secret.png", "sub/bread.png", ".png", "bread", "panel.txt").forEach {
            assertEquals(HttpStatus.NOT_FOUND, controller.image(it, signedIn).statusCode, it)
        }
    }

    @Test
    fun `web server images redirect to the configured base only`() {
        val f = ItemImageFixture(root, ItemImageSettings.SOURCE to ItemImageSettings.WEB, ItemImageSettings.WEB_BASE_URL to "https://items.example.com/")
        val response = ItemImageController(f.images).image("WEAPON_PISTOL.png", anonymous)
        assertEquals(HttpStatus.FOUND, response.statusCode)
        assertEquals(URI("https://items.example.com/WEAPON_PISTOL.png"), response.headers.location)
    }

    @Test
    fun `ox_inventory images come from the server and only for signed-in users`() {
        val f = ItemImageFixture(root, ItemImageSettings.SOURCE to ItemImageSettings.OX_INVENTORY)
        Files.write(f.oxImages.resolve("water.png"), png)
        val controller = ItemImageController(f.images)

        assertEquals(HttpStatus.NOT_FOUND, controller.image("water.png", anonymous).statusCode)
        val response = controller.image("water.png", signedIn)
        assertEquals(HttpStatus.OK, response.statusCode)
        assertEquals(MediaType.IMAGE_PNG, response.headers.contentType)
        assertContains(response.headers.cacheControl!!, "private")
    }
}
