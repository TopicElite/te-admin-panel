package de.topicelite.admin_panel.branding

import org.slf4j.LoggerFactory
import org.springframework.beans.factory.annotation.Value
import org.springframework.stereotype.Component
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.security.MessageDigest
import java.util.HexFormat

/**
 * Uploaded branding images in `<panel.data-dir>/branding`. The panel names the files itself
 * (`<slug>-<content hash>.<extension>`): nothing of the uploader's file name reaches the disk, and a
 * changed image gets a new address, so browsers never show an outdated one.
 */
@Component
class BrandingImageStore(@Value("\${panel.data-dir:data}") dataDir: String) {
    private val log = LoggerFactory.getLogger(javaClass)
    private val directory: Path = Path.of(dataDir).resolve("branding")

    fun save(image: BrandingImage, format: ImageFormat, bytes: ByteArray): String {
        val fileName = "${image.slug}-${contentHash(bytes)}.${format.extension}"
        Files.createDirectories(directory)
        val partial = Files.createTempFile(directory, "upload-", ".part")
        try {
            Files.write(partial, bytes)
            Files.move(partial, directory.resolve(fileName), StandardCopyOption.REPLACE_EXISTING)
        } finally {
            Files.deleteIfExists(partial)
        }
        return fileName
    }

    fun find(fileName: String): Path? = directory.resolve(checked(fileName)).takeIf { Files.isRegularFile(it) }

    fun delete(fileName: String) {
        runCatching { Files.deleteIfExists(directory.resolve(checked(fileName))) }
            .onFailure { log.warn("Replaced branding image {} could not be deleted: {}", fileName, it.message) }
    }

    private fun checked(fileName: String): String =
        fileName.also { require(FILE_NAME.matches(it)) { "Not a branding file name" } }

    private fun contentHash(bytes: ByteArray): String =
        HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes)).take(HASH_LENGTH)

    private companion object {
        const val HASH_LENGTH = 16
        val FILE_NAME = Regex("[a-z-]+-[0-9a-f]{$HASH_LENGTH}\\.[a-z]{3,4}")
    }
}
