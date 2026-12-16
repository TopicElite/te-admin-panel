package de.topicelite.admin_panel.discord.gateway

import de.topicelite.admin_panel.discord.services.DiscordChoiceLabels
import de.topicelite.admin_panel.i18n.UiMessage
import de.topicelite.admin_panel.modules.ModuleService
import net.dv8tion.jda.api.entities.Guild
import org.springframework.stereotype.Component

/**
 * One entry of a role or channel dropdown. [label] is the name in Discord; [gone] = the bound role or
 * channel no longer exists, the page then shows `settings.bindings.gone` with the ID.
 */
data class BindingOption(val id: Long, val label: String, val selected: Boolean, val gone: Boolean = false)

/**
 * One dropdown on the settings page; [field] is the form field name. Name and hint are message keys
 * (template: `#{${row.labelKey}}`), [descriptionKey] is `null` without a hint.
 */
data class BindingRow(
    val field: String,
    val labelKey: String,
    val descriptionKey: String?,
    val multiple: Boolean,
    val options: List<BindingOption>,
)

/** A group of dropdowns; [title] in the template as `${@panelMessages.get(section.title)}`. */
data class BindingSection(val title: UiMessage, val rows: List<BindingRow>)

/** Which dropdowns a form shows: the settings tab shows all, the setup guide roles and channels apart. */
enum class BindingPart(val roles: Boolean, val channels: Boolean) {
    ALL(true, true),
    ROLES(true, false),
    CHANNELS(false, true),
}

/**
 * Role and channel dropdowns of Settings → Discord, filled from the connected guild. Purposes and
 * events of switched-off modules are neither shown nor changed by a save.
 */
@Component
class DiscordBindingForm(
    private val gateway: DiscordGateway,
    private val bindings: DiscordBindingService,
    private val moduleService: ModuleService,
) {
    /** Empty without a connected bot: there is nothing to choose from. */
    fun sections(): List<BindingSection> = roleSections() + channelSections()

    fun roleSections(): List<BindingSection> {
        val guild = gateway.guild() ?: return emptyList()
        return listOf(BindingSection(UiMessage("settings.bindings.section.roles"), visiblePurposes().map { roleRow(guild, it) }))
            .filter { it.rows.isNotEmpty() }
    }

    fun channelSections(): List<BindingSection> {
        val guild = gateway.guild() ?: return emptyList()
        return ChannelBindingGroup.entries.map { group ->
            BindingSection(
                UiMessage("settings.bindings.section.channels", UiMessage(group.labelKey)),
                visibleEvents().filter { it.group == group }.map { channelRow(guild, it) },
            )
        }.filter { it.rows.isNotEmpty() }
    }

    /**
     * Stores the submitted dropdowns of [part]; a visible dropdown of that part missing from [form]
     * means "nothing chosen", the other part stays as it is. Returns the problem for the user, `null` on success.
     */
    fun save(form: Map<String, List<String>>, actor: String, part: BindingPart = BindingPart.ALL): UiMessage? {
        val guild = gateway.guild() ?: return UiMessage("settings.bindings.bot-offline")
        val roles = if (!part.roles) emptyMap() else visiblePurposes().associateWith { purpose ->
            submittedIds(form, roleField(purpose), roleChoices(guild).keys + bindings.boundRoles()[purpose].orEmpty())
        }
        val channels = if (!part.channels) emptyMap() else visibleEvents().associateWith { event ->
            submittedIds(form, channelField(event), channelChoices(guild, event.kind).keys + bindings.boundChannels()[event].orEmpty())
        }
        bindings.replace(roles, channels, actor)
        return null
    }

    private fun visiblePurposes(): List<RoleBindingPurpose> = RoleBindingPurpose.entries.filter { isModuleOn(it.module) }

    private fun visibleEvents(): List<ChannelBindingEvent> = ChannelBindingEvent.entries.filter { isModuleOn(it.module) }

    private fun isModuleOn(module: String?): Boolean = module == null || moduleService.isEnabled(module)

    private fun roleRow(guild: Guild, purpose: RoleBindingPurpose) = BindingRow(
        field = roleField(purpose),
        labelKey = purpose.labelKey,
        descriptionKey = purpose.descriptionKey,
        multiple = purpose.multiple,
        options = options(roleChoices(guild), bindings.boundRoles()[purpose].orEmpty()),
    )

    private fun channelRow(guild: Guild, event: ChannelBindingEvent) = BindingRow(
        field = channelField(event),
        labelKey = event.labelKey,
        descriptionKey = event.descriptionKey,
        multiple = event.multiple,
        options = options(channelChoices(guild, event.kind), bindings.boundChannels()[event].orEmpty()),
    )

    /** A bound ID that is gone from Discord stays visible, so saving the page does not drop it silently. */
    private fun options(choices: Map<Long, String>, bound: Set<Long>): List<BindingOption> =
        (bound - choices.keys).map { BindingOption(it, it.toString(), selected = true, gone = true) } +
            choices.map { (id, label) -> BindingOption(id, label, id in bound) }

    /** Roles a person can hold: neither @everyone nor a role Discord manages for a bot or integration. */
    private fun roleChoices(guild: Guild): Map<Long, String> =
        guild.roles.filter { !it.isPublicRole && !it.isManaged }
            .sortedByDescending { it.positionRaw }.associate { it.idLong to "@${it.name}" }

    private fun channelChoices(guild: Guild, kind: ChannelKind): Map<Long, String> = when (kind) {
        ChannelKind.TEXT -> guild.textChannels.filterNot { it.isObfuscated }
            .associate { it.idLong to DiscordChoiceLabels.textChannel(it.name, it.parentCategory?.name) }
        ChannelKind.VOICE -> guild.voiceChannels.filterNot { it.isObfuscated }
            .associate { it.idLong to DiscordChoiceLabels.voiceChannel(it.name, it.parentCategory?.name) }
        ChannelKind.CATEGORY -> guild.categories.filterNot { it.isObfuscated }
            .associate { it.idLong to DiscordChoiceLabels.category(it.name) }
        ChannelKind.FORUM -> guild.forumChannels.filterNot { it.isObfuscated }
            .associate { it.idLong to DiscordChoiceLabels.textChannel(it.name, it.parentCategory?.name) }
    }

    private fun submittedIds(form: Map<String, List<String>>, field: String, allowed: Set<Long>): List<Long> =
        form[field].orEmpty().mapNotNull { it.toLongOrNull() }.filter { it in allowed }

    private fun roleField(purpose: RoleBindingPurpose) = "role.${purpose.name}"

    private fun channelField(event: ChannelBindingEvent) = "channel.${event.name}"
}
