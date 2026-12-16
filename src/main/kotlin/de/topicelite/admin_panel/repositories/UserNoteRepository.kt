package de.topicelite.admin_panel.repositories

import de.topicelite.admin_panel.entities.User
import de.topicelite.admin_panel.entities.UserNote
import org.springframework.data.repository.CrudRepository

interface UserNoteRepository: CrudRepository<UserNote, Long> {

    fun findByAffectedUserOrderByTimeStampDesc(affectedUser: User): MutableList<UserNote>

    fun findByAffectedUserAndAnalyzeNoteOrderByTimeStampDesc(affectedUser: User, analyzeNote: Boolean): MutableList<UserNote>

    fun findByFromUserAndDeletedFalseOrderByTimeStampDesc(fromUser: User): MutableList<UserNote>

    fun findByFromUserAndAnalyzeNoteAndDeletedFalseOrderByTimeStampDesc(fromUser: User, analyzeNote: Boolean): MutableList<UserNote>

    fun findByAffectedUserAndNoteStartingWithAndDeletedFalse(affectedUser: User, noteStartingWith: String): MutableList<UserNote>

}
