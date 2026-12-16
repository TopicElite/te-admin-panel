package de.topicelite.admin_panel.modules

import de.topicelite.admin_panel.handbook.HandbookPage
import de.topicelite.admin_panel.settings.SettingKey

/**
 * The registration of a script module: a module that needs a resource of its own on the game server and lives
 * in its own folder `script-modules/<module>/` (package `de.topicelite.admin_panel.scriptmodules.<module>`).
 * The core never names such a module; [ModuleRegistry] finds every implementation on the classpath, so a
 * missing folder (the public export ships only some of them) simply means a missing module.
 *
 * Implement it as a Kotlin `object` (or a class with a no-argument constructor) inside the module's package.
 * It is a plain declaration, not a Spring bean: the registers that read it ([ModuleRegistry], settings,
 * user guide) are static and also used by tests without a Spring context.
 *
 * - [modules]: usually one; `garages` brings `garages` and `fleet`.
 * - [permissions]: rights of the module, made with [PanelPermission.forModule]. They are stored in
 *   `module_permission`, not as columns, and read with `WebUserPermissions.has(key)`.
 * - [settings]: setting keys of the module (they appear in [de.topicelite.admin_panel.settings.SettingsRegistry]).
 * - [handbookPages]: pages of the user guide from the folder's `docs/handbook/`.
 * - [slots]: contributions to core pages ([PageSlot]).
 *
 * Docs: `docs/modules.md#script-modules`.
 */
interface ScriptModule {
    val modules: List<PanelModule>
    val permissions: List<PanelPermission> get() = emptyList()
    val settings: List<SettingKey<*>> get() = emptyList()
    val handbookPages: List<HandbookPage> get() = emptyList()
    val slots: List<PageSlot> get() = emptyList()
}
