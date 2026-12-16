package de.topicelite.admin_panel.discord.services

import de.topicelite.admin_panel.discord.entities.TicketCategory
import de.topicelite.admin_panel.discord.entities.TicketModalField
import de.topicelite.admin_panel.discord.entities.TicketSystemConfig
import de.topicelite.admin_panel.entities.WebUser
import de.topicelite.admin_panel.settings.AuditActor
import de.topicelite.admin_panel.settings.AuditKind
import de.topicelite.admin_panel.settings.PanelAuditEntry
import de.topicelite.admin_panel.settings.PanelAuditEntryRepository
import org.springframework.stereotype.Component

/**
 * Writes every change of the ticket configuration (`/admin/ticket-config`) to `panel_audit_log`, kind
 * [AuditKind.TICKETS]: the system settings, the report settings, the ticket message in Discord, categories with
 * their roles and form fields.
 *
 * Values are `field: value` lines of the technical field names, only the fields that changed; a save that
 * changes nothing writes no line. Created things have no "before", deleted ones no "after". Discord IDs stay IDs
 * (a channel or role may be gone by the time someone reads the log). No secrets pass through here.
 *
 * Subjects: `config`, `reports`, `message`, `category:<id>`, `category:<id>:roles`, `category:<id>:field:<fieldId>`
 * (a new field: `category:<id>:field`).
 */
@Component
class TicketConfigAuditTrail(private val repository: PanelAuditEntryRepository) {

    /** [before] from [configSnapshot] taken before the form was applied, `null` for the first save. */
    fun configSaved(before: Map<String, String>?, config: TicketSystemConfig, actor: WebUser) =
        changed(CONFIG, before, configSnapshot(config), actor)

    fun reportsSaved(before: Map<String, String>, config: TicketSystemConfig, actor: WebUser) =
        changed(REPORTS, before, reportSnapshot(config), actor)

    /** The explicit button: a new message (with the one it replaces, if any) or an update of the existing one. */
    fun messageWritten(result: PanelMessageResult, channelId: Long, previousMessageId: Long, messageId: Long?, actor: WebUser) {
        val now = lines(mapOf("result" to result.name, "channel" to channelId.toString(), "message" to (messageId ?: 0L).toString()))
        val old = previousMessageId.takeIf { it != 0L && it != messageId }?.let { "message: $it" }
        record(MESSAGE, old, now, actor)
    }

    fun categoryCreated(category: TicketCategory, actor: WebUser) =
        record(category(category.id), null, lines(categorySnapshot(category)), actor)

    fun categorySaved(before: Map<String, String>, category: TicketCategory, actor: WebUser) =
        changed(category(category.id), before, categorySnapshot(category), actor)

    fun categoryDeleted(before: TicketCategory, actor: WebUser) =
        record(category(before.id), lines(categorySnapshot(before)), null, actor)

    fun roleAdded(categoryId: Long, roleId: Long, actor: WebUser) =
        record("${category(categoryId)}:roles", null, roleId.toString(), actor)

    fun roleRemoved(categoryId: Long, roleId: Long, actor: WebUser) =
        record("${category(categoryId)}:roles", roleId.toString(), null, actor)

    fun fieldAdded(categoryId: Long, field: Map<String, String>, actor: WebUser) =
        record("${category(categoryId)}:field", null, lines(field), actor)

    fun fieldSaved(categoryId: Long, fieldId: Long, before: Map<String, String>, after: Map<String, String>, actor: WebUser) =
        changed("${category(categoryId)}:field:$fieldId", before, after, actor)

    fun fieldDeleted(categoryId: Long, fieldId: Long, before: Map<String, String>, actor: WebUser) =
        record("${category(categoryId)}:field:$fieldId", lines(before), null, actor)

    private fun changed(subject: String, before: Map<String, String>?, after: Map<String, String>, actor: WebUser) {
        if (before == null) {
            record(subject, null, lines(after), actor)
            return
        }
        val keys = (before.keys + after.keys).filter { before[it] != after[it] }
        if (keys.isEmpty()) return
        record(subject, lines(before.filterKeys { it in keys }), lines(after.filterKeys { it in keys }), actor)
    }

    private fun record(subject: String, old: String?, new: String?, actor: WebUser) {
        repository.save(
            PanelAuditEntry(kind = AuditKind.TICKETS, subject = subject.take(128), oldValue = old, newValue = new, changedBy = AuditActor.of(actor)),
        )
    }

    companion object {
        const val CONFIG = "config"
        const val REPORTS = "reports"
        const val MESSAGE = "message"
        private const val CATEGORY = "category:"

        private fun category(id: Long?) = "$CATEGORY${id ?: 0}"

        /** `field: value` per line; an empty value stays visible as `field: `. */
        private fun lines(values: Map<String, String>): String? =
            values.entries.joinToString("\n") { (key, value) -> "$key: $value" }.ifEmpty { null }

        /** The fields of the system form (ticket message, closed tickets, appeals). */
        fun configSnapshot(config: TicketSystemConfig): Map<String, String> = linkedMapOf(
            "ticketChannelId" to config.ticketChannelId.toString(),
            "closedCategoryId" to config.closedCategoryId.toString(),
            "appealCategoryId" to (config.appealCategoryId?.toString() ?: ""),
            "embedTitle" to config.embedTitle,
            "embedDescription" to config.embedDescription,
            "imageUrl" to config.imageUrl,
            "thumbnailUrl" to config.thumbnailUrl,
            "footerText" to config.footerText,
        )

        /** The fields of the form "reports from the game". */
        fun reportSnapshot(config: TicketSystemConfig): Map<String, String> = linkedMapOf(
            "reportCategoryId" to (config.reportCategoryId?.toString() ?: ""),
            "reportRadius" to config.reportRadius.toString(),
            "reportMaxPlayers" to config.reportMaxPlayers.toString(),
            "reportCooldownMinutes" to config.reportCooldownMinutes.toString(),
            "reportHourlyLimit" to config.reportHourlyLimit.toString(),
            "reportImageRetentionDays" to config.reportImageRetentionDays.toString(),
            "reportScreenshots" to config.reportScreenshots.toString(),
            "reportScreenshotStaff" to config.reportScreenshotStaff.toString(),
            "reportNotifyPlayers" to config.reportNotifyPlayers.toString(),
            "internThreadSilentAdd" to config.internThreadSilentAdd.toString(),
        )

        fun categorySnapshot(category: TicketCategory): Map<String, String> = linkedMapOf(
            "label" to category.label,
            "emoji" to category.emoji,
            "name" to category.name,
            "discordCategoryId" to category.discordCategoryId.toString(),
            "openingMessage" to category.openingMessage,
            "sortOrder" to category.sortOrder.toString(),
            "pingRoleId" to category.pingRoleId.toString(),
            "hidden" to category.hidden.toString(),
            "thumbnailUrl" to category.thumbnailUrl,
            "imageUrl" to category.imageUrl,
            "ratingMode" to category.ratingMode.name,
            "planeProjectKey" to category.planeProjectKey,
            "roles" to category.permittedRoleIds.sorted().joinToString(", "),
        )

        fun fieldSnapshot(field: TicketModalField): Map<String, String> = fieldSnapshot(
            TicketModalFieldInput(
                field.label, field.placeholder, field.required, field.style, field.sortOrder, field.description,
                field.options, field.minValues, field.maxValues, field.fileTypes,
            ),
        )

        fun fieldSnapshot(input: TicketModalFieldInput): Map<String, String> = linkedMapOf(
            "label" to input.label,
            "style" to input.style.name,
            "required" to input.required.toString(),
            "sortOrder" to input.sortOrder.toString(),
            "description" to input.description,
            "placeholder" to input.placeholder,
            "options" to input.options,
            "minValues" to input.minValues.toString(),
            "maxValues" to input.maxValues.toString(),
            "fileTypes" to input.fileTypes,
        )
    }
}
