package de.topicelite.admin_panel.settings

import de.topicelite.admin_panel.i18n.UiMessage
import de.topicelite.admin_panel.modules.PanelModules

/**
 * Plane integration (Settings → Integrationen → Plane). The mappings between Plane and Discord live in
 * their own tables (`services/plane/PlaneMappingService`). Public docs: `docs/integrations.md`.
 */
object PlaneSettings {
    private val MODULE = PanelModules.PLANE.key
    private val CATEGORY = SettingCategory.PLANE

    val BASE_URL = SettingKey(
        key = "plane.base-url",
        type = SettingType.Text,
        default = null,
        category = CATEGORY,
        module = MODULE,
        applies = Applies.RECONNECT,
        validate = SettingRules::httpUrl,
    )
    val PUBLIC_URL = SettingKey(
        key = "plane.public-url",
        type = SettingType.Text,
        default = null,
        category = CATEGORY,
        module = MODULE,
        validate = SettingRules::httpUrl,
    )
    val WORKSPACE = SettingKey(
        key = "plane.workspace-slug",
        type = SettingType.Text,
        default = null,
        category = CATEGORY,
        module = MODULE,
        applies = Applies.RECONNECT,
        validate = { if (SLUG.matches(it)) null else UiMessage("setting.rule.slug") },
    )
    val API_TOKEN = SettingKey(
        key = "plane.api-token",
        type = SettingType.Text,
        default = null,
        category = CATEGORY,
        module = MODULE,
        secret = true,
        applies = Applies.RECONNECT,
    )
    val WEBHOOK_SECRET = SettingKey(
        key = "plane.webhook-secret",
        type = SettingType.Text,
        default = null,
        category = CATEGORY,
        module = MODULE,
        secret = true,
    )
    val BUG_LABEL = SettingKey(
        key = "plane.bug-label",
        type = SettingType.Text,
        default = "🐞 Bug",
        category = CATEGORY,
        module = MODULE,
        validate = SettingRules.maxLength(100),
    )
    val TICKET_LABEL = SettingKey(
        key = "plane.ticket-label",
        type = SettingType.Text,
        default = "🎫 Ticket",
        category = CATEGORY,
        module = MODULE,
        validate = SettingRules.maxLength(100),
    )
    val PROVISIONING = SettingKey(
        key = "plane.provisioning",
        type = SettingType.Flag,
        default = false,
        category = CATEGORY,
        module = MODULE,
        docs = "integrations#plane",
    )
    val PROVISION_URL = SettingKey(
        key = "plane.provision-url",
        type = SettingType.Text,
        default = null,
        category = CATEGORY,
        module = MODULE,
        validate = SettingRules::httpUrl,
    )
    val PROVISION_SECRET = SettingKey(
        key = "plane.provision-secret",
        type = SettingType.Text,
        default = null,
        category = CATEGORY,
        module = MODULE,
        secret = true,
    )

    /** Keys whose change invalidates what the API client has cached (IDs of projects, labels, own account). */
    val CONNECTION_KEYS: Set<String> = setOf(BASE_URL.key, WORKSPACE.key, API_TOKEN.key)

    val all: List<SettingKey<*>> = listOf(
        BASE_URL, PUBLIC_URL, WORKSPACE, API_TOKEN, WEBHOOK_SECRET, BUG_LABEL, TICKET_LABEL, PROVISIONING, PROVISION_URL, PROVISION_SECRET,
    )

    private val SLUG = Regex("[a-z0-9][a-z0-9_-]{0,47}")
}
