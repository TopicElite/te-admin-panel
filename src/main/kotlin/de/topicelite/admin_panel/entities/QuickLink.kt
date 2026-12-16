package de.topicelite.admin_panel.entities

import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.FetchType
import jakarta.persistence.GeneratedValue
import jakarta.persistence.Id
import jakarta.persistence.JoinColumn
import jakarta.persistence.JoinTable
import jakarta.persistence.ManyToMany
import jakarta.persistence.GenerationType

/**
 * Quick Link in der rechten Spalte des Dashboards.
 *
 * Sichtbarkeit: `visibleToAll` (global) **oder** die Tool-Gruppe des Betrachters steht in `groups`.
 * Ein Link ohne beides ist nur für Administratoren sichtbar.
 */
@Entity
data class QuickLink(
    var label: String = "",
    /** Absolute `http(s)`-Adresse oder Panel-Pfad mit führendem `/` — geprüft in `QuickLinkService`. */
    @Column(length = 500)
    var url: String = "",
    /** Emoji vor dem Namen. */
    @Column(length = 16)
    var icon: String = "",
    var sortOrder: Int = 0,
    @Column(nullable = false)
    var visibleToAll: Boolean = false,
    // EAGER: eine Handvoll Zeilen, und das Dashboard filtert ausserhalb der Transaktion darüber.
    @ManyToMany(fetch = FetchType.EAGER)
    @JoinTable(
        name = "quick_link_groups",
        joinColumns = [JoinColumn(name = "quick_link_id")],
        inverseJoinColumns = [JoinColumn(name = "tool_permission_group_id")]
    )
    var groups: MutableSet<ToolPermissionGroup> = mutableSetOf(),
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    var id: Long? = null
) {
    /**
     * The untouched start link to the built-in user guide (seeded, renamed by changeset 661): its stored label is
     * one language, so the pages show it as `nav.docs` in the reader's language instead. Edited links show their label.
     */
    val seededHandbook: Boolean get() = label == SEEDED_HANDBOOK_LABEL && url == "/docs"

    companion object {
        const val SEEDED_HANDBOOK_LABEL = "Handbook"
    }
}
