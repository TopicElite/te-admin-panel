package de.topicelite.admin_panel.entities

import org.junit.jupiter.api.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Only the untouched start link to the user guide is shown in the reader's language. */
class QuickLinkTest {

    @Test
    fun `the seeded handbook link is translated, an edited one keeps its label`() {
        assertTrue(QuickLink(label = "Handbook", url = "/docs").seededHandbook)
        assertFalse(QuickLink(label = "Our guide", url = "/docs").seededHandbook)
        assertFalse(QuickLink(label = "Handbook", url = "https://example.org/docs").seededHandbook)
    }
}
