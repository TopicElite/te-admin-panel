package de.topicelite.admin_panel.discord.services

import de.topicelite.admin_panel.discord.DiscordId
import de.topicelite.admin_panel.discord.discordId
import de.topicelite.admin_panel.discord.entities.DiscordVerificationConfig
import de.topicelite.admin_panel.discord.enums.DiscordButtonStyle
import de.topicelite.admin_panel.discord.enums.DiscordLogEventType
import de.topicelite.admin_panel.discord.services.CommunityInteractionSupport.Companion.MAX_REPLY
import de.topicelite.admin_panel.discord.texts.BotTexts
import de.topicelite.admin_panel.utils.logger
import de.topicelite.admin_panel.utils.replyEphemeral
import net.dv8tion.jda.api.entities.Member
import net.dv8tion.jda.api.entities.Role
import net.dv8tion.jda.api.events.interaction.ModalInteractionEvent
import net.dv8tion.jda.api.events.interaction.component.ButtonInteractionEvent
import net.dv8tion.jda.api.interactions.InteractionHook
import java.time.OffsetDateTime
import java.time.temporal.ChronoUnit

/**
 * Verifizieren: Ein-Klick-Weg, Regel-Fenster und dessen Ausweich-Nachricht mit Antwort-Buttons.
 * Muster und Reihenfolge der Antworten: [DiscordCommunityInteractionService].
 */
internal class VerificationInteractions(
    private val verificationConfigService: DiscordVerificationConfigService,
    private val placeholderService: DiscordPlaceholderService,
    private val messageBuilder: DiscordCommunityMessageBuilder,
    private val support: CommunityInteractionSupport,
    private val bot: BotTexts,
) {
    private val logger = logger()
    private val cooldown = CommunityInteractionSupport.Cooldown(VERIFY_COOLDOWN_MS)

    /** Auf welchem Weg die Regeln bestätigt wurden. */
    private enum class RulesPath { NONE, DIALOG, FALLBACK }

    private fun logLine(path: RulesPath): String? = when (path) {
        RulesPath.NONE -> null
        RulesPath.DIALOG -> bot.get("bot.community.verify.log.rules-dialog")
        RulesPath.FALLBACK -> bot.get("bot.community.verify.log.rules-fallback")
    }

    /** Mit eingeschaltetem Regel-Fenster öffnet der Klick das Fenster, sonst der Ein-Klick-Weg. */
    fun handleVerify(event: ButtonInteractionEvent) {
        if (cooldown.hit(event.user.discordId)) return event.replyEphemeral(support.cooldownText())
        val member = event.member ?: return event.replyEphemeral(support.guildOnlyText())

        val snap = try {
            verificationConfigService.snapshot()
        } catch (e: Exception) {
            logger.warn("Verification state not readable: {}", e.message)
            null
        }
        if (snap != null && rulesDialogApplies(member, snap)) return openRulesDialog(event, member, snap)

        event.deferReply(true).queue()
        val hook = event.hook
        try {
            verify(hook, member, verificationConfigService.get(), RulesPath.NONE)
        } catch (e: Exception) {
            logger.error("Verification for {} failed: {}", member.idLong, e.message, e)
            support.answer(hook, support.genericErrorText())
        }
    }

    private fun rulesDialogApplies(member: Member, snap: VerificationSnapshot): Boolean =
        snap.enabled && snap.rules.enabled &&
            needsVerification(member, snap.grantRoleIds, snap.removeRoleIds) &&
            !tooYoung(member, snap.minAccountAgeDays)

    private fun openRulesDialog(event: ButtonInteractionEvent, member: Member, snap: VerificationSnapshot) {
        val modal = try {
            DiscordCommunityModals.buildRulesModal(bot, snap.rules)
        } catch (e: Exception) {
            support.logError(
                bot.get("bot.community.verify.log.dialog-misconfigured"),
                listOf(e.message ?: e.javaClass.simpleName, support.triggeredBy(member)),
                member.discordId,
                VERIFICATION_PATH,
            )
            return event.replyEphemeral(misconfiguredText())
        }
        event.replyModal(modal).queue(null) { error ->
            logger.debug("Rules modal not opened: {}", error.message)
        }
    }

    /** Regel-Fenster abgesendet: Haken und Kontrollfrage prüfen, dann verifizieren. */
    fun handleRulesSubmit(event: ModalInteractionEvent) {
        event.deferReply(true).queue()
        val hook = event.hook
        val member = event.member ?: return support.answer(hook, support.guildOnlyText())

        try {
            val config = verificationConfigService.get()
            if (!config.enabled) return support.answer(hook, disabledText())
            if (!DiscordCommunityModals.rulesAccepted(event.getValue(DiscordCommunityIds.RULES_ACCEPT_FIELD))) {
                return support.answer(hook, bot.get("bot.community.verify.tick-rules"))
            }
            val rules = VerificationRules.of(config)
            if (rules.enabled && rules.hasQuestion) {
                val given = DiscordCommunityModals.questionAnswer(event.getValue(DiscordCommunityIds.RULES_QUESTION_FIELD))
                    ?: return support.answer(hook, rulesChangedText())
                if (!DiscordCommunityModals.isCorrectAnswer(given, rules.correctAnswer)) return support.answer(hook, wrongAnswerText())
            }
            verify(hook, member, config, RulesPath.DIALOG)
        } catch (e: Exception) {
            logger.error("Rules modal for {} failed: {}", member.idLong, e.message, e)
            support.answer(hook, support.genericErrorText())
        }
    }

    /**
     * Ausweichweg „Formular lädt nicht?“: Regeln als ephemere Nachricht mit Antwort-Buttons
     * (Kontrollfrage) bzw. einem „Regeln akzeptieren“-Button. Funktioniert in jeder Discord-App.
     */
    fun handleVerifyAlt(event: ButtonInteractionEvent) {
        if (cooldown.hit(event.user.discordId)) return event.replyEphemeral(support.cooldownText())
        event.deferReply(true).queue()
        val hook = event.hook
        val member = event.member ?: return support.answer(hook, support.guildOnlyText())

        try {
            val config = verificationConfigService.get()
            if (!config.enabled) return support.answer(hook, disabledText())
            if (!config.rulesEnabled) return verify(hook, member, config, RulesPath.NONE)
            precheck(member, config)?.let { return support.answer(hook, it) }

            val rules = VerificationRules.of(config)
            hook.editOriginal(fallbackText(rules).take(MAX_REPLY))
                .setComponents(messageBuilder.buttonRows(fallbackButtons(rules)))
                .queue(null) { error -> logger.debug("Rules message could not be delivered: {}", error.message) }
        } catch (e: Exception) {
            logger.error("Rules message for {} failed: {}", member.idLong, e.message, e)
            support.answer(hook, support.genericErrorText())
        }
    }

    private fun fallbackButtons(rules: VerificationRules): List<CommunityButtonSpec> =
        if (rules.hasQuestion) {
            (listOf(rules.correctAnswer) + rules.wrongAnswers).distinct().shuffled().map { answer ->
                CommunityButtonSpec(
                    DiscordCommunityIds.verifyAnswer(DiscordCommunityModals.answerToken(answer)),
                    answer.take(DiscordCommunityMessageBuilder.MAX_BUTTON_LABEL),
                    "",
                    DiscordButtonStyle.SECONDARY,
                )
            }
        } else {
            listOf(CommunityButtonSpec(DiscordCommunityIds.verifyAnswer(ACCEPT_TOKEN), bot.get("bot.community.verify.accept-rules"), "✅", DiscordButtonStyle.SUCCESS))
        }

    private fun fallbackText(rules: VerificationRules): String = buildString {
        append("## ").append(rules.title.trim()).append('\n')
        if (rules.text.isNotBlank()) append(rules.text.trim()).append("\n\n")
        if (rules.hasQuestion) {
            append(bot.get("bot.community.verify.pick-answer", rules.question.trim()))
            append('\n').append(bot.get("bot.community.verify.answer-confirms", rules.checkboxText.trim()))
        } else {
            append(bot.get("bot.community.verify.button-confirms", rules.checkboxText.trim()))
        }
    }

    /** Antwort-Button der Ausweich-Nachricht (`te_cm_vans-{token}`). */
    fun handleVerifyAnswer(event: ButtonInteractionEvent, token: String) {
        if (cooldown.hit(event.user.discordId)) return event.replyEphemeral(support.cooldownText())
        event.deferReply(true).queue()
        val hook = event.hook
        val member = event.member ?: return support.answer(hook, support.guildOnlyText())

        try {
            val config = verificationConfigService.get()
            if (!config.enabled) return support.answer(hook, disabledText())
            val rules = VerificationRules.of(config)
            if (rules.enabled && rules.hasQuestion && token != DiscordCommunityModals.answerToken(rules.correctAnswer)) {
                return support.answer(hook, if (token == ACCEPT_TOKEN) rulesChangedText() else wrongAnswerText())
            }
            verify(hook, member, config, if (rules.enabled) RulesPath.FALLBACK else RulesPath.NONE)
        } catch (e: Exception) {
            logger.error("Rules answer for {} failed: {}", member.idLong, e.message, e)
            support.answer(hook, support.genericErrorText())
        }
    }

    /** Nach `deferReply`: Kontoalter, Zielstand der Rollen, Rollen-Prüfung, „Regeln akzeptiert am“, ein PATCH. */
    private fun verify(hook: InteractionHook, member: Member, config: DiscordVerificationConfig, path: RulesPath) {
        if (!config.enabled) return support.answer(hook, disabledText())
        precheck(member, config)?.let { return support.answer(hook, it) }
        // Regel-Fenster an, aber ohne Regeln angekommen (Speicher-Stand veraltet) → nicht umgehen lassen.
        if (config.rulesEnabled && path == RulesPath.NONE) return support.answer(hook, rulesChangedText())

        val memberRoleIds = member.roles.map { it.idLong }.toSet()
        val toAddIds = config.grantRoleIds.filter { it !in memberRoleIds }
        // Eine Rolle in beiden Listen machte den PATCH widersprüchlich — Vergeben gewinnt.
        val toRemoveIds = config.removeRoleIds.filter { it in memberRoleIds && it !in config.grantRoleIds }

        val (toAdd, addProblems) = support.resolveRoles(member.guild, toAddIds)
        val (toRemove, removeProblems) = support.resolveRoles(member.guild, toRemoveIds)
        val problems = addProblems + removeProblems
        if (problems.isNotEmpty()) {
            support.logError(bot.get("bot.community.verify.log.misconfigured"), problems + support.triggeredBy(member), member.discordId, VERIFICATION_PATH)
            return support.answer(hook, misconfiguredText())
        }

        if (path != RulesPath.NONE) verificationConfigService.recordRulesAccepted(member.discordId, path == RulesPath.FALLBACK)
        val successText = placeholderService.apply(config.successMessage, placeholderService.contextFor(member))
        applyVerificationRoles(hook, member, toAdd, toRemove, successText, path)
    }

    private fun applyVerificationRoles(
        hook: InteractionHook,
        member: Member,
        toAdd: List<Role>,
        toRemove: List<Role>,
        successText: String,
        path: RulesPath,
    ) {
        val failure = { error: Throwable ->
            support.logError(
                bot.get("bot.community.verify.log.failed"),
                listOf(support.memberLine(member), discordErrorText(bot, error)),
                member.discordId,
                VERIFICATION_PATH,
            )
        }
        try {
            member.guild.modifyMemberRoles(member, toAdd, toRemove)
                .reason(bot.get("bot.community.verify.audit-reason"))
                .queue({
                    support.answer(hook, successText)
                    support.logChange(DiscordLogEventType.VERIFICATION, bot.get("bot.community.verify.log.title"), member, toAdd, toRemove, null, logLine(path))
                }, { error ->
                    support.answer(hook, support.roleFailedText())
                    failure(error)
                })
        } catch (e: Exception) {
            // HierarchyException / InsufficientPermissionException werden synchron geworfen
            support.answer(hook, misconfiguredText())
            failure(e)
        }
    }

    /** Konto zu jung oder schon verifiziert → der passende Antworttext, sonst `null`. */
    private fun precheck(member: Member, config: DiscordVerificationConfig): String? {
        val ctx = placeholderService.contextFor(member)
        if (tooYoung(member, config.minAccountAgeDays)) return placeholderService.apply(config.tooYoungMessage, ctx)
        if (!needsVerification(member, config.grantRoleIds, config.removeRoleIds)) {
            return placeholderService.apply(config.alreadyVerifiedMessage, ctx)
        }
        return null
    }

    private fun disabledText() = bot.get("bot.community.verify.disabled")
    private fun rulesChangedText() = bot.get("bot.community.verify.rules-changed")
    private fun wrongAnswerText() = bot.get("bot.community.verify.wrong-answer")
    private fun misconfiguredText() = bot.get("bot.community.verify.misconfigured")

    private fun tooYoung(member: Member, minDays: Int): Boolean =
        minDays > 0 && ChronoUnit.DAYS.between(member.user.timeCreated, OffsetDateTime.now()) < minDays

    /** `true` = es gibt noch eine Rolle zu vergeben oder zu entfernen. */
    private fun needsVerification(member: Member, grantIds: Set<Long>, removeIds: Set<Long>): Boolean {
        val memberRoleIds = member.roles.map { it.idLong }.toSet()
        return grantIds.any { it !in memberRoleIds } || removeIds.any { it in memberRoleIds && it !in grantIds }
    }

    private companion object {
        const val VERIFY_COOLDOWN_MS = 3_000L
        const val VERIFICATION_PATH = "/admin/discord/community/verification"
        /** Antwort-Token der Ausweich-Nachricht ohne Kontrollfrage. */
        const val ACCEPT_TOKEN = "ok"
    }
}
