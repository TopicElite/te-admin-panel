package de.topicelite.admin_panel.configs

import de.topicelite.admin_panel.setup.SetupService
import org.springframework.beans.factory.annotation.Value
import org.springframework.stereotype.Component
import java.nio.file.Path

/**
 * Folders below `panel.data-dir` for everything the panel writes itself. One property instead of a path
 * per feature: Docker mounts one volume (`/data`), a systemd install gives the panel user one folder.
 */
@Component
class PanelDataDir(@Value("\${${SetupService.DATA_DIR_PROPERTY}:data}") dataDir: String) {

    val root: Path = Path.of(dataDir).toAbsolutePath().normalize()

    /** HTML transcripts of closed tickets. */
    val transcripts: Path get() = root.resolve("transcripts")

    /** Screenshots of in-game reports, `<reportId>/<serverId>.<ext>`. */
    val reportImages: Path get() = root.resolve("report-images")

    /** SQL backups of game-database rows before the panel changes them. */
    val charBackups: Path get() = root.resolve("char-backups")

    /** Backups of deploy transfers, `<requestId>/<timestamp>/…`. */
    val deployBackups: Path get() = root.resolve("deploy-backups")

    /** Uploaded item images, `<name>.png`. */
    val itemImages: Path get() = root.resolve("items")

    /** Import area: uploaded or fetched source data between preview and run, `<token>/…`, kept a day. */
    val imports: Path get() = root.resolve("import")
}
