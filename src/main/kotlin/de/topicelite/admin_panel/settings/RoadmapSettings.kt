package de.topicelite.admin_panel.settings

import de.topicelite.admin_panel.modules.PanelModules

/**
 * Roadmap mirror of the Plane tickets and the JSON export for a website (Settings → Integrationen →
 * Roadmap und Website). Section per Plane state comes from the Plane mappings. Public docs: `docs/integrations.md`.
 */
object RoadmapSettings {
    private val MODULE = PanelModules.CHANGELOG.key
    private val CATEGORY = SettingCategory.ROADMAP

    val AREAS = SettingKey(
        key = "roadmap.areas",
        type = SettingType.TextList,
        default = null,
        category = CATEGORY,
        module = MODULE,
    )
    val CANDIDATE_LABELS = SettingKey(
        key = "roadmap.candidate-labels",
        type = SettingType.TextList,
        default = null,
        category = CATEGORY,
        module = MODULE,
    )
    val SENT_EMBED_ID = SettingKey(
        key = "roadmap.sent-embed-id",
        type = SettingType.Number,
        default = 0,
        category = CATEGORY,
        module = MODULE,
        validate = SettingRules.within(0..Int.MAX_VALUE),
    )
    val AUTO_PUBLISH = SettingKey(
        key = "roadmap.auto-publish",
        type = SettingType.Flag,
        default = false,
        category = CATEGORY,
        module = MODULE,
    )
    val POST_INTRO = SettingKey(
        key = "roadmap.post-intro",
        type = SettingType.Text,
        default = "Es sind aktuell folgende Punkte in Planung/in Arbeit (keine Reihenfolge):",
        category = CATEGORY,
        module = MODULE,
        validate = SettingRules.maxLength(300),
    )
    val POST_GREETING = SettingKey(
        key = "roadmap.post-greeting",
        type = SettingType.Text,
        default = null,
        category = CATEGORY,
        module = MODULE,
        validate = SettingRules.maxLength(200),
    )
    val WEBSITE_DATA_DIR = SettingKey(
        key = "website.data-dir",
        type = SettingType.Text,
        default = null,
        category = CATEGORY,
        module = MODULE,
        validate = SettingRules::folder,
    )

    val all: List<SettingKey<*>> = listOf(AREAS, CANDIDATE_LABELS, SENT_EMBED_ID, AUTO_PUBLISH, POST_INTRO, POST_GREETING, WEBSITE_DATA_DIR)
}
