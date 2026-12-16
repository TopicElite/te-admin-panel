package de.topicelite.admin_panel.discord.services

import de.topicelite.admin_panel.discord.discordId
import de.topicelite.admin_panel.modules.BelongsToModule
import de.topicelite.admin_panel.discord.gateway.DiscordBindingService
import de.topicelite.admin_panel.discord.gateway.DiscordGateway
import de.topicelite.admin_panel.discord.services.EmbedBuilderService.EmbedPayloadDto
import de.topicelite.admin_panel.discord.texts.BotTexts
import de.topicelite.admin_panel.entities.EmbedTemplate
import de.topicelite.admin_panel.entities.WebUser
import de.topicelite.admin_panel.enums.SentEmbedSource
import de.topicelite.admin_panel.services.database.UserService
import de.topicelite.admin_panel.services.database.WebUserService
import de.topicelite.admin_panel.utils.attachedGuildChannel
import de.topicelite.admin_panel.utils.logger
import de.topicelite.admin_panel.utils.replyEphemeral
import net.dv8tion.jda.api.components.Component
import net.dv8tion.jda.api.components.checkbox.Checkbox
import net.dv8tion.jda.api.components.container.Container
import net.dv8tion.jda.api.components.label.Label
import net.dv8tion.jda.api.components.label.LabelChildComponent
import net.dv8tion.jda.api.components.selections.EntitySelectMenu
import net.dv8tion.jda.api.components.selections.SelectMenu
import net.dv8tion.jda.api.components.selections.SelectOption
import net.dv8tion.jda.api.components.selections.StringSelectMenu
import net.dv8tion.jda.api.entities.Guild
import net.dv8tion.jda.api.entities.Member
import net.dv8tion.jda.api.entities.Message
import net.dv8tion.jda.api.entities.channel.ChannelType
import net.dv8tion.jda.api.entities.channel.attribute.ICategorizableChannel
import net.dv8tion.jda.api.entities.channel.concrete.ThreadChannel
import net.dv8tion.jda.api.entities.channel.middleman.GuildMessageChannel
import net.dv8tion.jda.api.events.interaction.ModalInteractionEvent
import net.dv8tion.jda.api.events.interaction.command.CommandAutoCompleteInteractionEvent
import net.dv8tion.jda.api.events.interaction.command.SlashCommandInteractionEvent
import net.dv8tion.jda.api.hooks.ListenerAdapter
import net.dv8tion.jda.api.interactions.InteractionHook
import net.dv8tion.jda.api.interactions.commands.Command
import net.dv8tion.jda.api.interactions.commands.build.OptionData
import net.dv8tion.jda.api.modals.Modal
import org.springframework.stereotype.Service

/**
 * `/template-post` — postet eine freigegebene `EmbedTemplate` in einen Kanal. Befehl und
 * Autocomplete kommen über `CommandListener`; das Modal (Zielkanal, „Im Panel bearbeitbar")
 * verarbeitet die Klasse selbst ([onModalInteraction]). Kanalauswahl und Prüfungen:
 * `docs/handbook/embed-builder.md#template-post`.
 */
@BelongsToModule("embed-builder")
@Service
class TemplatePostCommandService(
    private val embedBuilderService: EmbedBuilderService,
    private val sentEmbedService: SentEmbedService,
    private val userService: UserService,
    private val webUserService: WebUserService,
    private val discordGateway: DiscordGateway,
    private val discordBindingService: DiscordBindingService,
    private val bot: BotTexts,
) : ListenerAdapter() {
    /** Throws `DiscordUnavailableException` while the bot is not connected. */
    private val guild: Guild get() = discordGateway.requireGuild()

    private val log = logger()

    companion object {
        /** Modal-ID `template_post-{templateId}` — überschneidet sich mit keinem anderen Präfix. */
        const val MODAL_PREFIX = "template_post-"
        const val FIELD_CHANNEL = "channel"
        const val FIELD_SAVE = "speichern"

        private val DEFAULT_CHANNEL_TYPES = setOf(ChannelType.TEXT, ChannelType.NEWS)
    }

    fun handleAutocomplete(event: CommandAutoCompleteInteractionEvent) {
        val query = event.focusedOption.value.lowercase()
        val choices = embedBuilderService.getDiscordCommandTemplates()
            .filter { it.name.lowercase().contains(query) }
            .take(OptionData.MAX_CHOICES)
            .map { Command.Choice(it.name, it.id.toString()) }
        event.replyChoices(choices).queue()
    }

    /** Slash-Befehl: Vorlage prüfen und das Modal öffnen. Vor `replyModal` nur Cache + ein Zeilen-Lookup. */
    fun handle(event: SlashCommandInteractionEvent) {
        if (!event.isFromGuild) {
            return event.replyEphemeral(bot.get("bot.community.template-post.guild-only"))
        }
        val member = event.member
        if (!isTeam(member)) {
            return event.replyEphemeral(bot.get("bot.community.template-post.not-allowed"))
        }

        val templateId = event.getOption("template")?.asString?.toLongOrNull()
            ?: return event.replyEphemeral(bot.get("bot.community.template-post.invalid-template"))
        val template = embedBuilderService.getTemplateById(templateId)
            ?: return event.replyEphemeral(bot.get("bot.community.template-post.not-found"))
        if (!template.discordCommandEnabled) {
            return event.replyEphemeral(bot.get("bot.community.template-post.not-enabled"))
        }

        // `attachedGuildChannel` statt `event.channel` (abgekoppelt, wenn der Bot den Kanal nicht
        // sieht); `null` heißt nur: keine Vorbelegung.
        val current = event.attachedGuildChannel() as? GuildMessageChannel
        val channelInput = channelInput(member!!, current)
            ?: return event.replyEphemeral(bot.get("bot.community.template-post.no-channel"))

        val modal = try {
            buildModal(template, channelInput)
        } catch (e: Exception) {
            log.error("Could not build modal for /template-post", e)
            return event.replyEphemeral(bot.get("bot.community.template-post.modal-failed"))
        }
        event.replyModal(modal).queue()
    }

    private fun buildModal(template: EmbedTemplate, channelInput: LabelChildComponent): Modal =
        Modal.create(MODAL_PREFIX + template.id, bot.get("bot.community.template-post.modal-title", template.name).take(Modal.MAX_TITLE_LENGTH))
            .addComponents(
                Label.of(bot.get("bot.community.template-post.channel-label"), bot.get("bot.community.template-post.channel-hint"), channelInput),
                Label.of(
                    bot.get("bot.community.template-post.save-label"),
                    bot.get("bot.community.template-post.save-hint"),
                    Checkbox.of(FIELD_SAVE, false),
                ),
            )
            .build()

    /**
     * Zielkanal-Auswahl, vorbelegt mit [current] (wenn dort gepostet werden darf).
     * `null` = es gibt keinen einzigen passenden Kanal.
     */
    private fun channelInput(member: Member, current: GuildMessageChannel?): LabelChildComponent? {
        val currentOk = current?.takeIf { canPost(member, it) }
        val eligible = guild.channels
            .asSequence()
            .filter { it.type in DEFAULT_CHANNEL_TYPES && !it.isObfuscated }
            .filterIsInstance<GuildMessageChannel>()
            .filter { canPost(member, it) }
            .toMutableList()
        // Thread oder Sprachkanal-Chat als aktueller Kanal: vorne mit anbieten
        if (currentOk != null && eligible.none { it.idLong == currentOk.idLong }) eligible.add(0, currentOk)
        if (eligible.isEmpty()) return null

        if (eligible.size <= SelectMenu.OPTIONS_MAX_AMOUNT) {
            return StringSelectMenu.create(FIELD_CHANNEL)
                .addOptions(eligible.map { channel ->
                    SelectOption.of("#${channel.name}".take(SelectOption.LABEL_MAX_LENGTH), channel.id)
                        .withDescription(parentName(channel)?.take(SelectOption.DESCRIPTION_MAX_LENGTH))
                })
                .setPlaceholder(bot.get("bot.community.template-post.channel-placeholder"))
                .setRequiredRange(1, 1)
                .setRequired(true)
                .also { if (currentOk != null) it.setDefaultValues(currentOk.id) }
                .build()
        }

        val types = DEFAULT_CHANNEL_TYPES + listOfNotNull(currentOk?.type)
        return EntitySelectMenu.create(FIELD_CHANNEL, EntitySelectMenu.SelectTarget.CHANNEL)
            .setChannelTypes(types)
            .setPlaceholder(bot.get("bot.community.template-post.channel-placeholder"))
            .setRequiredRange(1, 1)
            .setRequired(true)
            .also { if (currentOk != null) it.setDefaultValues(EntitySelectMenu.DefaultValue.from(currentOk)) }
            .build()
    }

    override fun onModalInteraction(event: ModalInteractionEvent) {
        if (!event.modalId.startsWith(MODAL_PREFIX)) return
        if (!discordGateway.sendsToDiscord()) return
        val templateId = event.modalId.removePrefix(MODAL_PREFIX).toLongOrNull()
            ?: return event.replyEphemeral(bot.get("bot.community.template-post.invalid-modal"))
        val member = event.member
            ?: return event.replyEphemeral(bot.get("bot.community.template-post.guild-only"))

        // Nur Werte aus der Interaktion lesen — DB und Senden erst nach deferReply
        val channelId = readChannelId(event)
        val save = event.getValue(FIELD_SAVE)?.takeIf { it.type == Component.Type.CHECKBOX }?.asBoolean == true

        event.deferReply(true).queue()
        val hook = event.hook

        if (!isTeam(member)) return reply(hook, bot.get("bot.community.template-post.not-allowed"))
        val template = embedBuilderService.getTemplateById(templateId)
            ?: return reply(hook, bot.get("bot.community.template-post.not-found-deleted"))
        if (!template.discordCommandEnabled) {
            return reply(hook, bot.get("bot.community.template-post.no-longer-enabled"))
        }
        val channel = checkedTarget(hook, member, channelId) ?: return
        send(hook, template, channel, member, save)
    }

    /** Kanal erneut prüfen — das Modal kann lange offen gewesen sein, und die Kanal-Auswahl filtert nicht nach Rechten. */
    private fun checkedTarget(hook: InteractionHook, member: Member, channelId: Long?): GuildMessageChannel? {
        val channel = channelId?.let { guild.getChannelById(GuildMessageChannel::class.java, it) }
            ?.takeUnless { it.isDetached || it.isObfuscated }
        if (channel == null) {
            reply(hook, bot.get("bot.community.template-post.channel-missing"))
            return null
        }
        if (!channel.canTalk(member)) {
            reply(hook, bot.get("bot.community.template-post.member-cannot-post", channel.asMention))
            return null
        }
        if (!botCanPost(channel)) {
            reply(hook, bot.get("bot.community.template-post.bot-cannot-post", channel.asMention))
            return null
        }
        return channel
    }

    private fun send(hook: InteractionHook, template: EmbedTemplate, channel: GuildMessageChannel, member: Member, save: Boolean) {
        try {
            val payload = embedBuilderService.parsePayload(
                """{"accentColor":"${template.accentColor}","components":${template.componentsJson}}"""
            )
            val components = embedBuilderService.buildComponents(payload)
            if (components.isEmpty()) return reply(hook, bot.get("bot.community.template-post.empty", template.name))

            channel.sendMessage("")
                .useComponentsV2()
                .setComponents(Container.of(components).withAccentColor(embedBuilderService.parseColor(template.accentColor)))
                .queue(
                    { message ->
                        val savedNote = if (save) recordForPanel(message, channel, payload, template, member) else ""
                        reply(hook, bot.get("bot.community.template-post.sent", template.name, channel.asMention, message.jumpUrl) + savedNote)
                    },
                    { err ->
                        log.error("Failed to send template-post embed", err)
                        reply(hook, bot.get("bot.community.template-post.send-failed", err.message.orEmpty()))
                    }
                )
        } catch (e: Exception) {
            log.error("Error in template-post command", e)
            reply(hook, bot.get("bot.community.template-post.unexpected"))
        }
    }

    /** Speichert in `sent_embed`; Rückgabe = Zusatzzeile für die Antwort. */
    private fun recordForPanel(message: Message, channel: GuildMessageChannel, payload: EmbedPayloadDto, template: EmbedTemplate, member: Member): String = try {
        sentEmbedService.record(
            message = message,
            channel = channel,
            payload = payload,
            source = SentEmbedSource.TEMPLATE_POST,
            createdBy = webUserOf(member),
            title = template.name,
            templateId = template.id,
        )
        "\n" + bot.get("bot.community.template-post.saved")
    } catch (e: Exception) {
        log.error("template-post: saving to sent_embed failed", e)
        "\n" + bot.get("bot.community.template-post.not-saved")
    }

    /** Kanal-ID aus der Auswahl — je nach tatsächlichem Komponententyp (Auswahlliste oder Kanal-Auswahl). */
    private fun readChannelId(event: ModalInteractionEvent): Long? {
        val mapping = event.getValue(FIELD_CHANNEL) ?: return null
        return when {
            mapping.type == Component.Type.STRING_SELECT -> mapping.asStringList.firstOrNull()?.toLongOrNull()
            mapping.type.isEntitySelectMenu -> mapping.asLongList.firstOrNull()
            else -> null
        }
    }

    /** Ersteller für `sent_embed` — `null`, wenn das Mitglied kein Panel-Konto hat (der Eintrag entsteht trotzdem). */
    private fun webUserOf(member: Member): WebUser? = try {
        userService.getUserByDiscordIdLong(member.discordId)?.let { webUserService.findByUserOrNull(it) }
    } catch (e: Exception) {
        log.warn("template-post: could not resolve Panel account of {}: {}", member.idLong, e.message)
        null
    }

    private fun canPost(member: Member, channel: GuildMessageChannel): Boolean =
        channel.canTalk(member) && botCanPost(channel)

    private fun botCanPost(channel: GuildMessageChannel): Boolean =
        channel.canTalk(guild.selfMember) && !(channel is ThreadChannel && (channel.isArchived || channel.isLocked))

    private fun parentName(channel: GuildMessageChannel): String? = when (channel) {
        is ThreadChannel -> bot.get("bot.community.template-post.thread-in", channel.parentChannel.name)
        is ICategorizableChannel -> channel.parentCategory?.name
        else -> null
    }

    private fun reply(hook: InteractionHook, text: String) {
        hook.sendMessage(text.take(Message.MAX_CONTENT_LENGTH)).setEphemeral(true).queue()
    }

    private fun isTeam(member: Member?): Boolean =
        discordBindingService.isTeam(member)
}
