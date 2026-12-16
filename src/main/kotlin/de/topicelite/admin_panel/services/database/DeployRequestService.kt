package de.topicelite.admin_panel.services.database

import de.topicelite.admin_panel.time.SystemTime
import de.topicelite.admin_panel.time.utcNow
import de.topicelite.admin_panel.enums.ChangelogVisibility
import de.topicelite.admin_panel.enums.DeployCategory
import de.topicelite.admin_panel.enums.DeployChangeType
import de.topicelite.admin_panel.entities.DeployRequest
import de.topicelite.admin_panel.enums.DeployRequestStatus
import de.topicelite.admin_panel.enums.DeployTransferMode
import de.topicelite.admin_panel.entities.WebUser
import de.topicelite.admin_panel.i18n.StoredText
import de.topicelite.admin_panel.i18n.UiMessage
import de.topicelite.admin_panel.repositories.DeployRequestRepository
import de.topicelite.admin_panel.services.deploy.DeployRoute
import de.topicelite.admin_panel.utils.ChangelogLines
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

@Service
@Transactional
class DeployRequestService(
    private val deployRequestRepository: DeployRequestRepository,
    private val changelogEntryService: ChangelogEntryService,
) {
    private companion object {
        val RUNNING_STATES = setOf(DeployRequestStatus.TRANSFERRING, DeployRequestStatus.ROLLING_BACK)
        val DEPLOYABLE_STATES = setOf(DeployRequestStatus.TRANSFERRING, DeployRequestStatus.PENDING, DeployRequestStatus.TRANSFER_FAILED)
        const val MARKED_BY_HAND_KEY = "js.deploy.log.marked-by-hand"
        const val STATUS_KEY_PREFIX = "deploy.status."
        val CATEGORY_ORDER = listOf(DeployCategory.SCRIPT, DeployCategory.MAPS, DeployCategory.VEHICLE, DeployCategory.CLOTHING)
        val CHANGE_TYPE_ORDER = listOf(DeployChangeType.NEW, DeployChangeType.CHANGED, DeployChangeType.FIX, DeployChangeType.REMOVED)
    }

    fun createRequest(
        filePaths: String,
        changelogMessage: String,
        devNote: String?,
        category: DeployCategory,
        changeType: DeployChangeType,
        createdBy: WebUser,
        route: DeployRoute,
        transferMode: DeployTransferMode = DeployTransferMode.COPY,
        planeTickets: Set<String> = emptySet(),
        visibility: ChangelogVisibility = ChangelogVisibility.PUBLIC,
        createdViaTokenId: Long? = null,
    ): DeployRequest {
        // createdViaBrowser = true heißt in der Praxis „Pfade und Modus geprüft“ (Knopf „Transfer“ in der Liste),
        // gilt also auch für Anfragen über einen API-Token (die prüfen dieselben Regeln, siehe ApiV1Controller).
        val request = DeployRequest(
            createdBy = createdBy,
            filePaths = filePaths.trim(),
            changelogMessage = ChangelogLines.clean(changelogMessage),
            devNote = devNote?.trim()?.takeIf { it.isNotBlank() },
            category = category,
            changeType = changeType,
            status = DeployRequestStatus.PENDING,
            createdAt = utcNow(),
            createdViaBrowser = true,
            transferMode = transferMode,
            changelogVisibility = visibility,
            planeTickets = planeTickets.toMutableSet(),
            createdViaTokenId = createdViaTokenId,
        ).also { it.assign(route) }
        return deployRequestRepository.save(request).also { changelogEntryService.createFor(it) }
    }

    fun find(id: Long): DeployRequest? = deployRequestRepository.findById(id).orElse(null)

    /** Nur der Ersteller darf seine eigene, noch offene Anfrage bearbeiten oder zurückziehen. */
    fun findOwnedPending(id: Long, webUser: WebUser): DeployRequest? {
        val request = deployRequestRepository.findById(id).orElse(null) ?: return null
        if (request.createdBy.id != webUser.id) return null
        if (request.status != DeployRequestStatus.PENDING) return null
        return request
    }

    /** Admins bearbeiten jede Anfrage, außer während Transfer oder Rollback; alle anderen nur die eigene, noch offene. */
    fun findEditable(id: Long, webUser: WebUser): DeployRequest? {
        val request = deployRequestRepository.findById(id).orElse(null) ?: return null
        if (request.status in RUNNING_STATES) return null
        if (webUser.administrator) return request
        return request.takeIf { it.createdBy.id == webUser.id && it.status == DeployRequestStatus.PENDING }
    }

    /** Nach dem Transfer hängen Rollback und Backup an Pfaden und Modus, die bleiben dann fest. */
    fun pathsLocked(request: DeployRequest): Boolean =
        request.status != DeployRequestStatus.PENDING && request.status != DeployRequestStatus.TRANSFER_FAILED

    fun updateRequest(
        request: DeployRequest,
        filePaths: String,
        changelogMessage: String,
        devNote: String?,
        category: DeployCategory,
        changeType: DeployChangeType,
        transferMode: DeployTransferMode,
        planeTickets: Set<String>,
        visibility: ChangelogVisibility,
        route: DeployRoute? = null,
    ): DeployRequest {
        if (!pathsLocked(request)) {
            request.filePaths = filePaths.trim()
            request.transferMode = transferMode
            if (route != null) request.assign(route)
            request.createdViaBrowser = true
        }
        request.changelogMessage = ChangelogLines.clean(changelogMessage)
        request.devNote = devNote?.trim()?.takeIf { it.isNotBlank() }
        request.category = category
        request.changeType = changeType
        request.changelogVisibility = visibility
        request.planeTickets.clear()
        request.planeTickets.addAll(planeTickets)
        return deployRequestRepository.save(request).also { changelogEntryService.syncFromRequest(it) }
    }

    fun withdraw(request: DeployRequest) {
        request.id?.let { changelogEntryService.deleteForRequest(it) }
        deployRequestRepository.delete(request)
    }

    /**
     * [transferLog]: log of the transfer. `null` = marked done by hand ([complete]); then a line saying so goes
     * on top of an older log (a failed attempt stays readable).
     */
    fun markDeployed(
        id: Long,
        deployedBy: WebUser,
        backupDir: String,
        transferLog: String? = null,
        backupLocation: String? = null,
    ): DeployRequest? {
        val request = deployRequestRepository.findById(id).orElse(null) ?: return null
        if (request.status !in DEPLOYABLE_STATES) return request
        if (transferLog == null && request.status == DeployRequestStatus.TRANSFERRING) return request
        request.status = DeployRequestStatus.DEPLOYED
        request.deployedAt = utcNow()
        request.deployedBy = deployedBy
        request.transferCompletedAt = utcNow()
        request.lastBackupDir = backupDir
        request.lastBackupLocation = backupLocation
        request.transferLog = transferLog ?: listOfNotNull(StoredText.of(MARKED_BY_HAND_KEY), request.transferLog?.takeIf { it.isNotBlank() })
            .joinToString("\n\n")
        return deployRequestRepository.save(request).also { changelogEntryService.onRequestStatus(it) }
    }

    /**
     * Marks an open or failed request as done without copying anything: someone put the files on the target by
     * other means. No backup, so no rollback; the transfer log says it was marked by hand.
     */
    fun complete(id: Long, by: WebUser): DeployRequest? = markDeployed(id, by, "")

    /** Whether [complete] is offered: open or failed, never while something runs. */
    fun completable(request: DeployRequest): Boolean =
        request.status == DeployRequestStatus.PENDING || request.status == DeployRequestStatus.TRANSFER_FAILED

    /** Läuft für die Anfrage gerade ein Transfer oder Rollback? */
    fun isRunning(id: Long): Boolean =
        deployRequestRepository.findById(id).orElse(null)?.status in RUNNING_STATES

    private fun DeployRequest.assign(route: DeployRoute) {
        sourceServer = route.source
        sourceServerName = route.source?.name
        targetServer = route.target
        targetServerName = route.target.name
    }

    /** Result of [startTransfer]: the request now transferring, or why nothing started (shown to the user). */
    sealed interface TransferStart {
        data class Started(val request: DeployRequest) : TransferStart
        data class Refused(val reason: UiMessage) : TransferStart
    }

    /**
     * [confirmedPaths]/[confirmedMode]: was der Freigebende im Dialog bestätigt hat. Weicht das vom
     * DB-Stand ab (Ersteller hat die offene Anfrage inzwischen bearbeitet), startet nichts. Ohne Pfade
     * startet ebenfalls nichts: eine solche Anfrage hätte nichts zu übertragen (früher entstand sie beim
     * Veröffentlichen von Items auf dem Datenbank-Weg). Jede Ablehnung nennt ihren Grund.
     */
    fun startTransfer(
        id: Long,
        confirmedPaths: String? = null,
        confirmedMode: DeployTransferMode? = null,
        confirmedRoute: String? = null,
    ): TransferStart {
        val request = deployRequestRepository.findById(id).orElse(null)
            ?: return TransferStart.Refused(UiMessage("deploy.transfer.refused.not-found", id))
        if (request.status != DeployRequestStatus.PENDING && request.status != DeployRequestStatus.TRANSFER_FAILED) {
            // Label key of the status as the deploy list shows it (deploy.status.pending, …)
            val statusKey = STATUS_KEY_PREFIX + request.status.name.lowercase().replace('_', '-')
            return TransferStart.Refused(UiMessage("deploy.transfer.refused.status", id, UiMessage(statusKey)))
        }
        if (normalizePaths(request.filePaths).isEmpty()) return TransferStart.Refused(UiMessage("deploy.transfer.refused.no-paths", id))
        // Altdaten können NULL in transfer_mode haben — Liste und Transfer behandeln das als COPY
        val currentMode: DeployTransferMode? = request.transferMode
        val changed = (confirmedPaths != null && normalizePaths(confirmedPaths) != normalizePaths(request.filePaths)) ||
            (confirmedMode != null && confirmedMode != (currentMode ?: DeployTransferMode.COPY)) ||
            (confirmedRoute != null && confirmedRoute != routeKey(request))
        if (changed) return TransferStart.Refused(UiMessage("deploy.transfer.refused.changed", id))
        request.status = DeployRequestStatus.TRANSFERRING
        request.transferStartedAt = utcNow()
        return TransferStart.Started(deployRequestRepository.save(request))
    }

    /** Quelle und Ziel, wie der Bestätigungsdialog sie zeigt: `quelle>ziel`. */
    fun routeKey(request: DeployRequest): String = "${request.sourceServer?.key.orEmpty()}>${request.targetServer?.key.orEmpty()}"

    // Gleiche Zerlegung wie DeployPaths: Zeilen trimmen (CRLF aus Formularen), Leerzeilen weg
    private fun normalizePaths(filePaths: String): List<String> =
        filePaths.split("\n").map { it.trim() }.filter { it.isNotBlank() }

    fun failTransfer(id: Long, log: String): DeployRequest? {
        val request = deployRequestRepository.findById(id).orElse(null) ?: return null
        if (request.status != DeployRequestStatus.TRANSFERRING) return request
        request.status = DeployRequestStatus.TRANSFER_FAILED
        request.transferLog = log
        return deployRequestRepository.save(request)
    }

    fun startRollback(id: Long): DeployRequest? {
        val request = deployRequestRepository.findById(id).orElse(null) ?: return null
        if (request.status !in setOf(DeployRequestStatus.DEPLOYED, DeployRequestStatus.PUBLISHED, DeployRequestStatus.ROLLBACK_FAILED)) return null
        request.status = DeployRequestStatus.ROLLING_BACK
        return deployRequestRepository.save(request)
    }

    /** [log]: what the rollback did per path ([de.topicelite.admin_panel.services.deploy.RollbackResult.log]). */
    fun markRolledBack(id: Long, rolledBackBy: WebUser, log: String): DeployRequest? {
        val request = deployRequestRepository.findById(id).orElse(null) ?: return null
        if (request.status != DeployRequestStatus.ROLLING_BACK) return request
        request.status = DeployRequestStatus.ROLLED_BACK
        request.rolledBackAt = utcNow()
        request.rolledBackBy = rolledBackBy
        request.rollbackLog = log
        return deployRequestRepository.save(request).also { changelogEntryService.onRequestStatus(it) }
    }

    fun failRollback(id: Long, log: String): DeployRequest? {
        val request = deployRequestRepository.findById(id).orElse(null) ?: return null
        if (request.status != DeployRequestStatus.ROLLING_BACK) return request
        request.status = DeployRequestStatus.ROLLBACK_FAILED
        request.rollbackLog = log
        return deployRequestRepository.save(request)
    }

    /** [discordMessageId]: der Changelog-Post, in dem diese Requests stehen (für „Gesendete Embeds"). */
    fun markPublished(ids: List<Long>, discordMessageId: Long? = null) {
        ids.forEach { id ->
            deployRequestRepository.findById(id).ifPresent { request ->
                if (request.status == DeployRequestStatus.DEPLOYED) {
                    request.status = DeployRequestStatus.PUBLISHED
                    request.discordMessageId = discordMessageId
                    deployRequestRepository.save(request)
                }
            }
        }
    }

    fun ticketsOf(ids: List<Long>): Set<String> =
        deployRequestRepository.findAllById(ids).flatMap { it.planeTickets }.toSet()

    fun getUnpublishedDeployed(): List<DeployRequest> {
        return deployRequestRepository.findByStatusInOrderByCategoryAscChangeTypeAsc(
            listOf(DeployRequestStatus.DEPLOYED)
        )
    }

    fun getPending(): List<DeployRequest> {
        return deployRequestRepository.findByStatusOrderByCreatedAtDesc(DeployRequestStatus.PENDING)
    }

    fun getAll(): List<DeployRequest> {
        return deployRequestRepository.findAllByOrderByCreatedAtDesc()
    }

    fun countPending(): Long {
        return deployRequestRepository.countByStatus(DeployRequestStatus.PENDING)
    }

    fun countDeployed(): Long {
        return deployRequestRepository.countByStatus(DeployRequestStatus.DEPLOYED)
    }

    /**
     * Value of `{changelog.date}` in the changelog template: now in the system time zone, written with
     * [pattern] in [locale] — the system language's `deploy.changelog.date-pattern` ("02.12.2026 / 14 Uhr",
     * "2026-12-02 / 2 PM"), because the post is read by everyone alike.
     */
    fun changelogDate(pattern: String, locale: Locale, now: LocalDateTime = SystemTime.nowLocal()): String =
        now.format(DateTimeFormatter.ofPattern(pattern, locale))

    data class ChangelogLine(val category: DeployCategory, val changeType: DeployChangeType, val changelogMessage: String)

    /** Nur Zeilen mit Sichtbarkeit PUBLIC, interne kommen nie in den Post. */
    fun buildChangelogTextFromEntries(entries: List<de.topicelite.admin_panel.entities.ChangelogEntry>): String =
        buildLines(entries.filter { it.visibility != ChangelogVisibility.INTERNAL }.map { ChangelogLine(it.category, it.changeType, it.text) })

    fun buildChangelogText(allRequests: List<DeployRequest>): String =
        buildLines(allRequests.filter { it.changelogVisibility != ChangelogVisibility.INTERNAL }.map { ChangelogLine(it.category, it.changeType, it.changelogMessage) })

    private fun buildLines(requests: List<ChangelogLine>): String {
        if (requests.isEmpty()) return ""
        val grouped = requests.groupBy { it.category }
        return CATEGORY_ORDER.mapNotNull { category -> grouped[category]?.let { categoryBlock(category, it) } }
            .joinToString("\n---\n")
    }

    /** Ein Punkt je Zeile ([ChangelogLines]): jede Zeile bekommt das Emoji ihres Typs. */
    private fun categoryBlock(category: DeployCategory, lines: List<ChangelogLine>): String = buildString {
        append("### ${category.emoji} ${category.displayName}\n")
        lines.sortedBy { CHANGE_TYPE_ORDER.indexOf(it.changeType) }.forEach { line ->
            ChangelogLines.points(line.changelogMessage).forEach { point ->
                append("- ${line.changeType.emoji} $point\n")
            }
        }
    }.trimEnd()
}
