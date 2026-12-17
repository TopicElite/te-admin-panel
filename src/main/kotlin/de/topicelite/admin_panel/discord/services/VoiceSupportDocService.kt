package de.topicelite.admin_panel.discord.services

import de.topicelite.admin_panel.discord.DiscordId
import de.topicelite.admin_panel.discord.discordId
import de.topicelite.admin_panel.discord.gateway.ChannelBindingEvent
import de.topicelite.admin_panel.discord.gateway.DiscordBindingService
import de.topicelite.admin_panel.discord.gateway.DiscordGateway
import de.topicelite.admin_panel.discord.repositories.VoiceSupportParticipantRepository
import de.topicelite.admin_panel.discord.texts.BotTexts
import de.topicelite.admin_panel.entities.User
import de.topicelite.admin_panel.entities.UserNote
import de.topicelite.admin_panel.services.database.UserNoteService
import de.topicelite.admin_panel.services.database.UserService
import de.topicelite.admin_panel.services.database.WebUserService
import de.topicelite.admin_panel.utils.logger
import de.topicelite.admin_panel.utils.replyEphemeral
import net.dv8tion.jda.api.components.label.Label
import net.dv8tion.jda.api.components.radiogroup.RadioGroup
import net.dv8tion.jda.api.components.radiogroup.RadioGroupOption
import net.dv8tion.jda.api.components.selections.EntitySelectMenu
import net.dv8tion.jda.api.components.selections.SelectMenu
import net.dv8tion.jda.api.components.textinput.TextInput
import net.dv8tion.jda.api.components.textinput.TextInputStyle
import net.dv8tion.jda.api.entities.Guild
import net.dv8tion.jda.api.entities.Member
import net.dv8tion.jda.api.entities.Message
import net.dv8tion.jda.api.events.interaction.ModalInteractionEvent
import net.dv8tion.jda.api.events.interaction.component.ButtonInteractionEvent
import net.dv8tion.jda.api.modals.Modal
import org.springframework.stereotype.Service

/** Values from the documentation modal, already validated. */
data class VoiceSupportDoc(val topic: String, val result: String, val details: String)

/**
 * Voice support documentation: "Doku" button on the waiting room message, modal, per selected player
 * one `UserNote` with a **fixed line format** ([noteText]) and a message in the team's documentation
 * channel. Supporters only, checked on opening **and** on submit.
 * Details: `docs/handbook/team.md#support-activity`.
 */
@Service
class VoiceSupportDocService(
    private val userService: UserService,
    private val userNoteService: UserNoteService,
    private val webUserService: WebUserService,
    private val voiceSupportParticipantRepository: VoiceSupportParticipantRepository,
    private val discordGateway: DiscordGateway,
    private val discordBindingService: DiscordBindingService,
    private val bot: BotTexts,
) {
    /** Throws `DiscordUnavailableException` while the bot is not connected. */
    private val guild: Guild get() = discordGateway.requireGuild()

    private val logger = logger()

    companion object {
        const val PREFIX = "modal_documentation-"

        const val TOPIC = "topic"
        const val RESULT = "result"
        const val DETAILS = "details"
        const val PLAYERS = "players"
        /** Field IDs of the old form (two text fields), only recognized, no longer built. */
        private const val LEGACY_REASON = "reason"
        private const val LEGACY_RESULT = "result"

        /** Fixed values of the radio options, stored as such in the note (for evaluation); [optionLabel] is shown. */
        val TOPICS = listOf("Frage", "Bug", "Erstattung", "Regelverstoß", "Entbannung", "Sonstiges")
        val RESULTS = listOf("Gelöst", "Teilweise gelöst", "Weitergeleitet", "Ticket nötig", "Sanktion")
        const val DETAILS_MIN = 10
        const val DETAILS_MAX = 1500
        private const val COPY_TEXT_MAX = 1500

        /** `modal_documentation-1-2` -> (1, 2); `null` for a foreign or broken ID. */
        fun parseId(id: String): Pair<DiscordId, Long>? {
            if (!id.startsWith(PREFIX)) return null
            val parts = id.removePrefix(PREFIX).split("-")
            val affected = DiscordId.parse(parts.getOrNull(0)) ?: return null
            val channel = parts.getOrNull(1)?.toLongOrNull() ?: return null
            return affected to channel
        }

        /** At most 5 elements (Discord): topic, result, details, players. [playerIds] are cut to 25. */
        fun buildModal(modalId: String, playerIds: List<Long>, bot: BotTexts): Modal {
            val defaults = playerIds.distinct().take(SelectMenu.OPTIONS_MAX_AMOUNT)
            val players = EntitySelectMenu.create(PLAYERS, EntitySelectMenu.SelectTarget.USER)
                .setPlaceholder(bot.get("bot.support.doc.players-placeholder"))
                .setRequiredRange(1, SelectMenu.OPTIONS_MAX_AMOUNT)
                .setRequired(true)
                .setDefaultValues(defaults.map { EntitySelectMenu.DefaultValue.user(it) })
                .build()
            return Modal.create(modalId, bot.get("bot.support.doc.title"))
                .addComponents(
                    Label.of(bot.get("bot.support.doc.topic"), radio(TOPIC, TOPICS, bot)),
                    Label.of(bot.get("bot.support.doc.result"), radio(RESULT, RESULTS, bot)),
                    Label.of(
                        bot.get("bot.support.doc.details"), bot.get("bot.support.doc.details-hint"),
                        TextInput.create(DETAILS, TextInputStyle.PARAGRAPH)
                            .setRequired(true)
                            .setRequiredRange(DETAILS_MIN, DETAILS_MAX)
                            .build()
                    ),
                    Label.of(bot.get("bot.support.doc.players"), bot.get("bot.support.doc.players-hint"), players),
                )
                .build()
        }

        private fun radio(id: String, options: List<String>, bot: BotTexts): RadioGroup =
            RadioGroup.create(id)
                .addOptions(options.map { RadioGroupOption.of(optionLabel(it, bot), it) })
                .setRequired(true)
                .build()

        /** Display name of a value from [TOPICS]/[RESULTS] in the system language; unknown values stay as they are. */
        fun optionLabel(value: String, bot: BotTexts): String = when (value) {
            "Frage" -> bot.get("bot.support.doc.topic.question")
            "Bug" -> bot.get("bot.support.doc.topic.bug")
            "Erstattung" -> bot.get("bot.support.doc.topic.refund")
            "Regelverstoß" -> bot.get("bot.support.doc.topic.rule-violation")
            "Entbannung" -> bot.get("bot.support.doc.topic.unban")
            "Sonstiges" -> bot.get("bot.support.doc.topic.other")
            "Gelöst" -> bot.get("bot.support.doc.result.solved")
            "Teilweise gelöst" -> bot.get("bot.support.doc.result.partly-solved")
            "Weitergeleitet" -> bot.get("bot.support.doc.result.forwarded")
            "Ticket nötig" -> bot.get("bot.support.doc.result.ticket-needed")
            "Sanktion" -> bot.get("bot.support.doc.result.sanction")
            else -> value
        }

        /** Validates the input; result: the documentation or an error message in the system language. */
        fun resolve(topic: String?, result: String?, details: String?, bot: BotTexts): Result<VoiceSupportDoc> = when {
            topic == null || topic !in TOPICS -> Result.failure(IllegalArgumentException(bot.get("bot.support.doc.choose-topic")))
            result == null || result !in RESULTS -> Result.failure(IllegalArgumentException(bot.get("bot.support.doc.choose-result")))
            details == null || details.length < DETAILS_MIN ->
                Result.failure(IllegalArgumentException(bot.get("bot.support.doc.details-too-short", DETAILS_MIN)))
            else -> Result.success(VoiceSupportDoc(topic, result, details.take(DETAILS_MAX)))
        }

        /** Text of the `UserNote`: fixed format, one item per line, so notes can be evaluated later. */
        fun noteText(doc: VoiceSupportDoc, playerNames: List<String>, otherSupporterNames: List<String>): String = buildString {
            append("Support Gespräch:")
            append("\nAnliegen: ").append(doc.topic)
            append("\nErgebnis: ").append(doc.result)
            append("\nDetails: ").append(doc.details)
            if (playerNames.size > 1) append("\nBeteiligte Spieler: ").append(playerNames.joinToString(", "))
            if (otherSupporterNames.isNotEmpty()) append("\nWeitere Supporter: ").append(otherSupporterNames.joinToString(", "))
        }
    }

    /** Team role (cache) or active panel supporter (COUNT query), like `VoiceChannelListener`. */
    private fun isSupporter(member: Member?): Boolean {
        member ?: return false
        if (discordBindingService.isTeam(member)) return true
        return webUserService.isActiveSupporter(member.discordId)
    }

    /** "Doku" button -> modal. Before `replyModal` only the permission check and the channel's participants (one query). */
    fun showModal(event: ButtonInteractionEvent) {
        val (affectedId, channelId) = parseId(event.componentId)
            ?: return event.replyEphemeral(bot.get("bot.support.doc.invalid-button"))
        if (!isSupporter(event.member))
            return event.replyEphemeral(bot.get("bot.support.doc.only-supporters"))

        val detectedPlayers = voiceSupportParticipantRepository.findByChannelIdLong(channelId)
            .filter { !it.isSupporter }
            .map { it.discordIdLong }
        val modal = try {
            buildModal(event.componentId, listOf(affectedId.value) + detectedPlayers, bot)
        } catch (e: Exception) {
            logger.error("Voice support doc: could not build modal: {}", e.message)
            return event.replyEphemeral(bot.get("bot.support.doc.form-failed"))
        }
        event.replyModal(modal).queue()
    }

    /**
     * Submits the modal: `deferReply` right away, then checks permissions again, stores one note per
     * selected player and reports the documentation in the team channel. Players without a database entry
     * are named in the reply instead of skipped silently.
     */
    fun submit(event: ModalInteractionEvent) {
        event.deferReply(true).queue()
        val reply = { text: String -> event.hook.sendMessage(text).queue() }
        val (_, channelId) = parseId(event.modalId) ?: return reply(bot.get("bot.support.doc.invalid-modal"))
        if (!isSupporter(event.member)) return reply(bot.get("bot.support.doc.only-supporters"))
        legacyFormReply(event)?.let { return reply(it) }

        val doc = resolve(
            topic = TicketCommandModals.text(event, TOPIC),
            result = TicketCommandModals.text(event, RESULT),
            details = TicketCommandModals.text(event, DETAILS),
            bot = bot,
        ).getOrElse { return reply(it.message ?: bot.get("bot.support.doc.invalid-input")) }

        val playerIds = TicketCommandModals.selectedIds(event, PLAYERS).distinct()
        if (playerIds.isEmpty()) return reply(bot.get("bot.support.doc.choose-player"))
        val playerNames = playerNames(event, playerIds)

        val fromUser = userService.getUserByDiscordIdLong(event.user.discordId)
            ?: return reply(bot.get("bot.support.doc.not-in-database"))

        val supporters = voiceSupportParticipantRepository.findByChannelIdLong(channelId)
            .filter { it.isSupporter }
            .map { it.discordIdLong }
            .distinct()
        val otherSupporterNames = supporters
            .filter { it != event.user.idLong }
            .mapNotNull { guild.getMemberById(it)?.effectiveName }

        val note = noteText(doc, playerNames, otherSupporterNames)
        val missing = saveNotes(playerIds.zip(playerNames), fromUser, note)

        postToTeamChannel(event, doc, playerIds, supporters)
        reply(savedText(playerIds.size - missing.size, missing).take(Message.MAX_CONTENT_LENGTH))
    }

    /**
     * An old form (text fields `reason`/`result`) with the same ID that stayed open across an update: asks
     * to reopen it, with the text to copy, instead of saving half. `null` = new form.
     */
    private fun legacyFormReply(event: ModalInteractionEvent): String? {
        if (event.getValue(TOPIC) != null || event.getValue(LEGACY_REASON) == null) return null
        val typed = TicketCommandModals.text(event, LEGACY_REASON).orEmpty() + "\n" +
            TicketCommandModals.text(event, LEGACY_RESULT).orEmpty()
        return bot.get("bot.support.doc.legacy-form") +
            "\n\n" + bot.get("bot.support.doc.copy-text") + "\n```\n${typed.replace("```", "'''").take(COPY_TEXT_MAX)}\n```"
    }

    private fun playerNames(event: ModalInteractionEvent, playerIds: List<Long>): List<String> {
        val selectedUsers = event.getValue(PLAYERS)?.asMentions?.users.orEmpty().associateBy { it.idLong }
        return playerIds.map { id -> guild.getMemberById(id)?.effectiveName ?: selectedUsers[id]?.name ?: id.toString() }
    }

    /** One note per player; returns the names of players without a note. */
    private fun saveNotes(players: List<Pair<Long, String>>, fromUser: User, note: String): List<String> =
        players.mapNotNull { (id, name) ->
            val affected = DiscordId.orNull(id)?.let(userService::getUserByDiscordIdLong) ?: return@mapNotNull name
            try {
                userNoteService.save(UserNote(affected, fromUser, note))
                null
            } catch (e: Exception) {
                logger.warn("Voice support doc: note for {} not saved: {}", id, e.message)
                name
            }
        }

    private fun savedText(saved: Int, missing: List<String>): String = buildString {
        append(bot.get("bot.support.doc.saved", saved))
        if (missing.isNotEmpty()) append("\n").append(bot.get("bot.support.doc.missing", missing.joinToString(", ")))
    }

    /**
     * Message in the channel bound to "voice support documentation" ([ChannelBindingEvent.VOICE_SUPPORT_DOCS]);
     * unbound = only the note in the record. Mentions are display only; details are free text, hence no pings.
     */
    private fun postToTeamChannel(event: ModalInteractionEvent, doc: VoiceSupportDoc, playerIds: List<Long>, supporters: List<Long>) {
        val channel = discordBindingService.textChannel(ChannelBindingEvent.VOICE_SUPPORT_DOCS) ?: return
        val supporterMentions = (supporters.ifEmpty { listOf(event.user.idLong) }).joinToString(", ") { "<@$it>" }
        val text = bot.get(
            "bot.support.doc.team-post",
            supporterMentions,
            playerIds.joinToString(", ") { "<@$it>" },
            optionLabel(doc.topic, bot),
            optionLabel(doc.result, bot),
            doc.details,
        )
        channel.sendMessage(text.take(Message.MAX_CONTENT_LENGTH))
            .setAllowedMentions(emptyList())
            .queue(null) { logger.warn("Voice support doc: message in team channel not sent: {}", it.message) }
    }
}
