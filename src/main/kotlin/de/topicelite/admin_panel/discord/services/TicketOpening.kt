package de.topicelite.admin_panel.discord.services

import de.topicelite.admin_panel.discord.DiscordId
import de.topicelite.admin_panel.discord.texts.BotTexts
import de.topicelite.admin_panel.discord.discordId
import de.topicelite.admin_panel.configs.PlaneConfig
import de.topicelite.admin_panel.discord.entities.Ticket
import de.topicelite.admin_panel.discord.entities.TicketCategory
import de.topicelite.admin_panel.discord.entities.TicketModalResponse
import de.topicelite.admin_panel.discord.repositories.TicketModalResponseRepository
import de.topicelite.admin_panel.discord.templates.DiscordMessageKind
import de.topicelite.admin_panel.discord.templates.DiscordTemplateService
import de.topicelite.admin_panel.discord.templates.TemplateComponents
import de.topicelite.admin_panel.entities.User
import de.topicelite.admin_panel.services.fivem.FiveMUserService
import de.topicelite.admin_panel.services.plane.TicketPlaneIds
import de.topicelite.admin_panel.time.DiscordTimestamps
import de.topicelite.admin_panel.time.utcNow
import de.topicelite.admin_panel.utils.logger
import net.dv8tion.jda.api.Permission
import net.dv8tion.jda.api.components.actionrow.ActionRow
import net.dv8tion.jda.api.components.buttons.Button
import net.dv8tion.jda.api.components.container.ContainerChildComponent
import net.dv8tion.jda.api.components.mediagallery.MediaGallery
import net.dv8tion.jda.api.components.mediagallery.MediaGalleryItem
import net.dv8tion.jda.api.components.separator.Separator
import net.dv8tion.jda.api.components.textdisplay.TextDisplay
import net.dv8tion.jda.api.entities.Guild
import net.dv8tion.jda.api.entities.Message
import net.dv8tion.jda.api.entities.channel.concrete.Category
import net.dv8tion.jda.api.entities.channel.concrete.TextChannel
import net.dv8tion.jda.api.exceptions.RateLimitedException

/** Creator of a ticket, from a Discord interaction ([of]) or from the game (ID only). */
data class TicketOpener(val id: DiscordId, val mention: String, val tag: String) {
    companion object {
        fun of(user: net.dv8tion.jda.api.entities.User) = TicketOpener(user.discordId, user.asMention, user.asTag)
        fun of(id: DiscordId, tag: String) = TicketOpener(id, "<@$id>", tag)
    }
}

/** Result of [TicketCommandService.openTicket]. */
data class OpenedTicket(val channel: TextChannel, val ticket: Ticket)

/** Opening message: maximum lengths of the fixed parts, so room is left for the answers. */
private const val OPENING_DESC_MAX = 1500
private const val USER_INFO_MAX = 1000

private val CREATOR_PERMISSIONS = listOf(
    Permission.VIEW_CHANNEL, Permission.MESSAGE_SEND, Permission.MESSAGE_HISTORY, Permission.MESSAGE_ATTACH_FILES,
)

/**
 * Creates a ticket: channel, opening message, DB rows, full answers, files, role ping. Not tied to a
 * Discord interaction (the form, appeals and `/report` use it).
 */
internal class TicketOpening(
    private val guild: () -> Guild,
    private val ticketService: TicketService,
    private val ticketModalResponseRepository: TicketModalResponseRepository,
    private val fiveMUserService: FiveMUserService,
    private val planeConfig: PlaneConfig,
    private val templates: DiscordTemplateService,
    private val bot: BotTexts,
) {
    private val logger = logger()
    private val uploads = TicketFormUploads(guild, bot)

    fun open(
        opener: TicketOpener,
        category: TicketCategory,
        user: User,
        answers: List<TicketFormAnswer>,
        onError: (String) -> Unit,
    ): OpenedTicket? {
        val number = ticketService.getNextTicketNumber()
        val discordCategory = guild().getCategoryById(category.discordCategoryId) ?: run {
            onError(bot.get("bot.tickets.opening.category-missing"))
            return null
        }
        val channel = createChannel(number, discordCategory, category, opener, onError) ?: return null
        val (message, shortened) = sendOpeningMessage(channel, number, category, opener, user, answers)
        val ticket = saveTicket(channel, message, number, category, user, answers)
        uploads.sendFullAnswers(channel, shortened)
        uploads.reuploadAttachments(channel, answers)
        if (category.pingRoleId > 0L) {
            channel.sendMessage("|| <@&${category.pingRoleId}> ||").queue()
        }
        return OpenedTicket(channel, ticket)
    }

    /**
     * The category roles get [TicketService.TEAM_CHANNEL_PERMISSIONS]; with `MANAGE_THREADS` they see the
     * private thread [TicketService.INTERN_THREAD_NAME] without being members. The creator does not see it.
     *
     * `complete(false)` bypasses JDA's rate limit store and throws right away on a real block instead of
     * waiting it out. The announced Retry-After is only an upper bound.
     */
    private fun createChannel(
        number: Long,
        discordCategory: Category,
        category: TicketCategory,
        opener: TicketOpener,
        onError: (String) -> Unit,
    ): TextChannel? {
        val guild = guild()
        val action = guild.createTextChannel("ticket-${TicketService.paddedNumber(number)}")
            .setParent(discordCategory)
            .addRolePermissionOverride(guild.publicRole.idLong, emptyList(), listOf(Permission.VIEW_CHANNEL))
            .addMemberPermissionOverride(opener.id.value, CREATOR_PERMISSIONS, emptyList())
        val withTeam = category.permittedRoleIds.fold(action) { acc, roleId ->
            acc.addRolePermissionOverride(roleId, TicketService.TEAM_CHANNEL_PERMISSIONS, emptyList())
        }
        return try {
            withTeam.complete(false)
        } catch (e: RateLimitedException) {
            val retryAt = utcNow().plusNanos(e.retryAfter * 1_000_000)
            logger.warn("createTicket: Discord channel rate limit, free from {}", retryAt)
            onError(bot.get("bot.tickets.opening.rate-limited", DiscordTimestamps.full(retryAt)))
            null
        }
    }

    /**
     * Only the creator is pinged. Answers are free text; `@everyone`, `@here` and role mentions in them do
     * not ping. Returns the message and the shortened answers.
     */
    private fun sendOpeningMessage(
        channel: TextChannel,
        number: Long,
        category: TicketCategory,
        opener: TicketOpener,
        user: User,
        answers: List<TicketFormAnswer>,
    ): Pair<Message, List<TicketFormAnswer>> {
        val head = templates.render(DiscordMessageKind.TICKET_OPENED, mapOf(
            "ticket.number" to TicketService.paddedNumber(number),
            "category" to category.label,
            "player.mention" to "<@${opener.id}>",
        ))
        val openingDesc = TicketModalForm.shorten(
            category.openingMessage.replace("{user}", opener.mention)
                .ifBlank { bot.get("bot.tickets.opening.welcome", opener.mention) },
            OPENING_DESC_MAX,
        )
        val userInformation = userInformation(opener, user)
        val answerBudget = Message.MAX_CONTENT_LENGTH_COMPONENT_V2 -
            (head.headline() + head.footer).length - userInformation.length - openingDesc.length
        val answerLayout = TicketModalForm.layoutAnswers(bot, answers.filter { it.value.isNotBlank() }, answerBudget)

        val components = mutableListOf<ContainerChildComponent>()
        if (category.thumbnailUrl.isNotBlank()) {
            components.add(MediaGallery.of(MediaGalleryItem.fromUrl(category.thumbnailUrl)))
        }
        components.add(Separator.createDivider(Separator.Spacing.LARGE))
        components.add(TextDisplay.of(userInformation))
        components.add(Separator.createDivider(Separator.Spacing.LARGE))
        components.add(TextDisplay.of(openingDesc))
        components.addAll(answerComponents(answerLayout))
        if (category.imageUrl.isNotBlank()) {
            components.add(Separator.createInvisible(Separator.Spacing.SMALL))
            components.add(MediaGallery.of(MediaGalleryItem.fromUrl(category.imageUrl)))
        }
        components.add(Separator.createDivider(Separator.Spacing.LARGE))
        components.add(ticketButtons(channel, category))

        val message = channel.sendMessage("")
            .useComponentsV2()
            .setComponents(TemplateComponents.container(head, components))
            .setAllowedMentions(emptyList())
            .mentionUsers(opener.id.value)
            .complete()
        return message to answerLayout.shortened
    }

    private fun userInformation(opener: TicketOpener, user: User): String {
        val licenses = user.fiveMUser?.id
            ?.let { fiveMUserService.getLicenses1IdsByFiveMUserId(it) }
            ?: emptySet()
        val chars = if (licenses.isNotEmpty()) {
            fiveMUserService.getCharInformationByLicenses1(licenses)
                .joinToString(" | ") { "${it.firstName} ${it.lastName}" }
        } else ""
        return TicketModalForm.shorten("""
            Discord: ${opener.tag}
            ${bot.get("bot.ticket.info.characters")}: $chars
            ${bot.get("bot.ticket.info.identifiers")}: ${licenses.joinToString(", ")}
        """.trimIndent(), USER_INFO_MAX)
    }

    private fun answerComponents(layout: TicketAnswerLayout): List<ContainerChildComponent> {
        if (layout.texts.isEmpty()) return emptyList()
        val components = mutableListOf<ContainerChildComponent>(Separator.createDivider(Separator.Spacing.LARGE))
        layout.texts.forEachIndexed { index, text ->
            if (index > 0) components.add(Separator.createInvisible(Separator.Spacing.LARGE))
            components.add(TextDisplay.of(text))
        }
        components.add(Separator.createDivider(Separator.Spacing.LARGE))
        return components
    }

    /** "Hand over to Plane" only in categories with a project mapping (`TicketPlaneListener`). */
    private fun ticketButtons(channel: TextChannel, category: TicketCategory): ActionRow {
        val buttons = mutableListOf(
            Button.danger("ticket_close_channel_${channel.idLong}", bot.get("bot.ticket.button.close")),
            Button.primary("ticket_claim_channel_${channel.idLong}", bot.get("bot.ticket.button.claim")),
        )
        if (planeConfig.apiReady() && category.planeProjectKey.isNotBlank()) {
            buttons += Button.secondary("${TicketPlaneIds.OPEN_PREFIX}${channel.idLong}", bot.get("bot.ticket.button.plane"))
        }
        return ActionRow.of(buttons)
    }

    /** Info texts have no answer; `readAnswers` already skips them. */
    private fun saveTicket(
        channel: TextChannel,
        message: Message,
        number: Long,
        category: TicketCategory,
        user: User,
        answers: List<TicketFormAnswer>,
    ): Ticket {
        val ticket = Ticket(
            textChannelId = channel.idLong,
            messageId = message.idLong,
            number = number,
            category = category,
            openedBy = user,
            openedAt = utcNow(),
            channelBaseName = channel.name,
        )
        ticketService.save(ticket)
        val responses = answers.map { answer ->
            TicketModalResponse(ticket = ticket, fieldLabel = answer.field.label, value = answer.value, sortOrder = answer.field.sortOrder)
        }
        if (responses.isNotEmpty()) ticketModalResponseRepository.saveAll(responses)
        return ticket
    }
}
