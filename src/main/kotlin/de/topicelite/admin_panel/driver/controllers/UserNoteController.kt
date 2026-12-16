package de.topicelite.admin_panel.driver.controllers

import de.topicelite.admin_panel.entities.RevisionInfoContext
import de.topicelite.admin_panel.entities.UserNote
import de.topicelite.admin_panel.entities.UserObservationHistory
import de.topicelite.admin_panel.entities.WebUser
import de.topicelite.admin_panel.exceptions.UserNotFoundException
import de.topicelite.admin_panel.exceptions.UserNoteNotFoundException
import de.topicelite.admin_panel.models.NoteRevisionModel
import de.topicelite.admin_panel.models.UserNoteModel
import de.topicelite.admin_panel.models.UserObservationModel
import de.topicelite.admin_panel.services.database.UserNoteService
import de.topicelite.admin_panel.services.database.UserObservationHistoryService
import de.topicelite.admin_panel.services.database.UserService
import de.topicelite.admin_panel.services.login.DiscordOAuth2Service
import org.springframework.http.ResponseEntity
import org.springframework.security.core.Authentication
import org.springframework.stereotype.Controller
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.ResponseBody

/**
 * Notizen und Beobachtung in der Akte (`/user/{discordIdLong}/note/…`, `/observation/toggle`).
 *
 * Die `noteId` im Pfad ist frei wählbar; die Rechteprüfung fragt nur, OB jemand Notizen anfassen
 * darf. Deshalb prüft jede Notiz-Route zusätzlich [belongsToUser]. `RevisionInfoContext.clear()`
 * steht im `finally`, damit keine Envers-Revision unter dem falschen Benutzer landet.
 */
@Controller
class UserNoteController(
    private val userService: UserService,
    private val userNoteService: UserNoteService,
    private val userObservationHistoryService: UserObservationHistoryService,
    private val discordOAuth2Service: DiscordOAuth2Service,
) {

    @PostMapping("/user/{discordIdLong}/note/create")
    fun postCreateUserNote(userNoteModel: UserNoteModel, authentication: Authentication, @PathVariable discordIdLong: Long): String {
        val redirectUrl = userView(discordIdLong)
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!webUser.permissions.canCreateUserNotes || (userNoteModel.analyzeNote && !webUser.permissions.canViewAndCreateAnalyzeNotes)) {
            return "$redirectUrl?noPermissionForCreateUserNote"
        }

        val affectedUser = userService.findOrCreateForPath(discordIdLong)
        val fromUser = webUser.user
        if (affectedUser == null || fromUser.discordIdLong == 0L || userNoteModel.note == "") { return "$redirectUrl?errorCreateUserNote" }

        RevisionInfoContext.setCurrentUser(fromUser)
        userNoteService.save(UserNote(
            affectedUser,
            fromUser,
            userNoteModel.note,
            userNoteModel.analyzeNote
        ))
        RevisionInfoContext.clear()

        return Flash.success("user.msg.success-create-user-note", redirectUrl)
    }

    @PostMapping("/user/{discordIdLong}/note/{noteId}/edit")
    fun postEditUserNote(userNoteModel: UserNoteModel, @PathVariable discordIdLong: Long, @PathVariable noteId: Long, authentication: Authentication): String {
        val redirectUrl = userView(discordIdLong)
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!webUser.permissions.canEditUserNotes || (userNoteModel.analyzeNote && !webUser.permissions.canEditAnalyzeNotes)) {
            return "$redirectUrl?noPermissionForEditUserNote"
        }

        val affectedUser = userService.findOrCreateForPath(discordIdLong)
        val fromUser = webUser.user
        if (affectedUser == null || fromUser.discordIdLong == 0L || userNoteModel.note == "") { return "$redirectUrl?errorEditUserNote" }

        return try {
            val existingNote = userNoteService.getById(noteId)
            if (!belongsToUser(existingNote, discordIdLong)) { return "$redirectUrl?errorEditUserNote" }
            existingNote.note = userNoteModel.note
            existingNote.analyzeNote = userNoteModel.analyzeNote
            RevisionInfoContext.setCurrentUser(fromUser)
            userNoteService.save(existingNote)
            Flash.success("user.msg.success-edit-user-note", redirectUrl)
        } catch (e: UserNotFoundException) {
            "$redirectUrl?errorEditUserNote"
        } finally {
            RevisionInfoContext.clear()
        }
    }

    @PostMapping("/user/{discordIdLong}/note/{noteId}/delete")
    fun postDeleteUserNote(@PathVariable discordIdLong: Long, @PathVariable noteId: Long, authentication: Authentication): String {
        val redirectUrl = userView(discordIdLong)
        val webUser = discordOAuth2Service.getWebUser(authentication)
        return try {
            val existingNote = userNoteService.getById(noteId)
            if (!mayDelete(webUser, existingNote)) { return "$redirectUrl?noPermissionForDeleteUserNote" }
            if (!belongsToUser(existingNote, discordIdLong)) { return "$redirectUrl?errorForDeleteUserNote" }

            val affectedUser = userService.findOrCreateForPath(discordIdLong)
            val fromUser = webUser.user
            if (affectedUser == null || fromUser.discordIdLong == 0L) { return "$redirectUrl?errorForDeleteUserNote" }

            RevisionInfoContext.setCurrentUser(fromUser)
            userNoteService.softDelete(noteId, fromUser)
            // The id goes along so the page can offer "Undo" (soft delete); the banner stays until it is closed.
            Flash.put(Flash.RESTORE_NOTE_ID, noteId)
            redirectUrl
        } catch (e: UserNoteNotFoundException) {
            "$redirectUrl?errorDeleteUserNote"
        } finally {
            RevisionInfoContext.clear()
        }
    }

    /** Nimmt ein Löschen zurück — gleiche Rechte wie das Löschen. */
    @PostMapping("/user/{discordIdLong}/note/{noteId}/restore")
    fun postRestoreUserNote(@PathVariable discordIdLong: Long, @PathVariable noteId: Long, authentication: Authentication): String {
        val redirectUrl = userView(discordIdLong)
        val webUser = discordOAuth2Service.getWebUser(authentication)
        return try {
            val existingNote = userNoteService.getById(noteId)
            if (!mayDelete(webUser, existingNote)) { return "$redirectUrl?noPermissionForDeleteUserNote" }
            if (!belongsToUser(existingNote, discordIdLong)) { return "$redirectUrl?errorDeleteUserNote" }
            // Nur ein Löschen lässt sich zurücknehmen — sonst wird „Rückgängig" zum Generalschlüssel
            // für jede je gelöschte Notiz.
            if (!existingNote.deleted) { return "$redirectUrl?errorDeleteUserNote" }

            RevisionInfoContext.setCurrentUser(webUser.user)
            userNoteService.restore(noteId)
            Flash.success("user.msg.success-restore-user-note", redirectUrl)
        } catch (e: UserNoteNotFoundException) {
            "$redirectUrl?errorDeleteUserNote"
        } finally {
            RevisionInfoContext.clear()
        }
    }

    @GetMapping("/user/{discordIdLong}/note/{noteId}/history", produces = ["application/json"])
    @ResponseBody
    fun getUserNoteHistory(
        @PathVariable discordIdLong: Long,
        @PathVariable noteId: Long,
        authentication: Authentication
    ): ResponseEntity<List<NoteRevisionModel>> {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!webUser.permissions.canViewUser) {
            return ResponseEntity.status(403).build()
        }
        val note = try { userNoteService.getById(noteId) } catch (e: Exception) {
            return ResponseEntity.notFound().build()
        }
        if (!belongsToUser(note, discordIdLong)) {
            return ResponseEntity.status(403).build()
        }
        if (note.analyzeNote && !webUser.permissions.canViewAndCreateAnalyzeNotes) {
            return ResponseEntity.status(403).build()
        }
        return ResponseEntity.ok(userNoteService.getHistoryById(noteId))
    }

    @PostMapping("/user/{discordIdLong}/observation/toggle")
    fun postToggleUserObservation(userObservationModel: UserObservationModel, @PathVariable discordIdLong: Long, authentication: Authentication): String {
        val redirectUrl = userView(discordIdLong)
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!webUser.permissions.canChangeObservation || (userObservationModel.analyzeObservation && !webUser.permissions.canChangeObservationAnalyse)) {
            return "$redirectUrl?noPermissionForChangeObservation"
        }
        return try {
            val affectedUser = userService.findOrCreateForPath(discordIdLong)
            val fromUser = webUser.user
            if (affectedUser == null || fromUser.discordIdLong == 0L || userObservationModel.reason == "") { return "$redirectUrl?errorChangeObservation" }

            val analyze = userObservationModel.analyzeObservation
            if (analyze) affectedUser.observationAnalyse = !affectedUser.observationAnalyse
            else affectedUser.observation = !affectedUser.observation
            userService.save(affectedUser)

            userObservationHistoryService.createHistory(UserObservationHistory(
                affectedUser = affectedUser,
                fromUser = fromUser,
                analyzeObservation = analyze,
                activated = if (analyze) affectedUser.observationAnalyse else affectedUser.observation,
                reason = userObservationModel.reason
            ))

            Flash.success("user.msg.success-change-observation", redirectUrl)
        } catch (e: UserNotFoundException) {
            "$redirectUrl?errorChangeObservation"
        }
    }

    /** Hängt die Notiz wirklich an der Akte, die gerade offen ist? */
    private fun belongsToUser(note: UserNote, discordIdLong: Long): Boolean =
        note.affectedUser.discordIdLong == discordIdLong

    private fun mayDelete(webUser: WebUser, note: UserNote): Boolean =
        webUser.permissions.canDeleteUserNotes && (!note.analyzeNote || webUser.permissions.canDeleteAnalyzeNotes)

    private fun userView(discordIdLong: Long) = "redirect:/user/$discordIdLong/view"
}
