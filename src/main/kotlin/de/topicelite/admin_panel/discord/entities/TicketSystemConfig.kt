package de.topicelite.admin_panel.discord.entities

import jakarta.persistence.Entity
import jakarta.persistence.GeneratedValue
import jakarta.persistence.Id
import jakarta.persistence.GenerationType

@Entity
data class TicketSystemConfig(
    var ticketChannelId: Long = 0L,
    var ticketMessageId: Long = 0L,
    var closedCategoryId: Long = 0L,
    var embedTitle: String,
    var embedDescription: String,
    var imageUrl: String = "",
    var thumbnailUrl: String = "",
    var footerText: String = "",
    var lastTicketNumber: Long = 0,
    /**
     * Panel ticket category (`TicketCategory.id`) for appeals against sanctions. `null` = off: the sanction notice
     * to players then has no "Appeal" button.
     */
    var appealCategoryId: Long? = null,
    /**
     * Silently add the team to the internal thread (mention by editing, `TicketService.addTeamSilently`). Off by
     * default: Discord does not document this behaviour. The thread is visible without it too.
     */
    var internThreadSilentAdd: Boolean = false,
    /** Panel ticket category for `/report` from the game. `null` = off. See `docs/handbook/discord.md#reports`. */
    var reportCategoryId: Long? = null,
    /** Radius in meters (5–100) within which players are captured. */
    var reportRadius: Int = 30,
    /** Maximum number of captured players including the reporter (1–25), nearest first. */
    var reportMaxPlayers: Int = 15,
    /** Cooldown per reporter in minutes (0–1440). */
    var reportCooldownMinutes: Int = 10,
    /** At most this many reports per hour in total (protects against Discord's channel rate limit), 1–100. */
    var reportHourlyLimit: Int = 10,
    /** Request screenshots of the captured players. */
    var reportScreenshots: Boolean = true,
    /** Also capture team members in duty mode. */
    var reportScreenshotStaff: Boolean = true,
    /**
     * Days after the ticket closes (or after a report without ticket) until `IngameReportCleanupScheduler` deletes
     * the images.
     */
    var reportImageRetentionDays: Int = 90,
    /** Tell the captured players (not the reporter) in the game that a report included them (`GameTextKind.REPORT_CAPTURED`). */
    var reportNotifyPlayers: Boolean = false,
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    var id: Long? = null
)
