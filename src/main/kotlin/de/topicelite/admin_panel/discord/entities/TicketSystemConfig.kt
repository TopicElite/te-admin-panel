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
     * Panel-Ticket-Kategorie (`TicketCategory.id`) für Einsprüche gegen Sanktionen. `null` = aus:
     * Die Sanktions-Info an Spieler bekommt dann keinen „Einspruch“-Button.
     */
    var appealCategoryId: Long? = null,
    /**
     * Team still in den internen Thread eintragen (Erwähnung per Bearbeiten, `TicketService.addTeamSilently`).
     * Standard aus — Discord sagt das Verhalten nicht schriftlich zu. Sichtbar ist der Thread auch ohne.
     */
    var internThreadSilentAdd: Boolean = false,
    /** Panel-Ticket-Kategorie für `/report` aus dem Spiel. `null` = Funktion aus. Tiefe: `docs/handbook/discord.md#reports` */
    var reportCategoryId: Long? = null,
    /** Umkreis in Metern (5–100), in dem Spieler mit erfasst werden. */
    var reportRadius: Int = 30,
    /** Höchstzahl erfasster Spieler inkl. Melder (1–25), die nächsten zuerst. */
    var reportMaxPlayers: Int = 15,
    /** Abklingzeit je Melder in Minuten (0–1440). */
    var reportCooldownMinutes: Int = 10,
    /** Höchstens so viele Reports je Stunde für alle zusammen (Schutz vor Discords Kanal-Sperre), 1–100. */
    var reportHourlyLimit: Int = 10,
    /** Screenshots der erfassten Spieler anfordern. */
    var reportScreenshots: Boolean = true,
    /** Auch Teamler im Duty-Modus ablichten. */
    var reportScreenshotStaff: Boolean = true,
    /** Tage nach dem Schließen des Tickets (bzw. nach dem Report ohne Ticket), danach löscht `IngameReportCleanupScheduler` die Bilder. */
    var reportImageRetentionDays: Int = 90,
    /** Tell the captured players (not the reporter) in the game that a report included them (`GameTextKind.REPORT_CAPTURED`). */
    var reportNotifyPlayers: Boolean = false,
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    var id: Long? = null
)
