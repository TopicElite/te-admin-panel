package de.topicelite.admin_panel.services.plane

import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class PlaneUploadTest {

    @Test
    fun `upload url keeps only the path of the presigned address`() {
        assertEquals(
            "http://127.0.0.1:8080/uploads",
            PlaneUpload.url("http://127.0.0.1:8080/", "https://127.0.0.1:8080/uploads"),
        )
    }

    @Test
    fun `policy fields come before the file`() {
        val body = PlaneUpload.body("B", linkedMapOf("key" to "k1", "policy" to "p1"), "a.png", "image/png", byteArrayOf(1, 2))
            .toString(Charsets.ISO_8859_1)
        val key = body.indexOf("name=\"key\"")
        val policy = body.indexOf("name=\"policy\"")
        val file = body.indexOf("name=\"file\"; filename=\"a.png\"")
        assertTrue(key in 0 until policy && policy < file)
        assertTrue(body.contains("Content-Type: image/png\r\n\r\n\u0001\u0002\r\n--B--\r\n"))
        assertTrue(body.startsWith("--B\r\n"))
    }

    @Test
    fun `content type names the boundary`() {
        assertEquals("multipart/form-data; boundary=B", PlaneUpload.contentType("B"))
    }
}
