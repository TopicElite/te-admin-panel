package de.topicelite.admin_panel.services.plane

import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class PlaneWebhookValuesTest {

    @Test
    fun `values become a list of non-blank strings`() {
        assertEquals(emptyList<String>(), PlaneWebhookValues.strings(null))
        assertEquals(listOf("0"), PlaneWebhookValues.strings(0))
        assertEquals(listOf("a", "b"), PlaneWebhookValues.strings(listOf("a", null, " ", "b")))
        assertEquals(emptyList<String>(), PlaneWebhookValues.strings(""))
        assertEquals("high", PlaneWebhookValues.first("high"))
        assertEquals("", PlaneWebhookValues.first(emptyList<String>()))
    }

    @Test
    fun `recognises Plane UUIDs`() {
        assertTrue(PlaneWebhookValues.looksLikeUuid("6f1c2a3b-1234-4cde-8f00-0123456789ab"))
        assertFalse(PlaneWebhookValues.looksLikeUuid("In Progress"))
        assertFalse(PlaneWebhookValues.looksLikeUuid("6f1c2a3b-12344cde8f00-0123456789abcd"))
    }

    @Test
    fun `comment html becomes plain text`() {
        assertEquals("Zeile 1\nZeile 2\n<ok> & gut", PlaneWebhookService.htmlToPlain("<p>Zeile 1<br/>Zeile 2</p><p>&lt;ok&gt; &amp;&nbsp;gut</p>"))
        assertEquals("", PlaneWebhookService.htmlToPlain(null))
    }
}
