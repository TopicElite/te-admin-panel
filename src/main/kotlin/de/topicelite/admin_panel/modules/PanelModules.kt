package de.topicelite.admin_panel.modules

import de.topicelite.admin_panel.configchannel.ConfigBlocks
import de.topicelite.admin_panel.configchannel.GenericConfigBlock
import de.topicelite.admin_panel.services.txadmin.TxAdminConfigService
import de.topicelite.admin_panel.services.txadmin.TxAdminRights
import de.topicelite.admin_panel.twitch.services.StreamerExtensions

/**
 * Register of the core modules. Script modules register themselves ([ScriptModule]); the
 * whole list is [ModuleRegistry.modules]. Routes are Ant patterns; navigation items carry
 * their visibility rule.
 *
 * Background jobs, JDA listeners and slash commands name their module with [BelongsToModule]. Bridge
 * routes of the game server (`/api/fivem/…`, `/api/internal/…`) belong to the module whose data they
 * carry; the [ModuleGuardInterceptor] answers them with 204 while it is off. `ModuleOwnershipTest` checks
 * that every controller route, job and listener has a module.
 */
object PanelModules {

    // ── Core ────────────────────────────────────────────────────────────────────────────────
    val PANEL = PanelModule(
        key = "panel", group = ModuleGroup.CORE, core = true,
        routes = listOf(
            "/", "/login/**", "/no-access", "/error", "/setup/**", "/settings/**", "/profile/**", "/changelog/**",
            "/branding/**", "/favicon.ico", "/item-images/**",
            // Server picker of the game data pages (GameDataServers): only a pick in the session, the pages keep their modules
            "/fivem/data-server",
            "/api/fivem/server/**", "/api/fivem/player/join", "/api/fivem/player/drop", "/api/fivem/player/list", "/api/fivem/player/connect/**",
            // Config channel of te_bridge: the blocks come from script modules and hide with them
            "/fivem/config/**",
        ),
        navigation = listOf(
            NavItem("/fivem/config", order = 90, menu = NavMenu.FIVEM_CONFIG) {
                // Generic blocks live in the game databases; reading them for every menu would cost a query per page
                it.bean(ConfigBlocks::class.java).visibleTo(it.user).isNotEmpty() || GenericConfigBlock.mayEditAny(it.user)
            },
        ),
    )
    val USERS = PanelModule(
        key = "users", group = ModuleGroup.CORE, core = true,
        routes = listOf("/users/**", "/user/**", "/webusers/**", "/webuser/**", "/admin/tool-groups/**", "/api/users/**", "/api/search/**"),
        navigation = listOf(
            NavItem("/users", order = 20, icon = "users", activePath = "/user") { it.p.canViewUser },
            NavItem("/webusers", order = 50, icon = "team", activePath = "/webuser") { it.p.canViewWebUser },
            NavItem("/admin/tool-groups", order = 10, menu = NavMenu.ADMINISTRATION) { it.p.canChangePermission },
        ),
    )
    val DASHBOARD = PanelModule(
        key = "dashboard", group = ModuleGroup.CORE, core = true,
        routes = listOf("/dashboard/**", "/api/dashboard/**"),
        navigation = listOf(NavItem("/dashboard", order = 10, icon = "dashboard") { true }),
    )
    val DOCS = PanelModule(
        key = "docs", group = ModuleGroup.CORE, core = true,
        routes = listOf("/docs/**"),
    )
    val SANCTIONS = PanelModule(
        key = "sanctions", group = ModuleGroup.CORE,
        routes = listOf(
            "/templates/sanctions/**", "/api/sanctions/**", "/activity/user/**", "/user/*/warn/**", "/user/*/tempban/**", "/user/*/ban/**",
            "/api/fivem/txAdmin/**", "/api/fivem/anticheat/banEvent", "/api/internal/admin/ban", "/api/internal/admin/warn",
        ),
        navigation = listOf(
            NavItem("/templates/sanctions", order = 10, menu = NavMenu.TEMPLATES) { it.p.canCreateAndEditTemplates },
            NavItem("/activity/user", order = 20, menu = NavMenu.ACTIVITY) { it.p.canViewUserSanctionsActivity },
        ),
    )
    val NOTES = PanelModule(
        key = "notes", group = ModuleGroup.CORE,
        routes = listOf("/user/*/note/**", "/user/*/observation/**"),
    )
    val QUICK_LINKS = PanelModule(
        key = "quicklinks", group = ModuleGroup.CORE,
        routes = listOf("/admin/quicklinks/**"),
        navigation = listOf(
            NavItem("/admin/quicklinks", order = 30, menu = NavMenu.ADMINISTRATION) { it.p.canManageQuickLinks || it.admin },
        ),
    )
    val API_TOKENS = PanelModule(
        key = "api-tokens", group = ModuleGroup.CORE,
        routes = listOf("/admin/api-tokens/**", "/profile/api-tokens/**", "/api/v1/**"),
        navigation = listOf(
            NavItem("/admin/api-tokens", order = 40, menu = NavMenu.ADMINISTRATION) { it.admin },
        ),
    )

    // ── Discord ─────────────────────────────────────────────────────────────────────────────
    val TICKETS = PanelModule(
        key = "tickets", group = ModuleGroup.DISCORD,
        routes = listOf("/activity/tickets/**", "/tickets/**", "/admin/ticket-config/**"),
        navigation = listOf(
            NavItem("/activity/tickets", order = 50, menu = NavMenu.ACTIVITY) { it.admin || it.p.canViewTicketTranscripts },
            NavItem("/admin/ticket-config", order = 100, menu = NavMenu.ADMINISTRATION) { it.admin || it.p.canManageTicketConfig },
        ),
    )
    val TICKET_FORM = PanelModule(
        key = "ticket-form", group = ModuleGroup.DISCORD, requires = setOf("tickets"),
        routes = listOf("/admin/ticket-config/fields/**"),
    )
    val SUPPORT_RATINGS = PanelModule(
        key = "support-ratings", group = ModuleGroup.DISCORD,
        routes = listOf("/activity/ratings/**"),
        navigation = listOf(
            NavItem("/activity/ratings", order = 40, menu = NavMenu.ACTIVITY) { it.p.canViewSupportRatings },
        ),
    )
    val VOICE_SUPPORT = PanelModule(key = "voice-support", group = ModuleGroup.DISCORD)
    val DISCORD_SANCTIONS = PanelModule(
        key = "discord-sanctions", group = ModuleGroup.DISCORD,
        routes = listOf("/user/*/discord/**"),
    )
    val DISCORD_COMMUNITY = PanelModule(
        key = "discord-community", group = ModuleGroup.DISCORD,
        routes = listOf("/admin/discord/community/**"),
        navigation = listOf(
            NavItem("/admin/discord/community/welcome", order = 110, menu = NavMenu.ADMINISTRATION,
                activePath = "/admin/discord/community") { it.admin || it.p.canManageDiscordCommunity },
        ),
    )
    val DISCORD_LOGS = PanelModule(
        key = "discord-logs", group = ModuleGroup.DISCORD,
        routes = listOf("/admin/discord/logs/**"),
        navigation = listOf(
            NavItem("/admin/discord/logs", order = 120, menu = NavMenu.ADMINISTRATION) { it.admin || it.p.canManageDiscordLogs },
        ),
    )
    val EMBED_BUILDER = PanelModule(
        key = "embed-builder", group = ModuleGroup.DISCORD,
        routes = listOf("/embed/**", "/templates/embed/**", "/admin/embed/**"),
        navigation = listOf(
            NavItem("/templates/embed", order = 30, menu = NavMenu.TEMPLATES) { it.admin || it.p.canManageEmbedTemplates },
            NavItem("/embed", order = 10, menu = NavMenu.EMBEDS, activePath = "/embed$") { canUseEmbedBuilder(it) },
            NavItem("/embed/sent", order = 20, menu = NavMenu.EMBEDS) { canUseEmbedBuilder(it) || it.p.canManageDeployRequests },
            NavItem("/admin/embed", order = 30, menu = NavMenu.EMBEDS) { it.admin || it.p.canManageEmbedPermissions },
        ),
    )
    val CHANGELOG = PanelModule(
        key = "changelog", group = ModuleGroup.DISCORD,
        routes = listOf("/roadmap/**", "/api/v1/changelog-entries/**"),
        navigation = listOf(
            NavItem("/roadmap", order = 130, icon = "map") { it.p.canCreateDeployRequest || it.p.canManageDeployRequests },
        ),
    )

    // ── FiveM game data ────────────────────────────────────────────────────────────────────
    val CHARACTERS = PanelModule(
        key = "characters", group = ModuleGroup.FIVEM,
        routes = listOf(
            "/fivem/characters/**", "/fivem/character/**", "/fivem/api/**", "/activity/fivem/**", "/user/*/fivem/**", "/user/*/fivem-chars/**",
            "/api/anticheat/**", "/api/fivem/character/**", "/api/fivem/anticheat/media",
        ),
        navigation = listOf(
            NavItem("/fivem/characters", order = 10, menu = NavMenu.FIVEM_DATA, activePath = "/fivem/charact") { it.p.canViewFiveMCharacterDetails },
            NavItem("/activity/fivem/player", order = 10, menu = NavMenu.ACTIVITY, activePath = "/activity/fivem") { it.p.canViewFiveMPlayerActivity },
        ),
    )
    val VEHICLES = PanelModule(
        key = "vehicles", group = ModuleGroup.FIVEM, requires = setOf("characters"),
        routes = listOf("/fivem/vehicles/**", "/fivem/vehicle/**"),
        navigation = listOf(
            NavItem("/fivem/vehicles", order = 20, menu = NavMenu.FIVEM_DATA, activePath = "/fivem/vehicle") { it.p.canViewFiveMCharacterDetails },
        ),
    )
    val STASHES = PanelModule(
        key = "stashes", group = ModuleGroup.FIVEM,
        routes = listOf("/fivem/stash/**"),
        navigation = listOf(NavItem("/fivem/stash", order = 30, menu = NavMenu.FIVEM_DATA) { it.p.canViewFiveMStashes }),
    )
    val PHONE_NUMBERS = PanelModule(key = "phone-numbers", group = ModuleGroup.FIVEM, requires = setOf("characters"))
    val LIVEMAP = PanelModule(
        key = "livemap", group = ModuleGroup.FIVEM,
        routes = listOf("/livemap/**", "/api/livemap/**", "/api/fivem/player/positions"),
        navigation = listOf(NavItem("/livemap", order = 140, icon = "map") { it.p.canViewLiveMap }),
    )
    val INGAME_REPORTS = PanelModule(
        key = "ingame-reports", group = ModuleGroup.FIVEM, requires = setOf("tickets"),
        routes = listOf("/activity/reports/**", "/api/fivem/report/**"),
        navigation = listOf(
            NavItem("/activity/reports", order = 60, menu = NavMenu.ACTIVITY) { it.p.canViewIngameReports || it.p.canBlockReports },
        ),
    )
    val MULTIJOB = PanelModule(key = "multijob", group = ModuleGroup.FIVEM, requires = setOf("characters"), enabledByDefault = false, script = "te_bridge: multijob")
    val FACTIONS = PanelModule(
        key = "factions", group = ModuleGroup.FIVEM,
        routes = listOf("/factions/**"),
        navigation = listOf(
            NavItem("/factions", order = 40, icon = "users") { it.p.canViewFactions || it.p.canManageFactions || it.admin },
        ),
    )
    val IC_MENU = PanelModule(
        key = "ic-menu", group = ModuleGroup.FIVEM,
        routes = listOf(
            "/admin/ic-groups/**", "/admin/fivem-groups/**", "/admin/fivem-rights/**", "/templates/ace-permissions/**", "/webuser/*/char-ic/**",
            "/api/internal/admin/ic-group/**", "/api/internal/admin/user-config/**", "/api/internal/admin/char-config",
            "/api/internal/admin/group-aces", "/api/internal/admin/group-sync", "/api/internal/admin/resolve-group",
            "/api/internal/admin/rank/**", "/api/internal/admin/players-info", "/api/internal/admin/log", "/api/internal/admin/team-action",
        ),
        navigation = listOf(
            NavItem("/templates/ace-permissions", order = 20, menu = NavMenu.TEMPLATES) { it.p.canManageFivemRights },
            NavItem("/admin/ic-groups", order = 70, menu = NavMenu.ADMINISTRATION) { it.p.canManageICMenuRights },
            NavItem("/admin/fivem-groups", order = 80, menu = NavMenu.ADMINISTRATION) { it.p.canManageFivemRights },
            NavItem("/admin/fivem-rights", order = 90, menu = NavMenu.ADMINISTRATION) { it.p.canManageFivemRights },
        ),
    )
    val QUEUE = PanelModule(
        key = "queue", group = ModuleGroup.FIVEM,
        routes = listOf("/admin/queue-rankings/**"),
        navigation = listOf(NavItem("/admin/queue-rankings", order = 20, menu = NavMenu.ADMINISTRATION) { it.admin }),
    )

    // ── Script modules ──────────────────────────────────────────────────────────────────────
    val PHONE_APPS = PanelModule(
        key = "phone-apps", group = ModuleGroup.SCRIPTS, requires = setOf("characters"), enabledByDefault = false, script = "lb-phone",
        routes = listOf("/fivem/character/*/phone/**"),
    )
    val INVENTORY = PanelModule(
        key = "inventory", group = ModuleGroup.SCRIPTS,
        routes = listOf(
            "/fivem/items/**", "/fivem/shops/**", "/fivem/sellshops/**", "/fivem/crafting/**", "/fivem/regenerate/**", "/fivem/devserver/**",
            "/api/v1/items/**", "/api/v1/shops/**", "/api/v1/sellshops/**", "/api/v1/crafting/**", "/api/v1/inventory/**",
        ),
        navigation = listOf(
            NavItem("/fivem/items", order = 10, menu = NavMenu.FIVEM_CONFIG) { it.p.canManageItems },
            NavItem("/fivem/shops", order = 20, menu = NavMenu.FIVEM_CONFIG) { it.p.canManageShops },
            NavItem("/fivem/sellshops", order = 30, menu = NavMenu.FIVEM_CONFIG) { it.p.canManageShops },
            NavItem("/fivem/crafting", order = 40, menu = NavMenu.FIVEM_CONFIG) { it.p.canManageCrafting },
        ),
    )

    // ── Operations and integrations ────────────────────────────────────────────────────────
    val DEPLOY = PanelModule(
        key = "deploy", group = ModuleGroup.OPERATIONS,
        routes = listOf("/deploy/**", "/api/deploy/**", "/api/v1/deploy-requests/**", "/api/v1/dev-files/**"),
        navigation = listOf(
            NavItem("/deploy", order = 120, icon = "upload") { it.p.canCreateDeployRequest || it.p.canManageDeployRequests },
        ),
    )
    val TXADMIN = PanelModule(
        key = "txadmin", group = ModuleGroup.OPERATIONS,
        routes = listOf("/fivem/txadmin/**", "/api/v1/txadmin/**"),
        navigation = listOf(NavItem("/fivem/txadmin", order = 100, icon = "server") { txAdminVisible(it) }),
    )
    val TXADMIN_CONFIGS = PanelModule(
        key = "txadmin-configs", group = ModuleGroup.OPERATIONS, requires = setOf("txadmin"),
        routes = listOf("/fivem/txadmin/configs/**"),
    )
    val RESOURCE_UPDATES = PanelModule(
        key = "resource-updates", group = ModuleGroup.OPERATIONS,
        routes = listOf("/fivem/updates/**"),
        navigation = listOf(
            NavItem("/fivem/updates", order = 105, icon = "refresh") { it.admin || it.p.canUpdateResourcesTest || it.p.canUpdateResourcesLive },
        ),
    )
    val GRAFANA = PanelModule(
        key = "grafana", group = ModuleGroup.OPERATIONS, enabledByDefault = false,
        routes = listOf("/admin/grafana-groups/**", "/webuser/*/grafana/**"),
        navigation = listOf(
            NavItem("/admin/grafana-groups", order = 50, menu = NavMenu.ADMINISTRATION) { it.admin || it.p.canManageGrafana },
        ),
    )
    val TWITCH = PanelModule(
        key = "twitch", group = ModuleGroup.OPERATIONS, enabledByDefault = false,
        routes = listOf("/twitch/**"),
        navigation = listOf(
            NavItem("/twitch", order = 160, icon = "twitch") {
                it.p.canManageTwitchConfig || it.p.canManageTwitchStreamers || it.admin ||
                    it.bean(StreamerExtensions::class.java).active().any { e -> e.grantsView(it.user) }
            },
        ),
    )
    val PLANE = PanelModule(
        key = "plane", group = ModuleGroup.OPERATIONS, enabledByDefault = false,
        routes = listOf("/api/plane/**"),
    )
    val CHEATERSTATS = PanelModule(
        key = "cheaterstats", group = ModuleGroup.OPERATIONS, requires = setOf("security"), enabledByDefault = false,
        routes = listOf("/activity/cheaterstats/**", "/admin/config/cheaterstats/**", "/user/*/cs/**"),
        navigation = listOf(
            NavItem("/activity/cheaterstats", order = 70, menu = NavMenu.ACTIVITY) { it.p.canViewSecurityWhitelist },
            NavItem("/admin/config/cheaterstats", order = 20, menu = NavMenu.CONFIGURATION) { it.p.canViewSecurityConfig || it.p.canEditSecurityConfig },
        ),
    )
    val SECURITY = PanelModule(
        key = "security", group = ModuleGroup.OPERATIONS,
        routes = listOf("/admin/security/**", "/admin/config/security/**", "/user/*/security-whitelist/**", "/api/fivem/security/**"),
        navigation = listOf(
            NavItem("/admin/security/whitelist", order = 60, menu = NavMenu.ADMINISTRATION, activePath = "/admin/security") { it.p.canViewSecurityWhitelist },
            NavItem("/admin/config/security", order = 10, menu = NavMenu.CONFIGURATION) { it.p.canViewSecurityConfig || it.p.canEditSecurityConfig },
        ),
    )
    val MASS_UNBAN = PanelModule(
        key = "mass-unban", group = ModuleGroup.OPERATIONS, requires = setOf("sanctions"),
        routes = listOf("/bans/mass-unban/**"),
        navigation = listOf(
            NavItem("/bans/mass-unban", order = 30, icon = "lock") { it.p.canMassRevokeBan && it.p.canRevokeBan },
        ),
    )
    val IMPORT = PanelModule(
        key = "import", group = ModuleGroup.OPERATIONS, requires = setOf("sanctions"),
        routes = listOf("/import/**"),
        navigation = listOf(
            NavItem("/import", order = 130, menu = NavMenu.ADMINISTRATION) { it.p.canImportData },
        ),
    )
    val MAINTENANCE = PanelModule(
        key = "maintenance", group = ModuleGroup.OPERATIONS, requires = setOf("txadmin"),
        routes = listOf("/admin/maintenance/**", "/api/fivem/maintenance/**", "/api/internal/admin/maintenance"),
    )
    val SUPPORT_ACTIVITY = PanelModule(
        key = "support-activity", group = ModuleGroup.OPERATIONS,
        routes = listOf("/activity/support/**", "/webuser/*/support/**", "/api/fivem/staff/**"),
        navigation = listOf(
            NavItem("/activity/support", order = 30, menu = NavMenu.ACTIVITY) { it.admin || it.p.canViewSupportActivity },
        ),
    )
    val IMMIGRATION = PanelModule(
        key = "immigration", group = ModuleGroup.OPERATIONS, enabledByDefault = false, script = "te_bridge: immigration",
        routes = listOf("/immigration/**", "/api/fivem/immigration/**"),
        navigation = listOf(NavItem("/immigration", order = 80, menu = NavMenu.ACTIVITY) { it.p.canWhitelist }),
    )

    /** Core modules; together with the script modules in [ModuleRegistry.modules]. */
    val core: List<PanelModule> = listOf(
        PANEL, USERS, DASHBOARD, DOCS, SANCTIONS, NOTES, QUICK_LINKS, API_TOKENS,
        TICKETS, TICKET_FORM, SUPPORT_RATINGS, VOICE_SUPPORT, DISCORD_SANCTIONS, DISCORD_COMMUNITY, DISCORD_LOGS, EMBED_BUILDER, CHANGELOG,
        CHARACTERS, VEHICLES, STASHES, PHONE_NUMBERS, LIVEMAP, INGAME_REPORTS, MULTIJOB, FACTIONS, IC_MENU, QUEUE,
        PHONE_APPS, INVENTORY,
        DEPLOY, TXADMIN, TXADMIN_CONFIGS, RESOURCE_UPDATES, GRAFANA, TWITCH, PLANE, CHEATERSTATS, SECURITY, MASS_UNBAN, IMPORT, MAINTENANCE, SUPPORT_ACTIVITY, IMMIGRATION,
    )

    private fun canUseEmbedBuilder(ctx: NavContext): Boolean =
        ctx.p.canUseEmbedBuilder || ctx.p.canManageEmbedPermissions || ctx.admin

    private fun txAdminVisible(ctx: NavContext): Boolean {
        val p = ctx.p
        return p.canManageMaintenance || TxAdminRights.anyKind(p) || ctx.bean(TxAdminConfigService::class.java).navVisible(ctx.user)
    }
}
