package de.topicelite.admin_panel.discord.services

import de.topicelite.admin_panel.discord.DiscordId
import de.topicelite.admin_panel.discord.discordId
import de.topicelite.admin_panel.discord.texts.BotTexts
import net.dv8tion.jda.api.components.Component
import net.dv8tion.jda.api.components.attachmentupload.AttachmentUpload
import net.dv8tion.jda.api.components.checkboxgroup.CheckboxGroup
import net.dv8tion.jda.api.components.label.Label
import net.dv8tion.jda.api.components.radiogroup.RadioGroup
import net.dv8tion.jda.api.components.radiogroup.RadioGroupOption
import net.dv8tion.jda.api.components.selections.SelectOption
import net.dv8tion.jda.api.components.selections.StringSelectMenu
import net.dv8tion.jda.api.components.textdisplay.TextDisplay
import net.dv8tion.jda.api.components.textinput.TextInput
import net.dv8tion.jda.api.components.textinput.TextInputStyle
import net.dv8tion.jda.api.entities.Message
import net.dv8tion.jda.api.interactions.FileType
import net.dv8tion.jda.api.interactions.modals.ModalInteraction
import net.dv8tion.jda.api.modals.Modal

/**
 * Modals for `/mod` and the context menus "Discord sanction", "Sanction" and "Add note" (prefix `te_mod_`).
 * Plain logic without Spring, evaluated in [DiscordModerationService]; texts in the system language ([BotTexts]).
 *
 * Höchstens 5 Elemente je Modal ([Modal.MAX_COMPONENTS]): Die Kontextmenüs kennen die Art beim Bauen
 * noch nicht, deshalb steckt sie **mit** der Dauer in einer Radio-Gruppe ([actionOptions]) und die
 * Bann-Bestätigung wird erst beim Absenden geprüft.
 */
object DiscordSanctionModals {

    const val PREFIX = "te_mod_"
    private const val SANCTION_PREFIX = "te_mod_s_"
    private const val NOTE_PREFIX = "te_mod_n_"

    // Custom-IDs der Komponenten
    const val TEMPLATE = "template"
    const val REASON = "reason"
    const val DURATION = "duration"
    const val DELETE_MESSAGES = "delete_messages"
    const val ACTION = "action"
    const val CONFIRM = "confirm"
    const val EVIDENCE = "evidence"
    const val NOTE_KIND = "note_kind"
    const val NOTE_TEXT = "note_text"

    /** Gesamtlänge des Grunds (Vorlage + Freitext). */
    const val REASON_MAX = 400
    const val NOTE_TEXT_MAX = 2000
    /** Nachrichtenauszug im Modal „Sanktionieren“ (Infotext). */
    const val MESSAGE_SNIPPET_MAX = 900

    const val TEMPLATE_OTHER = "other"
    private const val CONFIRM_VALUE = "yes"
    const val NOTE_KIND_NORMAL = "normal"
    const val NOTE_KIND_ANALYSE = "analyse"
    private const val ACTION_TIMEOUT_PREFIX = "timeout_"
    private const val ACTION_BAN_PREFIX = "ban_"

    /**
     * Reason templates (value = fixed id). Label and description come from `bot.mod.template.<id>` in the
     * system language; the label starts the stored reason. [TEMPLATE_OTHER] needs a free text.
     */
    val REASON_TEMPLATES: List<String> = listOf("spam", "insult", "advertising", "raid", "nsfw", "harassment", TEMPLATE_OTHER)

    /** Free text short enough for "<template>: <free text>" to fit into [REASON_MAX] (template labels stay below 20 characters). */
    const val FREE_TEXT_MAX: Int = REASON_MAX - 22

    /** Timeout steps in minutes; labels `bot.mod.duration.<minutes>`. */
    val DURATIONS: List<Long> = listOf(10L, 60L, 360L, 1440L, 4320L, 10080L, 20160L, 40320L)
    const val DEFAULT_DURATION_MINUTES = 10080L

    /** Discord's limit for "delete messages" with a ban: 7 days. */
    const val MAX_DELETE_MESSAGE_HOURS = 168

    /** "Delete messages" with a ban, in hours; labels `bot.mod.delete.<hours>`. */
    val DELETE_MESSAGE_OPTIONS: List<Int> = listOf(0, 1, 24, MAX_DELETE_MESSAGE_HOURS)

    enum class Kind(val id: String) {
        TIMEOUT("timeout"),
        TIMEOUT_REMOVE("timeoutaufheben"),
        BAN("bann"),
        UNBAN("entbannen"),
        /** Kontextmenü: Art + Dauer aus der Radio-Gruppe [ACTION]. */
        CONTEXT("ctx");

        companion object {
            fun ofId(id: String): Kind? = entries.firstOrNull { it.id == id }
        }
    }

    /** Zerlegte Modal-ID einer Sanktion. [messageChannelIdLong]/[messageIdLong] nur bei „Sanktionieren“. */
    data class SanctionModalId(
        val kind: Kind,
        val target: DiscordId,
        val messageChannelIdLong: Long? = null,
        val messageIdLong: Long? = null,
    )

    /** Gewählte Sanktion: Timeout mit [minutes] oder Bann mit [deleteMessageHours]. */
    data class SanctionChoice(val ban: Boolean, val minutes: Long = 0, val deleteMessageHours: Int = 0)

    fun sanctionModalId(kind: Kind, target: DiscordId, message: Message? = null): String =
        if (message != null) "$SANCTION_PREFIX${kind.id}_${target}_${message.channelIdLong}_${message.idLong}"
        else "$SANCTION_PREFIX${kind.id}_$target"

    fun noteModalId(target: DiscordId) = "$NOTE_PREFIX$target"

    fun parseSanctionModalId(modalId: String): SanctionModalId? {
        if (!modalId.startsWith(SANCTION_PREFIX)) return null
        val parts = modalId.removePrefix(SANCTION_PREFIX).split('_')
        val kind = Kind.ofId(parts.getOrNull(0) ?: return null) ?: return null
        val target = DiscordId.parse(parts.getOrNull(1)) ?: return null
        return SanctionModalId(kind, target, parts.getOrNull(2)?.toLongOrNull(), parts.getOrNull(3)?.toLongOrNull())
    }

    fun parseNoteModalId(modalId: String): DiscordId? =
        if (modalId.startsWith(NOTE_PREFIX)) DiscordId.parse(modalId.removePrefix(NOTE_PREFIX)) else null

    /** `/mod timeout`: template, free text, duration, evidence (4 components). */
    fun timeoutModal(bot: BotTexts, target: DiscordId, targetName: String): Modal =
        Modal.create(sanctionModalId(Kind.TIMEOUT, target), title(bot.get("bot.mod.title.timeout"), targetName))
            .addComponents(
                templateLabel(bot),
                reasonLabel(bot),
                Label.of(bot.get("bot.mod.duration.label"), RadioGroup.create(DURATION)
                    .addOptions(DURATIONS.map { minutes ->
                        RadioGroupOption.of(durationLabel(bot, minutes), minutes.toString(), null, minutes == DEFAULT_DURATION_MINUTES)
                    })
                    .setRequired(true)
                    .build()),
                evidenceLabel(bot),
            )
            .build()

    /** `/mod ban`: template, free text, delete messages, required confirmation, evidence (5 components). */
    fun banModal(bot: BotTexts, target: DiscordId, targetName: String): Modal =
        Modal.create(sanctionModalId(Kind.BAN, target), title(bot.get("bot.mod.title.ban"), targetName))
            .addComponents(
                templateLabel(bot),
                reasonLabel(bot),
                Label.of(bot.get("bot.mod.delete.label"), RadioGroup.create(DELETE_MESSAGES)
                    .addOptions(DELETE_MESSAGE_OPTIONS.map { hours ->
                        RadioGroupOption.of(bot.get("bot.mod.delete.$hours"), hours.toString(), null, hours == 0)
                    })
                    .setRequired(true)
                    .build()),
                confirmLabel(bot, required = true),
                evidenceLabel(bot),
            )
            .build()

    /** `/mod timeout-remove` and `/mod unban`: only the required reason. */
    fun revokeModal(bot: BotTexts, kind: Kind, target: DiscordId, targetName: String): Modal {
        val what = bot.get(if (kind == Kind.UNBAN) "bot.mod.title.unban" else "bot.mod.title.timeout-remove")
        return Modal.create(sanctionModalId(kind, target), title(what, targetName))
            .addComponents(
                Label.of(bot.get("bot.mod.reason.label"), bot.get("bot.mod.reason.revoke-description"),
                    TextInput.create(REASON, TextInputStyle.PARAGRAPH)
                        .setRequired(true)
                        .setRequiredRange(1, REASON_MAX)
                        .build())
            )
            .build()
    }

    /**
     * Context menus "Discord sanction" (user) and "Sanction" (message). With [message]: an excerpt of
     * the message as info text and **no** upload — the message itself is the evidence. Without: upload
     * instead of the info text. 5 components either way.
     */
    fun contextModal(bot: BotTexts, target: DiscordId, targetName: String, allowTimeout: Boolean, allowBan: Boolean, message: Message?): Modal {
        val builder = Modal.create(sanctionModalId(Kind.CONTEXT, target, message), title(bot.get("bot.mod.title.sanction"), targetName))
        if (message != null) builder.addComponents(TextDisplay.of(messageSnippet(bot, message)))
        builder.addComponents(
            Label.of(bot.get("bot.mod.action.label"), bot.get("bot.mod.action.description"), RadioGroup.create(ACTION)
                .addOptions(actionOptions(bot, allowTimeout, allowBan))
                .setRequired(true)
                .build()),
            templateLabel(bot),
            reasonLabel(bot),
            confirmLabel(bot, required = false),
        )
        if (message == null) builder.addComponents(evidenceLabel(bot))
        return builder.build()
    }

    /** "Add note": kind (only with the analysis permission, otherwise a normal note), text, attachments. */
    fun noteModal(bot: BotTexts, target: DiscordId, targetName: String, allowAnalyse: Boolean): Modal {
        val builder = Modal.create(noteModalId(target), title(bot.get("bot.mod.title.note"), targetName))
        if (allowAnalyse) {
            builder.addComponents(Label.of(bot.get("bot.mod.note.kind.label"), RadioGroup.create(NOTE_KIND)
                .addOption(bot.get("bot.mod.note.kind.normal"), NOTE_KIND_NORMAL, bot.get("bot.mod.note.kind.normal.description"), true)
                .addOption(bot.get("bot.mod.note.kind.analysis"), NOTE_KIND_ANALYSE, bot.get("bot.mod.note.kind.analysis.description"), false)
                .setRequired(true)
                .build()))
        }
        builder.addComponents(
            Label.of(bot.get("bot.mod.note.text.label"), TextInput.create(NOTE_TEXT, TextInputStyle.PARAGRAPH)
                .setRequired(true)
                .setRequiredRange(1, NOTE_TEXT_MAX)
                .build()),
            Label.of(bot.get("bot.mod.note.attachments.label"), bot.get("bot.mod.note.attachments.description", AttachmentUpload.MAX_UPLOADS.toString()), uploadComponent()),
        )
        return builder.build()
    }

    private fun title(what: String, targetName: String) = "$what: $targetName".take(Modal.MAX_TITLE_LENGTH)

    /** Label of a reason template in the system language; it also starts the stored reason. */
    fun templateText(bot: BotTexts, id: String): String = bot.get("bot.mod.template.$id")

    private fun templateLabel(bot: BotTexts) = Label.of(bot.get("bot.mod.reason.label"), StringSelectMenu.create(TEMPLATE)
        .addOptions(REASON_TEMPLATES.map { id -> SelectOption.of(templateText(bot, id), id).withDescription(bot.get("bot.mod.template.$id.description")) })
        .setPlaceholder(bot.get("bot.mod.reason.placeholder"))
        .setRequiredRange(1, 1)
        .setRequired(true)
        .build())

    private fun reasonLabel(bot: BotTexts) = Label.of(bot.get("bot.mod.details.label"), bot.get("bot.mod.details.description", templateText(bot, TEMPLATE_OTHER)),
        TextInput.create(REASON, TextInputStyle.PARAGRAPH)
            .setRequired(false)
            .setMaxLength(FREE_TEXT_MAX)
            .build())

    /** Required tick as a `CheckboxGroup` with one option — Discord cannot make a single checkbox required. */
    private fun confirmLabel(bot: BotTexts, required: Boolean) = Label.of(
        bot.get("bot.mod.confirm.label"),
        bot.get(if (required) "bot.mod.confirm.required" else "bot.mod.confirm.optional"),
        CheckboxGroup.create(CONFIRM)
            .addOption(bot.get("bot.mod.confirm.option"), CONFIRM_VALUE)
            .setRequiredRange(if (required) 1 else 0, 1)
            .setRequired(required)
            .build(),
    )

    private fun evidenceLabel(bot: BotTexts) =
        Label.of(bot.get("bot.mod.evidence.label"), bot.get("bot.mod.evidence.description"), uploadComponent())

    private fun uploadComponent(): AttachmentUpload = AttachmentUpload.create(EVIDENCE)
        .setRequiredRange(0, AttachmentUpload.MAX_UPLOADS)
        .setRequired(false)
        .setFileTypes(listOf(FileType.IMAGE, FileType.VIDEO))
        .build()

    /** Kind and duration in one group (at most 10 options, Discord's limit). */
    private fun actionOptions(bot: BotTexts, allowTimeout: Boolean, allowBan: Boolean): List<RadioGroupOption> {
        val options = mutableListOf<RadioGroupOption>()
        if (allowTimeout) DURATIONS.forEach { minutes ->
            options += RadioGroupOption.of(bot.get("bot.mod.action.timeout", durationLabel(bot, minutes)), "$ACTION_TIMEOUT_PREFIX$minutes")
        }
        if (allowBan) {
            options += RadioGroupOption.of(bot.get("bot.mod.action.ban"), "${ACTION_BAN_PREFIX}0", bot.get("bot.mod.action.ban.description"))
            options += RadioGroupOption.of(bot.get("bot.mod.action.ban-delete"), "${ACTION_BAN_PREFIX}24", bot.get("bot.mod.action.ban-delete.description"))
        }
        return options.take(RadioGroup.OPTIONS_MAX_AMOUNT)
    }

    /** Info text in the modal "Sanction": author, channel, text as a quote (shortened). */
    fun messageSnippet(bot: BotTexts, message: Message): String {
        val content = message.contentRaw.trim()
        val body = if (content.isBlank()) bot.get("bot.mod.snippet.no-text")
        else TicketModalForm.shorten(content, MESSAGE_SNIPPET_MAX).lines().joinToString("\n") { "> $it" }
        val files = if (message.attachments.isNotEmpty()) "\n" + bot.get("bot.mod.snippet.attachments", message.attachments.size) else ""
        return bot.get("bot.mod.snippet.header", message.author.id, message.channelId) + "\n$body$files"
    }

    /** Text eines Textfelds bzw. Wert einer Radio-Gruppe, getrimmt; `null` = leer oder nicht vorhanden. */
    fun text(event: ModalInteraction, customId: String): String? {
        val mapping = event.getValue(customId) ?: return null
        return runCatching { mapping.asOptionalString }.getOrNull()?.trim()?.ifBlank { null }
    }

    fun selectedValues(event: ModalInteraction, customId: String): List<String> {
        val mapping = event.getValue(customId) ?: return emptyList()
        return runCatching { mapping.asStringList }.getOrDefault(emptyList())
    }

    fun attachments(event: ModalInteraction, customId: String): List<Message.Attachment> {
        val mapping = event.getValue(customId) ?: return emptyList()
        return if (mapping.type == Component.Type.FILE_UPLOAD) mapping.asAttachmentList else emptyList()
    }

    fun confirmed(event: ModalInteraction): Boolean = CONFIRM_VALUE in selectedValues(event, CONFIRM)

    /** Reason from template and free text, in the system language. Result: the reason or a message for the member. */
    fun resolveReason(bot: BotTexts, template: String?, freeText: String?): Result<String> {
        if (template == null || template !in REASON_TEMPLATES) {
            return Result.failure(IllegalArgumentException(bot.get("bot.mod.reason.missing")))
        }
        if (template == TEMPLATE_OTHER) {
            return if (freeText == null) Result.failure(IllegalArgumentException(bot.get("bot.mod.reason.other-missing", templateText(bot, TEMPLATE_OTHER), bot.get("bot.mod.details.label"))))
            else Result.success(freeText.take(REASON_MAX))
        }
        val label = templateText(bot, template)
        return Result.success((if (freeText == null) label else "$label: $freeText").take(REASON_MAX))
    }

    /** Wert der Radio-Gruppe [ACTION] → Sanktion; `null` bei unbekanntem Wert. */
    fun parseAction(value: String?): SanctionChoice? = when {
        value == null -> null
        value.startsWith(ACTION_TIMEOUT_PREFIX) -> value.removePrefix(ACTION_TIMEOUT_PREFIX).toLongOrNull()
            ?.takeIf { it in DURATIONS }
            ?.let { SanctionChoice(ban = false, minutes = it) }
        value.startsWith(ACTION_BAN_PREFIX) -> value.removePrefix(ACTION_BAN_PREFIX).toIntOrNull()
            ?.takeIf { it in 0..MAX_DELETE_MESSAGE_HOURS }
            ?.let { SanctionChoice(ban = true, deleteMessageHours = it) }
        else -> null
    }

    fun durationLabel(bot: BotTexts, minutes: Long): String =
        if (minutes in DURATIONS) bot.get("bot.mod.duration.$minutes") else bot.get("bot.mod.duration.minutes", minutes.toString())
}
