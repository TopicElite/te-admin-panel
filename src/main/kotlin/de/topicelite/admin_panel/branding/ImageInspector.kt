package de.topicelite.admin_panel.branding

import org.springframework.http.MediaType
import java.nio.ByteBuffer
import java.nio.ByteOrder

enum class ImageFormat(val extension: String, val mediaType: MediaType) {
    PNG("png", MediaType.IMAGE_PNG),
    JPEG("jpg", MediaType.IMAGE_JPEG),
    GIF("gif", MediaType.IMAGE_GIF),
    WEBP("webp", MediaType.parseMediaType("image/webp"));

    companion object {
        fun byExtension(extension: String): ImageFormat? = entries.firstOrNull { it.extension == extension }
    }
}

data class ImageInfo(val format: ImageFormat, val width: Int, val height: Int)

/**
 * Reads format and size of an image from its first bytes. File name and content type of an upload are
 * never trusted. SVG is not recognized on purpose: it can carry scripts.
 */
object ImageInspector {
    private val PNG_SIGNATURE = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A)
    private const val JPEG_MARKER = 0xFF
    private const val JPEG_START_OF_IMAGE = 0xD8

    /** SOF0–SOF15 carry the size; DHT, JPG and DAC share the number range but do not. */
    private val JPEG_START_OF_FRAME = (0xC0..0xCF) - setOf(0xC4, 0xC8, 0xCC)

    /** `null` for everything that is no supported image, including cut-off files. */
    fun inspect(bytes: ByteArray): ImageInfo? =
        runCatching { png(bytes) ?: gif(bytes) ?: webp(bytes) ?: jpeg(bytes) }.getOrNull()
            ?.takeIf { it.width > 0 && it.height > 0 }

    private fun png(bytes: ByteArray): ImageInfo? {
        if (!bytes.copyOf(PNG_SIGNATURE.size).contentEquals(PNG_SIGNATURE) || bytes.ascii(12, 4) != "IHDR") return null
        val header = ByteBuffer.wrap(bytes)
        return ImageInfo(ImageFormat.PNG, header.getInt(16), header.getInt(20))
    }

    private fun gif(bytes: ByteArray): ImageInfo? {
        if (bytes.ascii(0, 6) !in setOf("GIF87a", "GIF89a")) return null
        return ImageInfo(ImageFormat.GIF, bytes.littleEndian16(6), bytes.littleEndian16(8))
    }

    private fun webp(bytes: ByteArray): ImageInfo? {
        if (bytes.ascii(0, 4) != "RIFF" || bytes.ascii(8, 4) != "WEBP") return null
        return when (bytes.ascii(12, 4)) {
            "VP8 " -> webp(bytes.littleEndian16(26) and 0x3FFF, bytes.littleEndian16(28) and 0x3FFF)
            "VP8L" -> bytes.littleEndian32(21).let { webp((it and 0x3FFF) + 1, ((it ushr 14) and 0x3FFF) + 1) }
            "VP8X" -> webp(bytes.littleEndian24(24) + 1, bytes.littleEndian24(27) + 1)
            else -> null
        }
    }

    private fun webp(width: Int, height: Int) = ImageInfo(ImageFormat.WEBP, width, height)

    private fun jpeg(bytes: ByteArray): ImageInfo? {
        if (bytes.unsigned(0) != JPEG_MARKER || bytes.unsigned(1) != JPEG_START_OF_IMAGE) return null
        var position = 2
        while (bytes.unsigned(position) == JPEG_MARKER) {
            val marker = bytes.unsigned(position + 1)
            if (marker in JPEG_START_OF_FRAME) {
                return ImageInfo(ImageFormat.JPEG, width = bytes.bigEndian16(position + 7), height = bytes.bigEndian16(position + 5))
            }
            position += 2 + bytes.bigEndian16(position + 2)
        }
        return null
    }

    private fun ByteArray.unsigned(index: Int) = this[index].toInt() and 0xFF
    private fun ByteArray.bigEndian16(offset: Int) = (unsigned(offset) shl 8) or unsigned(offset + 1)
    private fun ByteArray.littleEndian16(offset: Int) = unsigned(offset) or (unsigned(offset + 1) shl 8)
    private fun ByteArray.littleEndian24(offset: Int) = littleEndian16(offset) or (unsigned(offset + 2) shl 16)
    private fun ByteArray.littleEndian32(offset: Int) = ByteBuffer.wrap(this).order(ByteOrder.LITTLE_ENDIAN).getInt(offset)
    private fun ByteArray.ascii(offset: Int, length: Int) =
        if (size < offset + length) "" else String(this, offset, length, Charsets.US_ASCII)
}
