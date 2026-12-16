package de.topicelite.admin_panel.services.database

import de.topicelite.admin_panel.entities.ChangelogEntry
import de.topicelite.admin_panel.entities.ChangelogPost
import de.topicelite.admin_panel.entities.DeployRequest
import de.topicelite.admin_panel.enums.ChangelogEntryStatus
import de.topicelite.admin_panel.enums.DeployRequestStatus
import de.topicelite.admin_panel.repositories.ChangelogEntryRepository
import de.topicelite.admin_panel.repositories.ChangelogPostRepository
import de.topicelite.admin_panel.repositories.DeployRequestRepository
import org.mockito.ArgumentMatchers.any
import org.mockito.ArgumentMatchers.anyIterable
import org.mockito.ArgumentMatchers.anyLong
import org.mockito.Mockito.`when`
import org.mockito.Mockito.mock
import java.util.Optional
import kotlin.test.Test
import kotlin.test.assertEquals

class ChangelogPublishTest {
    private val entries = mutableMapOf<Long, ChangelogEntry>()
    private val requests = mutableMapOf<Long, DeployRequest>()

    private val entryRepo = mock(ChangelogEntryRepository::class.java).also { r ->
        `when`(r.findAllById(anyIterable())).thenAnswer { inv -> inv.getArgument<Iterable<Long>>(0).mapNotNull { entries[it] } }
        `when`(r.findByDeployRequestId(anyLong())).thenAnswer { inv -> entries.values.filter { it.deployRequestId == inv.getArgument<Long>(0) } }
        `when`(r.saveAll(anyIterable<ChangelogEntry>())).thenAnswer { it.getArgument<Iterable<ChangelogEntry>>(0).toList() }
    }
    private val postRepo = mock(ChangelogPostRepository::class.java).also { r ->
        `when`(r.save(any(ChangelogPost::class.java))).thenAnswer { inv -> inv.getArgument<ChangelogPost>(0).also { it.id = 7 } }
    }
    private val requestRepo = mock(DeployRequestRepository::class.java).also { r ->
        `when`(r.findById(anyLong())).thenAnswer { Optional.ofNullable(requests[it.getArgument<Long>(0)]) }
        `when`(r.save(any(DeployRequest::class.java))).thenAnswer { it.getArgument<DeployRequest>(0) }
    }
    private val service = ChangelogEntryService(entryRepo, postRepo, requestRepo, mock(org.springframework.context.ApplicationEventPublisher::class.java))

    @Test
    fun `Anfrage wird erst veroeffentlicht, wenn alle ihre Zeilen gesendet sind`() {
        requests[1] = DeployRequest(status = DeployRequestStatus.DEPLOYED, id = 1)
        entries[10] = ChangelogEntry(text = "a", status = ChangelogEntryStatus.READY, deployRequestId = 1, ticketKeys = "SCRIPTING-5", id = 10)
        entries[11] = ChangelogEntry(text = "b", status = ChangelogEntryStatus.READY, deployRequestId = 1, id = 11)
        entries[12] = ChangelogEntry(text = "c", status = ChangelogEntryStatus.READY, id = 12)

        val tickets = service.markPublished(listOf(10, 12), listOf(100, 101), 555, "Test")
        assertEquals(setOf("SCRIPTING-5"), tickets)
        assertEquals(ChangelogEntryStatus.PUBLISHED, entries[10]!!.status)
        assertEquals(7L, entries[12]!!.changelogPostId)
        assertEquals(DeployRequestStatus.DEPLOYED, requests[1]!!.status, "Zeile b ist noch offen")

        service.markPublished(listOf(11), listOf(102), 556, "Test")
        assertEquals(DeployRequestStatus.PUBLISHED, requests[1]!!.status)
        assertEquals(556L, requests[1]!!.discordMessageId)
    }
}
