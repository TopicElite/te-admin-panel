package de.topicelite.admin_panel.modules

import de.topicelite.admin_panel.entities.WebUser
import org.slf4j.LoggerFactory
import org.springframework.context.ApplicationContext
import org.springframework.stereotype.Service

/**
 * One rendered sidebar entry: a link, or a dropdown when [children] is not empty. The template shows
 * the message [labelKey]. [dataPath] goes into `data-path`
 */
data class NavNode(
    val labelKey: String,
    val href: String?,
    val icon: String,
    val dataPath: String,
    val children: List<NavNode> = emptyList(),
) {
    val dropdown: Boolean get() = children.isNotEmpty()
}

/**
 * Builds the sidebar from the [PanelModules] register: only active modules, only items the user may
 * see. Called from `fragments/layout.html` as `@navigationService.forUser(discordUser)`.
 */
@Service
class NavigationService(
    private val moduleService: ModuleService,
    private val applicationContext: ApplicationContext,
) {
    private val log = LoggerFactory.getLogger(javaClass)

    fun forUser(user: WebUser): List<NavNode> {
        val ctx = NavContext(user, applicationContext)
        val items = moduleService.enabledModules().flatMap { it.navigation }.filter { isVisible(it, ctx) } +
            listOfNotNull(SETTINGS_ITEM.takeIf { user.administrator })

        val standalone = items.filter { it.menu == null }.map { it.order to link(it, it.icon ?: DEFAULT_ICON) }
        val menus = items.filter { it.menu != null }.groupBy { it.menu!! }.map { (menu, inMenu) ->
            menu.order to menu(menu, inMenu.sortedBy { it.order })
        }
        return (standalone + menus).sortedBy { it.first }.map { it.second }
    }

    /** Addresses of the sidebar entries the user sees; the user guide opens its pages by them (`HandbookPage`). */
    fun visibleHrefs(user: WebUser): Set<String> {
        val ctx = NavContext(user, applicationContext)
        return moduleService.enabledModules().flatMap { it.navigation }.filter { isVisible(it, ctx) }.map { it.href }.toSet()
    }

    private fun menu(menu: NavMenu, items: List<NavItem>): NavNode {
        if (items.size == 1) return link(items.single(), menu.icon)
        return NavNode(
            labelKey = menu.labelKey,
            href = null,
            icon = menu.icon,
            dataPath = items.joinToString(",") { it.activePath.removeSuffix("$") },
            children = items.map { link(it, menu.icon) },
        )
    }

    private fun link(item: NavItem, icon: String) = NavNode(item.labelKey, item.href, icon, item.activePath)

    private fun isVisible(item: NavItem, ctx: NavContext): Boolean = runCatching { item.visible(ctx) }.getOrElse {
        log.warn("Navigation item {} failed its visibility check: {}", item.href, it.message)
        false
    }

    private companion object {
        const val DEFAULT_ICON = "dot"

        /** The settings page is not a module: always there for administrators. */
        val SETTINGS_ITEM = NavItem("/settings", order = 190, icon = "gear") { it.admin }
    }
}
