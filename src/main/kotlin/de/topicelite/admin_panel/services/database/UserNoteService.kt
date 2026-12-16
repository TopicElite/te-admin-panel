package de.topicelite.admin_panel.services.database

import de.topicelite.admin_panel.time.SystemTime
import de.topicelite.admin_panel.time.utcNow
import de.topicelite.admin_panel.entities.AuditRevision
import de.topicelite.admin_panel.entities.User
import de.topicelite.admin_panel.entities.UserNote
import de.topicelite.admin_panel.exceptions.UserNoteNotFoundException
import de.topicelite.admin_panel.models.NoteRevisionModel
import de.topicelite.admin_panel.repositories.UserNoteRepository
import jakarta.persistence.EntityManager
import org.hibernate.envers.AuditReaderFactory
import org.hibernate.envers.query.AuditEntity
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.time.Instant
import java.time.LocalDateTime

@Service
class UserNoteService(
    private val userNoteRepository: UserNoteRepository,
    private val entityManager: EntityManager
) {

    fun getById(id: Long): UserNote {
        return userNoteRepository.findById(id).orElseThrow { UserNoteNotFoundException() }
    }

    fun save(userNote: UserNote): UserNote {
        return userNoteRepository.save(userNote)
    }

    fun getAllByAffectedUser(affectedUser: User): MutableList<UserNote> {
        return userNoteRepository.findByAffectedUserOrderByTimeStampDesc(affectedUser)
    }

    fun getAllByAffectedUserAndAnalyzeNote(affectedUser: User, analyzeNote: Boolean): MutableList<UserNote> {
        return userNoteRepository.findByAffectedUserAndAnalyzeNoteOrderByTimeStampDesc(affectedUser, analyzeNote)
    }

    fun getAllByAffectedUserAndNoteStartingWith(affectedUser: User, noteStartingWith: String): MutableList<UserNote> {
        return userNoteRepository.findByAffectedUserAndNoteStartingWithAndDeletedFalse(affectedUser, noteStartingWith)
    }

    /** Import-Bereich (`ImportWriter`): eine Notiz aus einem anderen System mit ihrer ursprünglichen Zeit. */
    fun createImported(affected: User, from: User, text: String, at: LocalDateTime): UserNote =
        save(UserNote(affectedUser = affected, fromUser = from, note = text, timeStamp = at))

    fun getAllByFromUser(fromUser: User): MutableList<UserNote> {
        return userNoteRepository.findByFromUserAndDeletedFalseOrderByTimeStampDesc(fromUser)
    }

    fun getAllByFromUserAndAnalyzeNote(fromUser: User, analyzeNote: Boolean): MutableList<UserNote> {
        return userNoteRepository.findByFromUserAndAnalyzeNoteAndDeletedFalseOrderByTimeStampDesc(fromUser, analyzeNote)
    }

    fun softDelete(noteId: Long, deletedByUser: User) {
        val note = getById(noteId)
        note.deleted = true
        note.deletedByUser = deletedByUser
        note.deletedDateTime = utcNow()
        userNoteRepository.save(note)
    }

    /**
     * Nimmt ein [softDelete] zurück. Möglich, weil nie wirklich gelöscht wird — die Zeile
     * trägt nur drei Markierungen, die hier fallen. Die Envers-Historie behält beide Schritte.
     */
    fun restore(noteId: Long) {
        val note = getById(noteId)
        note.deleted = false
        note.deletedByUser = null
        note.deletedDateTime = null
        userNoteRepository.save(note)
    }

    @Transactional(readOnly = true)
    fun getHistoryById(noteId: Long): List<NoteRevisionModel> {
        val auditReader = AuditReaderFactory.get(entityManager)
        @Suppress("UNCHECKED_CAST")
        val revisions = auditReader.createQuery()
            .forRevisionsOfEntity(UserNote::class.java, false, true)
            .add(AuditEntity.id().eq(noteId))
            .addOrder(AuditEntity.revisionNumber().asc())
            .resultList as List<Array<Any>>

        return revisions.mapIndexed { index, row ->
            val note = row[0] as UserNote
            val rev = row[1] as AuditRevision
            val revType = row[2] as org.hibernate.envers.RevisionType
            val prevNote = if (index > 0) revisions[index - 1][0] as UserNote else null

            val revTypeLabel = when (revType) {
                org.hibernate.envers.RevisionType.ADD -> "ERSTELLT"
                org.hibernate.envers.RevisionType.MOD -> when {
                    note.deleted -> "GELÖSCHT"
                    prevNote != null && !prevNote.analyzeNote && note.analyzeNote -> "ZU ANALYSE VERSCHOBEN"
                    prevNote != null && prevNote.analyzeNote && !note.analyzeNote -> "VON ANALYSE ENTFERNT"
                    else -> "BEARBEITET"
                }
                org.hibernate.envers.RevisionType.DEL -> "GELÖSCHT"
            }

            NoteRevisionModel(
                note = note.note,
                analyzeNote = note.analyzeNote,
                modifiedBy = rev.modifiedBy?.username,
                timestamp = SystemTime.fromInstant(Instant.ofEpochMilli(rev.timestamp)),
                revisionType = revTypeLabel
            )
        }
    }

}
