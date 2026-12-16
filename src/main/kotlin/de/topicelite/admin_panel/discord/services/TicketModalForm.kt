package de.topicelite.admin_panel.discord.services

import de.topicelite.admin_panel.discord.entities.TicketModalField
import de.topicelite.admin_panel.discord.enums.ModalFieldStyle
import de.topicelite.admin_panel.discord.texts.BotTexts
import de.topicelite.admin_panel.i18n.UiMessage
import net.dv8tion.jda.api.components.Component
import net.dv8tion.jda.api.components.ModalTopLevelComponent
import net.dv8tion.jda.api.components.attachmentupload.AttachmentUpload
import net.dv8tion.jda.api.components.checkbox.Checkbox
import net.dv8tion.jda.api.components.checkboxgroup.CheckboxGroup
import net.dv8tion.jda.api.components.checkboxgroup.CheckboxGroupOption
import net.dv8tion.jda.api.components.label.Label
import net.dv8tion.jda.api.components.label.LabelChildComponent
import net.dv8tion.jda.api.components.radiogroup.RadioGroup
import net.dv8tion.jda.api.components.radiogroup.RadioGroupOption
import net.dv8tion.jda.api.components.selections.EntitySelectMenu
import net.dv8tion.jda.api.components.selections.SelectMenu
import net.dv8tion.jda.api.components.selections.SelectOption
import net.dv8tion.jda.api.components.selections.StringSelectMenu
import net.dv8tion.jda.api.components.textdisplay.TextDisplay
import net.dv8tion.jda.api.components.textinput.TextInput
import net.dv8tion.jda.api.components.textinput.TextInputStyle
import net.dv8tion.jda.api.entities.Message
import net.dv8tion.jda.api.interactions.FileType
import net.dv8tion.jda.api.interactions.IFilterableFileTypes
import net.dv8tion.jda.api.interactions.modals.ModalInteraction
import net.dv8tion.jda.api.interactions.modals.ModalMapping
import net.dv8tion.jda.api.modals.Modal
import org.slf4j.LoggerFactory

/** Eingaben aus dem Panel für ein Formularfeld — erst [TicketModalForm.normalize], dann [TicketModalForm.validate]. */
data class TicketModalFieldInput(
    val label: String,
    val placeholder: String,
    val required: Boolean,
    val style: ModalFieldStyle,
    val sortOrder: Int,
    val description: String = "",
    val options: String = "",
    val minValues: Int = 1,
    val maxValues: Int = 1,
    val fileTypes: String = "",
)

/** Eine Antwortmöglichkeit aus [TicketModalField.options]. Der Text ist zugleich der Wert, den Discord zurückschickt. */
data class TicketModalOption(val label: String, val description: String?)

/**
 * Antwort auf ein Formularfeld. [value] ist der gespeicherte Text (`TicketModalResponse.value`),
 * [attachments] die hochgeladenen Dateien (nur `FILE_UPLOAD`). Nutzer-Erwähnungen (`USER_SELECT`)
 * pingen in der Eröffnungsnachricht nicht — dort pingt nur der Ersteller.
 */
data class TicketFormAnswer(
    val field: TicketModalField,
    val value: String,
    val attachments: List<Message.Attachment> = emptyList(),
)

/**
 * Antworten, wie sie die Eröffnungsnachricht zeigt: [texts] je ein `TextDisplay`-Inhalt,
 * [shortened] die Antworten, die dafür gekürzt wurden (ihr voller Text folgt als eigene Nachricht).
 */
data class TicketAnswerLayout(val texts: List<String>, val shortened: List<TicketFormAnswer>)

/**
 * Ticket-Formular ↔ Discord-Modal: Felder prüfen, Modal bauen, Antworten lesen. Reine Logik; die
 * Grenzen stammen aus den JDA-Konstanten. Feldtyp → Komponente: `tickets.md` → „Feldtypen“.
 */
object TicketModalForm {

    private val logger = LoggerFactory.getLogger(TicketModalForm::class.java)

    val LABEL_MAX: Int = Label.LABEL_MAX_LENGTH
    val LABEL_DESCRIPTION_MAX: Int = Label.DESCRIPTION_MAX_LENGTH
    /** Gilt auch für Auswahllisten. */
    val PLACEHOLDER_MAX: Int = TextInput.MAX_PLACEHOLDER_LENGTH
    /** Gilt auch für Radio und Checkboxen. */
    val OPTION_TEXT_MAX: Int = SelectOption.LABEL_MAX_LENGTH
    val OPTION_DESCRIPTION_MAX: Int = SelectOption.DESCRIPTION_MAX_LENGTH
    const val TEXT_DISPLAY_TITLE_MAX = 200
    const val TEXT_DISPLAY_CONTENT_MAX = 1000
    val MAX_FILE_TYPES: Int = IFilterableFileTypes.MAX_FILE_TYPES

    private const val CHECKBOX_YES_VALUE = "ja"
    /** So viel einer zu langen Option zeigt die Fehlermeldung. */
    private const val OPTION_ECHO_MAX = 30
    private val FILE_EXTENSION = Regex("[\\w\\-.]+")
    private val GENERIC_FILE_TYPES = mapOf("image" to FileType.IMAGE, "video" to FileType.VIDEO, "audio" to FileType.AUDIO)

    /** Eine Option je Zeile, `Text` oder `Text|Beschreibung`; Leerzeilen fallen weg. */
    fun parseOptions(raw: String): List<TicketModalOption> =
        raw.lines().map { it.trim() }.filter { it.isNotEmpty() }.map { line ->
            val label = line.substringBefore('|').trim()
            val description = if ('|' in line) line.substringAfter('|').trim().ifBlank { null } else null
            TicketModalOption(label, description)
        }

    /** Dateitypen, getrennt durch Komma, Leerzeichen oder Zeilenumbruch; führender Punkt fällt weg. */
    fun parseFileTypes(raw: String): List<String> =
        raw.split(',', ';', ' ', '\n', '\r', '\t')
            .map { it.trim().removePrefix(".").lowercase() }
            .filter { it.isNotEmpty() }
            .distinct()

    /** Größte erlaubte Höchstanzahl für den Typ (bei Auswahl begrenzt durch die Zahl der Optionen). */
    fun maxRange(style: ModalFieldStyle, optionCount: Int): Int = when (style) {
        ModalFieldStyle.SELECT -> minOf(SelectMenu.OPTIONS_MAX_AMOUNT, optionCount)
        ModalFieldStyle.CHECKBOX_GROUP -> minOf(CheckboxGroup.OPTIONS_MAX_AMOUNT, optionCount)
        ModalFieldStyle.USER_SELECT -> SelectMenu.OPTIONS_MAX_AMOUNT
        ModalFieldStyle.FILE_UPLOAD -> AttachmentUpload.MAX_UPLOADS
        else -> 1
    }

    /** Trimmt alles und leert, was für den Typ nicht gilt — so bleiben nach einem Typwechsel keine Altlasten stehen. */
    fun normalize(input: TicketModalFieldInput): TicketModalFieldInput {
        val style = input.style
        return TicketModalFieldInput(
            label = input.label.trim(),
            placeholder = if (style.usesPlaceholder) input.placeholder.trim() else "",
            required = style.usesRequired && input.required,
            style = style,
            sortOrder = input.sortOrder.coerceAtLeast(0),
            description = input.description.trim(),
            options = if (style.usesOptions) {
                parseOptions(input.options).joinToString("\n") { o -> o.description?.let { "${o.label}|$it" } ?: o.label }
            } else "",
            minValues = if (style.usesRange) input.minValues else 1,
            maxValues = if (style.usesRange) input.maxValues else 1,
            fileTypes = if (style.usesFileTypes) parseFileTypes(input.fileTypes).joinToString(", ") else "",
        )
    }

    /** Prüft ein [normalize]-tes Feld gegen Discords Grenzen. `null` = in Ordnung, sonst die Fehlermeldung fürs Panel. */
    fun validate(input: TicketModalFieldInput): UiMessage? {
        val style = input.style
        if (input.label.isBlank()) return UiMessage("discord-admin.ticket.field.error.label-missing")
        if (style == ModalFieldStyle.TEXT_DISPLAY) return validateInfoText(input)
        val options = if (style.usesOptions) parseOptions(input.options) else emptyList()
        return validateLengths(input)
            ?: (if (style.usesOptions) validateOptions(style, options) else null)
            ?: (if (style.usesRange) validateRange(input, options.size) else null)
            ?: (if (style.usesFileTypes) validateFileTypes(input.fileTypes) else null)
    }

    private fun validateInfoText(input: TicketModalFieldInput): UiMessage? = when {
        input.label.length > TEXT_DISPLAY_TITLE_MAX ->
            UiMessage("discord-admin.ticket.field.error.heading-too-long", TEXT_DISPLAY_TITLE_MAX)
        input.description.length > TEXT_DISPLAY_CONTENT_MAX ->
            UiMessage("discord-admin.ticket.field.error.info-too-long", TEXT_DISPLAY_CONTENT_MAX)
        else -> null
    }

    private fun validateLengths(input: TicketModalFieldInput): UiMessage? = when {
        input.label.length > LABEL_MAX ->
            UiMessage("discord-admin.ticket.field.error.label-too-long", LABEL_MAX)
        input.description.length > LABEL_DESCRIPTION_MAX ->
            UiMessage("discord-admin.ticket.field.error.description-too-long", LABEL_DESCRIPTION_MAX)
        input.placeholder.length > PLACEHOLDER_MAX ->
            UiMessage("discord-admin.ticket.field.error.placeholder-too-long", PLACEHOLDER_MAX)
        else -> null
    }

    private fun validateOptions(style: ModalFieldStyle, options: List<TicketModalOption>): UiMessage? {
        val (min, max) = when (style) {
            ModalFieldStyle.SELECT -> 1 to SelectMenu.OPTIONS_MAX_AMOUNT
            ModalFieldStyle.RADIO -> 2 to RadioGroup.OPTIONS_MAX_AMOUNT
            else -> 1 to CheckboxGroup.OPTIONS_MAX_AMOUNT
        }
        if (options.size < min || options.size > max)
            return UiMessage("discord-admin.ticket.field.error.option-count", UiMessage(style.labelKey), min, max, options.size)
        options.firstOrNull { it.label.isEmpty() }?.let { return UiMessage("discord-admin.ticket.field.error.option-text") }
        options.firstOrNull { it.label.length > OPTION_TEXT_MAX }?.let {
            return UiMessage("discord-admin.ticket.field.error.option-too-long", it.label.take(OPTION_ECHO_MAX), OPTION_TEXT_MAX)
        }
        options.firstOrNull { (it.description?.length ?: 0) > OPTION_DESCRIPTION_MAX }?.let {
            return UiMessage("discord-admin.ticket.field.error.option-description-too-long", it.label, OPTION_DESCRIPTION_MAX)
        }
        return options.groupBy { it.label }.entries.firstOrNull { it.value.size > 1 }?.let {
            UiMessage("discord-admin.ticket.field.error.option-duplicate", it.key)
        }
    }

    private fun validateRange(input: TicketModalFieldInput, optionCount: Int): UiMessage? {
        val limit = maxRange(input.style, optionCount)
        return when {
            input.minValues < 1 -> UiMessage("discord-admin.ticket.field.error.min-below-one")
            input.maxValues < input.minValues -> UiMessage("discord-admin.ticket.field.error.max-below-min")
            input.maxValues <= limit -> null
            input.style.usesOptions -> UiMessage("discord-admin.ticket.field.error.max-options", limit)
            else -> UiMessage("discord-admin.ticket.field.error.max-discord", limit)
        }
    }

    private fun validateFileTypes(raw: String): UiMessage? {
        val types = parseFileTypes(raw)
        if (types.size > MAX_FILE_TYPES) return UiMessage("discord-admin.ticket.field.error.file-types-count", MAX_FILE_TYPES)
        return types.firstOrNull { it !in GENERIC_FILE_TYPES && !FILE_EXTENSION.matches(it) }?.let {
            UiMessage("discord-admin.ticket.field.error.file-type", it)
        }
    }

    /**
     * Baut das Modal aus den Feldern (sortiert, höchstens [Modal.MAX_COMPONENTS]). Die Custom-ID jeder
     * Komponente ist die Feld-ID. Wirft bei einer Konfiguration, die Discord ablehnen würde —
     * der Aufrufer fängt das und antwortet ephemer.
     */
    fun buildModal(modalId: String, title: String, fields: List<TicketModalField>): Modal {
        val builder = Modal.create(modalId, title.take(Modal.MAX_TITLE_LENGTH))
        fields.sortedBy { it.sortOrder }.take(Modal.MAX_COMPONENTS).forEach { builder.addComponents(component(it)) }
        return builder.build()
    }

    private fun component(field: TicketModalField): ModalTopLevelComponent {
        if (field.style == ModalFieldStyle.TEXT_DISPLAY) return infoText(field)
        val description = field.description.trim().take(LABEL_DESCRIPTION_MAX).ifBlank { null }
        return Label.of(field.label.trim().take(LABEL_MAX), description, child(field))
    }

    private fun infoText(field: TicketModalField): TextDisplay {
        val content = listOf(field.label.trim().takeIf { it.isNotEmpty() }?.let { "**$it**" }, field.description.trim())
            .filter { !it.isNullOrEmpty() }
            .joinToString("\n")
        return TextDisplay.of(content.ifBlank { "—" })
    }

    private fun child(field: TicketModalField): LabelChildComponent {
        val id = field.id.toString()
        val placeholder = field.placeholder.trim().take(PLACEHOLDER_MAX).ifBlank { null }
        val min = field.minValues.coerceAtLeast(1)
        val max = field.maxValues.coerceAtLeast(min)
        // Pflicht mit Mindestanzahl 0 lehnt JDA ab (SelectMenu.Builder.build)
        val requiredMin = if (field.required) min else 0
        return when (field.style) {
            ModalFieldStyle.SHORT, ModalFieldStyle.PARAGRAPH -> TextInput
                .create(id, if (field.style == ModalFieldStyle.PARAGRAPH) TextInputStyle.PARAGRAPH else TextInputStyle.SHORT)
                .also { if (placeholder != null) it.setPlaceholder(placeholder) }
                .setRequired(field.required)
                .build()

            ModalFieldStyle.SELECT -> StringSelectMenu.create(id)
                .addOptions(parseOptions(field.options).map { SelectOption.of(it.label, it.label).withDescription(it.description) })
                .setPlaceholder(placeholder)
                .setRequiredRange(requiredMin, max)
                .setRequired(field.required)
                .build()

            ModalFieldStyle.RADIO -> RadioGroup.create(id)
                .addOptions(parseOptions(field.options).map { RadioGroupOption.of(it.label, it.label, it.description) })
                .setRequired(field.required)
                .build()

            ModalFieldStyle.CHECKBOX_GROUP -> CheckboxGroup.create(id)
                .addOptions(parseOptions(field.options).map { CheckboxGroupOption.of(it.label, it.label, it.description) })
                .setRequiredRange(requiredMin, max)
                .setRequired(field.required)
                .build()

            ModalFieldStyle.CHECKBOX ->
                if (field.required) {
                    CheckboxGroup.create(id)
                        .addOption("Ja", CHECKBOX_YES_VALUE)
                        .setRequiredRange(1, 1)
                        .setRequired(true)
                        .build()
                } else {
                    Checkbox.of(id)
                }

            ModalFieldStyle.USER_SELECT -> EntitySelectMenu.create(id, EntitySelectMenu.SelectTarget.USER)
                .setPlaceholder(placeholder)
                .setRequiredRange(requiredMin, max)
                .setRequired(field.required)
                .build()

            ModalFieldStyle.FILE_UPLOAD -> AttachmentUpload.create(id)
                .setRequiredRange(requiredMin, max)
                .setRequired(field.required)
                .also { builder -> fileTypes(field).takeIf { it.isNotEmpty() }?.let { builder.setFileTypes(it) } }
                .build()

            ModalFieldStyle.TEXT_DISPLAY -> error("TEXT_DISPLAY has no label child")
        }
    }

    private fun fileTypes(field: TicketModalField): List<FileType> =
        parseFileTypes(field.fileTypes)
            .mapNotNull { GENERIC_FILE_TYPES[it] ?: runCatching { FileType.ofExtension(it) }.getOrNull() }
            .take(MAX_FILE_TYPES)

    /** Höchstlänge einer Antwort in der Eröffnungsnachricht (Überschrift + Zitat). */
    const val ANSWER_DISPLAY_MAX = 1000
    /** Höchstlänge eines Teils, wenn eine gekürzte Antwort vollständig nachgeschickt wird (Nachricht ≤ 2000). */
    const val FULL_ANSWER_CHUNK = 1900

    /**
     * Verteilt [budget] Zeichen der 4000 einer Components-V2-Nachricht auf die Antworten: je Antwort
     * höchstens [ANSWER_DISPLAY_MAX] und ihr gleicher Anteil am Rest (`tickets.md` → „Länge der Eröffnungsnachricht“).
     */
    fun layoutAnswers(bot: BotTexts, answers: List<TicketFormAnswer>, budget: Int): TicketAnswerLayout {
        val shortenedMark = "\n" + bot.get("bot.tickets.answer.shortened")
        val texts = mutableListOf<String>()
        val shortened = mutableListOf<TicketFormAnswer>()
        var remaining = budget.coerceAtLeast(0)
        answers.forEachIndexed { index, answer ->
            val share = minOf(ANSWER_DISPLAY_MAX, remaining / (answers.size - index))
            val shown = if (answer.attachments.isNotEmpty()) bot.get("bot.tickets.answer.attached-below", answer.value) else answer.value
            val header = "**${answer.field.label}**\n"
            val quoted = shown.lines().joinToString("\n") { "> $it" }
            val full = header + quoted
            val text = if (full.length <= share) full else {
                shortened += answer
                val room = share - header.length - shortenedMark.length
                if (room > 0) header + shorten(quoted, room, "").trimEnd() + shortenedMark
                else shorten(header + "> …", share, "")
            }
            if (text.isNotBlank()) {
                texts += text
                remaining -= text.length
            }
        }
        return TicketAnswerLayout(texts, shortened)
    }

    /** Kürzt auf höchstens [max] Zeichen inkl. [suffix], ohne ein Surrogat-Paar (Emoji) zu zerschneiden. */
    fun shorten(text: String, max: Int, suffix: String = "…"): String {
        if (text.length <= max) return text
        var end = (max - suffix.length).coerceAtLeast(0)
        if (end > 0 && Character.isHighSurrogate(text[end - 1])) end--
        return text.substring(0, end) + suffix
    }

    /** Zerlegt [text] in Teile ≤ [size] Zeichen, ohne ein Surrogat-Paar zu zerschneiden. */
    fun splitText(text: String, size: Int): List<String> {
        val parts = mutableListOf<String>()
        var start = 0
        while (start < text.length) {
            var end = minOf(start + size, text.length)
            if (end < text.length && end > start + 1 && Character.isHighSurrogate(text[end - 1])) end--
            parts += text.substring(start, end)
            start = end
        }
        return parts
    }

    /**
     * Liest nach dem **tatsächlichen** Komponententyp der Antwort, nicht nach dem gespeicherten Feldtyp,
     * und dieselben Felder wie [buildModal] (`tickets.md` → „Antworten lesen“).
     */
    fun readAnswers(event: ModalInteraction, fields: List<TicketModalField>): List<TicketFormAnswer> =
        fields.sortedBy { it.sortOrder }
            .take(Modal.MAX_COMPONENTS)
            .filter { it.style.hasAnswer }
            .map { field ->
                val mapping = event.getValue(field.id.toString())
                try {
                    answer(field, mapping)
                } catch (e: Exception) {
                    logger.warn("Ticket form: answer to field {} not readable: {}", field.id, e.message)
                    TicketFormAnswer(field, "")
                }
            }

    private fun answer(field: TicketModalField, mapping: ModalMapping?): TicketFormAnswer {
        if (mapping == null) {
            return TicketFormAnswer(field, if (field.style == ModalFieldStyle.CHECKBOX) "Nein" else "")
        }
        return when (mapping.type) {
            Component.Type.TEXT_INPUT -> TicketFormAnswer(field, mapping.asString)
            Component.Type.RADIO_GROUP -> TicketFormAnswer(field, mapping.asOptionalString.orEmpty())
            Component.Type.CHECKBOX -> TicketFormAnswer(field, if (mapping.asBoolean) "Ja" else "Nein")
            Component.Type.STRING_SELECT, Component.Type.CHECKBOX_GROUP -> {
                val values = mapping.asStringList
                if (field.style == ModalFieldStyle.CHECKBOX) TicketFormAnswer(field, if (values.isNotEmpty()) "Ja" else "Nein")
                else TicketFormAnswer(field, values.joinToString(", "))
            }
            Component.Type.FILE_UPLOAD -> {
                val files = mapping.asAttachmentList
                TicketFormAnswer(field, files.joinToString(", ") { it.fileName }, attachments = files)
            }
            else -> if (mapping.type.isEntitySelectMenu) {
                val users = mapping.asMentions.users
                val text = if (users.isNotEmpty()) users.joinToString(", ") { "${it.asMention} (${it.name})" }
                else mapping.asLongList.joinToString(", ") { "<@$it>" }
                TicketFormAnswer(field, text)
            } else {
                TicketFormAnswer(field, "")
            }
        }
    }
}
