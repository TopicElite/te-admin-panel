package de.topicelite.admin_panel.services.fivem

import de.topicelite.admin_panel.inventory.images.ItemImageSource
import de.topicelite.admin_panel.inventory.images.ItemImages
import org.springframework.stereotype.Service
import java.time.Instant

/**
 * Version number for item image URLs (`<base>/<name>.png?v=<version>`, base from `ItemImages`).
 *
 * Images are replaced under the **same name**; without a changing URL every browser keeps showing its cached copy.
 * The version is the latest modification time in the image folder (also catches files placed into
 * `<panel.data-dir>/items` by hand), at least [BASELINE].
 *
 * The folder (some 2000 files) is read at most once a minute; a panel upload raises the version at once via
 * [bump]. Without the folder [BASELINE] applies. Only read for the source "Panel": web server and game server cost
 * a connection per read, there only [bump] counts.
 */
@Service
class ItemImageVersionService(
    private val itemImages: ItemImages,
) {

    @Volatile private var cached: Long = BASELINE
    @Volatile private var checkedAtMillis: Long = 0

    fun current(): Long {
        val now = System.currentTimeMillis()
        if (now - checkedAtMillis > RESCAN_MILLIS) {
            checkedAtMillis = now
            cached = maxOf(cached, BASELINE, newestFileEpochSecond())
        }
        return cached
    }

    /** After an upload: new URL at once, not only at the next folder scan. */
    fun bump() {
        cached = maxOf(cached, Instant.now().epochSecond)
        checkedAtMillis = System.currentTimeMillis()
    }

    private fun newestFileEpochSecond(): Long = try {
        if (itemImages.source() != ItemImageSource.PANEL) 0
        else itemImages.panelFolder.toFile().listFiles()?.maxOfOrNull { it.lastModified() / 1000 } ?: 0
    } catch (e: Exception) {
        0
    }

    companion object {
        /** Lowest version: older URLs may still sit in browser caches as long-lived immutable copies. */
        const val BASELINE = 1_790_334_000L
        private const val RESCAN_MILLIS = 60_000L
    }
}
