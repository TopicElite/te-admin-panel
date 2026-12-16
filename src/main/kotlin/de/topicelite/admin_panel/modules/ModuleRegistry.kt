package de.topicelite.admin_panel.modules

import de.topicelite.admin_panel.handbook.HandbookPage
import de.topicelite.admin_panel.settings.SettingKey
import org.springframework.context.annotation.ClassPathScanningCandidateComponentProvider
import org.springframework.core.io.DefaultResourceLoader
import org.springframework.core.type.filter.AssignableTypeFilter

/**
 * All modules of this panel: the core modules of [PanelModules] plus every [ScriptModule] found on the
 * classpath below [PACKAGE]. Everything that lists modules or rights reads them here, never from
 * [PanelModules]/[PanelPermissions] directly; constants like `PanelModules.GRAFANA` stay fine for core modules.
 *
 * Static on purpose: settings, user guide and many tests read the registers without a Spring context.
 * The scan runs once per class loader, at first use.
 */
object ModuleRegistry {
    /** Root package of the script modules; each module has its own sub-package. */
    const val PACKAGE = "de.topicelite.admin_panel.scriptmodules"

    /** Script module registrations, ordered by class name so the order does not depend on the classpath. */
    val scriptModules: List<ScriptModule> = discover()

    val modules: List<PanelModule> = PanelModules.core + scriptModules.flatMap { it.modules }

    /** Rights in the order of the rights pages: core first, then each script module's own. */
    val permissions: List<PanelPermission> = PanelPermissions.core + scriptModules.flatMap { it.permissions }

    val settings: List<SettingKey<*>> = scriptModules.flatMap { it.settings }
    val handbookPages: List<HandbookPage> = scriptModules.flatMap { it.handbookPages }
    val slots: List<PageSlot> = scriptModules.flatMap { it.slots }

    /** Keys of the modules that come from a script module folder. */
    val scriptModuleKeys: Set<String> = scriptModules.flatMap { m -> m.modules.map { it.key } }.toSet()

    private val modulesByKey = modules.associateBy { it.key }
    private val permissionsByKey = permissions.associateBy { it.key }

    init {
        require(modulesByKey.size == modules.size) { "Duplicate module keys: ${modules.groupBy { it.key }.filterValues { it.size > 1 }.keys}" }
        require(permissionsByKey.size == permissions.size) {
            "Duplicate permission keys: ${permissions.groupBy { it.key }.filterValues { it.size > 1 }.keys}"
        }
        modules.forEach { module ->
            module.requires.forEach { require(it in modulesByKey) { "Module ${module.key} requires unknown module $it" } }
        }
        permissions.forEach { permission ->
            permission.modules.forEach { require(it in modulesByKey) { "Permission ${permission.key} names unknown module $it" } }
        }
        scriptModules.flatMap { it.permissions }.forEach {
            require(!it.column) { "Permission ${it.key} of a script module must be made with PanelPermission.forModule" }
        }
        slots.forEach { require(it.module in modulesByKey) { "Page slot ${it.slot} names unknown module ${it.module}" } }
    }

    fun find(key: String): PanelModule? = modulesByKey[key]

    fun findPermission(key: String): PanelPermission? = permissionsByKey[key]

    /** Modules that list [key] in their [PanelModule.requires]. */
    fun dependentsOf(key: String): List<PanelModule> = modules.filter { key in it.requires }

    /** Rights of the module [key] (a right with several modules counts for each of them). */
    fun permissionsOf(key: String): List<PanelPermission> = permissions.filter { key in it.modules }

    val adminOnlyPermissions: List<PanelPermission> get() = permissions.filter { it.adminOnly }

    private fun discover(): List<ScriptModule> {
        val classLoader = ScriptModule::class.java.classLoader
        val scanner = ClassPathScanningCandidateComponentProvider(false).apply {
            resourceLoader = DefaultResourceLoader(classLoader)
            addIncludeFilter(AssignableTypeFilter(ScriptModule::class.java))
        }
        return scanner.findCandidateComponents(PACKAGE).mapNotNull { it.beanClassName }.sorted().map { name ->
            val type = Class.forName(name, true, classLoader)
            (type.kotlin.objectInstance ?: type.getDeclaredConstructor().newInstance()) as ScriptModule
        }
    }
}
