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
 * Ein `/report` aus dem Spiel (Panel-DB). Hält den Schnappschuss fest — unabhängig von Discord,
 * auch abgelehnte Versuche (`status = REJECTED`), damit Spam sichtbar wird.
 * `status` und Bild-Status bewusst als Text (Konstanten in [IngameReportStatus] /
 * [IngameReportShot]), keine Enum-Spalte — keine CHECK-Constraints. Tiefe: `docs/handbook/discord.md#reports`.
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
    /** Spieler im Umkreis, die wegen der Höchstzahl weggelassen wurden. */
    var omittedCount: Int = 0,
    var ticketId: Long? = null,
    var ticketNumber: Long? = null,
    var ticketChannelId: Long? = null,
    var threadId: Long? = null,
    /** Erste Bildnachricht im Thread gesendet (danach gehen Nachzügler einzeln hinterher). */
    var imagesPostedAt: LocalDateTime? = null,
    /** Alle Bilder abgeschlossen: offene gelten als Zeitüberschreitung, Nachzügler werden abgewiesen. */
    var imagesFinalAt: LocalDateTime? = null,
    /** Bilddateien gelöscht (Aufbewahrung abgelaufen) — die Zeilen bleiben. */
    var imagesDeletedAt: LocalDateTime? = null,
    @OneToMany(mappedBy = "report", cascade = [CascadeType.ALL], orphanRemoval = true, fetch = FetchType.LAZY)
    @OrderBy("distance ASC")
    var players: MutableList<IngameReportPlayer> = mutableListOf(),
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    var id: Long? = null,
)

/** Ein erfasster Spieler eines [IngameReport] (Melder eingeschlossen, `reporter = true`). */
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
    /** `charN:hash` aus `users.identifier` — Link zum Charakter im Panel. */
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
    /** z des Spielers minus z des Melders. */
    var heightDiff: Double = 0.0,
    @Column(length = 64)
    var vehicleModel: String? = null,
    @Column(length = 16)
    var vehiclePlate: String? = null,
    /** -1 = Fahrer, 0… = Beifahrer/hinten; null = zu Fuß. */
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

/** Report-Verbot eines Spielers (gesetzt in der Akte bzw. auf `/support/reports`, Recht `canBlockReports`). */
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
    /** Gespeichert ohne Ticket (Dev-Panel, gleicher Bot wie Prod). */
    const val SAVED = "SAVED"
    /** Ticket in Discord eröffnet. */
    const val TICKET = "TICKET"
    /** Angenommen, aber das Ticket scheiterte (Discord-Sperre, Kategorie fehlt). */
    const val TICKET_FAILED = "TICKET_FAILED"
    /** Abgelehnt (Abklingzeit, Grenze, Verbot …) — Grund in `rejectReason`. */
    const val REJECTED = "REJECTED"
}

object IngameReportShot {
    const val PENDING = "PENDING"
    const val OK = "OK"
    const val TIMEOUT = "TIMEOUT"
    const val FAILED = "FAILED"
    /** Screenshots ausgeschaltet bzw. Teamler im Dienst ausgenommen. */
    const val SKIPPED = "SKIPPED"
    /** Datei nach Ablauf der Aufbewahrung gelöscht. */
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
