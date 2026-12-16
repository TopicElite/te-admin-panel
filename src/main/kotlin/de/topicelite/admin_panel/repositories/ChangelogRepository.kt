package de.topicelite.admin_panel.repositories

import de.topicelite.admin_panel.entities.Changelog
import org.springframework.data.repository.CrudRepository

interface ChangelogRepository : CrudRepository<Changelog, Long> {

    /** Volle Liste für die Changelog-Ansicht — neueste zuerst; bei gleicher Zeit (Release-Notes eines Starts) die höhere id. */
    fun findAllByOrderByCreatedAtDescIdDesc(): List<Changelog>

    /** Die vom WebUser noch nicht gesehenen Einträge (id > lastSeenChangelogId), neueste zuerst. */
    fun findByIdGreaterThanOrderByIdDesc(id: Long): List<Changelog>

    /** Höchste id — zum „alles gesehen"-Markieren. Null, solange es keinen Eintrag gibt. */
    fun findTopByOrderByIdDesc(): Changelog?
}
