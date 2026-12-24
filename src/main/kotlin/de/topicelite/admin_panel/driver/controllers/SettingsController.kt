package de.topicelite.admin_panel.driver.controllers

import de.topicelite.admin_panel.modules.ModuleRegistry
import de.topicelite.admin_panel.i18n.PanelLanguage
import de.topicelite.admin_panel.i18n.UiMessage
import de.topicelite.admin_panel.i18n.PanelMessages
import de.topicelite.admin_panel.services.fivem.WhitelistGate
import org.springframework.util.MultiValueMap
import de.topicelite.admin_panel.branding.BrandingImage
import de.topicelite.admin_panel.branding.BrandingImageService
import de.topicelite.admin_panel.discord.gateway.ChannelBindingEvent
import de.topicelite.admin_panel.discord.gateway.RoleBindingPurpose
import de.topicelite.admin_panel.discord.gateway.BindingPart
import de.topicelite.admin_panel.discord.gateway.DiscordBindingForm
import de.topicelite.admin_panel.discord.gateway.DiscordGateway
import de.topicelite.admin_panel.discord.templates.TemplateKinds
import de.topicelite.admin_panel.entities.WebUser
import de.topicelite.admin_panel.inventory.images.ItemImages
import de.topicelite.admin_panel.modules.ModuleService
import de.topicelite.admin_panel.modules.ModuleOverview
import de.topicelite.admin_panel.modules.PanelModules
import de.topicelite.admin_panel.services.login.DiscordOAuth2Service
import de.topicelite.admin_panel.services.login.PanelOwners
import de.topicelite.admin_panel.services.update.UpdateCheckService
import de.topicelite.admin_panel.settings.AuditKind
import de.topicelite.admin_panel.services.settings.AuditLogLabels
import de.topicelite.admin_panel.services.settings.AuditNames
import de.topicelite.admin_panel.settings.PanelAuditEntry
import de.topicelite.admin_panel.settings.Applies
import de.topicelite.admin_panel.settings.BrandingSettings
import de.topicelite.admin_panel.settings.SettingCategory
import de.topicelite.admin_panel.settings.SettingKey
import de.topicelite.admin_panel.settings.SettingType
import de.topicelite.admin_panel.settings.SettingsRegistry
import de.topicelite.admin_panel.settings.SettingsService
import de.topicelite.admin_panel.sso.LoginProviderOverview
import org.springframework.security.core.Authentication
import org.springframework.stereotype.Controller
import org.springframework.ui.Model
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.servlet.mvc.support.RedirectAttributes
import java.time.LocalDateTime
import de.topicelite.admin_panel.settings.AuditActor

/**
 * `/settings`: settings of the register ([SettingsRegistry]) in one tab per [SettingCategory], plus
 * the module switches and the audit log. Administrators only, like the admin pages; the tab "Login"
 * (login provider) only owners may change. Built entirely
 * from the registers — a new setting or category needs no change here. Docs: `docs/configuration.md`.
 */
@Controller
class SettingsController(
    private val discordOAuth2Service: DiscordOAuth2Service,
    private val settingsService: SettingsService,
    private val moduleService: ModuleService,
    private val moduleOverview: ModuleOverview,
    private val owners: PanelOwners,
    private val settingsTabs: SettingsTabs,
    private val discordGateway: DiscordGateway,
    private val discordBindingForm: DiscordBindingForm,
    private val brandingImages: BrandingImageService,
    private val whitelistGate: WhitelistGate,
    private val loginProviders: LoginProviderOverview,
    private val messages: PanelMessages,
    private val updateCheck: UpdateCheckService,
    private val itemImages: ItemImages,
    private val auditLabels: AuditLogLabels,
) {
    @GetMapping("/settings")
    fun index(): String = "redirect:/settings/${settingsTabs.all().first().slug}"

    @GetMapping("/settings/{tab}")
    fun show(
        @PathVariable tab: String,
        @RequestParam(required = false) kind: String?,
        model: Model,
        authentication: Authentication,
    ): String {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!webUser.administrator) return NO_PERMISSION
        val tabs = settingsTabs.all()
        if (tabs.none { it.slug == tab }) return "redirect:" + (categoryOf(tab)?.takeIf { it.integration }?.let(settingsTabs::pathOf) ?: "/settings")

        model.addAttribute("user", webUser)
        model.addAttribute("tabs", tabs)
        model.addAttribute("activeTab", tab)
        when (tab) {
            MODULES_TAB -> model.addAttribute("moduleColumns", moduleOverview.columns())
            LOG_TAB -> {
                val kindFilter = AuditKind.entries.firstOrNull { it.name == kind }
                model.addAttribute("auditKinds", AuditKind.entries)
                model.addAttribute("auditKind", kindFilter)
                val entries = settingsService.recentAudit(AUDIT_LIMIT, kindFilter)
                val names = auditLabels.names(entries)
                model.addAttribute("auditEntries", entries.map { entry ->
                    // Values and actors may be tokens or older German texts: shown in the reader's language
                    AuditRow(entry.changedAt, messages.stored(entry.changedBy), subjectLabel(entry, names), entry.subject,
                        auditValue(entry, entry.oldValue), auditValue(entry, entry.newValue))
                })
            }
            else -> {
                val category = categoryOf(tab)!!
                model.addAttribute("settings", visibleSettings(category).map(settingsService::view))
                model.addAttribute("readOnly", !mayEdit(webUser, category))
                if (category == SettingCategory.LOGIN) {
                    model.addAttribute("owners", owners.configured().sorted())
                    model.addAttribute("adoptedOwner", owners.adoptedOwner())
                    model.addAttribute("loginProviders", loginProviders.rows())
                }
                if (category == SettingCategory.DISCORD) addDiscordState(model)
                if (category == SettingCategory.APPEARANCE) model.addAttribute("brandingImages", brandingImageRows())
                // Offered as a suggestion for the game accent ("Use panel accent")
                if (category == SettingCategory.GAME_UI) model.addAttribute("panelAccent", settingsService.text(BrandingSettings.ACCENT))
                if (category == SettingCategory.OPERATIONS) model.addAttribute("updateStatus", updateCheck.status())
                if (category == SettingCategory.ITEM_IMAGES) model.addAttribute("itemImageStatus", itemImages.status())
            }
        }
        return "settings/settings"
    }

    data class BrandingImageRow(val image: BrandingImage, val url: String, val uploaded: Boolean)

    private fun brandingImageRows(): List<BrandingImageRow> = BrandingImage.entries.map {
        BrandingImageRow(it, brandingImages.url(it), uploaded = brandingImages.uploadedUrl(it) != null)
    }

    /** Connection state of the bot and, once it is connected, the role and channel dropdowns. */
    private fun addDiscordState(model: Model) {
        model.addAttribute("discordStatus", discordGateway.status)
        model.addAttribute("discordFailure", discordGateway.failure)
        model.addAttribute("discordSince", discordGateway.since)
        model.addAttribute("discordGuildName", discordGateway.guild()?.name)
        model.addAttribute("bindingSections", discordBindingForm.sections())
        model.addAttribute("whitelistProblem", whitelistGate.state().problem?.let { messages.get(it) })
    }

    data class AuditRow(
        val changedAt: LocalDateTime?,
        val changedBy: String?,
        val label: String,
        val subject: String,
        val oldValue: String?,
        val newValue: String?,
    )

    @PostMapping("/settings/{tab}")
    fun save(
        @PathVariable tab: String,
        @RequestParam form: Map<String, String>,
        authentication: Authentication,
        redirectAttributes: RedirectAttributes,
    ): String {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!webUser.administrator) return NO_PERMISSION
        val category = categoryOf(tab) ?: return "redirect:/settings"
        if (!mayEdit(webUser, category)) return ownersOnly(tab, redirectAttributes)

        val errors = mutableListOf<String>()
        var reconnect = false
        visibleSettings(category).filter { isShown(it, form) }.forEach { setting ->
            val raw = submittedValue(setting, form) ?: return@forEach
            val before = settingsService.text(setting)
            settingsService.update(setting, raw, actor(webUser))?.let { errors += messages.get(it); return@forEach }
            if (setting.applies == Applies.RECONNECT && settingsService.text(setting) != before) reconnect = true
        }
        if (errors.isEmpty()) {
            redirectAttributes.addFlashAttribute(
                "success",
                messages.get(if (reconnect) "settings.saved.reconnect" else "settings.saved"),
            )
        } else {
            redirectAttributes.addFlashAttribute("errors", errors)
        }
        return "redirect:" + settingsTabs.pathOf(category)
    }

    @PostMapping("/settings/discord/bindings")
    fun saveDiscordBindings(
        @RequestParam form: MultiValueMap<String, String>,
        @RequestParam(defaultValue = "ALL") part: BindingPart,
        authentication: Authentication,
        redirectAttributes: RedirectAttributes,
    ): String {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!webUser.administrator) return NO_PERMISSION
        val error = discordBindingForm.save(form, actor(webUser), part)
        if (error != null) {
            redirectAttributes.addFlashAttribute("errors", listOf(messages.get(error)))
        } else {
            redirectAttributes.addFlashAttribute("success", messages.get("settings.discord.bindings.saved"))
        }
        return "redirect:/settings/${SettingCategory.DISCORD.slug}"
    }

    @PostMapping("/settings/{tab}/clear")
    fun clearSecret(
        @PathVariable tab: String,
        @RequestParam key: String,
        authentication: Authentication,
        redirectAttributes: RedirectAttributes,
    ): String {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!webUser.administrator) return NO_PERMISSION
        val category = categoryOf(tab) ?: return "redirect:/settings"
        if (!mayEdit(webUser, category)) return ownersOnly(tab, redirectAttributes)
        val setting = visibleSettings(category).firstOrNull { it.key == key } ?: return "redirect:" + settingsTabs.pathOf(category)
        settingsService.clear(setting, actor(webUser))
        redirectAttributes.addFlashAttribute("success", messages.get("settings.secret.cleared", setting.labelMessage))
        return "redirect:" + settingsTabs.pathOf(category)
    }

    @PostMapping("/settings/modules/{key}/toggle")
    fun toggleModule(
        @PathVariable key: String,
        @RequestParam enabled: Boolean,
        authentication: Authentication,
        redirectAttributes: RedirectAttributes,
    ): String {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!webUser.administrator) return NO_PERMISSION
        val error = moduleService.setEnabled(key, enabled, actor(webUser))
        val label = ModuleRegistry.find(key)?.labelMessage ?: UiMessage("module.unknown", key)
        if (error != null) {
            redirectAttributes.addFlashAttribute("errors", listOf(messages.get("settings.modules.problem", label, error)))
        } else {
            redirectAttributes.addFlashAttribute("success", messages.get(if (enabled) "settings.modules.now-on" else "settings.modules.now-off", label))
        }
        return "redirect:/settings/$MODULES_TAB"
    }

    private fun categoryOf(slug: String): SettingCategory? = SettingCategory.entries.firstOrNull { it.slug == slug }

    /** Settings of [category] whose module is on (or that belong to no module). */
    private fun visibleSettings(category: SettingCategory): List<SettingKey<*>> = settingsTabs.visibleSettings(category)

    /**
     * A form that shows only some fields of a tab (the setup guide) names them in [SHOWN_FIELDS]; the
     * others stay untouched. Without it every field counts, as on the tab itself — there an unchecked
     * flag is missing from the form and means "off".
     */
    private fun isShown(setting: SettingKey<*>, form: Map<String, String>): Boolean {
        val shown = form[SHOWN_FIELDS] ?: return true
        return setting.key in shown.split(',').map { it.trim() }
    }

    /**
     * Raw value from the form, `null` = leave untouched. A secret left empty stays as it is (clearing
     * goes through its own button); an unchecked flag arrives as missing and means false.
     */
    private fun submittedValue(setting: SettingKey<*>, form: Map<String, String>): String? {
        if (setting.type == SettingType.Flag) return if (form[setting.key] != null) "true" else "false"
        val raw = form[setting.key] ?: return null
        if (setting.secret && raw.isBlank()) return null
        return raw
    }

    /** What an audit line is about, in the language of the request (keys `settings.log.subject.*`). */
    private fun subjectLabel(entry: PanelAuditEntry, names: AuditNames): String = messages.get(
        when (entry.kind) {
            AuditKind.ADMIN -> AuditLogLabels.adminSubject(entry.subject, names)
            AuditKind.SETUP -> UiMessage("settings.log.subject.setup")
            AuditKind.RECOVERY -> UiMessage("settings.log.subject.recovery")
            AuditKind.SERVER -> UiMessage("settings.log.subject.server", entry.subject.substringBefore(':'))
            AuditKind.DISCORD -> discordSubject(entry.subject)
            AuditKind.INTEGRATION -> UiMessage("settings.log.subject.mapping", entry.subject)
            AuditKind.DISCORD_TEMPLATE -> templateSubject(entry.subject)
            AuditKind.LOGIN -> UiMessage("settings.log.subject.login", entry.subject)
            AuditKind.RIGHTS, AuditKind.TEAM -> AuditLogLabels.subject(entry.subject, names) ?: UiMessage("settings.log.subject.other", entry.subject)
            AuditKind.TICKETS -> ticketsSubject(entry.subject)
            AuditKind.GAME_DATA -> UiMessage("settings.log.subject.game-data")
            AuditKind.UPDATE -> UiMessage("settings.log.subject.update", entry.subject)
            else -> SettingsRegistry.find(entry.subject)?.labelMessage
                ?: ModuleRegistry.find(entry.subject)?.let { UiMessage("settings.log.subject.module", it.labelMessage) }
                ?: UiMessage("settings.log.subject.other", entry.subject)
        },
    )

    /** `<kind>:<language>` (DiscordTemplateService.auditSubject); lines from before the languages carry the kind alone. */
    private fun templateSubject(subject: String): UiMessage {
        val name = subject.substringBefore(':')
        val label: Any = TemplateKinds.fromName(name)?.let { UiMessage(it.labelKey) } ?: name
        val language = PanelLanguage.fromTag(subject.substringAfter(':', "")) ?: return UiMessage("settings.log.subject.template", label)
        return UiMessage("settings.log.subject.template", UiMessage("discord-templates.kind-in-language", label, UiMessage(language.labelKey)))
    }

    /** A stored value in the reader's language; lists of rights by their label (`AuditLogLabels.rights`). */
    private fun auditValue(entry: PanelAuditEntry, value: String?): String? =
        AuditLogLabels.rights(entry.subject, value)?.takeIf { entry.kind == AuditKind.RIGHTS }?.joinToString(", ") { messages.get(it) }
            ?: messages.stored(value)

    /**
     * Subjects of [AuditKind.TICKETS] (`TicketConfigAuditTrail`): `config`, `reports`, `message`, `category:<id>`,
     * `category:<id>:roles`, `category:<id>:field[:<fieldId>]`.
     */
    private fun ticketsSubject(subject: String): UiMessage {
        val parts = subject.split(':')
        return when {
            parts.size == 1 && parts[0] in TICKET_PARTS -> UiMessage("settings.log.subject.tickets.${parts[0]}")
            parts[0] == "category" && parts.size == 2 -> UiMessage("settings.log.subject.tickets.category", parts[1])
            parts[0] == "category" && parts.size == 3 && parts[2] == "roles" -> UiMessage("settings.log.subject.tickets.roles", parts[1])
            parts[0] == "category" && parts.size >= 3 && parts[2] == "field" -> UiMessage("settings.log.subject.tickets.field", parts[1])
            else -> UiMessage("settings.log.subject.other", subject)
        }
    }

    private fun discordSubject(subject: String): UiMessage {
        val name = subject.substringAfter(':')
        return if (subject.startsWith("role:")) {
            UiMessage("settings.log.subject.discord-role", RoleBindingPurpose.entries.find { it.name == name }?.let { UiMessage(it.labelKey) } ?: name)
        } else {
            UiMessage("settings.log.subject.discord-channel", ChannelBindingEvent.entries.find { it.name == name }?.let { UiMessage(it.labelKey) } ?: name)
        }
    }

    /** The login provider decides who gets in: only owners change it (docs/owner-and-permissions.md). */
    private fun mayEdit(webUser: WebUser, category: SettingCategory): Boolean =
        category != SettingCategory.LOGIN || webUser.panelOwner

    private fun ownersOnly(tab: String, redirectAttributes: RedirectAttributes): String {
        redirectAttributes.addFlashAttribute("errors", listOf(messages.get("settings.login.owners-only")))
        return "redirect:/settings/$tab"
    }

    private fun actor(webUser: WebUser): String = AuditActor.of(webUser)

    companion object {
        /** Form field with the comma-separated keys a partial form shows. */
        const val SHOWN_FIELDS = "fields"
        private const val MODULES_TAB = SettingsTabs.MODULES
        private const val LOG_TAB = SettingsTabs.LOG
        private const val AUDIT_LIMIT = 200
        private val TICKET_PARTS = setOf("config", "reports", "message")
    }
}
