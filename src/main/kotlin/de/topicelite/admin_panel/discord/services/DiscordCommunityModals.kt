package de.topicelite.admin_panel.discord.services

import de.topicelite.admin_panel.discord.enums.DiscordRolePanelMode
import de.topicelite.admin_panel.discord.texts.BotTexts
import de.topicelite.admin_panel.i18n.UiMessage
import net.dv8tion.jda.api.components.Component
import net.dv8tion.jda.api.components.checkboxgroup.CheckboxGroup
import net.dv8tion.jda.api.components.checkboxgroup.CheckboxGroupOption
import net.dv8tion.jda.api.components.label.Label
import net.dv8tion.jda.api.components.radiogroup.RadioGroup
import net.dv8tion.jda.api.components.radiogroup.RadioGroupOption
import net.dv8tion.jda.api.components.selections.SelectMenu
import net.dv8tion.jda.api.components.selections.SelectOption
import net.dv8tion.jda.api.components.selections.StringSelectMenu
import net.dv8tion.jda.api.components.textdisplay.TextDisplay
import net.dv8tion.jda.api.entities.emoji.Emoji
import net.dv8tion.jda.api.interactions.modals.ModalMapping
import net.dv8tion.jda.api.modals.Modal

/** A role as listed in the selection modal. [held] = the member already has it. */
data class RoleDialogOption(val buttonId: Long, val label: String, val emoji: String, val held: Boolean)

/**
 * Discord modals of the community panels: rules modal (`te_cm_verifydlg`) and selection modal
 * (`te_cm_pickdlg-{panelId}`, values = button IDs). Plain logic without Spring; which component
 * for how many roles: `docs/handbook/discord.md#community`.
 */
object DiscordCommunityModals {

    val TITLE_MAX: Int = Modal.MAX_TITLE_LENGTH                    // 45
    val LABEL_MAX: Int = Label.LABEL_MAX_LENGTH                    // 45
    val DESCRIPTION_MAX: Int = Label.DESCRIPTION_MAX_LENGTH        // 100
    val OPTION_MAX: Int = RadioGroupOption.LABEL_MAX_LENGTH        // 100 (checkbox/select too)

    /** Own limit for the rules summary: fits the modal and the fallback message (2000). */
    const val RULES_TEXT_MAX = 1800
    /** Quiz question: 2–10 radio options → 1–9 wrong answers. */
    val WRONG_ANSWERS_MAX: Int = RadioGroup.OPTIONS_MAX_AMOUNT - 1

    /** Value of the "None" option with `DIALOG_UNIQUE` (button IDs are always numbers). */
    const val NONE_VALUE = "none"
    private const val ACCEPT_VALUE = "ok"

    /** Validates the rules modal settings. An empty list means valid. */
    fun validateRules(
        enabled: Boolean,
        title: String,
        text: String,
        checkboxText: String,
        question: String,
        correctAnswer: String,
        wrongAnswers: List<String>,
    ): List<UiMessage> {
        val errors = mutableListOf<UiMessage>()
        if (title.length > TITLE_MAX) errors += UiMessage("discord-admin.dialog.error.title-too-long", TITLE_MAX)
        if (text.length > RULES_TEXT_MAX) errors += UiMessage("discord-admin.rules.error.text-too-long", RULES_TEXT_MAX)
        if (checkboxText.length > OPTION_MAX) errors += UiMessage("discord-admin.rules.error.checkbox-too-long", OPTION_MAX)
        if (enabled && text.isBlank()) errors += UiMessage("discord-admin.rules.error.text-missing")

        val anyQuestionPart = question.isNotBlank() || correctAnswer.isNotBlank() || wrongAnswers.isNotEmpty()
        if (anyQuestionPart) {
            if (question.isBlank()) errors += UiMessage("discord-admin.rules.error.question-missing")
            if (question.length > LABEL_MAX) errors += UiMessage("discord-admin.rules.error.question-too-long", LABEL_MAX)
            if (correctAnswer.isBlank()) errors += UiMessage("discord-admin.rules.error.answer-missing")
            if (wrongAnswers.isEmpty() || wrongAnswers.size > WRONG_ANSWERS_MAX) {
                errors += UiMessage("discord-admin.rules.error.wrong-answers", WRONG_ANSWERS_MAX)
            }
            val all = listOf(correctAnswer) + wrongAnswers
            all.firstOrNull { it.length > OPTION_MAX }?.let {
                errors += UiMessage("discord-admin.rules.error.answer-too-long", it.take(30), OPTION_MAX)
            }
            if (all.map { it.lowercase() }.distinct().size != all.size) {
                errors += UiMessage("discord-admin.rules.error.answer-duplicate")
            }
        }
        return errors
    }

    /** Builds the rules modal. Throws for a configuration Discord would reject. */
    fun buildRulesModal(bot: BotTexts, rules: VerificationRules): Modal {
        val builder = Modal.create(DiscordCommunityIds.VERIFY_RULES_MODAL, rules.title.trim().take(TITLE_MAX).ifBlank { bot.get("bot.community.modal.rules-title") })
        if (rules.text.isNotBlank()) builder.addComponents(TextDisplay.of(rules.text.trim().take(RULES_TEXT_MAX)))
        val accept = CheckboxGroup.create(DiscordCommunityIds.RULES_ACCEPT_FIELD)
            .addOption(rules.checkboxText.trim().take(OPTION_MAX).ifBlank { bot.get("bot.community.modal.rules-accept") }, ACCEPT_VALUE)
            .setRequiredRange(1, 1)
            .setRequired(true)
            .build()
        builder.addComponents(Label.of(bot.get("bot.community.modal.confirmation"), accept))
        if (rules.hasQuestion) {
            val answers = (listOf(rules.correctAnswer) + rules.wrongAnswers)
                .map { it.trim().take(OPTION_MAX) }
                .distinct()
                .take(RadioGroup.OPTIONS_MAX_AMOUNT)
                .shuffled()
            val radio = RadioGroup.create(DiscordCommunityIds.RULES_QUESTION_FIELD)
                .addOptions(answers.map { RadioGroupOption.of(it, it) })
                .setRequired(true)
                .build()
            builder.addComponents(Label.of(rules.question.trim().take(LABEL_MAX), radio))
        }
        return builder.build()
    }

    /** Required tick set? A missing field counts as "no". */
    fun rulesAccepted(mapping: ModalMapping?): Boolean = when (mapping?.type) {
        null -> false
        Component.Type.CHECKBOX_GROUP, Component.Type.STRING_SELECT -> mapping.asStringList.isNotEmpty()
        Component.Type.CHECKBOX -> mapping.asBoolean
        else -> false
    }

    /** Chosen answer to the quiz question, `null` = none or missing. */
    fun questionAnswer(mapping: ModalMapping?): String? = when (mapping?.type) {
        Component.Type.RADIO_GROUP -> mapping.asOptionalString
        Component.Type.STRING_SELECT -> mapping.asStringList.firstOrNull()
        else -> null
    }

    /** Case-insensitive, ignoring surrounding whitespace. */
    fun isCorrectAnswer(given: String?, correct: String): Boolean =
        given != null && given.trim().take(OPTION_MAX).equals(correct.trim().take(OPTION_MAX), ignoreCase = true)

    /**
     * Answer token of the fallback message (button ID `te_cm_vans-{token}`): a short hash of the
     * answer text, so the correct answer does not show up as "0" in the payload.
     */
    fun answerToken(answer: String): String =
        Integer.toHexString(answer.trim().take(OPTION_MAX).lowercase().hashCode())

    /** Validates the dialog settings of a panel. An empty list means valid. */
    fun validateRoleDialog(buttonLabel: String, buttonEmoji: String, title: String, description: String): List<UiMessage> {
        val errors = mutableListOf<UiMessage>()
        if (buttonLabel.isBlank() && buttonEmoji.isBlank()) errors += UiMessage("discord-admin.dialog.error.button")
        if (title.isBlank()) errors += UiMessage("discord-admin.dialog.error.title-missing")
        if (title.length > TITLE_MAX) errors += UiMessage("discord-admin.dialog.error.title-too-long", TITLE_MAX)
        if (description.length > DESCRIPTION_MAX) errors += UiMessage("discord-admin.dialog.error.description-too-long", DESCRIPTION_MAX)
        return errors
    }

    /** Which Discord component the modal uses for [mode] and [count] roles; also used by the panel. */
    fun roleDialogComponent(mode: DiscordRolePanelMode, count: Int): UiMessage = when {
        mode == DiscordRolePanelMode.DIALOG_UNIQUE && count + 1 <= RadioGroup.OPTIONS_MAX_AMOUNT -> UiMessage("discord-admin.dialog.component.radio")
        mode == DiscordRolePanelMode.DIALOG_UNIQUE -> UiMessage("discord-admin.dialog.component.select-one")
        count <= CheckboxGroup.OPTIONS_MAX_AMOUNT -> UiMessage("discord-admin.dialog.component.checkboxes")
        else -> UiMessage("discord-admin.dialog.component.select-many")
    }

    /**
     * Builds the selection modal of a panel. [options] in panel order, at most 25.
     * Throws for a configuration Discord would reject.
     */
    fun buildRoleDialog(
        bot: BotTexts,
        panelId: Long,
        mode: DiscordRolePanelMode,
        title: String,
        description: String,
        options: List<RoleDialogOption>,
    ): Modal {
        require(options.isNotEmpty()) { bot.get("bot.community.modal.no-roles") }
        val list = options.take(SelectMenu.OPTIONS_MAX_AMOUNT)
        val unique = mode == DiscordRolePanelMode.DIALOG_UNIQUE
        val fieldId = DiscordCommunityIds.ROLE_DIALOG_FIELD
        val hint = description.trim().take(DESCRIPTION_MAX).ifBlank {
            bot.get(if (unique) "bot.community.modal.hint-unique" else "bot.community.modal.hint-toggle")
        }

        val child = when {
            unique && list.size + 1 <= RadioGroup.OPTIONS_MAX_AMOUNT -> {
                val selected = list.firstOrNull { it.held }?.buttonId?.toString() ?: NONE_VALUE
                RadioGroup.create(fieldId)
                    .addOptions(list.map { RadioGroupOption.of(optionLabel(bot, it), it.buttonId.toString()) })
                    .addOption(bot.get("bot.community.modal.none"), NONE_VALUE, bot.get("bot.community.modal.none-description"))
                    .setSelectedValue(selected)
                    .setRequired(true)
                    .build()
            }
            !unique && list.size <= CheckboxGroup.OPTIONS_MAX_AMOUNT -> CheckboxGroup.create(fieldId)
                .addOptions(list.map { CheckboxGroupOption.of(optionLabel(bot, it), it.buttonId.toString()) })
                .setSelectedValues(list.filter { it.held }.map { it.buttonId.toString() })
                // Deselecting everything must work → minimum 0, so the field must not be required.
                .setRequiredRange(0, list.size)
                .setRequired(false)
                .build()
            else -> {
                val max = if (unique) 1 else list.size
                val held = list.filter { it.held }.map { it.buttonId.toString() }.take(max)
                StringSelectMenu.create(fieldId)
                    .addOptions(list.map { o ->
                        SelectOption.of(optionLabel(bot, o), o.buttonId.toString())
                            .withEmoji(o.emoji.trim().takeIf { it.isNotEmpty() }?.let { runCatching { Emoji.fromFormatted(it) }.getOrNull() })
                    })
                    .setPlaceholder(bot.get(if (unique) "bot.community.modal.placeholder-one" else "bot.community.modal.placeholder-many"))
                    .setRequiredRange(0, max)
                    .setRequired(false)
                    .setDefaultValues(held)
                    .build()
            }
        }
        val label = bot.get(if (unique) "bot.community.modal.label-one" else "bot.community.modal.label-many")
        return Modal.create(DiscordCommunityIds.roleDialogModal(panelId), title.trim().take(TITLE_MAX).ifBlank { bot.get("bot.community.modal.role-dialog-title") })
            .addComponents(Label.of(label, hint, child))
            .build()
    }

    /**
     * Button IDs chosen in the selection modal, read by the **actual** component type (the modal may
     * have been rebuilt between opening and submitting). `null` = field missing.
     */
    fun selectedButtonIds(mapping: ModalMapping?): Set<Long>? {
        if (mapping == null) return null
        val values = when (mapping.type) {
            Component.Type.CHECKBOX_GROUP, Component.Type.STRING_SELECT -> mapping.asStringList
            Component.Type.RADIO_GROUP -> listOfNotNull(mapping.asOptionalString)
            else -> return null
        }
        return values.filter { it != NONE_VALUE }.mapNotNull { it.toLongOrNull() }.toSet()
    }

    /** Label of a role option: button text, otherwise the role name (already in [RoleDialogOption.label]). */
    private fun optionLabel(bot: BotTexts, option: RoleDialogOption): String =
        option.label.trim().take(OPTION_MAX).ifBlank { bot.get("bot.community.modal.role") }
}
