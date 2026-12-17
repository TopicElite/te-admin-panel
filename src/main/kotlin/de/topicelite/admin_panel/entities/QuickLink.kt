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
 * Quick link in the right column of the dashboard.
 *
 * Visibility: `visibleToAll` (global) **or** the viewer's tool group is in `groups`. A link with neither is
 * visible to administrators only.
 */
@Entity
data class QuickLink(
    var label: String = "",
    /** Absolute `http(s)` address or panel path with leading `/`; checked in `QuickLinkService`. */
    @Column(length = 500)
    var url: String = "",
    /** Emoji before the name. */
    @Column(length = 16)
    var icon: String = "",
    var sortOrder: Int = 0,
    @Column(nullable = false)
    var visibleToAll: Boolean = false,
    // EAGER: a handful of rows, and the dashboard filters them outside the transaction.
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
     * The untouched seeded start link to the built-in user guide: its stored label is
     * one language, so the pages show it as `nav.docs` in the reader's language instead. Edited links show their label.
     */
    val seededHandbook: Boolean get() = label == SEEDED_HANDBOOK_LABEL && url == "/docs"

    companion object {
        const val SEEDED_HANDBOOK_LABEL = "Handbook"
    }
}
