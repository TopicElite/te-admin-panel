package de.topicelite.admin_panel.gameserver.files

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class RelativePathTest {

    @Test
    fun `slashes around and between segments do not matter`() {
        assertEquals("[esx]/es_extended", RelativePath.parse("/[esx]//es_extended/").toString())
        assertTrue(RelativePath.parse("").isRoot)
        assertTrue(RelativePath.parse("/").isRoot)
    }

    @Test
    fun `names used by FiveM resources are allowed`() {
        listOf("[bl]/my res", "stream/adder+hi.ytd", "stream/mp_m_freemode_01^jbib_000_u.ydd", "a..b/c", "\$weird/`name`").forEach {
            assertEquals(it, RelativePath.parse(it).toString())
        }
    }

    @Test
    fun `paths that could leave the root are refused`() {
        listOf(
            "..", "../etc", "a/../../etc", "a/..", ".", "a/./b",
            "a\\..\\b", "..\\..\\Windows", "C:/Windows", "c:Windows", "\\\\server\\share",
            "a\u0000b", "a\nb", "a\tb",
        ).forEach { path ->
            assertFailsWith<UnsafePathException>("expected refusal: $path") { RelativePath.parse(path) }
        }
    }

    @Test
    fun `refusals are security exceptions so that callers can tell them apart`() {
        assertFailsWith<SecurityException> { RelativePath.parse("../x") }
    }
}
