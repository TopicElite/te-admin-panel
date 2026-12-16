package de.topicelite.admin_panel.branding

import de.topicelite.admin_panel.i18n.TestMessages
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class BrandingImageTest {

    @Test
    fun `format and size come from the content`() {
        assertEquals(ImageInfo(ImageFormat.PNG, 32, 48), ImageInspector.inspect(TestImages.png(32, 48)))
        assertEquals(ImageInfo(ImageFormat.JPEG, 300, 20), ImageInspector.inspect(TestImages.jpeg(300, 20)))
        assertEquals(ImageInfo(ImageFormat.GIF, 64, 65), ImageInspector.inspect(TestImages.gif(64, 65)))
        assertEquals(ImageInfo(ImageFormat.WEBP, 760, 240), ImageInspector.inspect(TestImages.webp(760, 240)))
    }

    @Test
    fun `svg, html and cut-off files are no images`() {
        val texts = listOf(
            """<svg xmlns="http://www.w3.org/2000/svg"><script>alert(1)</script></svg>""",
            "<html><body>hello</body></html>", "GIF", "", "RIFF0000WEBP",
        ).map { it.toByteArray() }
        val cutOff = listOf(TestImages.png(32, 32).copyOf(10), TestImages.jpeg(32, 32).copyOf(12))
        (texts + cutOff).forEach { assertNull(ImageInspector.inspect(it), String(it, Charsets.ISO_8859_1)) }
    }

    @Test
    fun `an upload is refused when type, size or shape do not fit`() {
        assertNull(BrandingImage.FAVICON.problemWith(TestImages.png(64, 64)))
        assertNull(BrandingImage.LOGIN.problemWith(TestImages.gif(760, 240)))

        assertContains(problem(BrandingImage.FAVICON, TestImages.png(64, 32)), "quadratisch")
        assertContains(problem(BrandingImage.FAVICON, TestImages.png(16, 16)), "zu klein")
        assertContains(problem(BrandingImage.FAVICON, TestImages.gif(64, 64)), "nicht erlaubt")
        assertContains(problem(BrandingImage.LOGO_DARK, TestImages.webp(5000, 100)), "zu groß")
        assertContains(problem(BrandingImage.FAVICON, TestImages.png(64, 64).copyOf(300 * 1024)), "zu groß")
        assertContains(problem(BrandingImage.LOGO_DARK, "<svg/>".toByteArray()), "kein unterstütztes Bild")
    }

    @Test
    fun `default images are part of the panel`() {
        BrandingImage.entries.forEach {
            assertNotNull(javaClass.getResource("/static" + it.defaultUrl), it.defaultUrl)
        }
    }

    @Test
    fun `stored files get their own name and never leave the folder`(@TempDir dataDir: Path) {
        val store = BrandingImageStore(dataDir.toString())
        val first = store.save(BrandingImage.FAVICON, ImageFormat.PNG, TestImages.png(32, 32))
        val second = store.save(BrandingImage.FAVICON, ImageFormat.PNG, TestImages.png(33, 33))

        assertNotEquals(first, second)
        assertEquals(dataDir.resolve("branding").resolve(first), store.find(first))
        assertEquals(2, Files.list(dataDir.resolve("branding")).use { it.count() })

        store.delete(first)
        assertNull(store.find(first))
        listOf("../panel.db", "favicon-0123456789abcdef.png/../x", "x").forEach {
            assertThrows<IllegalArgumentException>(it) { store.find(it) }
        }
    }

    private fun problem(image: BrandingImage, bytes: ByteArray): String = TestMessages.german(assertNotNull(image.problemWith(bytes)))
}
