package de.topicelite.admin_panel.driver.controllers.api

import de.topicelite.admin_panel.repositories.SanctionRepository
import de.topicelite.admin_panel.repositories.SanctionRepository.SanctionRow
import de.topicelite.admin_panel.services.login.DiscordOAuth2Service
import de.topicelite.admin_panel.time.SystemTime
import de.topicelite.admin_panel.utils.Paging
import org.springframework.http.ResponseEntity
import org.springframework.security.core.Authentication
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RestController

/** Sanction activity of the team (`/activity`), one list per `type` or all together. */
@RestController
@RequestMapping("/api/sanctions")
class SanctionsApiController(
    private val discordOAuth2Service: DiscordOAuth2Service,
    private val sanctionRepository: SanctionRepository
) {
    companion object {
        private const val PAGE_SIZE = 50

        /** `last_rev_type` of the note audit: 0 = added, 1 = modified (edited or deleted). */
        private const val REV_TYPE_MODIFIED = 1

        /**
         * The SQL of [SanctionRepository] names the action in German; the page gets a code and shows it in the
         * user's language (`user-activity.js`, `js.user.activity.action.*`). Unknown words pass unchanged.
         */
        internal fun actionCode(action: String): String = when (action) {
            "Erstellt" -> "created"
            "Bearbeitet" -> "edited"
            "Widerrufen" -> "revoked"
            "Aufgehoben" -> "lifted"
            "Gelöscht" -> "deleted"
            "Gestartet" -> "started"
            "Beendet" -> "ended"
            "Nachgetragen" -> "imported"
            "Durchgeführt" -> "done"
            else -> action
        }

        internal fun noteActionCode(deleted: Boolean, lastRevType: Int) = when {
            deleted -> "deleted"
            lastRevType == REV_TYPE_MODIFIED -> "edited"
            else -> "created"
        }
    }

    @GetMapping
    fun getSanctions(
        authentication: Authentication,
        @RequestParam(name = "page", defaultValue = "0") requestedPage: Int,
        @RequestParam(required = false) type: String?
    ): ResponseEntity<SanctionsResponse> {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!webUser.permissions.canViewUserSanctionsActivity) {
            return ResponseEntity.status(403).build()
        }

        val page = requestedPage.coerceAtLeast(0)
        val r = sanctionRepository
        return when (type) {
            "warns" -> paged(page, r::countWarns, r::findWarnsPaged, ::sanctionDto)
            "tempbans" -> paged(page, r::countTempBans, r::findTempBansPaged, ::sanctionDto)
            "bans" -> paged(page, r::countBans, r::findBansPaged, ::sanctionDto)
            "notes" -> paged(page, r::countNotes, r::findNotesPaged, ::noteDto)
            "observations" -> paged(page, r::countObservations, r::findObservationsPaged, ::sanctionDto)
            "immigration" -> paged(page, r::countImmigration, r::findImmigrationPaged, ::sanctionDto)
            "discord" -> paged(page, r::countDiscord, r::findDiscordPaged, ::sanctionDto)
            else -> paged(page, r::countAll, r::findAllPaged, ::anyDto)
        }
    }

    private fun paged(
        page: Int,
        count: () -> Long,
        find: (offset: Int, limit: Int) -> List<SanctionRow>,
        toDto: (SanctionRow) -> SanctionDto,
    ): ResponseEntity<SanctionsResponse> {
        val totalCount = count()
        val rows = find(Paging.offset(page, PAGE_SIZE), PAGE_SIZE)
        val totalPages = if (totalCount == 0L) 1 else ((totalCount + PAGE_SIZE - 1) / PAGE_SIZE).toInt()
        return ResponseEntity.ok(SanctionsResponse(
            content = rows.map(toDto),
            totalPages = totalPages,
            totalElements = totalCount,
            currentPage = page
        ))
    }

    private fun sanctionDto(row: SanctionRow) = SanctionDto(
        id = row.id,
        type = row.type,
        reason = row.reason,
        timeStamp = SystemTime.toLocal(row.timeStamp).toString(),
        endTimeStamp = row.endTimeStamp?.let { SystemTime.toLocal(it).toString() },
        affectedUserName = row.affectedUserName,
        affectedUserDiscordId = row.affectedUserDiscordId,
        fromUserName = row.fromUserName,
        deleted = row.deleted,
        action = actionCode(row.action)
    )

    /** Notes have no end and take their action from the audit, not from the SQL. */
    private fun noteDto(row: SanctionRow) = sanctionDto(row).copy(
        type = noteType(row),
        endTimeStamp = null,
        action = noteActionCode(row.deleted, row.lastRevType),
    )

    /** The mixed list marks notes by `type = NOTE`. */
    private fun anyDto(row: SanctionRow): SanctionDto {
        if (row.type != "NOTE") return sanctionDto(row)
        return sanctionDto(row).copy(type = noteType(row), action = noteActionCode(row.deleted, row.lastRevType))
    }

    private fun noteType(row: SanctionRow) = if (row.analyzeNote) "USER_ANALYSE_NOTE" else "USER_NOTE"

    data class SanctionsResponse(
        val content: List<SanctionDto>,
        val totalPages: Int,
        val totalElements: Long,
        val currentPage: Int
    )

    data class SanctionDto(
        val id: Long?,
        val type: String,
        val reason: String,
        val timeStamp: String,
        val endTimeStamp: String? = null,
        val affectedUserName: String,
        val affectedUserDiscordId: String,
        val fromUserName: String,
        val deleted: Boolean = false,
        val action: String = "created"
    )
}
