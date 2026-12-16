package de.topicelite.admin_panel.modules

import de.topicelite.admin_panel.i18n.Translatable
import de.topicelite.admin_panel.i18n.UiMessage
import de.topicelite.admin_panel.entities.WebUser
import de.topicelite.admin_panel.entities.WebUserPermissions
import org.springframework.context.ApplicationContext

/**
 * One switchable function of the panel. The register is [ModuleRegistry] (core modules in [PanelModules],
 * script modules from [ScriptModule]); the switch state lives in
 * `module_state` ([ModuleService]).
 *
 * - [requires]: keys of modules that must be on while this one is on.
 * - [routes]: Ant patterns of the pages and API routes; the [ModuleGuardInterceptor] answers them
 *   with 404 while the module is off (also under `/api/v1/…`).
 * - [navigation]: sidebar entries, built by [NavigationService].
 * - Permissions are not listed here: each [PanelPermission] names its modules, [permissions] reads them.
 * - [core] modules cannot be switched off (users and rights, dashboard, manual).
 * - [script]: the resource the module needs on the game server besides te_bridge/te_staff; such modules are
 *   off on a new installation ([enabledByDefault] = false) and listed in the guide step Modules.
 * - Texts: [labelKey] (`module.<key>`) and, optionally, `module.<key>.description` in the message files.
 */
class PanelModule(
    val key: String,
    val group: ModuleGroup,
    val requires: Set<String> = emptySet(),
    val routes: List<String> = emptyList(),
    val navigation: List<NavItem> = emptyList(),
    val core: Boolean = false,
    val enabledByDefault: Boolean = true,
    val script: String? = null,
) {
    val permissions: List<PanelPermission> get() = ModuleRegistry.permissionsOf(key)

    val labelKey: String get() = "module.$key"
    val descriptionKey: String get() = "$labelKey.description"
    val labelMessage: UiMessage get() = UiMessage(labelKey, fallback = key)

    override fun toString(): String = "PanelModule($key)"
}

/** Columns of the module list on the settings page; the heading is the message [labelKey]. */
enum class ModuleGroup : Translatable {
    CORE,
    DISCORD,
    FIVEM,
    SCRIPTS,
    OPERATIONS,
    ;

    override val labelKey: String get() = "module.group." + name.lowercase()
}

/** What a navigation predicate may look at. [bean] gives access to services, e.g. for file-based rights. */
class NavContext(val user: WebUser, private val context: ApplicationContext) {
    val p: WebUserPermissions get() = user.permissions
    val admin: Boolean get() = user.administrator

    /** Any right by key, column or module right (`WebUserPermissions.has`). */
    fun has(key: String): Boolean = user.permissions.has(key)
    fun <T : Any> bean(type: Class<T>): T = context.getBean(type)
}

/**
 * One link in the sidebar. Items with the same [menu] form a dropdown; a menu with a single visible
 * item is shown as a plain link with the menu's icon. Items without [menu] stand alone and bring
 * their own [icon].
 *
 * [activePath] feeds `data-path` (prefix match in `main.js`, `$` at the end = exact match).
 * The text is the message [labelKey], derived from [href]: `/admin/tool-groups` → `nav.admin.tool-groups`.
 */
class NavItem(
    val href: String,
    val order: Int,
    val menu: NavMenu? = null,
    val icon: String? = null,
    val activePath: String = href,
    val visible: (NavContext) -> Boolean,
) {
    val labelKey: String get() = "nav" + href.replace('/', '.')
}

/** Dropdown menus of the sidebar, with their position among the stand-alone links; text = message [labelKey]. */
enum class NavMenu(val icon: String, val order: Int) : Translatable {
    TEMPLATES("file", 60),
    FIVEM_DATA("fivem", 70),
    FIVEM_CONFIG("sliders", 80),
    ECONOMY("trend", 90),
    ACTIVITY("activity", 110),
    EMBEDS("message", 150),
    ADMINISTRATION("shield", 170),
    CONFIGURATION("gear", 180),
    ;

    override val labelKey: String get() = "nav.menu." + name.lowercase().replace('_', '-')
}
