package de.topicelite.admin_panel.enums

import de.topicelite.admin_panel.entities.WebUserPermissions
import de.topicelite.admin_panel.gameserver.GameServerKind
import de.topicelite.admin_panel.i18n.Translatable
import de.topicelite.admin_panel.services.txadmin.TxAdminRights

/**
 * Was ein persönlicher API-Token (`/api/v1/…`) darf. Jeder Scope hängt an genau dem Panel-Recht, das man
 * für dieselbe Aktion im Browser bräuchte, und der Besitzer muss es **bei jeder Anfrage** noch haben
 * ([allowedFor]) — ein Token kann nie mehr als sein Besitzer.
 *
 * [key] steht in den Authorities (`SCOPE_<key>`) und in `SecurityConfig.apiSecurityFilterChain`.
 * [serverAction] = führt etwas auf einem Server aus (Konsole, Resources, Neustart) — nur noch Kennzeichnung im
 * Formular. Eine IP-Bindung braucht seit 16.11.2026 **jeder** Token (`ApiTokenService.create`/`authenticate`).
 *
 * Bewusst **ohne** Scope (Entscheidung des Users, 16.11.2026): Freigabe, Transfer, Abhaken, Rollback,
 * Changelog nach Discord senden, alles auf dem Live-Server. Derzeit ist deshalb kein Scope mit [live] markiert.
 * Gespeichert wird der Enum-Name (`api_token_scope.scope`, VARCHAR(32)), umbenennen also nur mit Datenmigration.
 *
 * Texte: `api-token.scope.<name>` (Name, [labelKey]) und `….description` ([descriptionKey]); das Recht im Browser
 * steht als Schlüssel `api-token.right.*` in [requiredRightKey] (mehrere Scopes teilen sich eins).
 */
enum class ApiTokenScope(
    val key: String,
    val group: Group,
    /** Message key of the browser right it mirrors, shown on the profile page and in the guide for AI tools. */
    val requiredRightKey: String,
    val serverAction: Boolean = false,
    /** Wirkt auf dem **Live-Server** (rotes Schild im Formular und in der Admin-Übersicht). */
    val live: Boolean = false,
    /** Module the scope belongs to; `null` = the module of its [group]. Off = scope not selectable. */
    private val module: String? = null,
    private val requires: (WebUserPermissions, Boolean) -> Boolean,
) : Translatable {
    DEPLOY_CREATE(
        "deploy:create", Group.DEPLOY, "api-token.right.create-deploy-requests",
        requires = { p, _ -> p.canCreateDeployRequest },
    ),
    DEPLOY_READ(
        "deploy:read", Group.DEPLOY, "api-token.right.create-deploy-requests",
        requires = { p, _ -> p.canCreateDeployRequest },
    ),
    DEPLOY_EDIT(
        "deploy:edit", Group.DEPLOY, "api-token.right.create-deploy-requests",
        requires = { p, _ -> p.canCreateDeployRequest },
    ),
    DEPLOY_BROWSE(
        "deploy:browse", Group.DEPLOY, "api-token.right.create-deploy-requests",
        requires = { p, _ -> p.canCreateDeployRequest },
    ),
    CHANGELOG_ENTRIES(
        "changelog:entries", Group.CHANGELOG, "api-token.right.manage-deploy-requests",
        requires = { p, _ -> p.canManageDeployRequests },
    ),
    PANEL_CHANGELOG(
        "panel-changelog:write", Group.CHANGELOG, "api-token.right.administrator",
        module = "api-tokens",
        requires = { _, admin -> admin },
    ),
    TXADMIN_TEST_READ(
        "txadmin-test:read", Group.TXADMIN_TEST, "api-token.right.txadmin-test-any",
        requires = { p, _ ->
            TxAdminRights.of(p, GameServerKind.TEST).any
        },
    ),
    TXADMIN_TEST_RESOURCES(
        "txadmin-test:resources", Group.TXADMIN_TEST, "api-token.right.txadmin-test-resources",
        serverAction = true,
        requires = { p, _ -> p.canManageTxAdminResourcesTest },
    ),
    TXADMIN_TEST_CONSOLE(
        "txadmin-test:console", Group.TXADMIN_TEST, "api-token.right.txadmin-test-console",
        serverAction = true,
        requires = { p, _ -> p.canUseTxAdminConsoleTest },
    ),
    TXADMIN_TEST_CONTROL(
        "txadmin-test:control", Group.TXADMIN_TEST, "api-token.right.txadmin-test-control",
        serverAction = true,
        requires = { p, _ -> p.canControlTxAdminTest },
    ),
    ITEMS_READ(
        "items:read", Group.INVENTORY, "api-token.right.manage-items",
        requires = { p, _ -> p.canManageItems },
    ),
    ITEMS_WRITE(
        "items:write", Group.INVENTORY, "api-token.right.manage-items",
        requires = { p, _ -> p.canManageItems },
    ),
    SHOPS_READ(
        "shops:read", Group.INVENTORY, "api-token.right.manage-shops",
        requires = { p, _ -> p.canManageShops },
    ),
    SHOPS_WRITE(
        "shops:write", Group.INVENTORY, "api-token.right.manage-shops",
        requires = { p, _ -> p.canManageShops },
    ),
    CRAFTING_READ(
        "crafting:read", Group.INVENTORY, "api-token.right.manage-crafting",
        requires = { p, _ -> p.canManageCrafting },
    ),
    CRAFTING_WRITE(
        "crafting:write", Group.INVENTORY, "api-token.right.manage-crafting",
        requires = { p, _ -> p.canManageCrafting },
    ),
    INVENTORY_GENERATE_DEV(
        "inventory:generate-dev", Group.INVENTORY, "api-token.right.manage-inventory",
        serverAction = true,
        requires = { p, _ -> p.canManageItems || p.canManageShops || p.canManageCrafting },
    ),
    INVENTORY_PUBLISH(
        "inventory:publish", Group.INVENTORY, "api-token.right.manage-inventory-per-area",
        requires = { p, _ -> p.canManageItems || p.canManageShops || p.canManageCrafting },
    );

    /** [module] = key in `PanelModules`; the scope disappears from the selection while it is off. Text: `api-token.scope-group.<name>`. */
    enum class Group(val module: String) : Translatable {
        DEPLOY("deploy"),
        CHANGELOG("changelog"),
        INVENTORY("inventory"),
        TXADMIN_TEST("txadmin"),
        ;

        override val labelKey: String get() = "api-token.scope-group." + name.lowercase().replace('_', '-')
    }

    override val labelKey: String get() = "api-token.scope." + name.lowercase().replace('_', '-')
    val descriptionKey: String get() = "$labelKey.description"

    /** Module that must be on for this scope (`ModuleService.isScopeAvailable`). */
    val moduleKey: String get() = module ?: group.module

    val authority: String get() = "SCOPE_$key"

    /** [permissions] = **effektive** Rechte (`WebUser.effectivePermissions()`), [administrator] = `WebUser.administrator`. */
    fun allowedFor(permissions: WebUserPermissions, administrator: Boolean): Boolean = requires(permissions, administrator)
}
