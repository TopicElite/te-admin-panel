package de.topicelite.admin_panel.settings

import de.topicelite.admin_panel.modules.PanelModules

/**
 * Limits and retention (tab "Operations"). The inventory and fleet limits mirror values of game resources
 * that the panel cannot read while it writes offline into the game database. Public docs: `docs/configuration.md`.
 */
object OperationsSettings {
    private val CATEGORY = SettingCategory.OPERATIONS

    val DEPLOY_BACKUP_RETENTION_DAYS = SettingKey(
        key = "deploy.backup-retention-days",
        type = SettingType.Number,
        default = 7,
        category = CATEGORY,
        module = PanelModules.DEPLOY.key,
        validate = SettingRules.within(1..365),
    )
    val INVENTORY_SLOTS = SettingKey(
        key = "fivem.inventory.slots",
        type = SettingType.Number,
        default = 50,
        category = CATEGORY,
        module = PanelModules.CHARACTERS.key,
        validate = SettingRules.within(1..500),
    )
    val INVENTORY_MAX_WEIGHT = SettingKey(
        key = "fivem.inventory.max-weight",
        type = SettingType.Number,
        default = 80_000,
        category = CATEGORY,
        module = PanelModules.CHARACTERS.key,
        validate = SettingRules.within(1..10_000_000),
    )
    /** Days the team actions from the game are kept (`team_action`, deleted every night by `TeamActionService`). */
    val TEAM_ACTION_RETENTION_DAYS = SettingKey(
        key = "ic-menu.team-action-retention-days",
        type = SettingType.Number,
        default = 180,
        category = CATEGORY,
        module = PanelModules.IC_MENU.key,
        validate = SettingRules.within(1..3650),
    )
    val all: List<SettingKey<*>> = listOf(
        DEPLOY_BACKUP_RETENTION_DAYS, INVENTORY_SLOTS, INVENTORY_MAX_WEIGHT, TEAM_ACTION_RETENTION_DAYS,
    )
}
