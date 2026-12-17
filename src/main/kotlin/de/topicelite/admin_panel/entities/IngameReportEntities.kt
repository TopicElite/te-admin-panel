package de.topicelite.admin_panel.entities

import de.topicelite.admin_panel.time.utcNow
import jakarta.persistence.CascadeType
import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.FetchType
import jakarta.persistence.GeneratedValue
import jakarta.persistence.Id
import jakarta.persistence.Index
import jakarta.persistence.JoinColumn
import jakarta.persistence.ManyToOne
import jakarta.persistence.OneToMany
import jakarta.persistence.OrderBy
import jakarta.persistence.Table
import java.time.LocalDateTime
import jakarta.persistence.GenerationType

/**
 * A `/report` from the game (panel DB). Keeps the snapshot independent of Discord, including rejected
 * attempts (`status = REJECTED`) so spam becomes visible. `status` and image status are deliberately text
 * (constants in [IngameReportStatus] / [IngameReportShot]), not an enum column, so no CHECK constraints.
 * See `docs/handbook/discord.md#reports`.
 */
@Entity
@Table(name = "ingame_report", indexes = [Index(name = "idx_ingame_report_reporter", columnList = "reporterDiscordId,createdAt")])
class IngameReport(
    var reporterDiscordId: Long = 0,
    var reporterServerId: Int = 0,
    @Column(length = 200)
    var topic: String = "",
    var createdAt: LocalDateTime = utcNow(),
    /** Name of the main server when the report came in (`PrimaryServer`); stays when the server is renamed. */
    @Column(length = 60)
    var server: String = "",
    @Column(length = 16)
    var status: String = IngameReportStatus.SAVED,
    @Column(length = 255)
    var rejectReason: String? = null,
    var posX: Double = 0.0,
    var posY: Double = 0.0,
    var posZ: Double = 0.0,
    var bucket: Int = 0,
    var radius: Int = 0,
    /** Players in range left out because of the maximum count. */
    var omittedCount: Int = 0,
    var ticketId: Long? = null,
    var ticketNumber: Long? = null,
    var ticketChannelId: Long? = null,
    var threadId: Long? = null,
    /** First image message sent to the thread (stragglers follow one by one afterwards). */
    var imagesPostedAt: LocalDateTime? = null,
    /** All images finished: open ones count as timed out, stragglers are rejected. */
    var imagesFinalAt: LocalDateTime? = null,
    /** Image files deleted (retention expired); the rows stay. */
    var imagesDeletedAt: LocalDateTime? = null,
    @OneToMany(mappedBy = "report", cascade = [CascadeType.ALL], orphanRemoval = true, fetch = FetchType.LAZY)
    @OrderBy("distance ASC")
    var players: MutableList<IngameReportPlayer> = mutableListOf(),
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    var id: Long? = null,
)

/** A captured player of an [IngameReport] (reporter included, `reporter = true`). */
@Entity
@Table(name = "ingame_report_player")
class IngameReportPlayer(
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "report_id")
    var report: IngameReport? = null,
    var serverId: Int = 0,
    var discordId: Long? = null,
    @Column(length = 100)
    var fivemName: String = "",
    @Column(length = 100)
    var charName: String = "",
    /** `charN:hash` from `users.identifier`; link to the character in the panel. */
    @Column(length = 64)
    var charIdentifier: String = "",
    @Column(length = 100)
    var job: String = "",
    @Column(length = 100)
    var jobGrade: String = "",
    var posX: Double = 0.0,
    var posY: Double = 0.0,
    var posZ: Double = 0.0,
    var distance: Double = 0.0,
    /** Player's z minus the reporter's z. */
    var heightDiff: Double = 0.0,
    @Column(length = 64)
    var vehicleModel: String? = null,
    @Column(length = 16)
    var vehiclePlate: String? = null,
    /** -1 = driver, 0… = passenger/rear; null = on foot. */
    var vehicleSeat: Int? = null,
    @Column(length = 64)
    var weapon: String? = null,
    var health: Int = 0,
    var armour: Int = 0,
    var dead: Boolean = false,
    var onDuty: Boolean = false,
    var reporter: Boolean = false,
    @Column(length = 16)
    var screenshotStatus: String = IngameReportShot.PENDING,
    @Column(length = 500)
    var screenshotPath: String? = null,
    var screenshotBytes: Int = 0,
    var screenshotPosted: Boolean = false,
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    var id: Long? = null,
)

/** Report ban of a player (set in the user file or on `/support/reports`, right `canBlockReports`). */
@Entity
@Table(name = "ingame_report_block")
class IngameReportBlock(
    @Column(unique = true)
    var discordId: Long = 0,
    @Column(length = 500)
    var reason: String = "",
    @Column(length = 100)
    var blockedByName: String = "",
    var blockedByDiscordId: Long = 0,
    var blockedAt: LocalDateTime = utcNow(),
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    var id: Long? = null,
)

object IngameReportStatus {
    /** Saved without ticket (instance that does not send to Discord). */
    const val SAVED = "SAVED"
    /** Ticket opened in Discord. */
    const val TICKET = "TICKET"
    /** Accepted, but the ticket failed (Discord restriction, category missing). */
    const val TICKET_FAILED = "TICKET_FAILED"
    /** Rejected (cooldown, limit, ban …); reason in `rejectReason`. */
    const val REJECTED = "REJECTED"
}

object IngameReportShot {
    const val PENDING = "PENDING"
    const val OK = "OK"
    const val TIMEOUT = "TIMEOUT"
    const val FAILED = "FAILED"
    /** Screenshots switched off or on-duty staff exempted. */
    const val SKIPPED = "SKIPPED"
    /** File deleted after the retention period. */
    const val DELETED = "DELETED"

    fun label(status: String): String = when (status) {
        PENDING -> "folgt"
        OK -> "vorhanden"
        TIMEOUT -> "Zeitüberschreitung"
        FAILED -> "fehlgeschlagen"
        SKIPPED -> "nicht angefordert"
        DELETED -> "gelöscht (Aufbewahrung)"
        else -> status
    }
}
