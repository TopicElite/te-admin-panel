package de.topicelite.admin_panel.services.update

import de.topicelite.admin_panel.configs.PanelDataDir
import org.springframework.beans.factory.annotation.Value
import org.springframework.stereotype.Component
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.nio.file.StandardOpenOption

/**
 * The start script that can switch JARs (`deploy/jar/start.sh`, `start.ps1`) sets `PANEL_LAUNCHER=2`, the folder of
 * the JARs and the name of the one it started. Without it (old systemd unit, `java -jar` by hand, Docker) the panel
 * cannot update itself and only shows the steps.
 */
@Component
class PanelLauncher(
    @Value("\${panel.launcher:}") launcher: String,
    @Value("\${panel.app-dir:}") appDir: String,
    @Value("\${panel.launcher-jar:}") jar: String,
    dataDir: PanelDataDir,
) {
    val appDir: Path? = appDir.trim().takeIf { it.isNotEmpty() }?.let { Path.of(it).toAbsolutePath().normalize() }
    val jar: String? = jar.trim().takeIf { PanelUpdateFiles.validJar(it) }
    val files = PanelUpdateFiles(dataDir.root.resolve("update"))
    private val present = launcher.trim() == VERSION && this.appDir != null && this.jar != null

    /** The launcher started this panel and its JAR folder takes a new file. */
    fun available(): Boolean = present && appDir != null && Files.isDirectory(appDir) && Files.isWritable(appDir)

    /** Copies a checked JAR next to the running one; the name is only visible once the file is complete. */
    fun install(source: Path, name: String): Path {
        require(PanelUpdateFiles.validJar(name)) { "Unexpected JAR name $name" }
        val dir = appDir ?: error("No launcher")
        val target = dir.resolve(name)
        val part = dir.resolve("$name.part")
        Files.copy(source, part, StandardCopyOption.REPLACE_EXISTING)
        Files.move(part, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
        return target
    }

    /** Old JARs go, the running one and the way back stay; Windows refuses to delete a JAR in use, which is fine. */
    fun prune(keep: Set<String>) {
        val dir = appDir ?: return
        Files.list(dir).use { all ->
            all.filter { val n = it.fileName.toString(); PanelUpdateFiles.validJar(n) && n.startsWith("te-admin-panel-") && n !in keep }
                .forEach { runCatching { Files.delete(it) } }
        }
    }

    companion object {
        const val VERSION = "2"
    }
}

/**
 * The state the panel and the start script share in `<data>/update/`, as `key=value` lines a shell reads without
 * a JSON parser: `pending` (an update the next start carries out), `failed` (a start that broke, with the changesets it
 * applied), `rolled-back` (the script went back by itself), `last` (the update that worked, for `--rollback`).
 */
class PanelUpdateFiles(val dir: Path) {
    val pending: Path = dir.resolve("pending")
    val failed: Path = dir.resolve("failed")
    val rolledBack: Path = dir.resolve("rolled-back")
    val last: Path = dir.resolve("last")
    val backups: Path = dir.resolve("backup")

    fun read(file: Path): Map<String, String> {
        if (!Files.isRegularFile(file)) return emptyMap()
        return Files.readAllLines(file).mapNotNull { line ->
            val at = line.indexOf('=')
            if (at < 1) null else line.substring(0, at) to line.substring(at + 1)
        }.toMap()
    }

    fun write(file: Path, values: Map<String, String>) {
        Files.createDirectories(dir)
        val text = values.entries.joinToString("") { (k, v) -> "$k=${clean(v)}\n" }
        val temp = file.resolveSibling("${file.fileName}.tmp")
        Files.writeString(temp, text, StandardOpenOption.CREATE, StandardOpenOption.TRUNCATE_EXISTING, StandardOpenOption.WRITE)
        Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
    }

    fun delete(file: Path) {
        Files.deleteIfExists(file)
    }

    companion object {
        private val JAR = Regex("te-admin-panel(-[0-9A-Za-z.+-]{1,64})?\\.jar")

        /** A file name only, never a path: the start script refuses everything else as well. */
        fun validJar(name: String): Boolean = JAR.matches(name) && ".." !in name

        /** One line per value, nothing the shell's `sed` would trip over. */
        fun clean(value: String): String = value.replace(Regex("[\\r\\n]"), " ").take(500)
    }
}
