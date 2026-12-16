package de.topicelite.admin_panel.gameserver.ssh

import de.topicelite.admin_panel.i18n.UiMessage
import de.topicelite.admin_panel.gameserver.files.FileAccessException
import de.topicelite.admin_panel.setup.SetupService
import org.springframework.beans.factory.annotation.Value
import org.springframework.stereotype.Component
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption.REPLACE_EXISTING

class HostKeyNotConfirmedException(alias: String) :
    FileAccessException("The SSH host key of \"$alias\" is not confirmed yet.", UiMessage("files.error.ssh.host-key-unconfirmed", alias))

/**
 * Writes the confirmed host keys of a server to its own `known_hosts` below `<panel.data-dir>/ssh`.
 * The database is the source; a file changed by hand is put right before the next connection.
 */
@Component
class KnownHostsStore(@Value("\${${SetupService.DATA_DIR_PROPERTY}:data}") dataDir: String) {

    private val folder: Path = Path.of(dataDir).toAbsolutePath().normalize().resolve("ssh")

    @Synchronized
    fun fileFor(target: SshTarget): Path {
        if (target.hostKeys.isEmpty()) throw HostKeyNotConfirmedException(target.alias)
        val file = folder.resolve("${target.alias}.known_hosts")
        val content = target.hostKeys.joinToString("") { "${aliasOf(target)} $it\n" }
        if (!Files.isRegularFile(file) || Files.readString(file) != content) replace(file, content, target.alias)
        return file
    }

    /** Through a temporary file, so a running ssh never reads a half-written list. */
    private fun replace(file: Path, content: String, alias: String) {
        Files.createDirectories(folder)
        val temporary = Files.createTempFile(folder, alias, ".tmp")
        Files.writeString(temporary, content)
        Files.move(temporary, file, REPLACE_EXISTING)
    }

    companion object {
        fun aliasOf(target: SshTarget): String = "game-server-${target.alias}"
    }
}
