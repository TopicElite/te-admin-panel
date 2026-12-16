package de.topicelite.admin_panel.driver.controllers.api

import de.topicelite.admin_panel.entities.WebUser

/**
 * A further group of the command palette search ([SearchController]), contributed by a script module as a
 * Spring bean. The core only asks sources of active modules ([module]) and only when [visible] holds for the
 * user — the same right the target page asks for. Docs: `docs/modules.md` → "For developers".
 */
interface SearchSource {
    /** Key of the module the group belongs to. */
    val module: String

    /** Message key of the group heading in the palette, from the module's own bundle (`i18n/<module>.properties` + `_de`). */
    val labelKey: String

    fun visible(user: WebUser): Boolean

    /** At most [limit] hits for [term] (at least two characters). */
    fun search(term: String, limit: Int): List<SearchController.SearchItem>
}
