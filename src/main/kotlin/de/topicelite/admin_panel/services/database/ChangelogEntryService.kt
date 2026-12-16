package de.topicelite.admin_panel.services.database

import de.topicelite.admin_panel.time.utcNow
import de.topicelite.admin_panel.entities.ChangelogEntry
import de.topicelite.admin_panel.entities.ChangelogPost
import de.topicelite.admin_panel.entities.DeployRequest
import de.topicelite.admin_panel.enums.ChangelogEntryStatus
import de.topicelite.admin_panel.enums.ChangelogVisibility
import de.topicelite.admin_panel.enums.DeployCategory
import de.topicelite.admin_panel.enums.DeployChangeType
import de.topicelite.admin_panel.enums.DeployRequestStatus
import de.topicelite.admin_panel.repositories.ChangelogEntryRepository
import de.topicelite.admin_panel.repositories.ChangelogPostRepository
import de.topicelite.admin_panel.repositories.DeployRequestRepository
import de.topicelite.admin_panel.utils.ChangelogLines
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

/**
 * Changelog-Zeilen (`changelog_entry`). Das Formular legt je Anfrage genau eine Zeile an, das
 * Overlay „Changelog senden“ liest nur noch hier. Anfragen ohne Zeile (Altdaten, per SQL angelegte
 * Pseudo-Anfragen) bekommen ihre Zeile beim Öffnen des Overlays nachgezogen.
 */
@Service
@Transactional
class ChangelogEntryService(
    private val repository: ChangelogEntryRepository,
    private val postRepository: ChangelogPostRepository,
    private val deployRequestRepository: DeployRequestRepository,
    private val eventPublisher: org.springframework.context.ApplicationEventPublisher,
) {
    companion object {
        private val INTERN_TEXTS = setOf("intern")
        private val WORDS = Regex("[^\\p{L}\\p{N}]+")

        fun statusFor(request: DeployRequest): ChangelogEntryStatus = when (request.status) {
            DeployRequestStatus.PENDING, DeployRequestStatus.TRANSFERRING, DeployRequestStatus.TRANSFER_FAILED -> ChangelogEntryStatus.PENDING
            DeployRequestStatus.DEPLOYED -> ChangelogEntryStatus.READY
            DeployRequestStatus.PUBLISHED -> ChangelogEntryStatus.PUBLISHED
            DeployRequestStatus.ROLLING_BACK, DeployRequestStatus.ROLLED_BACK, DeployRequestStatus.ROLLBACK_FAILED ->
                if (request.discordMessageId != null) ChangelogEntryStatus.PUBLISHED else ChangelogEntryStatus.DROPPED
        }

        fun normalize(text: String): String = text.lowercase().split(WORDS).filter { it.isNotBlank() }.joinToString(" ")
    }

    fun forRequest(request: DeployRequest): List<ChangelogEntry> =
        request.id?.let { repository.findByDeployRequestId(it) }.orEmpty()

    fun entryFrom(request: DeployRequest, status: ChangelogEntryStatus = statusFor(request)): ChangelogEntry {
        val text = ChangelogLines.clean(request.changelogMessage)
        val internal = request.changelogVisibility == ChangelogVisibility.INTERNAL || text.lowercase() in INTERN_TEXTS
        return ChangelogEntry(
            text = text,
            category = request.category,
            changeType = request.changeType,
            visibility = if (internal) ChangelogVisibility.INTERNAL else ChangelogVisibility.PUBLIC,
            status = status,
            ticketKeys = request.planeTickets.sorted().joinToString(","),
            deployRequestId = request.id,
            createdAt = request.createdAt,
            createdBy = request.createdBy.user.username,
            publishedAt = if (status == ChangelogEntryStatus.PUBLISHED) request.deployedAt else null,
        )
    }

    fun createFor(request: DeployRequest) {
        if (request.changelogMessage.isBlank()) return
        repository.save(entryFrom(request))
    }

    /** Hält die Zeile einer Anfrage beim Bearbeiten gleich, solange sie die einzige und noch nicht gesendet ist. */
    fun syncFromRequest(request: DeployRequest) {
        val entries = forRequest(request)
        if (entries.isEmpty()) {
            createFor(request)
            return
        }
        val entry = entries.singleOrNull()?.takeIf { it.status != ChangelogEntryStatus.PUBLISHED } ?: return
        val fresh = entryFrom(request, entry.status)
        entry.text = fresh.text
        entry.category = fresh.category
        entry.changeType = fresh.changeType
        entry.visibility = fresh.visibility
        entry.ticketKeys = fresh.ticketKeys
        repository.save(entry)
    }

    fun onRequestStatus(request: DeployRequest) {
        val target = statusFor(request)
        forRequest(request).filter { it.status != ChangelogEntryStatus.PUBLISHED }.forEach {
            if (it.status != target) {
                it.status = target
                repository.save(it)
            }
        }
    }

    fun deleteForRequest(requestId: Long) {
        repository.deleteAll(repository.findByDeployRequestId(requestId).filter { it.status != ChangelogEntryStatus.PUBLISHED })
    }

    /** Legt für alle Anfragen ohne Zeile eine an. Gibt die Anzahl zurück. */
    fun backfill(): Int {
        val linked = repository.findLinkedRequestIds().toHashSet()
        val missing = deployRequestRepository.findAll().filter { it.id !in linked && it.changelogMessage.isNotBlank() }
        repository.saveAll(missing.map { entryFrom(it) })
        return missing.size
    }

    fun ready(): List<ChangelogEntry> = repository.findByStatusOrderByIdAsc(ChangelogEntryStatus.READY)

    fun countReady(): Long = repository.countByStatus(ChangelogEntryStatus.READY)

    /** IDs der Zeilen, deren Text (ohne Satzzeichen, Groß/Klein) schon in einer anderen bereiten Zeile steht. */
    fun duplicates(entries: List<ChangelogEntry>): Set<Long> =
        entries.filter { it.visibility == ChangelogVisibility.PUBLIC }
            .groupBy { normalize(it.text) }
            .filter { it.key.isNotBlank() && it.value.size > 1 }
            .flatMap { group -> group.value.mapNotNull { it.id } }
            .toSet()

    fun get(id: Long): ChangelogEntry? = repository.findById(id).orElse(null)

    fun update(entry: ChangelogEntry, text: String?, visibility: ChangelogVisibility?, category: DeployCategory?, changeType: DeployChangeType?): ChangelogEntry {
        text?.let { ChangelogLines.clean(it) }?.takeIf { it.isNotBlank() }?.let { entry.text = it }
        visibility?.let { entry.visibility = it }
        category?.let { entry.category = it }
        changeType?.let { entry.changeType = it }
        val saved = repository.save(entry)
        copyToRequestIfOnlyEntry(entry)
        return saved
    }

    /** Hat die Anfrage nur diese eine Zeile, zieht sie Text und Einordnung mit. */
    private fun copyToRequestIfOnlyEntry(entry: ChangelogEntry) {
        val reqId = entry.deployRequestId ?: return
        if (repository.findByDeployRequestId(reqId).size != 1) return
        deployRequestRepository.findById(reqId).ifPresent { req ->
            req.changelogMessage = entry.text
            req.changelogVisibility = entry.visibility
            req.category = entry.category
            req.changeType = entry.changeType
            deployRequestRepository.save(req)
        }
    }

    fun createManual(text: String, category: DeployCategory, changeType: DeployChangeType, visibility: ChangelogVisibility, tickets: Set<String>, by: String): ChangelogEntry =
        repository.save(
            ChangelogEntry(
                text = ChangelogLines.clean(text),
                category = category,
                changeType = changeType,
                visibility = visibility,
                status = ChangelogEntryStatus.READY,
                ticketKeys = tickets.sorted().joinToString(","),
                createdBy = by,
            )
        )

    fun drop(entry: ChangelogEntry) {
        if (entry.status == ChangelogEntryStatus.PUBLISHED) return
        if (entry.deployRequestId == null) repository.delete(entry) else {
            entry.status = ChangelogEntryStatus.DROPPED
            repository.save(entry)
        }
    }

    /**
     * Nach erfolgreichem Discord-Versand: Zeilen als gesendet markieren, den Post festhalten und die
     * Anfragen, deren Zeilen nun alle raus sind, auf PUBLISHED setzen. Gibt die Tickets der Zeilen zurück.
     */
    fun markPublished(entryIds: List<Long>, sentEmbedIds: List<Long>, firstMessageId: Long, by: String): Set<String> {
        val entries = repository.findAllById(entryIds).filter { it.status == ChangelogEntryStatus.READY }
        val post = postRepository.save(
            ChangelogPost(
                sentBy = by,
                sentEmbedIds = sentEmbedIds.joinToString(","),
                firstMessageId = firstMessageId,
                entryCount = entries.size,
            )
        )
        val now = utcNow()
        entries.forEach {
            it.status = ChangelogEntryStatus.PUBLISHED
            it.publishedAt = now
            it.changelogPostId = post.id
        }
        repository.saveAll(entries)
        entries.mapNotNull { it.deployRequestId }.distinct().forEach { publishRequestWhenComplete(it, firstMessageId) }
        eventPublisher.publishEvent(de.topicelite.admin_panel.services.roadmap.ChangelogPostsChangedEvent())
        return entries.flatMap { it.tickets }.toSet()
    }

    private fun publishRequestWhenComplete(reqId: Long, firstMessageId: Long) {
        val open = repository.findByDeployRequestId(reqId).any { it.status == ChangelogEntryStatus.READY || it.status == ChangelogEntryStatus.PENDING }
        if (open) return
        deployRequestRepository.findById(reqId).ifPresent { req ->
            if (req.status == DeployRequestStatus.DEPLOYED) {
                req.status = DeployRequestStatus.PUBLISHED
                req.discordMessageId = firstMessageId
                deployRequestRepository.save(req)
            }
        }
    }

    fun teamLog(): List<ChangelogEntry> = repository.findByVisibilityOrderByIdDesc(ChangelogVisibility.INTERNAL)
}
