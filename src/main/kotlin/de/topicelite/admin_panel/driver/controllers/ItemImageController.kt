package de.topicelite.admin_panel.driver.controllers

import de.topicelite.admin_panel.branding.ImageInspector
import de.topicelite.admin_panel.inventory.images.ItemImageNames
import de.topicelite.admin_panel.inventory.images.ItemImageSource
import de.topicelite.admin_panel.inventory.images.ItemImages
import jakarta.servlet.http.HttpServletRequest
import org.springframework.core.io.ByteArrayResource
import org.springframework.core.io.FileSystemResource
import org.springframework.core.io.Resource
import org.springframework.http.CacheControl
import org.springframework.http.HttpStatus
import org.springframework.http.MediaType
import org.springframework.http.ResponseEntity
import org.springframework.stereotype.Controller
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import java.net.URI
import java.nio.file.Path
import java.util.concurrent.TimeUnit

/**
 * `/item-images/<file>`: the item images of the source chosen under Settings → Item-Bilder ([ItemImages]).
 *
 * - **Panel:** from `<panel.data-dir>/items`, without sign-in (`SecurityConfig`): ox_inventory loads them
 *   from here (`setr inventory:imagepath "https://<panel>/item-images"`).
 * - **Web server:** a redirect to `<base>/<file>`; the base comes from the settings (https only), never from the request.
 * - **ox_inventory:** read from the game server (cached) and only for signed-in users, because every
 *   uncached image costs a file access on that server. Only content that really is an image goes out.
 *
 * The file name comes from the request and is checked against [ItemImageNames] (no separators, no leading
 * dot) before anything else. Addresses carry `?v=` from `ItemImageVersionService`, so a short cache time is enough.
 */
@Controller
class ItemImageController(private val images: ItemImages) {

    @GetMapping("${ItemImages.PATH}/{fileName:.+}")
    fun image(@PathVariable fileName: String, request: HttpServletRequest): ResponseEntity<Resource> {
        if (!ItemImageNames.isFile(fileName)) return ResponseEntity.notFound().build<Resource>()
        return when (images.source()) {
            ItemImageSource.PANEL -> images.panelFile(fileName)?.let(::fromPanel)
            ItemImageSource.WEB -> images.webBase()?.let { base ->
                ResponseEntity.status(HttpStatus.FOUND).location(URI.create("$base/$fileName")).build<Resource>()
            }
            ItemImageSource.OX_INVENTORY -> request.userPrincipal?.let { images.fetch(fileName) }?.let(::fromServer)
        } ?: ResponseEntity.notFound().build<Resource>()
    }

    private fun fromPanel(file: Path): ResponseEntity<Resource> = ResponseEntity.ok()
        .contentType(mediaType(file))
        .cacheControl(CacheControl.maxAge(CACHE_MINUTES, TimeUnit.MINUTES).cachePublic())
        .header(NOSNIFF_HEADER, NOSNIFF)
        .body(FileSystemResource(file))

    private fun fromServer(bytes: ByteArray): ResponseEntity<Resource>? {
        val format = ImageInspector.inspect(bytes)?.format ?: return null
        return ResponseEntity.ok()
            .contentType(format.mediaType)
            .cacheControl(CacheControl.maxAge(CACHE_MINUTES, TimeUnit.MINUTES).cachePrivate())
            .header(NOSNIFF_HEADER, NOSNIFF)
            .body(ByteArrayResource(bytes))
    }

    private fun mediaType(file: Path): MediaType = when (file.fileName.toString().substringAfterLast('.').lowercase()) {
        "png" -> MediaType.IMAGE_PNG
        "gif" -> MediaType.IMAGE_GIF
        "webp" -> MediaType.parseMediaType("image/webp")
        else -> MediaType.IMAGE_JPEG
    }

    private companion object {
        const val CACHE_MINUTES = 5L
        const val NOSNIFF_HEADER = "X-Content-Type-Options"
        const val NOSNIFF = "nosniff"
    }
}
