package de.topicelite.admin_panel.discord.services

import de.topicelite.admin_panel.discord.DiscordId
import de.topicelite.admin_panel.discord.discordId
import de.topicelite.admin_panel.time.utcNow
import de.topicelite.admin_panel.discord.entities.DiscordRulesAcceptance
import de.topicelite.admin_panel.discord.entities.DiscordVerificationConfig
import de.topicelite.admin_panel.discord.repositories.DiscordRulesAcceptanceRepository
import de.topicelite.admin_panel.discord.repositories.DiscordVerificationConfigRepository
import de.topicelite.admin_panel.utils.logger
import org.springframework.boot.context.event.ApplicationReadyEvent
import org.springframework.context.event.EventListener
import org.springframework.dao.DataIntegrityViolationException
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

/**
 * What the click path needs **before** `replyModal`: immutable, from memory
 * ([DiscordVerificationConfigService.snapshot]). Everything else the path reads fresh from the DB
 * after `deferReply`.
 */
data class VerificationSnapshot(
    val enabled: Boolean,
    val grantRoleIds: Set<Long>,
    val removeRoleIds: Set<Long>,
    val minAccountAgeDays: Int,
    val rules: VerificationRules,
)

/** Content of the rules modal. [wrongAnswers] already split (one per line, no blank lines). */
data class VerificationRules(
    val enabled: Boolean,
    val fallback: Boolean,
    val title: String,
    val text: String,
    val checkboxText: String,
    val question: String,
    val correctAnswer: String,
    val wrongAnswers: List<String>,
) {
    val hasQuestion: Boolean get() = question.isNotBlank() && correctAnswer.isNotBlank() && wrongAnswers.isNotEmpty()

    companion object {
        fun of(config: DiscordVerificationConfig) = VerificationRules(
            enabled = config.rulesEnabled,
            fallback = config.rulesFallback,
            title = config.rulesTitle,
            text = config.rulesText,
            checkboxText = config.rulesCheckboxText,
            question = config.rulesQuestion,
            correctAnswer = config.rulesCorrectAnswer,
            wrongAnswers = splitAnswers(config.rulesWrongAnswers),
        )

        fun splitAnswers(raw: String): List<String> =
            raw.lines().map { it.trim() }.filter { it.isNotEmpty() }
    }
}

/**
 * Verification config (singleton) and "rules accepted at". Only the publisher changes the message
 * reference, via [updateMessageRef]; [snapshot] is the in-memory state for the click path.
 */
@Service
class DiscordVerificationConfigService(
    private val repository: DiscordVerificationConfigRepository,
    private val acceptanceRepository: DiscordRulesAcceptanceRepository,
) {

    private val logger = logger()

    private val cache = DiscordCommunitySnapshotCache("Verifizierung") {
        val config = repository.findFirst() ?: DiscordVerificationConfig()
        VerificationSnapshot(
            enabled = config.enabled,
            grantRoleIds = config.grantRoleIds.toSet(),
            removeRoleIds = config.removeRoleIds.toSet(),
            minAccountAgeDays = config.minAccountAgeDays,
            rules = VerificationRules.of(config),
        )
    }

    @EventListener(ApplicationReadyEvent::class)
    fun warmUpSnapshot() = cache.warmUp()

    /** In-memory state for the click path; DB access only as emergency path (empty after startup/save). */
    fun snapshot(): VerificationSnapshot = cache.get()

    /** findOrCreate: creates the row with defaults on first call. */
    fun get(): DiscordVerificationConfig =
        repository.findFirst() ?: repository.save(DiscordVerificationConfig())

    /**
     * Saves the config filled by the form. The message reference is reloaded from the DB and kept,
     * so a stale form cannot overwrite it.
     */
    @Transactional
    fun save(config: DiscordVerificationConfig, editorName: String): DiscordVerificationConfig {
        val current = config.id?.let { repository.findById(it).orElse(null) } ?: repository.findFirst()
        if (current != null && current !== config) {
            config.id = current.id
            config.messageChannelId = current.messageChannelId
            config.messageId = current.messageId
        } else if (current == null) {
            // Row does not exist (any more) → create it instead of merging onto a dead ID
            config.id = null
        }
        config.design.normalize()
        config.buttonLabel = config.buttonLabel.trim().take(80)
        config.buttonEmoji = config.buttonEmoji.trim().take(100)
        config.minAccountAgeDays = config.minAccountAgeDays.coerceIn(0, 3650)
        config.successMessage = config.successMessage.trim().take(MAX_REPLY)
        config.alreadyVerifiedMessage = config.alreadyVerifiedMessage.trim().take(MAX_REPLY)
        config.tooYoungMessage = config.tooYoungMessage.trim().take(MAX_REPLY)
        config.rulesTitle = config.rulesTitle.trim().take(DiscordCommunityModals.TITLE_MAX).ifBlank { "Server-Regeln" }
        config.rulesText = config.rulesText.trim().take(DiscordCommunityModals.RULES_TEXT_MAX)
        config.rulesCheckboxText = config.rulesCheckboxText.trim().take(DiscordCommunityModals.OPTION_MAX)
            .ifBlank { "Ich habe die Regeln gelesen und akzeptiere sie." }
        config.rulesQuestion = config.rulesQuestion.trim().take(DiscordCommunityModals.LABEL_MAX)
        config.rulesCorrectAnswer = config.rulesCorrectAnswer.trim().take(DiscordCommunityModals.OPTION_MAX)
        config.rulesWrongAnswers = VerificationRules.splitAnswers(config.rulesWrongAnswers)
            .map { it.take(DiscordCommunityModals.OPTION_MAX) }
            .joinToString("\n")
        config.grantRoleIds.remove(0L)
        config.removeRoleIds.remove(0L)
        config.updatedAt = utcNow()
        config.updatedBy = editorName.take(100)
        val saved = repository.save(config)
        cache.invalidateAfterCommit()
        return saved
    }

    /** Called by the publisher after send/resend/delete (0/0). */
    @Transactional
    fun updateMessageRef(channelId: Long, messageId: Long) {
        val config = repository.findFirst() ?: repository.save(DiscordVerificationConfig())
        config.messageChannelId = channelId
        config.messageId = messageId
        logger.info("Verification message: channel {}, message {}", channelId, messageId)
    }

    /**
     * Records "rules accepted at" (now) for the account, overwriting an existing row. Errors are
     * only logged; verification itself does not depend on it.
     */
    fun recordRulesAccepted(discordId: DiscordId, viaFallback: Boolean) {
        try {
            val row = acceptanceRepository.findByDiscordId(discordId.value) ?: DiscordRulesAcceptance(discordId = discordId.value)
            row.acceptedAt = utcNow()
            row.viaFallback = viaFallback
            acceptanceRepository.save(row)
        } catch (e: DataIntegrityViolationException) {
            // Two confirmations at once: the other one already created the row.
            logger.debug("Rules acceptance {} duplicate: {}", discordId.value, e.message)
        } catch (e: Exception) {
            logger.warn("Rules acceptance for {} not saved: {}", discordId.value, e.message)
        }
    }

    fun recentAcceptances(): List<DiscordRulesAcceptance> = acceptanceRepository.findTop10ByOrderByAcceptedAtDesc()

    fun acceptanceCount(): Long = acceptanceRepository.count()

    companion object {
        /** Ephemeral replies are normal messages → 2000 characters. */
        const val MAX_REPLY = 2000
    }
}
