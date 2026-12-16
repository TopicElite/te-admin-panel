package de.topicelite.admin_panel.branding

import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import javax.imageio.ImageIO

internal object TestImages {
    fun png(width: Int, height: Int): ByteArray = encode("png", width, height)
    fun jpeg(width: Int, height: Int): ByteArray = encode("jpg", width, height)
    fun gif(width: Int, height: Int): ByteArray = encode("gif", width, height)

    /** Header of an extended WebP, enough for the inspector: ImageIO cannot write WebP. */
    fun webp(width: Int, height: Int): ByteArray =
        "RIFF0000WEBPVP8X0000".toByteArray() + ByteArray(4) + littleEndian24(width - 1) + littleEndian24(height - 1)

    private fun littleEndian24(value: Int) = byteArrayOf(value.toByte(), (value shr 8).toByte(), (value shr 16).toByte())

    private fun encode(format: String, width: Int, height: Int): ByteArray = ByteArrayOutputStream().use { out ->
        check(ImageIO.write(BufferedImage(width, height, BufferedImage.TYPE_INT_RGB), format, out))
        out.toByteArray()
    }
}
