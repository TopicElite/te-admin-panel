package de.topicelite.admin_panel.utils

import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import kotlin.test.assertEquals
import kotlin.test.assertNull

class SafePathTest {

    @TempDir
    lateinit var base: Path

    @Test
    fun `plain names and sub folders stay below the base`() {
        val root = base.toAbsolutePath().normalize()
        assertEquals(root.resolve("a.sql"), SafePath.resolveInside(base, "a.sql"))
        assertEquals(root.resolve("sub").resolve("b.png"), SafePath.resolveInside(base, "sub/b.png"))
        assertEquals(root.resolve("c.png"), SafePath.resolveInside(base, "sub/../c.png"))
    }

    @Test
    fun `names that leave the base are refused`() {
        listOf("../x", "..", ".", "", "sub/../../x", "/etc/passwd", "a\u0000b").forEach { name ->
            assertThrows<SafePath.OutsideBaseException>(name) { SafePath.resolveInside(base, name) }
            assertNull(SafePath.resolveInsideOrNull(base, name), name)
        }
    }

    @Test
    fun `a sibling folder with the same prefix is outside`() {
        val inner = base.resolve("data")
        assertThrows<SafePath.OutsideBaseException> { SafePath.resolveInside(inner, "../data-other/x") }
    }

    @Test
    fun `a relative base is resolved against the working directory`() {
        val relative = Path.of("some-folder")
        assertEquals(relative.toAbsolutePath().normalize().resolve("x"), SafePath.resolveInside(relative, "x"))
        assertThrows<SafePath.OutsideBaseException> { SafePath.resolveInside(relative, "../x") }
    }
}
