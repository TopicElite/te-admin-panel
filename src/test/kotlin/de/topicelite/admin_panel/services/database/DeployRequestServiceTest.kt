package de.topicelite.admin_panel.services.database

import de.topicelite.admin_panel.entities.DeployRequest
import de.topicelite.admin_panel.entities.WebUser
import de.topicelite.admin_panel.enums.DeployRequestStatus
import de.topicelite.admin_panel.i18n.PanelLanguage
import de.topicelite.admin_panel.i18n.PanelMessageSource
import de.topicelite.admin_panel.i18n.StoredText
import de.topicelite.admin_panel.repositories.DeployRequestRepository
import org.junit.jupiter.api.Test
import org.mockito.ArgumentMatchers.any
import org.mockito.ArgumentMatchers.anyLong
import org.mockito.Mockito.`when`
import org.mockito.Mockito.mock
import java.time.LocalDateTime
import java.util.Optional
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Marking done by hand and recording a rollback: who, when and the log stay on the request. */
class DeployRequestServiceTest {

    private val requests = mutableMapOf<Long, DeployRequest>()
    private val repository: DeployRequestRepository = mock(DeployRequestRepository::class.java).also { r ->
        `when`(r.findById(anyLong())).thenAnswer { Optional.ofNullable(requests[it.getArgument<Long>(0)]) }
        `when`(r.save(any(DeployRequest::class.java))).thenAnswer { inv -> inv.getArgument<DeployRequest>(0).also { requests[it.id!!] = it } }
    }
    private val service = DeployRequestService(repository, mock(ChangelogEntryService::class.java))
    private val user = WebUser(id = 4)

    private fun stored(status: DeployRequestStatus, log: String? = null) =
        DeployRequest(status = status, filePaths = "[esx]/res", transferLog = log, id = 1).also { requests[1] = it }

    @Test
    fun `the changelog date follows the pattern and language of the system`() {
        val source = PanelMessageSource()
        val at = LocalDateTime.of(2026, 12, 2, 14, 5)
        fun date(language: PanelLanguage) =
            service.changelogDate(source.getMessage("deploy.changelog.date-pattern", null, language.locale), language.locale, at)
        assertEquals("02.12.2026 / 14 Uhr", date(PanelLanguage.GERMAN))
        assertEquals("2026-12-02 / 2 PM", date(PanelLanguage.ENGLISH))
    }

    @Test
    fun `a rollback keeps its log, the person and the time`() {
        stored(DeployRequestStatus.ROLLING_BACK)
        val done = service.markRolledBack(1, user, "[Rollback] restored")!!
        assertEquals(DeployRequestStatus.ROLLED_BACK, done.status)
        assertEquals("[Rollback] restored", done.rollbackLog)
        assertEquals(user, done.rolledBackBy)
        assertNotNull(done.rolledBackAt)
    }

    @Test
    fun `a failed request can be marked done by hand and keeps the old log below the note`() {
        stored(DeployRequestStatus.TRANSFER_FAILED, "ERROR: rsync exit=23")
        val done = service.complete(1, user)!!
        assertEquals(DeployRequestStatus.DEPLOYED, done.status)
        assertEquals(StoredText.of("js.deploy.log.marked-by-hand") + "\n\nERROR: rsync exit=23", done.transferLog)
        assertEquals("", done.lastBackupDir)
    }

    @Test
    fun `an open request made in the browser can be marked done by hand`() {
        stored(DeployRequestStatus.PENDING).createdViaBrowser = true
        assertTrue(service.completable(requests[1]!!))
        assertEquals(DeployRequestStatus.DEPLOYED, service.complete(1, user)!!.status)
        assertEquals(StoredText.of("js.deploy.log.marked-by-hand"), requests[1]!!.transferLog)
    }

    @Test
    fun `a running transfer is never marked done by hand`() {
        stored(DeployRequestStatus.TRANSFERRING)
        assertFalse(service.completable(requests[1]!!))
        assertEquals(DeployRequestStatus.TRANSFERRING, service.complete(1, user)!!.status)
        assertNull(requests[1]!!.deployedBy)
    }
}
