package de.topicelite.admin_panel.discord.listeners

import de.topicelite.admin_panel.modules.BelongsToModule
import de.topicelite.admin_panel.discord.gateway.DiscordGateway
import de.topicelite.admin_panel.discord.services.SupportRatingDiscordService
import de.topicelite.admin_panel.discord.services.SupportRatingDiscordService.Companion.COMMENT_PREFIX
import de.topicelite.admin_panel.discord.services.SupportRatingDiscordService.Companion.DECLINE_PREFIX
import de.topicelite.admin_panel.discord.services.SupportRatingDiscordService.Companion.DONE_PREFIX
import de.topicelite.admin_panel.discord.services.SupportRatingDiscordService.Companion.MODAL_PREFIX
import de.topicelite.admin_panel.discord.services.SupportRatingDiscordService.Companion.STAR_PREFIX
import de.topicelite.admin_panel.discord.services.SupportRatingModal
import de.topicelite.admin_panel.discord.texts.BotTexts
import de.topicelite.admin_panel.entities.SupportRating
import de.topicelite.admin_panel.services.support.SupportRatingService
import de.topicelite.admin_panel.utils.replyEphemeral
import net.dv8tion.jda.api.events.interaction.ModalInteractionEvent
import net.dv8tion.jda.api.events.interaction.component.ButtonInteractionEvent
import net.dv8tion.jda.api.hooks.ListenerAdapter
import net.dv8tion.jda.api.modals.Modal
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Component

/**
 * Buttons und Modal im Bewertungs-Thread (Sterne, Formular, „Fertig", „Nicht bewerten").
 *
 * Eigene Component-IDs mit Präfix `support_rating_` — der Thread liegt im selben Kanal wie die
 * Sanktions-Infos, deren `notifyRead`-Button jeden Thread ungeprüft löscht.
 *
 * Stern-Klick: Antwort ist das Formular (`replyModal`), die Sterne werden **danach** gespeichert
 * und die Nachricht per `editMessageById` aktualisiert — so zählt die Bewertung auch, wenn der
 * Spieler das Formular wegklickt oder sein Client es nicht anzeigen kann.
 */
@BelongsToModule("support-ratings")
@Component
class SupportRatingListener(
    private val discordGateway: DiscordGateway,
    private val supportRatingService: SupportRatingService,
    private val supportRatingDiscordService: SupportRatingDiscordService,
    private val bot: BotTexts,
) : ListenerAdapter() {

    private val logger = LoggerFactory.getLogger(SupportRatingListener::class.java)

    override fun onButtonInteraction(event: ButtonInteractionEvent) {
        val id = event.componentId
        if (!id.startsWith(ID_PREFIX)) return
        // Eine zweite Instanz mit demselben Bot bekommt denselben Klick — sonst antworten beide.
        if (!discordGateway.sendsToDiscord()) return

        when {
            id.startsWith(STAR_PREFIX) -> onStar(event, id.removePrefix(STAR_PREFIX))
            id.startsWith(COMMENT_PREFIX) -> onDetails(event, id.removePrefix(COMMENT_PREFIX))
            id.startsWith(DONE_PREFIX) -> onDone(event, id.removePrefix(DONE_PREFIX))
            id.startsWith(DECLINE_PREFIX) -> onDecline(event, id.removePrefix(DECLINE_PREFIX))
        }
    }

    /** `<ratingId>-<sterne>` */
    private fun onStar(event: ButtonInteractionEvent, rawId: String) {
        val parts = rawId.split("-")
        val stars = parts.getOrNull(1)?.toIntOrNull()?.takeIf { it in 1..SupportRatingModal.MAX_STARS } ?: return
        val rating = ownRating(event, parts.getOrNull(0)) ?: return
        val ratingId = rating.id ?: return
        if (rating.isFinished()) return event.replyEphemeral(bot.get("bot.support.rating.already-finished"))
        val modal = detailsModal(rating, stars)
        if (modal == null) {
            // Rückfallweg ohne Formular: speichern und die Nachricht direkt editieren.
            val saved = supportRatingService.rate(ratingId, stars) ?: return event.replyEphemeral(bot.get("bot.support.rating.already-finished"))
            event.editComponents(supportRatingDiscordService.buildMessage(saved)).useComponentsV2().queue()
            return
        }
        // Erst das Modal (3-Sekunden-Frist), dann speichern — unabhängig davon, ob es abgeschickt wird.
        event.replyModal(modal).queue()
        val saved = supportRatingService.rate(ratingId, stars) ?: return
        supportRatingDiscordService.updateMessage(saved)
    }

    private fun onDetails(event: ButtonInteractionEvent, rawId: String) {
        val rating = ownRating(event, rawId) ?: return
        val stars = rating.stars ?: return event.replyEphemeral(bot.get("bot.support.rating.stars-first"))
        if (rating.isFinished()) return event.replyEphemeral(bot.get("bot.support.rating.already-finished"))
        val modal = detailsModal(rating, stars)
            ?: return event.replyEphemeral(bot.get("bot.support.rating.form-unavailable"))
        event.replyModal(modal).queue()
    }

    private fun onDone(event: ButtonInteractionEvent, rawId: String) {
        val rating = ownRating(event, rawId) ?: return
        event.reply(bot.get("bot.support.rating.thanks")).queue()
        close(rating)
    }

    private fun onDecline(event: ButtonInteractionEvent, rawId: String) {
        val rating = ownRating(event, rawId) ?: return
        event.deferEdit().queue()
        supportRatingService.decline(rating.id ?: return)
        supportRatingDiscordService.deleteThread(rating)
    }

    override fun onModalInteraction(event: ModalInteractionEvent) {
        if (!event.modalId.startsWith(MODAL_PREFIX)) return
        if (!discordGateway.sendsToDiscord()) return

        val ratingId = event.modalId.removePrefix(MODAL_PREFIX).toLongOrNull()
            ?: return event.replyEphemeral(bot.get("bot.support.rating.not-found"))
        event.deferReply(true).queue()
        val hook = event.hook

        val rating = supportRatingService.findById(ratingId)
            ?: return hook.editOriginal(bot.get("bot.support.rating.not-found")).queue()
        // Das Modal kann lange offen gewesen sein — Spieler und Stand erneut prüfen.
        if (event.user.idLong != rating.playerDiscordIdLong) {
            return hook.editOriginal(bot.get("bot.support.rating.only-player-submit")).queue()
        }

        val input = SupportRatingModal.read(event)
        val stars = input.stars ?: rating.stars ?: return hook.editOriginal(bot.get("bot.support.rating.stars-first")).queue()
        val saved = supportRatingService.submitDetails(ratingId, stars, input.resolution, input.tags, input.comment)
            ?: return hook.editOriginal(bot.get("bot.support.rating.already-finished")).queue()

        hook.editOriginal(bot.get("bot.support.rating.thanks")).queue()
        supportRatingDiscordService.updateMessage(saved, finished = true)
        close(saved)
    }

    /** Das Formular, oder `null`, wenn es sich nicht bauen lässt (dann gilt der Weg ohne Formular). */
    private fun detailsModal(rating: SupportRating, stars: Int): Modal? =
        runCatching { SupportRatingModal.build(rating, stars, bot) }
            .onFailure { logger.error("Rating form for {} could not be built", rating.id, it) }
            .getOrNull()

    /** Lädt die Bewertung und prüft, dass der Klick vom angefragten Spieler kommt. */
    private fun ownRating(event: ButtonInteractionEvent, rawId: String?): SupportRating? {
        val rating = rawId?.toLongOrNull()?.let { supportRatingService.findById(it) }
        if (rating == null) {
            event.replyEphemeral(bot.get("bot.support.rating.not-found"))
            return null
        }
        if (event.user.idLong != rating.playerDiscordIdLong) {
            event.replyEphemeral(bot.get("bot.support.rating.only-player-vote"))
            return null
        }
        return rating
    }

    private fun close(rating: SupportRating) {
        supportRatingService.markThreadClosed(rating.id ?: return)
        supportRatingDiscordService.deleteThread(rating, delaySeconds = CLOSE_DELAY_SECONDS)
    }

    private fun SupportRating.isFinished(): Boolean = threadClosedAt != null || deleted

    private companion object {
        const val ID_PREFIX = "support_rating_"
        /** Die Danke-Antwort bleibt kurz stehen, bevor der Thread verschwindet. */
        const val CLOSE_DELAY_SECONDS = 10L
    }
}
