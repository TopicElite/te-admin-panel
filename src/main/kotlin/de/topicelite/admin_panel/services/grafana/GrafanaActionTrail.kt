package de.topicelite.admin_panel.services.grafana

import de.topicelite.admin_panel.discord.DiscordId
import de.topicelite.admin_panel.entities.GrafanaActionLog
import de.topicelite.admin_panel.entities.User
import de.topicelite.admin_panel.enums.GrafanaActionType
import de.topicelite.admin_panel.i18n.UiMessage
import de.topicelite.admin_panel.repositories.GrafanaActionLogRepository
import org.slf4j.LoggerFactory

/** Protocol of the Grafana actions for both services; [messagePrefix] picks the caller's page texts. */
class GrafanaActionTrail(
    private val repository: GrafanaActionLogRepository,
    private val messagePrefix: String,
) {
    private val logger = LoggerFactory.getLogger(GrafanaActionTrail::class.java)

    companion object {
        const val DETAIL_MAX_LENGTH = 500

        /** What the protocol stores for an action without a member (a group action). */
        const val NO_MEMBER = 0L
    }

    /** A failed protocol entry never fails the action itself; [discordId] is `null` for an action without a member. */
    fun write(discordId: DiscordId?, type: GrafanaActionType, detail: String, by: User?, success: Boolean = true, logGroupId: Long? = null) {
        runCatching {
            repository.save(GrafanaActionLog(discordIdLong = discordId?.value ?: NO_MEMBER, action = type.name, detail = detail.take(DETAIL_MAX_LENGTH),
                success = success, createdBy = by, logGroupId = logGroupId))
        }.onFailure { logger.warn("Grafana action log not saved: {}", it.message) }
    }

    /** Records the outcome; a [GrafanaAccessException] passes unrecorded, any other error becomes a page text. */
    fun <T> guarded(discordId: DiscordId?, type: GrafanaActionType, detail: String, by: User, logGroupId: Long? = null, block: () -> T): T =
        try {
            block().also { write(discordId, type, detail, by, logGroupId = logGroupId) }
        } catch (e: GrafanaAccessException) {
            throw e
        } catch (e: GrafanaApiException) {
            write(discordId, type, "$detail · Fehler ${e.status}: ${e.message}", by, success = false, logGroupId = logGroupId)
            throw GrafanaAccessException(UiMessage("$messagePrefix.error.refused", e.message.orEmpty()))
        } catch (e: Exception) {
            write(discordId, type, "$detail · Fehler: ${e.message}", by, success = false, logGroupId = logGroupId)
            throw GrafanaAccessException(UiMessage("$messagePrefix.error.unreachable"))
        }
}
