package de.topicelite.admin_panel.services.plane

import java.io.ByteArrayOutputStream
import java.net.URI

/** Pure building blocks of the presigned upload. */
internal object PlaneUpload {

    /**
     * Plane builds the upload address from the incoming request and prefixes `https://` because of
     * `MINIO_ENDPOINT_SSL`, but the proxy only speaks HTTP. So only the path counts.
     */
    fun url(baseUrl: String, presignedUrl: String): String = baseUrl.trimEnd('/') + URI(presignedUrl).path

    /** Built by hand: with a `MultiValueMap` MinIO saw an empty body. */
    fun body(boundary: String, fields: Map<String, String>, fileName: String, mimeType: String, bytes: ByteArray): ByteArray =
        ByteArrayOutputStream().apply {
            // S3 expects the policy fields before the file.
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
