package de.topicelite.admin_panel.services.update

import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Files
import java.nio.file.Path
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class ResourceArchiveTest {
    @TempDir lateinit var temp: Path

    private fun zip(vararg entries: Pair<String, String>): Path {
        val file = temp.resolve("a-${entries.size}-${System.nanoTime()}.zip")
        ZipOutputStream(Files.newOutputStream(file)).use { out ->
            entries.forEach { (name, text) ->
                out.putNextEntry(ZipEntry(name))
                out.write(text.toByteArray())
                out.closeEntry()
            }
        }
        return file
    }

    private fun refused(file: Path, resource: String = "te_x", max: Long = 1_000_000) =
        assertFailsWith<UpdateException> { ResourceArchive.read(file, resource, max) }

    @Test
    fun `reads files below the resource folder with their digest`() {
        val archive = ResourceArchive.read(zip("te_x/" to "", "te_x/fxmanifest.lua" to "version '1.0.0'", "te_x/server/a.lua" to "a"), "te_x", 1_000)
        assertEquals(setOf("fxmanifest.lua", "server/a.lua"), archive.files.keys)
        assertEquals("ca978112ca1bbdcafac231b39a23dc4da786eff8147c4e72b9807785afee48bb", archive.files.getValue("server/a.lua").sha256)
        assertEquals("version '1.0.0'", archive.manifest)
        assertEquals("a", archive.open("server/a.lua").use { it.readBytes().toString(Charsets.UTF_8) })
    }

    @Test
    fun `refuses zip slip, absolute paths, a wrong top folder and a missing manifest`() {
        refused(zip("te_x/fxmanifest.lua" to "", "te_x/../evil.lua" to "x"))
        refused(zip("te_x/fxmanifest.lua" to "", "/etc/passwd" to "x"))
        refused(zip("te_x/fxmanifest.lua" to "", "other/a.lua" to "x"))
        refused(zip("te_x/fxmanifest.lua" to ""), resource = "te_y")
        refused(zip("te_x/a.lua" to "x"))
        refused(zip("te_x/fxmanifest.lua" to "", "te_x/a\$b.lua" to "x"))
    }

    @Test
    fun `refuses an archive larger than the limit once unpacked`() {
        val e = refused(zip("te_x/fxmanifest.lua" to "", "te_x/big.bin" to "x".repeat(5000)), max = 1000)
        assertContains(e.message.orEmpty(), "limit")
    }

    @Test
    fun `refuses a symlink entry`() {
        val file = zip("te_x/fxmanifest.lua" to "", "te_x/link" to "/etc/passwd")
        markAsUnixSymlink(file, "te_x/link")
        refused(file)
    }

    /** Sets "made by Unix" and S_IFLNK in the central directory entry of [name], as `zip -y` writes it. */
    private fun markAsUnixSymlink(file: Path, name: String) {
        val bytes = Files.readAllBytes(file)
        val nameBytes = name.toByteArray()
        var pos = 0
        while (pos < bytes.size - 46) {
            if (bytes[pos] == 0x50.toByte() && bytes[pos + 1] == 0x4b.toByte() && bytes[pos + 2] == 0x01.toByte() && bytes[pos + 3] == 0x02.toByte() &&
                bytes.copyOfRange(pos + 46, pos + 46 + nameBytes.size).contentEquals(nameBytes)
            ) {
                bytes[pos + 5] = 3
                val mode = 0xA1FF
                bytes[pos + 40] = (mode and 0xFF).toByte()
                bytes[pos + 41] = (mode shr 8).toByte()
                Files.write(file, bytes)
                return
            }
            pos++
        }
        error("entry $name not found")
    }
}
