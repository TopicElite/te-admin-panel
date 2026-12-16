package de.topicelite.admin_panel.gameserver.files

import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.io.TempDir
import java.io.IOException
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.nio.file.Path
import java.nio.file.attribute.PosixFilePermissions
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class LocalFileAccessTest {

    @TempDir lateinit var temp: Path
    private lateinit var root: Path
    private lateinit var outside: Path
    private lateinit var files: FileAccess
    private lateinit var strict: FileAccess

    @BeforeTest
    fun setUp() {
        root = Files.createDirectory(temp.resolve("resources"))
        outside = Files.createDirectory(temp.resolve("outside"))
        Files.writeString(outside.resolve("secret.txt"), "secret")
        files = LocalFileAccess(root.toString())
        strict = LocalFileAccess(root.toString(), SymlinkPolicy.FORBIDDEN)
    }

    private fun link(name: String, target: Path): Path = try {
        Files.createSymbolicLink(root.resolve(name), target)
    } catch (e: IOException) {
        assumeTrue(false, "symlinks not available: ${e.message}")
        throw e
    }

    private fun text(path: String) = files.read(path).toString(Charsets.UTF_8)

    @Test
    fun `writes reads lists and deletes`() {
        files.write("[bl]/res/config.lua", "a = 1".toByteArray())
        assertEquals("a = 1", text("[bl]/res/config.lua"))
        assertTrue(files.exists("[bl]/res"))
        assertEquals(listOf("res" to FileType.DIRECTORY), files.list("[bl]").map { it.name to it.type })
        files.write("[bl]/res/config.lua", "a = 2, longer".toByteArray())
        files.write("[bl]/res/config.lua", "a".toByteArray())
        assertEquals("a", text("[bl]/res/config.lua"))
        assertEquals(listOf("config.lua"), files.list("[bl]/res").map { it.name }, "no temporary file stays behind")
        files.delete("[bl]")
        assertFalse(files.exists("[bl]"))
    }

    @Test
    fun `write modes`() {
        assertFailsWith<FileMissingException> { files.write("a.cfg", ByteArray(1), WriteMode.REPLACE) }
        files.write("a.cfg", "1".toByteArray(), WriteMode.CREATE)
        assertFailsWith<FileExistsException> { files.write("a.cfg", "2".toByteArray(), WriteMode.CREATE) }
        assertEquals("1", text("a.cfg"))
        Files.createDirectory(root.resolve("folder"))
        assertFailsWith<FileAccessException> { files.write("folder", ByteArray(1)) }
    }

    @Test
    fun `missing and oversized files`() {
        assertFailsWith<FileMissingException> { files.read("nope.lua") }
        assertFailsWith<FileMissingException> { files.list("nope") }
        files.write("big", ByteArray(100))
        assertFailsWith<FileAccessException> { files.read("big", maxBytes = 99) }
        assertContentEquals(ByteArray(100), files.read("big", maxBytes = 100))
    }

    @Test
    fun `missing root is reported, not created`() {
        val access = LocalFileAccess(temp.resolve("gone").toString())
        assertFailsWith<FileAccessException> { access.write("a", ByteArray(1)) }
        assertFalse(Files.exists(temp.resolve("gone")))
    }

    @Test
    fun `the root itself cannot be written located or deleted`() {
        listOf("", "/").forEach { path ->
            assertFailsWith<UnsafePathException> { files.delete(path) }
            assertFailsWith<UnsafePathException> { files.locate(path) }
            assertFailsWith<UnsafePathException> { files.write(path, ByteArray(1)) }
        }
        assertTrue(files.list("").isEmpty())
    }

    @Test
    fun `traversal is refused by every operation`() {
        listOf("../outside/secret.txt", "x/../../outside/secret.txt", "..\\outside\\secret.txt").forEach { path ->
            assertFailsWith<UnsafePathException> { files.read(path) }
            assertFailsWith<UnsafePathException> { files.list(path) }
            assertFailsWith<UnsafePathException> { files.write(path, ByteArray(1)) }
            assertFailsWith<UnsafePathException> { files.exists(path) }
            assertFailsWith<UnsafePathException> { files.realPath(path) }
            assertFailsWith<UnsafePathException> { files.locate(path) }
            assertFailsWith<UnsafePathException> { files.delete(path) }
            assertFailsWith<UnsafePathException> { files.isPresent(path) }
            assertFailsWith<UnsafePathException> { files.createFolders(path) }
            assertFailsWith<UnsafePathException> { files.adoptPermissions(path) }
        }
        assertEquals("secret", Files.readString(outside.resolve("secret.txt")))
    }

    @Test
    fun `a symlink out of the root is refused by every operation`() {
        link("escape", outside)
        listOf("escape/secret.txt", "escape/new.txt", "escape/new/deep.txt").forEach { path ->
            assertFailsWith<UnsafePathException> { files.write(path, "x".toByteArray()) }
            assertFailsWith<UnsafePathException> { files.exists(path) }
            assertFailsWith<UnsafePathException> { files.locate(path) }
            assertFailsWith<UnsafePathException> { files.delete(path) }
        }
        assertFailsWith<UnsafePathException> { files.read("escape/secret.txt") }
        assertFailsWith<UnsafePathException> { files.list("escape") }
        assertFailsWith<UnsafePathException> { files.realPath("escape") }
        assertFailsWith<UnsafePathException> { files.createFolders("escape/new") }
        assertFailsWith<UnsafePathException> { files.isPresent("escape/secret.txt") }
        assertFailsWith<UnsafePathException> { files.adoptPermissions("escape/secret.txt") }
        assertEquals(listOf("secret.txt"), Files.list(outside).use { s -> s.map { it.fileName.toString() }.toList() })
    }

    @Test
    fun `a symlink as file is not written through`() {
        link("config.lua", outside.resolve("secret.txt"))
        assertFailsWith<UnsafePathException> { files.write("config.lua", "x".toByteArray()) }
        assertFailsWith<UnsafePathException> { files.read("config.lua") }
        assertEquals("secret", Files.readString(outside.resolve("secret.txt")))
    }

    @Test
    fun `a dangling symlink is refused`() {
        link("dangling", outside.resolve("missing"))
        assertFailsWith<UnsafePathException> { files.write("dangling", "x".toByteArray()) }
        assertFailsWith<UnsafePathException> { files.write("dangling/x", "x".toByteArray()) }
        assertFalse(Files.exists(outside.resolve("missing")))
    }

    @Test
    fun `a symlink inside the root works unless symlinks are forbidden`() {
        files.write("real/file.txt", "inside".toByteArray())
        link("alias", root.resolve("real"))
        assertEquals("inside", text("alias/file.txt"))
        assertEquals(files.realPath("real/file.txt"), files.realPath("alias/file.txt"))
        assertFailsWith<UnsafePathException> { strict.read("alias/file.txt") }
        assertFailsWith<UnsafePathException> { strict.write("alias/new.txt", ByteArray(1)) }
        assertEquals("inside", strict.read("real/file.txt").toString(Charsets.UTF_8))
    }

    @Test
    fun `deleting a symlink keeps its target`() {
        link("escape", outside)
        files.delete("escape")
        assertFalse(Files.exists(root.resolve("escape"), NOFOLLOW_LINKS))
        assertTrue(Files.exists(outside.resolve("secret.txt")))
        Files.createDirectory(root.resolve("folder"))
        Files.createSymbolicLink(root.resolve("folder/link"), outside)
        files.delete("folder")
        assertTrue(Files.exists(outside.resolve("secret.txt")))
    }

    @Test
    fun `the root may be reached over a symlink itself`() {
        files.write("a.txt", "x".toByteArray())
        val alias = try {
            Files.createSymbolicLink(temp.resolve("alias"), root)
        } catch (e: IOException) {
            assumeTrue(false, "symlinks not available: ${e.message}")
            return
        }
        listOf(SymlinkPolicy.INSIDE_ROOT, SymlinkPolicy.FORBIDDEN).forEach { policy ->
            assertEquals("x", LocalFileAccess(alias.toString(), policy).read("a.txt").toString(Charsets.UTF_8))
        }
    }

    @Test
    fun `check sorts paths into missing and outside`() {
        files.write("here/file.txt", "x".toByteArray())
        link("escape", outside)
        val check = files.check(listOf("here", "here/file.txt", "gone", "escape", "escape/secret.txt"))
        assertEquals(listOf("gone"), check.missing)
        assertEquals(listOf("escape", "escape/secret.txt"), check.outside)
        assertEquals(PathCheck(emptyList(), emptyList()), files.check(emptyList()))
    }

    @Test
    fun `isPresent sees the entry itself, also a dangling symlink`() {
        files.write("a/b.txt", "b".toByteArray())
        assertTrue(files.isPresent("a/b.txt"))
        assertFalse(files.isPresent("a/c.txt"))
        assertFalse(files.isPresent("gone/c.txt"))
        link("a/dangling", outside.resolve("missing"))
        assertTrue(files.isPresent("a/dangling"))
        assertFailsWith<UnsafePathException> { files.isPresent("") }
    }

    @Test
    fun `createFolders creates the missing parents only`() {
        files.createFolders("[bl]/res/stream")
        assertTrue(Files.isDirectory(root.resolve("[bl]/res/stream")))
        files.createFolders("[bl]/res/stream")
        files.createFolders("")
    }

    @Test
    fun `adoptPermissions makes files readable and not executable, folders enterable`() {
        assumeTrue(Files.getFileStore(root).supportsFileAttributeView("posix"))
        files.write("res/run.sh", "x".toByteArray())
        Files.setPosixFilePermissions(root.resolve("res/run.sh"), PosixFilePermissions.fromString("rwx------"))
        Files.setPosixFilePermissions(root.resolve("res"), PosixFilePermissions.fromString("rwx------"))
        link("res/escape", outside)
        Files.setPosixFilePermissions(outside.resolve("secret.txt"), PosixFilePermissions.fromString("rw-------"))
        files.adoptPermissions("res")
        assertEquals("rw-r--r--", PosixFilePermissions.toString(Files.getPosixFilePermissions(root.resolve("res/run.sh"))))
        assertEquals("rwxr-xr-x", PosixFilePermissions.toString(Files.getPosixFilePermissions(root.resolve("res"))))
        assertEquals("rw-------", PosixFilePermissions.toString(Files.getPosixFilePermissions(outside.resolve("secret.txt"))))
        assertFailsWith<FileMissingException> { files.adoptPermissions("gone") }
    }

    @Test
    fun `new files take their mode from a reference or their folder, existing ones keep it`() {
        assumeTrue(Files.getFileStore(root).supportsFileAttributeView("posix"))
        Files.writeString(root.resolve("server.cfg"), "x")
        Files.setPosixFilePermissions(root.resolve("server.cfg"), PosixFilePermissions.fromString("rw-r-----"))
        Files.setPosixFilePermissions(root, PosixFilePermissions.fromString("rwxr-x---"))

        files.write("configs/a.cfg", "x".toByteArray(), WriteMode.CREATE, permissionsLike = "server.cfg")
        assertEquals("rw-r-----", mode("configs/a.cfg"))
        assertEquals("rwxr-x---", mode("configs"))
        files.write("plain.lua", "x".toByteArray())
        assertEquals("rw-r-----", mode("plain.lua"), "folder mode without execute bits")

        Files.setPosixFilePermissions(root.resolve("plain.lua"), PosixFilePermissions.fromString("rw-------"))
        val inode = Files.getAttribute(root.resolve("plain.lua"), "unix:ino")
        files.write("plain.lua", "changed".toByteArray())
        assertEquals("rw-------", mode("plain.lua"))
        assertEquals(inode, Files.getAttribute(root.resolve("plain.lua"), "unix:ino"))
    }

    private fun mode(path: String) = PosixFilePermissions.toString(Files.getPosixFilePermissions(root.resolve(path)))
}
