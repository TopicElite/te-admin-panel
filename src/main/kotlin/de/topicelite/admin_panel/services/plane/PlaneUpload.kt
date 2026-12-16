package de.topicelite.admin_panel.services.plane

import java.io.ByteArrayOutputStream
import java.net.URI

/** Reine Bausteine des presigned Uploads. */
internal object PlaneUpload {

    /**
     * Plane baut die Upload-Adresse aus dem eingehenden Request und setzt wegen `MINIO_ENDPOINT_SSL`
     * `https://` davor, der Proxy spricht aber nur HTTP. Deshalb zählt nur der Pfad.
     */
    fun url(baseUrl: String, presignedUrl: String): String = baseUrl.trimEnd('/') + URI(presignedUrl).path

    /** Von Hand gebaut: mit einer `MultiValueMap` sah MinIO einen leeren Rumpf. */
    fun body(boundary: String, fields: Map<String, String>, fileName: String, mimeType: String, bytes: ByteArray): ByteArray =
        ByteArrayOutputStream().apply {
            // S3 erwartet die Policy-Felder vor der Datei.
            fields.forEach { (key, value) ->
                write("--$boundary\r\nContent-Disposition: form-data; name=\"$key\"\r\n\r\n$value\r\n".toByteArray())
            }
            write(
                ("--$boundary\r\nContent-Disposition: form-data; name=\"file\"; filename=\"$fileName\"\r\n" +
                    "Content-Type: $mimeType\r\n\r\n").toByteArray()
            )
            write(bytes)
            write("\r\n--$boundary--\r\n".toByteArray())
        }.toByteArray()

    fun contentType(boundary: String): String = "multipart/form-data; boundary=$boundary"
}
