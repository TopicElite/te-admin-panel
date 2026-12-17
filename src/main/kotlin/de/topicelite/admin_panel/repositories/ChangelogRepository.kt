package de.topicelite.admin_panel.repositories

import de.topicelite.admin_panel.entities.Changelog
import org.springframework.data.repository.CrudRepository

interface ChangelogRepository : CrudRepository<Changelog, Long> {

    /** Full list for the changelog page, newest first; on equal time (release notes of one start) the higher id first. */
    fun findAllByOrderByCreatedAtDescIdDesc(): List<Changelog>

    /** Entries the web user has not seen yet (id > lastSeenChangelogId), newest first. */
    fun findByIdGreaterThanOrderByIdDesc(id: Long): List<Changelog>

    /** Highest id, for marking everything as seen. Null while there is no entry. */
    fun findTopByOrderByIdDesc(): Changelog?
}
