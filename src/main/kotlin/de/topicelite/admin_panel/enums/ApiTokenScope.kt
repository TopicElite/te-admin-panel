package de.topicelite.admin_panel.enums

import de.topicelite.admin_panel.entities.WebUserPermissions
import de.topicelite.admin_panel.gameserver.GameServerKind
import de.topicelite.admin_panel.i18n.Translatable
import de.topicelite.admin_panel.services.txadmin.TxAdminRights

/**
 * What a personal API token (`/api/v1/…`) may do. Each scope is tied to exactly the panel right the same
 * action needs in the browser, and the owner must still hold it **on every request** ([allowedFor]):
 * a token can never do more than its owner.
 *
 * [key] appears in the authorities (`SCOPE_<key>`) and in `SecurityConfig.apiSecurityFilterChain`.
 * [serverAction] = runs something on a server (console, resources, restart); only a marker in the form.
 * **Every** token needs an IP binding (`ApiTokenService.create`/`authenticate`).
 *
 * Deliberately **without** a scope: approval, transfer, checking off, rollback, sending the changelog to
 * Discord, anything on the live server. Hence no scope is currently marked [live].
 * The enum name is stored (`api_token_scope.scope`, VARCHAR(32)), so renaming needs a data migration.
 *
 * Texts: `api-token.scope.<name>` ([labelKey]) and `….description` ([descriptionKey]); the browser right is
 * the key `api-token.right.*` in [requiredRightKey] (several scopes share one).
 */
enum class ApiTokenScope(
    val key: String,
    val group: Group,
    /** Message key of the browser right it mirrors, shown on the profile page and in the guide for AI tools. */
    val requiredRightKey: String,
    val serverAction: Boolean = false,
    /** Acts on the **live server** (red badge in the form and the admin overview). */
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

    /** [permissions] = **effective** rights (`WebUser.effectivePermissions()`), [administrator] = `WebUser.administrator`. */
    fun allowedFor(permissions: WebUserPermissions, administrator: Boolean): Boolean = requires(permissions, administrator)
}
