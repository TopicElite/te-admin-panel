package de.topicelite.admin_panel.services.report

/** Bildformat eines Screenshots an seiner Signatur, nicht an einer Angabe des Clients. */
internal object IngameReportImageFormat {

    private const val WEBP_TAG_OFFSET = 8
    private const val WEBP_TAG_LENGTH = 4

    /** `jpg`, `png` oder `webp`; null für alles andere. */
    fun extensionOf(bytes: ByteArray): String? = when {
        isJpeg(bytes) -> "jpg"
        isPng(bytes) -> "png"
        isWebp(bytes) -> "webp"
        else -> null
    }

    private fun isJpeg(bytes: ByteArray) =
        bytes.size > 3 && bytes[0] == 0xFF.toByte() && bytes[1] == 0xD8.toByte() && bytes[2] == 0xFF.toByte()

    private fun isPng(bytes: ByteArray) =
        bytes.size > 4 && bytes[0] == 0x89.toByte() && bytes[1] == 'P'.code.toByte() &&
            bytes[2] == 'N'.code.toByte() && bytes[3] == 'G'.code.toByte()

    private fun isWebp(bytes: ByteArray) =
        bytes.size > WEBP_TAG_OFFSET + WEBP_TAG_LENGTH &&
            String(bytes, WEBP_TAG_OFFSET, WEBP_TAG_LENGTH, Charsets.US_ASCII) == "WEBP"
}
