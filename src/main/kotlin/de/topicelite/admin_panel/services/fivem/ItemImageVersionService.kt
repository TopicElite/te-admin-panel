package de.topicelite.admin_panel.services.fivem

import de.topicelite.admin_panel.inventory.images.ItemImageSource
import de.topicelite.admin_panel.inventory.images.ItemImages
import org.springframework.stereotype.Service
import java.time.Instant

/**
 * Versionsnummer für Item-Bild-Adressen (`<Basis>/<name>.png?v=<version>`, Basis aus `ItemImages`).
 *
 * Bilder werden unter **gleichem Namen** ersetzt. Ohne wechselnde Adresse zeigt jeder Browser seine
 * gespeicherte Kopie weiter — bis 25.09.2026 lieferte der Bild-Server sogar „1 Jahr, immutable".
 * Die Version ist der jüngste Änderungszeitpunkt im Bildordner (erfasst auch Dateien, die von Hand in
 * `<panel.data-dir>/items` gelegt wurden), mindestens [BASELINE]: Ab diesem Stichtag sind alle alten Jahres-Kopien
 * durch neue Adressen abgelöst.
 *
 * Der Ordner (gut 2000 Dateien) wird höchstens einmal pro Minute gelesen; ein Panel-Upload erhöht
 * die Version sofort über [bump]. Fehlt der Ordner, gilt [BASELINE]. Gelesen wird nur bei der Quelle
 * „Panel“: Webserver und Spielserver kosten je Abruf eine Verbindung, dort zählt nur [bump].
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

    /** Nach einem Upload: sofort neue Adresse, nicht erst beim nächsten Ordner-Scan. */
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
        /** 25.09.2026 13:00 Berlin — Umstellung des Bild-Servers von „1 Jahr immutable" auf 5 Minuten. */
        const val BASELINE = 1_790_334_000L
        private const val RESCAN_MILLIS = 60_000L
    }
}
