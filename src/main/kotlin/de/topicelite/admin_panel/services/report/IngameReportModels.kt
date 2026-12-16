package de.topicelite.admin_panel.services.report

import com.fasterxml.jackson.annotation.JsonIgnoreProperties

/**
 * `POST /api/fivem/report/create` — Schnappschuss aus te_staff (`server/report.lua`), gesendet von
 * te_bridge (`reportCreate`). Positionen in Metern, `distance`/`heightDiff` relativ zum Melder.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
data class IngameReportCreateRequest(
    val reporterServerId: Int = 0,
    val reporterDiscordId: String? = null,
    val topic: String = "",
    val bucket: Int = 0,
    val radius: Int = 0,
    val omitted: Int = 0,
    val x: Double = 0.0,
    val y: Double = 0.0,
    val z: Double = 0.0,
    val players: List<IngameReportPlayerDto> = emptyList(),
)

@JsonIgnoreProperties(ignoreUnknown = true)
data class IngameReportPlayerDto(
    val serverId: Int = 0,
    val discordId: String? = null,
    val fivemName: String = "",
    val charName: String = "",
    val identifier: String = "",
    val job: String = "",
    val jobGrade: String = "",
    val x: Double = 0.0,
    val y: Double = 0.0,
    val z: Double = 0.0,
    val distance: Double = 0.0,
    val heightDiff: Double = 0.0,
    val vehicleModel: String? = null,
    val vehiclePlate: String? = null,
    val vehicleSeat: Int? = null,
    val weapon: String? = null,
    val health: Int = 0,
    val armour: Int = 0,
    val dead: Boolean = false,
    val onDuty: Boolean = false,
    val reporter: Boolean = false,
    /** `pending` = Screenshot angefordert, `skipped` = nicht angefordert (aus bzw. Teamler im Dienst). */
    val screenshot: String = "pending",
)

/** `POST /api/fivem/report/{id}/screenshot` — entweder [image] (Base64, mit oder ohne `data:`-Präfix) oder [error]. */
@JsonIgnoreProperties(ignoreUnknown = true)
data class IngameReportScreenshotRequest(
    val serverId: Int = 0,
    val image: String? = null,
    /** `timeout` oder `failed` (Text der Fehlermeldung von screenshot-basic geht nur ins Log). */
    val error: String? = null,
)

/** Antwort an te_staff. [message] geht wörtlich als Hinweis an den Melder (Ich-Form, kein „wir“). */
data class IngameReportCreateResult(
    val accepted: Boolean,
    val message: String,
    val reportId: Long? = null,
    val ticketNumber: Long? = null,
    /** Text for the captured players other than the reporter; only with `reportNotifyPlayers`, otherwise `null`. */
    val capturedNotice: String? = null,
)

/** Einstellungen für te_staff (`GET /api/fivem/report/config`). FiveM prüft damit nur vor, das Panel entscheidet. */
data class IngameReportFiveMConfig(
    val enabled: Boolean,
    val radius: Int,
    val maxPlayers: Int,
    val cooldownSeconds: Int,
    val screenshots: Boolean,
    val screenshotStaff: Boolean,
)
