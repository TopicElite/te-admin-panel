package de.topicelite.admin_panel.services.database

import de.topicelite.admin_panel.entities.ChangelogEntry
import de.topicelite.admin_panel.entities.DeployRequest
import de.topicelite.admin_panel.entities.User
import de.topicelite.admin_panel.entities.WebUser
import de.topicelite.admin_panel.enums.ChangelogEntryStatus
import de.topicelite.admin_panel.enums.ChangelogVisibility
import de.topicelite.admin_panel.enums.DeployRequestStatus
import de.topicelite.admin_panel.repositories.ChangelogEntryRepository
import de.topicelite.admin_panel.repositories.ChangelogPostRepository
import de.topicelite.admin_panel.repositories.DeployRequestRepository
import org.mockito.Mockito.mock
import kotlin.test.Test
import kotlin.test.assertEquals

class ChangelogEntryServiceTest {

    private val service = ChangelogEntryService(
        mock(ChangelogEntryRepository::class.java),
        mock(ChangelogPostRepository::class.java),
        mock(DeployRequestRepository::class.java),
        mock(org.springframework.context.ApplicationEventPublisher::class.java),
    )

    private fun request(text: String, status: DeployRequestStatus, published: Long? = null) =
        DeployRequest(createdBy = WebUser(user = User()), changelogMessage = text, status = status, discordMessageId = published, id = 1)

    @Test
    fun `INTERN als Text wird zur internen Zeile`() {
        assertEquals(ChangelogVisibility.INTERNAL, service.entryFrom(request("INTERN", DeployRequestStatus.PUBLISHED)).visibility)
        assertEquals(ChangelogVisibility.INTERNAL, service.entryFrom(request(" Intern ", DeployRequestStatus.DEPLOYED)).visibility)
        assertEquals(ChangelogVisibility.PUBLIC, service.entryFrom(request("Interne Anzeige gefixt", DeployRequestStatus.DEPLOYED)).visibility)
    }

    @Test
    fun `Status folgt der Anfrage`() {
        assertEquals(ChangelogEntryStatus.PENDING, ChangelogEntryService.statusFor(request("x", DeployRequestStatus.TRANSFER_FAILED)))
        assertEquals(ChangelogEntryStatus.READY, ChangelogEntryService.statusFor(request("x", DeployRequestStatus.DEPLOYED)))
        assertEquals(ChangelogEntryStatus.PUBLISHED, ChangelogEntryService.statusFor(request("x", DeployRequestStatus.PUBLISHED)))
        assertEquals(ChangelogEntryStatus.DROPPED, ChangelogEntryService.statusFor(request("x", DeployRequestStatus.ROLLED_BACK)))
        assertEquals(ChangelogEntryStatus.PUBLISHED, ChangelogEntryService.statusFor(request("x", DeployRequestStatus.ROLLED_BACK, 42L)))
    }

    @Test
    fun `Doppelte ohne Satzzeichen und Gross-Klein`() {
        val a = ChangelogEntry(text = "Label geändert auf richtige Schreibweise", id = 1)
        val b = ChangelogEntry(text = "label geändert auf richtige Schreibweise!", id = 2)
        val c = ChangelogEntry(text = "Etwas anderes", id = 3)
        val d = ChangelogEntry(text = "Etwas anderes", visibility = ChangelogVisibility.INTERNAL, id = 4)
        assertEquals(setOf(1L, 2L), service.duplicates(listOf(a, b, c, d)))
    }
}
