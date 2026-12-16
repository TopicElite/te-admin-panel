package de.topicelite.admin_panel.gameserver.transfer

import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** Progress lines of `--info=progress2` are read as progress, never as log lines, whatever unit rsync writes. */
class RsyncProgressTest {

    private fun percent(line: String): Pair<String, String>? =
        Rsync.OVERALL_PROGRESS.find(line)?.let { it.groupValues[1] to it.groupValues[2] }

    @Test
    fun `plain numbers with thousands separators`() {
        assertEquals("45" to "12.34MB/s", percent("      1,234,567  45%   12.34MB/s    0:00:12 (xfr#3, to-chk=10/50)"))
    }

    @Test
    fun `sizes with a unit as rsync 3_2 writes them`() {
        assertEquals("100" to "0B/s", percent("            780B 100%       0B/s    0:00:00  "))
        assertEquals("100" to "0B/s", percent("            780B 100%       0B/s    0:00:00 (xfr#1, to-chk=0/1)"))
        assertEquals("7" to "1.10MB/s", percent("          1.23kB   7%    1.10MB/s    0:00:01"))
        assertEquals("50" to "3.2MiB/s", percent("          4.5MiB  50%    3.2MiB/s    0:00:01"))
        assertEquals("12" to "800.00kB/s", percent("         12.34M  12%  800.00kB/s    0:00:30"))
    }

    @Test
    fun `file names stay log lines`() {
        assertNull(percent("blips.lua"))
        assertNull(percent("[te]/te_world/client/blips.lua"))
        assertNull(percent("100 percent.lua"))
    }
}
