package de.topicelite.admin_panel.scriptmodules.economy

import de.topicelite.admin_panel.driver.controllers.NO_PERMISSION
import de.topicelite.admin_panel.entities.WebUser
import de.topicelite.admin_panel.gameserver.GameServer
import de.topicelite.admin_panel.i18n.PanelMessages
import de.topicelite.admin_panel.modules.ScriptResources
import de.topicelite.admin_panel.services.login.DiscordOAuth2Service
import org.springframework.security.core.Authentication
import org.springframework.stereotype.Controller
import org.springframework.ui.Model
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.servlet.mvc.support.RedirectAttributes
import org.springframework.web.util.UriUtils

/**
 * `/fivem/economy`: the price catalogue of te_economy per server — entries with filters, categories with their
 * multipliers, revisions with rollback, and the page of one entry. All checks of a change are in [EconomyCatalogService].
 * Every form carries the revision it was loaded with (`base`); a refused one comes back with what was typed ([EconomyTyped]).
 */
@Controller
@RequestMapping(EconomyController.PATH)
class EconomyController(
    private val discordOAuth2Service: DiscordOAuth2Service,
    private val service: EconomyCatalogService,
    private val scriptResources: ScriptResources,
    private val messages: PanelMessages,
) {
    @GetMapping
    fun page(
        @RequestParam(required = false) server: String?,
        @RequestParam(required = false) tab: String?,
        @RequestParam(required = false) category: String?,
        @RequestParam(required = false) resource: String?,
        @RequestParam(required = false) q: String?,
        @RequestParam(required = false) show: String?,
        authentication: Authentication,
        model: Model,
        redirect: RedirectAttributes,
    ): String {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!service.mayView(webUser)) return NO_PERMISSION
        val selected = service.server(server)
        unknownServer(server, selected, redirect)?.let { main ->
            return back(main, "&tab=" + (tab?.takeIf { it in TABS } ?: TABS.first()))
        }
        val view = selected?.let(service::view)
        val filter = EconomyFilter.of(category, resource, q, show)
        val entries = view?.catalog?.entries.orEmpty()
        base(model, webUser, selected)
        model.addAttribute("tab", tab?.takeIf { it in TABS } ?: TABS.first())
        model.addAttribute("view", view)
        model.addAttribute("filter", filter)
        model.addAttribute("entries", entries.filter(filter::matches))
        model.addAttribute("entryCount", entries.size)
        model.addAttribute("categoryKeys", entries.map { it.categoryKey }.distinct().sorted())
        model.addAttribute("resources", entries.map { it.resource }.distinct().sorted())
        model.addAttribute("entriesPerCategory", entries.groupingBy { it.categoryKey }.eachCount())
        model.addAttribute("unitOf", entries.associate { it.key to it.unit })
        return "fivem/economy"
    }

    @GetMapping("/entry")
    fun entry(
        @RequestParam(required = false) server: String?,
        @RequestParam key: String,
        authentication: Authentication,
        model: Model,
        redirect: RedirectAttributes,
    ): String {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!service.mayView(webUser)) return NO_PERMISSION
        val selected = service.server(server) ?: return missing(redirect, null)
        unknownServer(server, selected, redirect)?.let { main -> return back(main, entryPage(key)) }
        val view = service.view(selected)
        val catalog = view.catalog ?: return missing(redirect, selected)
        val entry = catalog.entries.firstOrNull { it.key == key } ?: return missing(redirect, selected)
        base(model, webUser, selected)
        model.addAttribute("entry", entry)
        model.addAttribute("revision", catalog.revision.revision)
        model.addAttribute("history", view.revisions.mapNotNull { r ->
            view.changes[r.revision]?.firstOrNull { it.kind == EconomyChange.Kind.PRICE && it.key == key }?.let { r to it }
        })
        return "fivem/economy-entry"
    }

    @PostMapping("/price")
    fun price(
        @RequestParam(required = false) server: String?,
        @RequestParam key: String,
        @RequestParam(required = false) value: String?,
        @RequestParam(required = false) comment: String?,
        @RequestParam(required = false) base: Int?,
        authentication: Authentication,
        redirect: RedirectAttributes,
    ): String = act(server, authentication, redirect, entryPage(key), EconomyTyped("price", key, value, comment, base)) { user, s ->
        service.setPrice(s, key, value, comment, user, base)
    }

    @PostMapping("/price/reset")
    fun reset(
        @RequestParam(required = false) server: String?,
        @RequestParam key: String,
        @RequestParam(required = false) comment: String?,
        @RequestParam(required = false) base: Int?,
        authentication: Authentication,
        redirect: RedirectAttributes,
    ): String = act(server, authentication, redirect, entryPage(key), EconomyTyped("reset", key, null, comment, base)) { user, s ->
        service.resetPrice(s, key, comment, user, base)
    }

    @PostMapping("/category")
    fun category(
        @RequestParam(required = false) server: String?,
        @RequestParam category: String,
        @RequestParam(required = false) multiplier: String?,
        @RequestParam(required = false) comment: String?,
        @RequestParam(required = false) base: Int?,
        authentication: Authentication,
        redirect: RedirectAttributes,
    ): String = act(server, authentication, redirect, "&tab=categories", EconomyTyped("category", category, multiplier, comment, base)) { user, s ->
        service.setMultiplier(s, category, multiplier, comment, user, base)
    }

    @PostMapping("/rollback")
    fun rollback(
        @RequestParam(required = false) server: String?,
        @RequestParam revision: Int,
        @RequestParam(required = false) comment: String?,
        @RequestParam(required = false) base: Int?,
        authentication: Authentication,
        redirect: RedirectAttributes,
    ): String = act(server, authentication, redirect, "&tab=revisions", EconomyTyped("rollback", revision.toString(), null, comment, base)) { user, s ->
        service.rollback(s, revision, comment, user, base)
    }

    private fun base(model: Model, webUser: WebUser, selected: GameServer?) {
        model.addAttribute("webUser", webUser)
        model.addAttribute("servers", service.servers())
        model.addAttribute("selected", selected)
        model.addAttribute("canEdit", service.mayEdit(webUser))
        model.addAttribute("mayOpenSettings", webUser.administrator)
        model.addAttribute("resourceState", scriptResources.state(EconomyModule.KEY).name)
        model.addAttribute("units", EconomyUnit.entries.associateBy { it.code })
    }

    private fun act(
        server: String?,
        authentication: Authentication,
        redirect: RedirectAttributes,
        page: String,
        typed: EconomyTyped,
        action: (WebUser, GameServer) -> EconomyResult,
    ): String {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!service.mayEdit(webUser)) return NO_PERMISSION
        val selected = service.serverForChange(server) ?: return missing(redirect, null)
        val result = action(webUser, selected)
        redirect.addFlashAttribute(if (result.ok) "success" else "error", messages.get(result.message))
        // Without the old base a refusal for another reason (a missing comment) would hide a change made meanwhile.
        if (!result.ok) redirect.addFlashAttribute("typed", if (result.stale) typed.copy(base = null) else typed)
        return back(selected, page)
    }

    /**
     * The server shown in place of an unknown `server=` ([selected], the main server), with a notice; `null` when the
     * key was empty or known. Without it the page showed the main server under a foreign address, and a bookmark of
     * a removed server looked like the main server's catalogue.
     */
    private fun unknownServer(key: String?, selected: GameServer?, redirect: RedirectAttributes): GameServer? {
        if (key.isNullOrBlank() || selected == null || service.serverForChange(key) != null) return null
        redirect.addFlashAttribute("error", messages.get("economy.error.server-not-found", key.trim().take(64), selected.name))
        return selected
    }

    private fun missing(redirect: RedirectAttributes, server: GameServer?): String {
        redirect.addFlashAttribute("error", messages.get(if (server == null) "economy.error.no-server" else "economy.error.no-entry-shown"))
        return if (server == null) "redirect:$PATH" else back(server, "")
    }

    private fun entryPage(key: String) = "#entry:" + key

    private fun back(server: GameServer, page: String): String {
        val query = "server=" + UriUtils.encodeQueryParam(server.key, Charsets.UTF_8)
        if (page.startsWith("#entry:")) {
            return "redirect:$PATH/entry?$query&key=" + UriUtils.encodeQueryParam(page.removePrefix("#entry:"), Charsets.UTF_8)
        }
        return "redirect:$PATH?$query$page"
    }

    companion object {
        const val PATH = "/fivem/economy"
        val TABS = listOf("entries", "categories", "revisions")
    }
}

/** Filters of the entry list; all optional, combined with AND. [show]: `all`, `own` (own price) or `seed` (seed only). */
data class EconomyFilter(val category: String, val resource: String, val query: String, val show: String) {
    fun matches(entry: EconomyEntry): Boolean =
        (category.isEmpty() || entry.categoryKey == category) &&
            (resource.isEmpty() || entry.resource == resource) &&
            (query.isEmpty() || entry.key.contains(query, ignoreCase = true) || entry.label.contains(query, ignoreCase = true)) &&
            when (show) {
                "own" -> entry.ownPrice
                "seed" -> !entry.ownPrice
                else -> true
            }

    val active: Boolean get() = category.isNotEmpty() || resource.isNotEmpty() || query.isNotEmpty() || show != "all"

    companion object {
        val SHOWS = listOf("all", "own", "seed")

        fun of(category: String?, resource: String?, query: String?, show: String?) = EconomyFilter(
            category?.trim().orEmpty().take(48),
            resource?.trim().orEmpty().take(64),
            query?.trim().orEmpty().take(128),
            show?.takeIf { it in SHOWS } ?: "all",
        )
    }
}
