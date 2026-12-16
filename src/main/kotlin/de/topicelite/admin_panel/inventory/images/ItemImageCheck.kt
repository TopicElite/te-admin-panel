package de.topicelite.admin_panel.inventory.images

import de.topicelite.admin_panel.branding.ImageFormat
import de.topicelite.admin_panel.branding.ImageInspector
import de.topicelite.admin_panel.gameserver.files.FileAccess
import de.topicelite.admin_panel.gameserver.files.FileAccessException
import de.topicelite.admin_panel.gameserver.files.FileType
import de.topicelite.admin_panel.i18n.UiMessage
import de.topicelite.admin_panel.inventory.ResourceLoadCheck
import de.topicelite.admin_panel.settings.CheckFailure
import de.topicelite.admin_panel.settings.CheckResult
import de.topicelite.admin_panel.settings.IntegrationCheck
import de.topicelite.admin_panel.settings.ItemImageSettings
import de.topicelite.admin_panel.settings.SettingCategory
import de.topicelite.admin_panel.settings.SettingsService
import org.springframework.stereotype.Component
import java.io.InputStream
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.nio.file.Files
import java.time.Duration

/**
 * "Verbindung testen" on the tab "Item-Bilder": loads the test image from the chosen source the way the panel
 * would, and checks the upload path. Reads only; the one write it never does is a test upload.
 * Texts are `integration.check.item-images.*`.
 */
@Component
class ItemImageCheck(
    private val images: ItemImages,
    private val settings: SettingsService,
) : IntegrationCheck {
    override val category = SettingCategory.ITEM_IMAGES

    /** GET of an address: status and at most [MAX_DOWNLOAD] bytes. Tests replace it. */
    internal var download: (URI) -> Pair<Int, ByteArray> = ::httpGet

    override fun run(): List<CheckResult> {
        val testFile = "${settings.get(ItemImageSettings.TEST_IMAGE)}.png"
        return when (images.source()) {
            ItemImageSource.PANEL -> panel(testFile)
            ItemImageSource.WEB -> web(testFile)
            ItemImageSource.OX_INVENTORY -> oxInventory(testFile)
        }
    }

    private fun panel(testFile: String): List<CheckResult> = buildList {
        val folder = images.panelFolder
        if (Files.isDirectory(folder)) {
            val count = Files.list(folder).use { files -> files.filter { it.fileName.toString().endsWith(".png") }.count() }
            add(CheckResult(UiMessage("integration.check.item-images.folder"), true, UiMessage("integration.check.item-images.folder.panel.ok", folder.toString(), count)))
        } else {
            add(CheckResult(UiMessage("integration.check.item-images.folder"), false, UiMessage("integration.check.item-images.folder.panel.missing", folder.toString())))
        }
        add(image(testFile, images.panelFile(testFile)?.let(Files::readAllBytes)))
        val game = images.gameBase()
        add(CheckResult(UiMessage("integration.check.item-images.game"), game != null,
            if (game != null) UiMessage("integration.check.item-images.game.panel.ok", game.trimEnd('/'), game) else UiMessage("integration.check.item-images.game.panel.no-base-url")))
    }

    private fun web(testFile: String): List<CheckResult> = buildList {
        val base = images.webBase()
        if (base == null) {
            add(CheckResult(UiMessage("integration.check.item-images.web"), false, UiMessage("integration.check.item-images.web.no-base")))
            return@buildList
        }
        val address = "$base/$testFile"
        add(check(UiMessage("integration.check.item-images.web")) {
            val (status, body) = download(URI.create(address))
            if (status != HTTP_OK) throw CheckFailure(UiMessage("integration.check.item-images.web.status", address, status.toString()))
            if (ImageInspector.inspect(body) == null) throw CheckFailure(UiMessage("integration.check.item-images.web.not-an-image", address))
            UiMessage("integration.check.item-images.web.ok", address, body.size / KILO)
        })
        val folder = images.webUploadFolder()
        val problem = images.uploadProblem()
        when {
            folder == null || problem != null -> add(CheckResult(UiMessage("integration.check.item-images.upload"), false, problem ?: UiMessage("integration.check.item-images.upload.off")))
            else -> add(check(UiMessage("integration.check.item-images.upload")) {
                if (!images.open(folder).exists(folder.path)) throw CheckFailure(UiMessage("integration.check.item-images.upload.folder-missing", folder.path, folder.server.name))
                UiMessage("integration.check.item-images.upload.ok", folder.server.name, folder.path, base)
            })
        }
    }

    private fun oxInventory(testFile: String): List<CheckResult> = buildList {
        val folder = images.oxFolder()
        val problem = images.uploadProblem()
        if (folder == null || problem != null) {
            add(CheckResult(UiMessage("integration.check.item-images.server"), false, problem ?: UiMessage("integration.check.item-images.server.none")))
            return@buildList
        }
        val access = images.open(folder)
        if (!exists(access, folder.path)) {
            val found = runCatching { findOxFolders(access) }.getOrDefault(emptyList())
            val hint = if (found.isEmpty()) UiMessage("integration.check.item-images.folder.ox.none-found") else UiMessage("integration.check.item-images.folder.ox.found", found.joinToString(", "))
            add(CheckResult(UiMessage("integration.check.item-images.folder"), false, UiMessage("integration.check.item-images.folder.ox.missing", folder.path, folder.server.name, hint)))
            return@buildList
        }
        val count = access.list(folder.path).count { it.type == FileType.FILE && it.name.endsWith(".png") }
        add(CheckResult(UiMessage("integration.check.item-images.folder"), true, UiMessage("integration.check.item-images.folder.ox.ok", folder.server.name, folder.path, count)))
        add(image(testFile, images.readServer(folder, testFile)))
        add(when (ResourceLoadCheck.check(folder.file(testFile)) { readText(access, it) }) {
            ResourceLoadCheck.Result.Loaded -> CheckResult(UiMessage("integration.check.item-images.game"), true, UiMessage("integration.check.item-images.game.ox.ok", images.gameBase() ?: "?"))
            is ResourceLoadCheck.Result.NoResource -> CheckResult(UiMessage("integration.check.item-images.game"), false, UiMessage("integration.check.item-images.game.ox.no-resource", folder.path))
            is ResourceLoadCheck.Result.NotLoaded -> CheckResult(UiMessage("integration.check.item-images.game"), false, UiMessage("integration.check.item-images.game.ox.not-loaded", folder.path))
        })
        add(CheckResult(UiMessage("integration.check.item-images.note"), true, UiMessage("integration.check.item-images.note.ox-restart")))
    }

    private fun image(testFile: String, bytes: ByteArray?): CheckResult = when {
        bytes == null -> CheckResult(UiMessage("integration.check.item-images.test-image"), false, UiMessage("integration.check.item-images.test-image.missing", testFile))
        ImageInspector.inspect(bytes)?.format != ImageFormat.PNG -> CheckResult(UiMessage("integration.check.item-images.test-image"), false, UiMessage("integration.check.item-images.test-image.not-png", testFile))
        else -> CheckResult(UiMessage("integration.check.item-images.test-image"), true, UiMessage("integration.check.item-images.test-image.ok", testFile, bytes.size / KILO))
    }

    /** `ox_inventory/web/images` directly below `resources/` or in one category folder (`[ox]`). */
    internal fun findOxFolders(access: FileAccess): List<String> {
        val categories = access.list("").filter { it.type == FileType.DIRECTORY && it.name.startsWith("[") }.map { it.name }
        val candidates = listOf(OX_IMAGES) + categories.map { "$it/$OX_IMAGES" }
        val result = access.check(candidates)
        return candidates - result.missing.toSet() - result.outside.toSet()
    }

    private fun exists(access: FileAccess, path: String): Boolean = try {
        access.exists(path)
    } catch (_: FileAccessException) {
        false
    }

    private fun readText(access: FileAccess, path: String): String? = try {
        access.read(path, MAX_MANIFEST).toString(Charsets.UTF_8)
    } catch (_: FileAccessException) {
        null
    }

    private fun httpGet(uri: URI): Pair<Int, ByteArray> {
        val request = HttpRequest.newBuilder(uri).timeout(TIMEOUT).GET().build()
        val response = CLIENT.send(request, HttpResponse.BodyHandlers.ofInputStream())
        return response.statusCode() to response.body().use(::limited)
    }

    private fun limited(stream: InputStream): ByteArray = stream.readNBytes(MAX_DOWNLOAD)

    private companion object {
        const val OX_IMAGES = "ox_inventory/web/images"
        const val HTTP_OK = 200
        const val KILO = 1024
        const val MAX_DOWNLOAD = ItemImages.MAX_IMAGE_BYTES
        const val MAX_MANIFEST = 256 * 1024
        val TIMEOUT: Duration = Duration.ofSeconds(10)

        /** Redirects are not followed: the address in the settings has to be the one that answers. */
        val CLIENT: HttpClient = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5))
            .followRedirects(HttpClient.Redirect.NEVER).build()
    }
}
