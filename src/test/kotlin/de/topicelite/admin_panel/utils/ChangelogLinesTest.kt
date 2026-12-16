package de.topicelite.admin_panel.utils

import de.topicelite.admin_panel.entities.ChangelogEntry
import de.topicelite.admin_panel.enums.DeployCategory
import de.topicelite.admin_panel.enums.DeployChangeType
import de.topicelite.admin_panel.repositories.DeployRequestRepository
import de.topicelite.admin_panel.services.database.ChangelogEntryService
import de.topicelite.admin_panel.services.database.DeployRequestService
import org.mockito.Mockito.mock
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

/** Ein Punkt je Zeile (seit 1.97.0), alte einzeilige Texte bleiben ein Punkt. */
class ChangelogLinesTest {

    @Test
    fun `Zeilen werden Punkte, Aufzaehlungszeichen und Leerzeilen fallen weg`() {
        assertEquals(listOf("Erster", "Zweiter", "Dritter"), ChangelogLines.points("- Erster\n\n  • Zweiter \r\n* Dritter"))
        assertEquals("Erster\nZweiter", ChangelogLines.clean(" Erster \n\n- Zweiter\n"))
        assertEquals(listOf("Ein Satz mit - Strich"), ChangelogLines.points("Ein Satz mit - Strich"))
        assertEquals(emptyList<String>(), ChangelogLines.points(null))
    }

    @Test
    fun `Grenzen 10 Punkte mit je 200 Zeichen`() {
        assertNull(ChangelogLines.problem((1..10).joinToString("\n") { "Punkt $it" }))
        assertNotNull(ChangelogLines.problem((1..11).joinToString("\n") { "Punkt $it" }))
        assertNull(ChangelogLines.problem("x".repeat(200)))
        assertEquals("Punkt 2 hat 201 Zeichen, erlaubt sind 200.", ChangelogLines.problem("kurz\n" + "x".repeat(201)))
        assertNotNull(ChangelogLines.problem("  \n "))
    }

    @Test
    fun `unveraenderter Alttext darf laenger bleiben`() {
        val old = "x".repeat(450)
        assertNull(ChangelogLines.problem(old, old))
        assertNotNull(ChangelogLines.problem(old + "y", old))
        assertNotNull(ChangelogLines.problem("", ""))
    }

    @Test
    fun `Discord-Text bekommt je Punkt eine Zeile mit dem Emoji des Typs`() {
        val service = DeployRequestService(mock(DeployRequestRepository::class.java), mock(ChangelogEntryService::class.java))
        val text = service.buildChangelogTextFromEntries(
            listOf(
                ChangelogEntry(text = "Garagen: Ausparken geht schneller\nGaragen: Liste nach Name", category = DeployCategory.SCRIPT, changeType = DeployChangeType.CHANGED),
                ChangelogEntry(text = "Alter Einzeiler", category = DeployCategory.SCRIPT, changeType = DeployChangeType.FIX),
            )
        )
        assertEquals(
            "### ${DeployCategory.SCRIPT.emoji} ${DeployCategory.SCRIPT.displayName}\n" +
                "- ✏️ Garagen: Ausparken geht schneller\n" +
                "- ✏️ Garagen: Liste nach Name\n" +
                "- 🔧 Alter Einzeiler",
            text,
        )
    }
}
