package de.topicelite.admin_panel.onboarding.steps

import de.topicelite.admin_panel.i18n.UiMessage
import de.topicelite.admin_panel.onboarding.GuideSettingsForms
import de.topicelite.admin_panel.onboarding.SetupGuideStep
import de.topicelite.admin_panel.onboarding.StepStatus
import de.topicelite.admin_panel.settings.BrandingSettings
import de.topicelite.admin_panel.settings.LanguageSettings
import de.topicelite.admin_panel.settings.TimeZoneSettings
import de.topicelite.admin_panel.settings.SettingCategory
import de.topicelite.admin_panel.settings.SettingsRegistry
import de.topicelite.admin_panel.settings.SettingType
import de.topicelite.admin_panel.settings.SettingsService
import org.springframework.stereotype.Component
import org.springframework.ui.Model

/**
 * System language ([LanguageSettings], first field, also picked in `/setup`), system time zone ([TimeZoneSettings], also
 * picked in `/setup`), name, colours and logo ([BrandingSettings]). The step shows the names; colours, links and the
 * uploaded images stay on the tab "Appearance" itself, the step links to it. Any changed
 * setting of the tab is named, an uploaded image as well; the step is done only once the time zone is chosen (stored,
 * also as "UTC", from the form, `/setup` or `PANEL_SETTING_GENERAL_TIME_ZONE`).
 */
@Component
class AppearanceStep(
    private val settings: SettingsService,
    private val forms: GuideSettingsForms,
) : SetupGuideStep {
    override val key = "appearance"
    override val order = 10
    override val docsLink = GuideDocs.link(key)
    override val fragment = "settings/guide-steps :: appearance"
    override val settledBySetup = true

    override fun status(): StepStatus {
        val changed = SettingsRegistry.inCategory(CATEGORY).filter(settings::isSet)
        if (changed.isEmpty()) return StepStatus.open(UiMessage("guide.step.appearance.status.default"))
        val (images, fields) = changed.partition { it.type == SettingType.StoredFile }
        val parts = fields.map { it.labelMessage } +
            listOfNotNull(images.size.takeIf { it > 0 }?.let { UiMessage("guide.step.appearance.status.images", it) })
        val set = UiMessage("guide.step.appearance.status.set", parts)
        if (settings.isSet(TimeZoneSettings.TIME_ZONE)) return StepStatus.done(set)
        // Open until the time zone is chosen: left at the default UTC the panel shows every time in UTC, which is
        // easy to miss. A stored "UTC" counts as chosen (TimeZoneSettings.TIME_ZONE has explicitChoice).
        return StepStatus.open(StepStatus.join(listOf(set, UiMessage("guide.step.appearance.status.zone-default"))))
    }

    override fun addTo(model: Model) {
        model.addAttribute("settingsForm", forms.of(CATEGORY, FIELDS))
    }

    private companion object {
        val CATEGORY: SettingCategory = BrandingSettings.PANEL_NAME.category
        val FIELDS = listOf(LanguageSettings.DEFAULT_LANGUAGE, TimeZoneSettings.TIME_ZONE, BrandingSettings.PANEL_NAME, BrandingSettings.SHORT_NAME, BrandingSettings.COMMUNITY_NAME).map { it.key }
    }
}
