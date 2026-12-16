package de.topicelite.admin_panel.discord.services

import de.topicelite.admin_panel.discord.DiscordId
import de.topicelite.admin_panel.discord.discordId
import de.topicelite.admin_panel.discord.texts.BotTexts
import de.topicelite.admin_panel.time.SystemTime
import de.topicelite.admin_panel.time.utcNow
import de.topicelite.admin_panel.discord.entities.TicketCategory
import net.dv8tion.jda.api.components.Component
import net.dv8tion.jda.api.components.attachmentupload.AttachmentUpload
import net.dv8tion.jda.api.components.checkboxgroup.CheckboxGroup
import net.dv8tion.jda.api.components.label.Label
import net.dv8tion.jda.api.components.radiogroup.RadioGroup
import net.dv8tion.jda.api.components.radiogroup.RadioGroupOption
import net.dv8tion.jda.api.components.selections.EntitySelectMenu
import net.dv8tion.jda.api.components.selections.SelectMenu
import net.dv8tion.jda.api.components.selections.SelectOption
import net.dv8tion.jda.api.components.selections.StringSelectMenu
import net.dv8tion.jda.api.components.textinput.TextInput
import net.dv8tion.jda.api.components.textinput.TextInputStyle
import net.dv8tion.jda.api.entities.Member
import net.dv8tion.jda.api.entities.Message
import net.dv8tion.jda.api.interactions.modals.ModalInteraction
import net.dv8tion.jda.api.modals.Modal
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.format.DateTimeFormatter

/** Ein User oder eine Rolle, die im Ticket-Kanal eingetragen ist — Auswahl im Entfernen-Modal. */
data class TicketParticipant(val id: Long, val isRole: Boolean, val label: String, val description: String)

/**
 * Modals der `/ticket`-Unterbefehle: bauen, Modal-ID `ticket_cmd_<unterbefehl>_<channelId>` zerlegen,
 * Eingaben lesen. Reine Logik — die Handler stehen in [TicketCommandService].
 */
object TicketCommandModals {

    const val PREFIX = "ticket_cmd_"

    /** Custom-IDs der Komponenten im Modal. */
    const val USERS = "users"
    const val ROLES = "roles"
    const val TARGETS = "targets"
    const val USER = "user"
    const val REASON = "reason"
    const val NAME = "name"
    const val CATEGORY = "category"
    const val PRESET = "preset"
    const val CUSTOM_TIME = "custom_time"
    const val CLOSE_TYPE = "close_type"
    const val CONFIRM = "confirm"
    const val OPEN_POINTS = "open_points"
    const val APPEAL_TEXT = "appeal_text"
    const val APPEAL_FILES = "appeal_files"

    const val PRESET_CUSTOM = "custom"
    const val CONFIRM_YES = "ja"

    /** Abschlussgründe beim Schließen (Button und `/ticket close`) in der Systemsprache. Text = Wert, steht so in `closedReason`. */
    fun closeTypesBase(bot: BotTexts): List<String> = listOf(
        bot.get("bot.tickets.close-type.solved"),
        bot.get("bot.tickets.close-type.no-response"),
        bot.get("bot.tickets.close-type.duplicate"),
        bot.get("bot.tickets.close-type.wrong-category"),
        closeTypeOther(bot),
    )

    fun closeTypeOther(bot: BotTexts): String = bot.get("bot.tickets.close-type.other")

    /** Nur angeboten, wenn das Ticket an Plane übergeben ist (`PlaneTicketLink`). */
    fun closeTypePlane(bot: BotTexts): String = bot.get("bot.tickets.close-type.plane")
    /** Freitext beim Schließen — zusammen mit dem Abschlussgrund ≤ [CLOSE_REASON_MAX]. */
    const val CLOSE_TEXT_MAX = 200

    /** Einspruch: Button in der Sanktions-Info und Modal heißen beide `ticket_appeal_<discordId>` (getrennte Namensräume). */
    const val APPEAL_PREFIX = "ticket_appeal_"
    const val APPEAL_TEXT_MAX = 2000
    /** Höchstens so viele Dateien im Einspruch (Discord erlaubt 10 je Upload-Feld). */
    const val APPEAL_FILES_MAX = 5
    private const val TARGET_USER_PREFIX = "u:"
    private const val TARGET_ROLE_PREFIX = "r:"

    /** Grund beim Schließen: `Ticket.closedReason` ist eine VARCHAR(255)-Spalte. */
    const val CLOSE_REASON_MAX = 255
    private const val REASON_MAX = 1000
    private const val CLAIM_REASON_MAX = 500
    /** Discords Grenze für Kanalnamen. */
    const val CHANNEL_NAME_MAX = 100
    private const val APPEAL_TEXT_MIN = 20
    private const val CUSTOM_TIME_MAX = 20
    private val AUTOCLOSE_DATE: DateTimeFormatter = DateTimeFormatter.ofPattern("dd.MM.yyyy")
    /** Ein Datum ohne Uhrzeit gilt bis zum Ende des Tages. */
    private val AUTOCLOSE_DATE_TIME: LocalTime = LocalTime.of(23, 59)

    /** Autoclose-Vorgaben: Wert = Kurzform für [parseAutoCloseTime]. */
    private val AUTOCLOSE_PRESET_VALUES = listOf("30m", "6h", "1d", "2d")

    private fun autoClosePresets(bot: BotTexts): List<Pair<String, String>> = listOf(
        bot.get("bot.tickets.modal.autoclose.preset.30m") to "30m",
        bot.get("bot.tickets.modal.autoclose.preset.6h") to "6h",
        bot.get("bot.tickets.modal.autoclose.preset.1d") to "1d",
        bot.get("bot.tickets.modal.autoclose.preset.2d") to "2d",
    )

    fun modalId(subcommand: String, channelId: Long) = "$PREFIX${subcommand}_$channelId"

    fun appealId(discordId: DiscordId) = "$APPEAL_PREFIX$discordId"

    /** `ticket_appeal_123` → 123; `null` bei fremder oder kaputter ID. */
    fun parseAppealId(id: String): DiscordId? =
        if (id.startsWith(APPEAL_PREFIX)) DiscordId.parse(id.removePrefix(APPEAL_PREFIX)) else null

    /** `ticket_cmd_close_123` → (`close`, 123); `null` bei fremder oder kaputter ID. Unterbefehle haben keinen `_`. */
    fun parseModalId(modalId: String): Pair<String, Long>? {
        if (!modalId.startsWith(PREFIX)) return null
        val rest = modalId.removePrefix(PREFIX)
        val subcommand = rest.substringBefore('_', missingDelimiterValue = "")
        val channelId = rest.substringAfter('_', missingDelimiterValue = "").toLongOrNull() ?: return null
        if (subcommand.isBlank()) return null
        return subcommand to channelId
    }

    /** Zwei freiwillige Auswahllisten; dass insgesamt mindestens eins gewählt ist, prüft der Handler. */
    fun addModal(bot: BotTexts, channelId: Long): Modal = Modal.create(modalId("add", channelId), bot.get("bot.tickets.modal.add.title"))
        .addComponents(
            Label.of(
                bot.get("bot.tickets.modal.add.users"), bot.get("bot.tickets.modal.add.users.description"),
                optionalEntitySelect(USERS, EntitySelectMenu.SelectTarget.USER, bot.get("bot.tickets.modal.add.users.placeholder"), SelectMenu.OPTIONS_MAX_AMOUNT),
            ),
            Label.of(
                bot.get("bot.tickets.modal.add.roles"), bot.get("bot.tickets.modal.add.roles.description"),
                optionalEntitySelect(ROLES, EntitySelectMenu.SelectTarget.ROLE, bot.get("bot.tickets.modal.add.roles.placeholder"), SelectMenu.OPTIONS_MAX_AMOUNT),
            ),
        )
        .build()

    private fun optionalEntitySelect(id: String, target: EntitySelectMenu.SelectTarget, placeholder: String, max: Int): EntitySelectMenu =
        EntitySelectMenu.create(id, target)
            .setPlaceholder(placeholder)
            .setRequiredRange(0, max)
            .setRequired(false)
            .build()

    /** Nur die aktuell eingetragenen User/Rollen ([participants], höchstens 25 — Discord-Grenze). */
    fun removeModal(bot: BotTexts, channelId: Long, participants: List<TicketParticipant>, truncated: Boolean): Modal {
        val options = participants.take(SelectMenu.OPTIONS_MAX_AMOUNT).map { p ->
            SelectOption.of(
                p.label.take(SelectOption.LABEL_MAX_LENGTH).ifBlank { p.id.toString() },
                (if (p.isRole) TARGET_ROLE_PREFIX else TARGET_USER_PREFIX) + p.id
            ).withDescription(p.description.take(SelectOption.DESCRIPTION_MAX_LENGTH).ifBlank { null })
        }
        val description = if (truncated) bot.get("bot.tickets.modal.remove.truncated", SelectMenu.OPTIONS_MAX_AMOUNT) else null
        return Modal.create(modalId("remove", channelId), bot.get("bot.tickets.modal.remove.title"))
            .addComponents(
                Label.of(
                    bot.get("bot.tickets.modal.remove.label"), description,
                    StringSelectMenu.create(TARGETS)
                        .addOptions(options)
                        .setPlaceholder(bot.get("bot.tickets.modal.remove.placeholder"))
                        .setRequiredRange(1, options.size)
                        .setRequired(true)
                        .build()
                )
            )
            .build()
    }

    fun claimModal(bot: BotTexts, channelId: Long): Modal = Modal.create(modalId("claim", channelId), bot.get("bot.tickets.modal.claim.title"))
        .addComponents(
            Label.of(
                bot.get("bot.tickets.modal.claim.other"), bot.get("bot.tickets.modal.claim.other.description"),
                optionalEntitySelect(USER, EntitySelectMenu.SelectTarget.USER, bot.get("bot.tickets.modal.claim.placeholder"), 1),
            ),
            Label.of(bot.get("bot.tickets.modal.reason"), bot.get("bot.tickets.modal.optional"), reasonInput(required = false, maxLength = CLAIM_REASON_MAX)),
        )
        .build()

    /** Abschlussgrund als Radio (Pflicht) plus Text — bei „Sonstiges“ verlangt der Handler den Text. */
    fun closeModal(bot: BotTexts, channelId: Long, withPlane: Boolean = false): Modal = Modal.create(modalId("close", channelId), bot.get("bot.tickets.modal.close.title"))
        .addComponents(
            Label.of(
                bot.get("bot.tickets.modal.close.type"),
                RadioGroup.create(CLOSE_TYPE)
                    .addOptions(closeTypes(bot, withPlane).map { RadioGroupOption.of(it, it) })
                    .setRequired(true)
                    .build()
            ),
            Label.of(bot.get("bot.tickets.modal.close.text"), bot.get("bot.tickets.modal.close.text.description"), reasonInput(required = false, maxLength = CLOSE_TEXT_MAX)),
        )
        .build()

    /** Bestätigung als `CheckboxGroup` mit **einer** Option — eine einzelne Checkbox kann Discord nicht verpflichtend machen. */
    fun deleteModal(bot: BotTexts, channelId: Long): Modal = Modal.create(modalId("delete", channelId), bot.get("bot.tickets.modal.delete.title"))
        .addComponents(
            Label.of(
                bot.get("bot.tickets.modal.delete.confirm"), bot.get("bot.tickets.modal.delete.confirm.description"),
                CheckboxGroup.create(CONFIRM)
                    .addOption(bot.get("bot.tickets.modal.delete.confirm.option"), CONFIRM_YES)
                    .setRequiredRange(1, 1)
                    .setRequired(true)
                    .build()
            ),
            Label.of(bot.get("bot.tickets.modal.reason"), bot.get("bot.tickets.modal.optional"), reasonInput(required = false, maxLength = REASON_MAX)),
        )
        .build()

    /** Ersteller lehnt eine Schließanfrage ab (`ticket_cmd_closereject_<channelId>`): Pflicht-Text. */
    fun closeRejectModal(bot: BotTexts, channelId: Long): Modal = Modal.create(modalId("closereject", channelId), bot.get("bot.tickets.modal.close-reject.title"))
        .addComponents(
            Label.of(
                bot.get("bot.tickets.modal.close-reject.label"), bot.get("bot.tickets.modal.close-reject.description"),
                TextInput.create(OPEN_POINTS, TextInputStyle.PARAGRAPH)
                    .setRequired(true)
                    .setRequiredRange(1, REASON_MAX)
                    .build()
            ),
        )
        .build()

    /** Das Upload-Feld ist optional, damit alte Clients ohne Upload-Feld trotzdem durchkommen. */
    fun appealModal(bot: BotTexts, discordId: DiscordId): Modal = Modal.create(appealId(discordId), bot.get("bot.tickets.modal.appeal.title"))
        .addComponents(
            Label.of(
                bot.get("bot.tickets.modal.appeal.text"), bot.get("bot.tickets.modal.appeal.text.description"),
                TextInput.create(APPEAL_TEXT, TextInputStyle.PARAGRAPH)
                    .setRequired(true)
                    .setRequiredRange(APPEAL_TEXT_MIN, APPEAL_TEXT_MAX)
                    .build()
            ),
            Label.of(
                bot.get("bot.tickets.modal.appeal.files"), bot.get("bot.tickets.modal.appeal.files.description", APPEAL_FILES_MAX),
                AttachmentUpload.create(APPEAL_FILES)
                    .setRequiredRange(0, APPEAL_FILES_MAX)
                    .setRequired(false)
                    .build()
            ),
        )
        .build()

    /** reopen / closerequest (closerequest mit Pflicht-Grund, reopen freiwillig). */
    fun reasonModal(bot: BotTexts, subcommand: String, channelId: Long, title: String, required: Boolean, maxLength: Int = REASON_MAX): Modal =
        Modal.create(modalId(subcommand, channelId), title)
            .addComponents(Label.of(bot.get("bot.tickets.modal.reason"), if (required) null else bot.get("bot.tickets.modal.optional"), reasonInput(required, maxLength)))
            .build()

    private fun reasonInput(required: Boolean, maxLength: Int): TextInput =
        TextInput.create(REASON, TextInputStyle.PARAGRAPH)
            .setRequired(required)
            .setMinLength(if (required) 1 else -1)
            .setMaxLength(maxLength)
            .build()

    /** Vorbefüllt mit dem aktuellen Kanalnamen ([currentName] `null`/leer = ohne Vorgabe). */
    fun renameModal(bot: BotTexts, channelId: Long, currentName: String?): Modal {
        val input = TextInput.create(NAME, TextInputStyle.SHORT)
            .setRequired(true)
            .setRequiredRange(1, CHANNEL_NAME_MAX)
            .setPlaceholder(bot.get("bot.tickets.modal.rename.placeholder"))
            .also { builder -> currentName?.take(CHANNEL_NAME_MAX)?.takeIf { it.isNotBlank() }?.let { builder.setValue(it) } }
            .build()
        return Modal.create(modalId("rename", channelId), bot.get("bot.tickets.modal.rename.title"))
            .addComponents(Label.of(bot.get("bot.tickets.modal.rename.label"), bot.get("bot.tickets.modal.rename.description"), input))
            .build()
    }

    /** [categories] ohne die aktuelle Kategorie, höchstens 25 (Discord-Grenze) — der Aufrufer schneidet zu. */
    fun transferModal(bot: BotTexts, channelId: Long, categories: List<TicketCategory>): Modal {
        val options = categories.take(SelectMenu.OPTIONS_MAX_AMOUNT).map { cat ->
            val name = (if (cat.emoji.isNotBlank()) "${cat.emoji} ${cat.label}" else cat.label).trim()
            SelectOption.of(name.take(SelectOption.LABEL_MAX_LENGTH).ifBlank { cat.id.toString() }, cat.id.toString())
        }
        return Modal.create(modalId("transfer", channelId), bot.get("bot.tickets.modal.transfer.title"))
            .addComponents(
                Label.of(
                    bot.get("bot.tickets.modal.transfer.label"), null,
                    StringSelectMenu.create(CATEGORY)
                        .addOptions(options)
                        .setPlaceholder(bot.get("bot.tickets.modal.transfer.placeholder"))
                        .setRequiredRange(1, 1)
                        .setRequired(true)
                        .build()
                )
            )
            .build()
    }

    fun autoCloseModal(bot: BotTexts, channelId: Long): Modal {
        val presets = RadioGroup.create(PRESET)
            .addOptions(autoClosePresets(bot).map { (label, value) -> RadioGroupOption.of(label, value) })
            .addOption(bot.get("bot.tickets.modal.autoclose.custom"), PRESET_CUSTOM, bot.get("bot.tickets.modal.autoclose.custom.description"))
            .setRequired(true)
            .build()
        val custom = TextInput.create(CUSTOM_TIME, TextInputStyle.SHORT)
            .setRequired(false)
            .setMaxLength(CUSTOM_TIME_MAX)
            .setPlaceholder(bot.get("bot.tickets.modal.autoclose.custom.placeholder"))
            .build()
        return Modal.create(modalId("autoclose", channelId), bot.get("bot.tickets.modal.autoclose.title"))
            .addComponents(
                Label.of(bot.get("bot.tickets.modal.autoclose.presets"), presets),
                Label.of(bot.get("bot.tickets.modal.autoclose.custom-label"), bot.get("bot.tickets.modal.autoclose.custom-label.description"), custom),
            )
            .build()
    }

    /** IDs aus einer Entity-Auswahl; leer, wenn nichts gewählt oder die Komponente fehlt. */
    fun selectedIds(event: ModalInteraction, customId: String): List<Long> {
        val mapping = event.getValue(customId) ?: return emptyList()
        return if (mapping.type.isEntitySelectMenu) mapping.asLongList else emptyList()
    }

    /** Erster gewählter Member einer User-Auswahl (aus den mitgeschickten Daten, nicht dem Cache). */
    fun selectedMember(event: ModalInteraction, customId: String): Member? {
        val mapping = event.getValue(customId) ?: return null
        return if (mapping.type.isEntitySelectMenu) mapping.asMentions.members.firstOrNull() else null
    }

    fun selectedValues(event: ModalInteraction, customId: String): List<String> {
        val mapping = event.getValue(customId) ?: return emptyList()
        return runCatching { mapping.asStringList }.getOrDefault(emptyList())
    }

    /** Dateien eines Upload-Felds; leer, wenn nichts hochgeladen wurde oder die Komponente fehlt. */
    fun attachments(event: ModalInteraction, customId: String): List<Message.Attachment> {
        val mapping = event.getValue(customId) ?: return emptyList()
        return if (mapping.type == Component.Type.FILE_UPLOAD) mapping.asAttachmentList else emptyList()
    }

    /** Abschlussgründe im Modal; mit Plane-Verknüpfung zusätzlich [closeTypePlane] an zweiter Stelle. */
    fun closeTypes(bot: BotTexts, withPlane: Boolean): List<String> {
        val base = closeTypesBase(bot)
        return if (withPlane) listOf(base.first(), closeTypePlane(bot)) + base.drop(1) else base
    }

    /** Abschlussgrund + Ergänzung → `Ticket.closedReason` (≤ [CLOSE_REASON_MAX]) oder Fehlermeldung in der Systemsprache. */
    fun resolveCloseReason(bot: BotTexts, type: String?, text: String?): Result<String> {
        if (type == null || type !in closeTypes(bot, withPlane = true)) return Result.failure(IllegalArgumentException(bot.get("bot.tickets.close.choose-type")))
        if (type == closeTypeOther(bot) && text == null)
            return Result.failure(IllegalArgumentException(bot.get("bot.tickets.close-type.other-missing")))
        val reason = if (text == null) type else "$type — $text"
        return Result.success(reason.take(CLOSE_REASON_MAX))
    }

    /** Text eines Textfelds bzw. Wert einer Radio-Gruppe, getrimmt; `null` = leer. */
    fun text(event: ModalInteraction, customId: String): String? {
        val mapping = event.getValue(customId) ?: return null
        return runCatching { mapping.asOptionalString }.getOrNull()?.trim()?.ifBlank { null }
    }

    /** Auswahl im Entfernen-Modal → (ID, istRolle); unbekannte Werte fallen weg. */
    fun parseTargets(values: List<String>): List<Pair<Long, Boolean>> = values.mapNotNull { value ->
        when {
            value.startsWith(TARGET_USER_PREFIX) -> value.removePrefix(TARGET_USER_PREFIX).toLongOrNull()?.let { it to false }
            value.startsWith(TARGET_ROLE_PREFIX) -> value.removePrefix(TARGET_ROLE_PREFIX).toLongOrNull()?.let { it to true }
            else -> null
        }
    }

    /** Eigene Angabe nur zusammen mit „Eigenes Datum“ — sonst wäre unklar, was gelten soll. */
    fun resolveAutoClose(bot: BotTexts, preset: String?, custom: String?, now: LocalDateTime = utcNow()): Result<LocalDateTime> {
        val input = when {
            preset == null -> return failure(bot.get("bot.tickets.autoclose.error.no-preset"))
            preset == PRESET_CUSTOM -> custom ?: return failure(bot.get("bot.tickets.autoclose.error.custom-missing"))
            custom != null -> return failure(bot.get("bot.tickets.autoclose.error.custom-without-preset"))
            else -> AUTOCLOSE_PRESET_VALUES.firstOrNull { it == preset }
                ?: return failure(bot.get("bot.tickets.autoclose.error.unknown-preset"))
        }
        val at = parseAutoCloseTime(input, now)
            ?: return failure(bot.get("bot.tickets.autoclose.error.format"))
        if (!at.isAfter(now)) return failure(bot.get("bot.tickets.autoclose.error.past"))
        return Result.success(at)
    }

    private fun failure(message: String): Result<LocalDateTime> = Result.failure(IllegalArgumentException(message))

    /** `2d` / `6h` / `30m` ab [now] (UTC) oder `dd.MM.yyyy` (23:59 Uhr der Systemzeitzone, als UTC); `null` = nicht lesbar. */
    fun parseAutoCloseTime(raw: String, now: LocalDateTime): LocalDateTime? {
        val input = raw.trim().lowercase()
        return when {
            input.endsWith("d") -> input.dropLast(1).trim().toLongOrNull()?.let { now.plusDays(it) }
            input.endsWith("h") -> input.dropLast(1).trim().toLongOrNull()?.let { now.plusHours(it) }
            input.endsWith("m") -> input.dropLast(1).trim().toLongOrNull()?.let { now.plusMinutes(it) }
            else -> try {
                SystemTime.toUtc(LocalDate.parse(input, AUTOCLOSE_DATE).atTime(AUTOCLOSE_DATE_TIME))
            } catch (e: Exception) {
                null
            }
        }
    }
}
