package de.topicelite.admin_panel.discord.services

import de.topicelite.admin_panel.discord.texts.BotTexts
import de.topicelite.admin_panel.entities.SupportRating
import de.topicelite.admin_panel.enums.SupportRatingResolution
import de.topicelite.admin_panel.enums.SupportRatingSource
import de.topicelite.admin_panel.enums.SupportRatingTag
import de.topicelite.admin_panel.i18n.UiMessage
import de.topicelite.admin_panel.services.support.SupportRatingService
import net.dv8tion.jda.api.components.Component
import net.dv8tion.jda.api.components.checkboxgroup.CheckboxGroup
import net.dv8tion.jda.api.components.checkboxgroup.CheckboxGroupOption
import net.dv8tion.jda.api.components.label.Label
import net.dv8tion.jda.api.components.radiogroup.RadioGroup
import net.dv8tion.jda.api.components.radiogroup.RadioGroupOption
import net.dv8tion.jda.api.components.textinput.TextInput
import net.dv8tion.jda.api.components.textinput.TextInputStyle
import net.dv8tion.jda.api.interactions.modals.ModalInteraction
import net.dv8tion.jda.api.modals.Modal

/** Antworten aus dem Bewertungs-Formular. `stars` = `null`, wenn das Feld fehlte (Modal aus der Zeit vor dem Formular). */
data class SupportRatingModalInput(
    val stars: Int?,
    val resolution: SupportRatingResolution?,
    val tags: List<SupportRatingTag>,
    val comment: String,
)

/** Das Bewertungs-Formular: Sterne, „Problem gelöst?", Stichworte, Rezension. */
object SupportRatingModal {
    const val MAX_STARS = 5

    /** Alte ID beibehalten: ein vor dem Formular geöffnetes Rezensions-Modal bleibt so lesbar. */
    const val FIELD_COMMENT = "rezension"
    const val FIELD_STARS = "sterne"
    const val FIELD_RESOLUTION = "resolved"
    const val FIELD_TAGS = "stichworte"

    /**
     * Vorbelegt mit [stars] und dem, was schon gespeichert ist. Vier `Label`s, also unter Discords
     * Grenze von fünf Elementen. Wirft, falls JDA eine Grenze verletzt sieht — der Aufrufer fällt
     * dann auf die reine Stern-Bewertung zurück.
     */
    fun build(rating: SupportRating, stars: Int, bot: BotTexts): Modal {
        val title = bot.get(if (rating.source == SupportRatingSource.TICKET) "bot.support.rating.modal.title-ticket" else "bot.support.rating.modal.title-voice")
        return Modal.create("${SupportRatingDiscordService.MODAL_PREFIX}${rating.id}", title)
            .addComponents(
                Label.of(bot.get("bot.support.rating.modal.stars"), starGroup(stars, bot)),
                Label.of(bot.get("bot.support.rating.modal.resolved"), resolutionGroup(rating, bot)),
                Label.of(bot.get("bot.support.rating.modal.tags"), bot.get("bot.support.rating.modal.tags-hint"), tagGroup(rating, bot)),
                Label.of(bot.get("bot.support.rating.modal.comment"), bot.get("bot.support.rating.modal.comment-hint"), commentInput(rating, bot)),
            )
            .build()
    }

    private fun starLabel(n: Int, bot: BotTexts): String = when (n) {
        5 -> bot.get("bot.support.rating.stars.5")
        4 -> bot.get("bot.support.rating.stars.4")
        3 -> bot.get("bot.support.rating.stars.3")
        2 -> bot.get("bot.support.rating.stars.2")
        else -> bot.get("bot.support.rating.stars.1")
    }

    private fun starGroup(stars: Int, bot: BotTexts) = RadioGroup.create(FIELD_STARS)
        .addOptions((MAX_STARS downTo 1).map { n -> RadioGroupOption.of("${"⭐".repeat(n)} $n – ${starLabel(n, bot)}", n.toString()) })
        .setSelectedValue(stars.coerceIn(1, MAX_STARS).toString())
        .setRequired(true)
        .build()

    private fun resolutionGroup(rating: SupportRating, bot: BotTexts) = RadioGroup.create(FIELD_RESOLUTION)
        .addOptions(SupportRatingResolution.entries.map { RadioGroupOption.of(bot.get(UiMessage(it.labelKey)), it.name) })
        .setSelectedValue(rating.resolution?.name)
        .setRequired(true)
        .build()

    private fun tagGroup(rating: SupportRating, bot: BotTexts) = CheckboxGroup.create(FIELD_TAGS)
        .addOptions(SupportRatingTag.entries.map { CheckboxGroupOption.of(bot.get(UiMessage(it.labelKey)), it.name) })
        // Mindestanzahl 0 geht nur zusammen mit setRequired(false) (CheckboxGroup.Builder.build).
        .setRequiredRange(0, SupportRatingTag.entries.size)
        .setRequired(false)
        .setSelectedValues(SupportRatingTag.parse(rating.tags).map { it.name })
        .build()

    private fun commentInput(rating: SupportRating, bot: BotTexts) = TextInput.create(FIELD_COMMENT, TextInputStyle.PARAGRAPH)
        .setPlaceholder(bot.get("bot.support.rating.modal.comment-placeholder"))
        .setMaxLength(SupportRatingService.COMMENT_MAX_LENGTH)
        .setRequired(false)
        .setValue(rating.comment?.takeIf { it.isNotBlank() })
        .build()

    /**
     * Liest nach dem **tatsächlichen** Komponententyp (wie `TicketModalForm.readAnswers`), damit ein
     * noch offenes Modal aus der Zeit vor dem Formular (nur Rezension) nicht wirft.
     */
    fun read(event: ModalInteraction): SupportRatingModalInput {
        val stars = event.getValue(FIELD_STARS)
            ?.takeIf { it.type == Component.Type.RADIO_GROUP }
            ?.asOptionalString?.toIntOrNull()?.takeIf { it in 1..MAX_STARS }
        val resolution = event.getValue(FIELD_RESOLUTION)
            ?.takeIf { it.type == Component.Type.RADIO_GROUP }
            ?.asOptionalString
            ?.let { value -> SupportRatingResolution.entries.firstOrNull { it.name == value } }
        val tags = event.getValue(FIELD_TAGS)
            ?.takeIf { it.type == Component.Type.CHECKBOX_GROUP }
            ?.asStringList.orEmpty()
            .mapNotNull { value -> SupportRatingTag.entries.firstOrNull { it.name == value } }
        val comment = event.getValue(FIELD_COMMENT)
            ?.takeIf { it.type == Component.Type.TEXT_INPUT }
            ?.asString.orEmpty()
        return SupportRatingModalInput(stars, resolution, tags, comment)
    }
}
