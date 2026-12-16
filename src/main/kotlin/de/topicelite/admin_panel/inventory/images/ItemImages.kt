package de.topicelite.admin_panel.inventory.images

import de.topicelite.admin_panel.branding.ImageFormat
import de.topicelite.admin_panel.branding.ImageInspector
import de.topicelite.admin_panel.configs.MainConfig
import de.topicelite.admin_panel.configs.PanelDataDir
import de.topicelite.admin_panel.gameserver.GameServerFiles
import de.topicelite.admin_panel.gameserver.GameServerService
import de.topicelite.admin_panel.gameserver.ServerKey
import de.topicelite.admin_panel.gameserver.ServerRoot
import de.topicelite.admin_panel.gameserver.files.FileAccess
import de.topicelite.admin_panel.gameserver.files.FileAccessException
import de.topicelite.admin_panel.gameserver.files.WriteMode
import de.topicelite.admin_panel.i18n.UiMessage
import de.topicelite.admin_panel.settings.ItemImageSettings
import de.topicelite.admin_panel.settings.SettingsService
import de.topicelite.admin_panel.utils.SafePath
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Service
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.Path

/** What the settings tab shows about the chosen source. */
data class ItemImageStatus(
    val source: ItemImageSource,
    val displayBase: String,
    val gameBase: String?,
    val uploadProblem: UiMessage?,
) {
    /** The line for `server.cfg` that points ox_inventory at the panel (source "Panel"). */
    val imagePathCommand: String
        get() = "setr inventory:imagepath \"" + (gameBase?.trimEnd('/') ?: "<panel-url>${ItemImages.PATH}") + "\""
}

/** Uploading is not possible now; [problem] is the reason for the page (`item-images.problem.*`). */
class ItemImageUnavailable(val problem: UiMessage) : FileAccessException(problem.key)

/**
 * The one place that knows where item images are ([ItemImageSource], tab "Item-Bilder"): the address the
 * browser loads them from, the address te_staff gets for the game, and where an upload goes. Every page,
 * script and the upload ask here instead of building `/item-images/…` themselves.
 *
 * - **Panel:** `<panel.data-dir>/items`, served by `ItemImageController` without sign-in.
 * - **Web server:** the browser loads `<base>/<file>` directly; uploads only with a write path (a folder
 *   below the data folder of a server, which the web server serves).
 * - **ox_inventory:** `web/images` on a game server through its file access; the browser cannot load
 *   `nui://`, so `ItemImageController` reads the file for signed-in users ([fetch], cached).
 */
@Service
class ItemImages(
    private val settings: SettingsService,
    private val dataDir: PanelDataDir,
    private val servers: GameServerService,
    private val files: GameServerFiles,
    private val mainConfig: MainConfig,
    private val cache: ItemImageCache,
) {
    private val log = LoggerFactory.getLogger(javaClass)

    fun source(): ItemImageSource = ItemImageSource.of(settings.get(ItemImageSettings.SOURCE))

    /** Folder of the source "Panel". */
    val panelFolder: Path get() = dataDir.itemImages

    /** Address prefix the browser loads images from, always ending in `/`. */
    fun displayBase(): String = when (source()) {
        ItemImageSource.WEB -> webBase()?.let { "$it/" } ?: PANEL_BASE
        ItemImageSource.PANEL, ItemImageSource.OX_INVENTORY -> PANEL_BASE
    }

    /**
     * Address prefix for te_staff in the game, ending in `/`; `null` when it cannot be known (source
     * "Panel" without `panel.base-url`) — te_staff then keeps its own default.
     */
    fun gameBase(): String? = when (source()) {
        ItemImageSource.PANEL -> mainConfig.domain.trim().trimEnd('/')
            .takeIf { it.startsWith("https://") || it.startsWith("http://") }?.let { "$it$PATH/" }
        ItemImageSource.WEB -> webBase()?.let { "$it/" }
        ItemImageSource.OX_INVENTORY -> ServerFolder.nuiBase(settings.get(ItemImageSettings.OX_FOLDER))
    }

    /** Base address of the source "web server" without trailing `/`. */
    fun webBase(): String? = settings.find(ItemImageSettings.WEB_BASE_URL)?.trimEnd('/')

    /** The ox_inventory image folder: the configured server, without one the main server. */
    fun oxFolder(): ServerFolder? {
        val key = settings.find(ItemImageSettings.OX_SERVER)
        val server = if (key == null) servers.primary() else servers.find(ServerKey.parse(key))
        return server?.let { ServerFolder(it, ServerRoot.RESOURCES, settings.get(ItemImageSettings.OX_FOLDER)) }
    }

    /** Write path of the source "web server", `null` when none is set up. */
    fun webUploadFolder(): ServerFolder? {
        val folder = settings.find(ItemImageSettings.WEB_UPLOAD_FOLDER) ?: return null
        val server = servers.find(ServerKey.parse(settings.find(ItemImageSettings.WEB_UPLOAD_SERVER))) ?: return null
        return ServerFolder(server, ServerRoot.DATA, folder)
    }

    /** Why an upload is not possible now, `null` when it is. Says nothing about the folder on disk. */
    fun uploadProblem(): UiMessage? = when (source()) {
        ItemImageSource.PANEL -> null
        ItemImageSource.WEB -> when {
            webBase() == null -> UiMessage("item-images.problem.no-base")
            settings.find(ItemImageSettings.WEB_UPLOAD_SERVER) == null || settings.find(ItemImageSettings.WEB_UPLOAD_FOLDER) == null ->
                UiMessage("item-images.problem.read-only")
            else -> folderProblem(webUploadFolder())
        }
        ItemImageSource.OX_INVENTORY -> folderProblem(oxFolder())
    }

    fun status(): ItemImageStatus = ItemImageStatus(source(), displayBase(), gameBase(), uploadProblem())

    private fun folderProblem(folder: ServerFolder?): UiMessage? = when {
        folder == null -> UiMessage("item-images.problem.no-server")
        !files.isAvailable(folder.server, folder.root) -> UiMessage("item-images.problem.no-file-access", folder.server.name)
        else -> null
    }

    /**
     * Writes [png] as [fileName] into the chosen source. Throws [ItemImageUnavailable] when uploading is off
     * or the folder is missing, [FileAccessException] when writing fails; the content must already be a real PNG.
     */
    fun store(fileName: String, png: ByteArray) {
        require(ItemImageNames.isFile(fileName) && fileName.endsWith(".png")) { "Ungültiger Dateiname: $fileName" }
        require(ImageInspector.inspect(png)?.format == ImageFormat.PNG) { "Kein PNG-Bild." }
        uploadProblem()?.let { throw ItemImageUnavailable(it) }
        when (source()) {
            ItemImageSource.PANEL -> writePanel(fileName, png)
            ItemImageSource.WEB -> writeServer(webUploadFolder()!!, fileName, png)
            ItemImageSource.OX_INVENTORY -> writeServer(oxFolder()!!, fileName, png)
        }
    }

    private fun writePanel(fileName: String, png: ByteArray) {
        val folder = panelFolder.toAbsolutePath().normalize()
        Files.createDirectories(folder)
        // Second guard next to the name pattern: the target lies directly in the image folder.
        val target = SafePath.resolveInside(folder, fileName)
        check(target.parent == folder) { "Ungültiger Dateiname: $fileName" }
        Files.write(target, png)
    }

    /** The folder has to exist: a wrong path would otherwise create folders nobody serves. */
    private fun writeServer(folder: ServerFolder, fileName: String, png: ByteArray) {
        val access = open(folder)
        if (!access.exists(folder.path)) throw ItemImageUnavailable(UiMessage("item-images.problem.folder-missing", folder.path, folder.server.name))
        access.write(folder.file(fileName), png, WriteMode.UPSERT)
        cache.remember(folder.cacheScope, fileName, png)
    }

    /** The image file of the source "Panel", `null` when the name is not allowed or no such file exists. */
    fun panelFile(fileName: String): Path? {
        if (!ItemImageNames.isFile(fileName)) return null
        val folder = panelFolder.toAbsolutePath().normalize()
        val candidate = SafePath.resolveInsideOrNull(folder, fileName) ?: return null
        if (candidate.parent != folder || !Files.isRegularFile(candidate, LinkOption.NOFOLLOW_LINKS)) return null
        return candidate
    }

    /** An image of the source "ox_inventory", read from the server or the cache; only real images. */
    fun fetch(fileName: String): ByteArray? {
        if (source() != ItemImageSource.OX_INVENTORY || !ItemImageNames.isFile(fileName)) return null
        val folder = oxFolder()?.takeIf { folderProblem(it) == null } ?: return null
        return cache.get(folder.cacheScope, fileName) { readServer(folder, fileName) }
    }

    internal fun readServer(folder: ServerFolder, fileName: String): ByteArray? = try {
        open(folder).read(folder.file(fileName), MAX_IMAGE_BYTES).takeIf { ImageInspector.inspect(it) != null }
    } catch (e: FileAccessException) {
        log.debug("Item image {} not readable on {}: {}", fileName, folder.server.key, e.message)
        null
    }

    internal fun open(folder: ServerFolder): FileAccess = files.open(folder.server, folder.root)

    companion object {
        /** Address prefix of the panel's own image route (`ItemImageController`). */
        const val PATH = "/item-images"
        const val PANEL_BASE = "$PATH/"
        const val MAX_IMAGE_BYTES = 2 * 1024 * 1024
    }
}
