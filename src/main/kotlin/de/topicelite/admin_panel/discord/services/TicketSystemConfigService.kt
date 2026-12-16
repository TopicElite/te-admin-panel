package de.topicelite.admin_panel.discord.services

import de.topicelite.admin_panel.discord.gateway.DiscordGateway
import de.topicelite.admin_panel.discord.entities.TicketCategory
import de.topicelite.admin_panel.discord.entities.TicketSystemConfig
import de.topicelite.admin_panel.discord.repositories.TicketSystemConfigRepository
import de.topicelite.admin_panel.utils.logger
import net.dv8tion.jda.api.components.actionrow.ActionRow
import net.dv8tion.jda.api.components.buttons.Button
import net.dv8tion.jda.api.components.container.Container
import net.dv8tion.jda.api.components.container.ContainerChildComponent
import net.dv8tion.jda.api.components.mediagallery.MediaGallery
import net.dv8tion.jda.api.components.mediagallery.MediaGalleryItem
import net.dv8tion.jda.api.components.section.Section
import net.dv8tion.jda.api.components.separator.Separator
import net.dv8tion.jda.api.components.textdisplay.TextDisplay
import net.dv8tion.jda.api.components.thumbnail.Thumbnail
import net.dv8tion.jda.api.entities.Guild
import net.dv8tion.jda.api.entities.channel.concrete.TextChannel
import net.dv8tion.jda.api.exceptions.ErrorResponseException
import net.dv8tion.jda.api.requests.ErrorResponse
import net.dv8tion.jda.api.utils.messages.MessageEditBuilder
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.awt.Color

private val PANEL_ACCENT = Color(0x5865f2)

/** Discord erlaubt höchstens 5 Knöpfe je Zeile. */
private const val BUTTONS_PER_ROW = 5
private const val MAX_CATEGORY_BUTTONS = 25

@Service
class TicketSystemConfigService(
    private val ticketSystemConfigRepository: TicketSystemConfigRepository,
    private val discordGateway: DiscordGateway,
) {
    /** Throws `DiscordUnavailableException` while the bot is not connected. */
    private val guild: Guild get() = discordGateway.requireGuild()

    private val logger = logger()

    fun getConfig(): TicketSystemConfig? = ticketSystemConfigRepository.findAll().firstOrNull()

    @Transactional
    fun saveConfig(config: TicketSystemConfig): TicketSystemConfig = ticketSystemConfigRepository.save(config)

    private fun panelContainer(config: TicketSystemConfig, categories: List<TicketCategory>): Container =
        Container.of(buildComponents(config, categories)).withAccentColor(PANEL_ACCENT)

    private fun buildComponents(config: TicketSystemConfig, categories: List<TicketCategory>): List<ContainerChildComponent> {
        val components = mutableListOf<ContainerChildComponent>()

        // Title and description are optional; Discord refuses an empty text, so it is left out then.
        val titleText = listOfNotNull(
            config.embedTitle.takeIf { it.isNotBlank() }?.let { "## $it" },
            config.embedDescription.takeIf { it.isNotBlank() },
        ).joinToString("\n")
        if (titleText.isNotEmpty()) {
            if (config.thumbnailUrl.isNotBlank()) {
                components.add(Section.of(Thumbnail.fromUrl(config.thumbnailUrl), TextDisplay.of(titleText)))
            } else {
                components.add(TextDisplay.of(titleText))
            }
        }

        if (config.imageUrl.isNotBlank()) {
            components.add(MediaGallery.of(listOf(MediaGalleryItem.fromUrl(config.imageUrl))))
        }

        components.add(Separator.createDivider(Separator.Spacing.SMALL))

        val buttons = categories.sortedBy { it.sortOrder }
            .filter { !it.hidden }
            .take(MAX_CATEGORY_BUTTONS)
            .map { cat ->
                val label = if (cat.emoji.isNotBlank()) "${cat.emoji} ${cat.label}" else cat.label
                Button.secondary("ticket_create_${cat.id}", label)
            }
        buttons.chunked(BUTTONS_PER_ROW).forEach { chunk -> components.add(ActionRow.of(chunk)) }

        if (config.footerText.isNotBlank()) {
            components.add(Separator.createInvisible(Separator.Spacing.SMALL))
            components.add(Separator.createDivider(Separator.Spacing.SMALL))
            components.add(TextDisplay.of("-# ${config.footerText}"))
        }

        return components
    }

    /** Nur die Instanz, die an Discord sendet, schreibt die Panel-Nachricht. */
    fun canWriteDiscord(): Boolean = discordGateway.sendsToDiscord()

    /**
     * Brings the ticket message that is already in Discord up to date (after saving the configuration or a
     * category). **Never sends a new message**: without a stored message ID nothing happens — a new message only
     * comes from [sendOrUpdateMessage], the explicit button. Never throws; the result says what happened.
     */
    fun refreshPanelMessage(categories: List<TicketCategory>): PanelMessageResult {
        if (!canWriteDiscord()) return PanelMessageResult.NOT_SENDING
        val config = getConfig() ?: return PanelMessageResult.NO_CHANNEL
        if (config.ticketChannelId == 0L) return PanelMessageResult.NO_CHANNEL
        if (config.ticketMessageId == 0L) return PanelMessageResult.NO_MESSAGE
        return try {
            val channel = guild.getTextChannelById(config.ticketChannelId) ?: return PanelMessageResult.CHANNEL_GONE
            if (editPanel(channel, config, categories)) PanelMessageResult.UPDATED else PanelMessageResult.MESSAGE_GONE
        } catch (e: Exception) {
            logger.warn("Ticket message {} not updated: {}", config.ticketMessageId, e.message)
            PanelMessageResult.FAILED
        }
    }

    /**
     * The button "send / update message": updates the stored message, or sends a new one into the ticket channel
     * when there is none (or it was deleted in Discord). Errors of Discord reach the caller.
     */
    fun sendOrUpdateMessage(categories: List<TicketCategory>): PanelMessageOutcome {
        if (!canWriteDiscord()) return PanelMessageOutcome(PanelMessageResult.NOT_SENDING)
        val config = getConfig() ?: return PanelMessageOutcome(PanelMessageResult.NO_CHANNEL)
        if (config.ticketChannelId == 0L) return PanelMessageOutcome(PanelMessageResult.NO_CHANNEL)
        val channel = guild.getTextChannelById(config.ticketChannelId) ?: run {
            logger.warn("Ticket channel {} not found", config.ticketChannelId)
            return PanelMessageOutcome(PanelMessageResult.CHANNEL_GONE)
        }
        if (config.ticketMessageId != 0L && editPanel(channel, config, categories)) {
            return PanelMessageOutcome(PanelMessageResult.UPDATED, config.ticketMessageId)
        }
        val messageId = sendPanel(channel, config, categories)
        logger.info("Ticket message sent: ID {}", messageId)
        return PanelMessageOutcome(PanelMessageResult.SENT, messageId)
    }

    /** Edits the stored message; `false` (and the ID forgotten) when Discord no longer has it. */
    private fun editPanel(channel: TextChannel, config: TicketSystemConfig, categories: List<TicketCategory>): Boolean {
        val editData = MessageEditBuilder()
            .setReplace(true)
            .useComponentsV2()
            .setComponents(panelContainer(config, categories))
            .build()
        return try {
            channel.editMessageById(config.ticketMessageId, editData).complete()
            true
        } catch (e: ErrorResponseException) {
            if (e.errorResponse != ErrorResponse.UNKNOWN_MESSAGE) throw e
            logger.info("Ticket message {} is gone in Discord, ID forgotten", config.ticketMessageId)
            config.ticketMessageId = 0L
            saveConfig(config)
            false
        }
    }

    private fun sendPanel(channel: TextChannel, config: TicketSystemConfig, categories: List<TicketCategory>): Long {
        val message = channel.sendMessage("").useComponentsV2().setComponents(panelContainer(config, categories)).complete()
        config.ticketMessageId = message.idLong
        saveConfig(config)
        return message.idLong
    }
}

/** What happened to the ticket message in Discord; each value has a text `discord-admin.ticket.message.<name>`. */
enum class PanelMessageResult {
    /** The existing message was edited. */
    UPDATED,
    /** A new message was sent (only by the explicit button). */
    SENT,
    /** No message stored yet — saving does not send one. */
    NO_MESSAGE,
    /** No ticket channel chosen: there is no ticket message. */
    NO_CHANNEL,
    /** This instance does not send to Discord. */
    NOT_SENDING,
    /** The ticket channel is not in Discord (any more). */
    CHANNEL_GONE,
    /** The stored message was deleted in Discord; its ID is forgotten. */
    MESSAGE_GONE,
    /** Discord could not be reached or refused the edit. */
    FAILED;

    val messageKey: String get() = "discord-admin.ticket.message.${name.lowercase().replace('_', '-')}"
}

data class PanelMessageOutcome(val result: PanelMessageResult, val messageId: Long? = null)
