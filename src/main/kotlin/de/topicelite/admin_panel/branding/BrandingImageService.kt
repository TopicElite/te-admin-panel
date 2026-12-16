package de.topicelite.admin_panel.branding

import de.topicelite.admin_panel.i18n.UiMessage
import de.topicelite.admin_panel.settings.SettingsService
import org.springframework.stereotype.Service
import java.nio.file.Path

/** Which uploaded image is in use: the file lies in [BrandingImageStore], its name in the settings. */
@Service
class BrandingImageService(
    private val settings: SettingsService,
    private val store: BrandingImageStore,
) {
    data class StoredImage(val path: Path, val format: ImageFormat)

    /** Address for the templates: the uploaded image, else the neutral default. */
    fun url(image: BrandingImage): String = uploadedUrl(image) ?: image.defaultUrl

    fun uploadedUrl(image: BrandingImage): String? =
        settings.find(image.setting)?.takeIf { store.find(it) != null }?.let { "$PUBLIC_PATH/$it" }

    /** Only images in use are public; any other name is unknown. */
    fun findInUse(fileName: String): StoredImage? {
        if (BrandingImage.entries.none { settings.find(it.setting) == fileName }) return null
        val format = ImageFormat.byExtension(fileName.substringAfterLast('.')) ?: return null
        return store.find(fileName)?.let { StoredImage(it, format) }
    }

    /** Returns the problem for the user, `null` on success. */
    fun upload(image: BrandingImage, bytes: ByteArray, actor: String): UiMessage? {
        image.problemWith(bytes)?.let { return it }
        val format = ImageInspector.inspect(bytes)!!.format
        val previous = settings.find(image.setting)
        val fileName = store.save(image, format, bytes)
        settings.update(image.setting, fileName, actor)?.let { return it }
        if (previous != null && previous != fileName) store.delete(previous)
        return null
    }

    fun reset(image: BrandingImage, actor: String) {
        val previous = settings.find(image.setting) ?: return
        settings.clear(image.setting, actor)
        store.delete(previous)
    }

    companion object {
        const val PUBLIC_PATH = "/branding"
    }
}
