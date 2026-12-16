package de.topicelite.admin_panel.models

import de.topicelite.admin_panel.time.utcNow
import com.fasterxml.jackson.annotation.JsonProperty
import de.topicelite.admin_panel.entities.FiveMUser
import java.time.LocalDateTime

/**
 * Standard API Response Wrapper
 */
data class ApiResponse<T>(
    val success: Boolean,
    val message: String? = null,
    val data: T? = null,
    val timestamp: LocalDateTime = utcNow()
)

// ============================================
// BEISPIEL 1: Spieler-Daten von FiveM -> Kotlin
// FiveM sendet Spielerdaten an das Support Tool
// ============================================

/**
 * Request: FiveM sendet Spieler-Verbindungsdaten
 */
data class PlayerIds(
    val playerName: String?,
    val discordId: String?,
    val license1Id: String?,
    val license2Id: String?,
    val steamId: String?,
    val fiveMId: String?,
    val xblId: String?,
    val liveId: String?,
    val hardwareIds: List<String>,
    val id: String?,
    /** UTC in ms, vom Spielserver beim Entstehen gesetzt (Warteschlange in te_bridge). Optional. */
    val occurredAt: Long? = null,
    /** Eindeutig je Ereignis — Duplikat-Erkennung bei Wiederholung. Optional. */
    val eventId: String? = null,
)

data class PlayerDrop(
    val playerName: String?,
    val playerId: Long?,
    val reason: String?,
    val resource: String?,
    val clientDropReason: String?,
    /** UTC in ms, vom Spielserver beim Entstehen gesetzt (Warteschlange in te_bridge). Optional. */
    val occurredAt: Long? = null,
    /** Eindeutig je Ereignis — Duplikat-Erkennung bei Wiederholung. Optional. */
    val eventId: String? = null,
)

// Hinweis: Die Antwort auf den Connect-Check ist `PlayerConnectCheckResponse` (weiter unten),
// nicht ein "PlayerConnectResponse" - das war ein Ueberbleibsel aus dem Grundgeruest.

// ============================================
// Kotlin -> FiveM (Kick/Ban Befehl)
// Support Tool sendet Befehle an FiveM Server
// ============================================

/**
 * Request: Kotlin sendet Kick-Befehl an FiveM
 */
data class KickPlayerRequest(
    val fiveMUser: FiveMUser,
    val reason: String,
    val kickedBy: String
)

/**
 * Request: Kotlin sendet Ban-Notification an FiveM
 */
data class BanNotifyRequest(
    val discordId: Long,
    val reason: String,
    val bannedBy: String,
    val duration: String?, // null = permanent
    val expiresAt: LocalDateTime?
)

// ============================================
// BEISPIEL 4: Server-Status Abfrage
// ============================================

/**
 * Response: Aktueller Server-Status
 */
data class ServerStatusResponse(
    val online: Boolean,
    val playerCount: Int,
    val maxPlayers: Int,
    val players: List<OnlinePlayer>
)

data class OnlinePlayer(
    val id: Int,
    val name: String,
    val discordId: Long?,
    val ping: Int,
    val playTime: Int // in Minuten
)

// ============================================
// Whitelist-Sync
// ============================================
// Hinweis: Das Whitelist-Update an FiveM laeuft als GET mit Query-Params
// (`FiveMApiService.updateWhitelist`), nicht ueber ein Request-Objekt.

/**
 * Request: Security Whitelist Import vom Blacklist Enforcer
 */
data class SecurityWhitelistImportRequest(
    val discordId: String,
    val reason: String,
    val whitelistDate: String? = null,
    /** UTC in ms, vom Spielserver beim Entstehen gesetzt (Warteschlange in te_bridge). Optional. */
    val occurredAt: Long? = null,
    /** Eindeutig je Ereignis — Duplikat-Erkennung bei Wiederholung. Optional. */
    val eventId: String? = null,
)

// ============================================
// Character Join/Leave Events
// ============================================

/**
 * Request: FiveM sendet Character Join/Leave Event
 */
data class CharacterEventJoin(
    val playerName: String?,
    val playerId: Long?,
    val identifier: String?,
    val charId: Int?,
    /** UTC in ms, vom Spielserver beim Entstehen gesetzt (Warteschlange in te_bridge). Optional. */
    val occurredAt: Long? = null,
    /** Eindeutig je Ereignis — Duplikat-Erkennung bei Wiederholung. Optional. */
    val eventId: String? = null,
)

data class CharacterEventLeave(
    val playerName: String?,
    val playerId: Long?,
    val reason: String?,
    val resource: String?,
    val clientDropReason: String?,
    /** UTC in ms, vom Spielserver beim Entstehen gesetzt (Warteschlange in te_bridge). Optional. */
    val occurredAt: Long? = null,
    /** Eindeutig je Ereignis — Duplikat-Erkennung bei Wiederholung. Optional. */
    val eventId: String? = null,
)

// ============================================
// txAdmin Ban Event
// ============================================

/**
 * Request: FiveM sendet txAdmin Ban Event
 * Event: txAdmin:events:playerBanned
 */
data class TxAdminBanEvent(
    val author: String?,           // Admin-Name der den Ban ausgeführt hat
    val reason: String?,           // Ban-Grund
    val actionId: String?,         // Eindeutige Action-ID
    val expiration: Long?,         // Unix-Timestamp oder null (permanent)
    val durationInput: String?,    // Dauer-Eingabe (z.B. "2 days", "permanent")
    val durationTranslated: String?, // Lesbare Dauer oder null
    val targetNetId: Int?,         // NetID des Spielers (null wenn offline gebannt)
    val targetIds: List<String>?,  // Array mit Identifiern (discord, steam, license, etc.)
    val targetHwids: List<String>?, // Array mit Hardware-IDs (kann leer sein)
    val targetName: String?,       // Spielername oder "identifiers" bei Legacy-Bans
    val kickMessage: String?,      // Angezeigte Kick-Nachricht
    /** UTC in ms, vom Spielserver beim Entstehen gesetzt (Warteschlange in te_bridge). Optional. */
    val occurredAt: Long? = null,
    /** Eindeutig je Ereignis — Duplikat-Erkennung bei Wiederholung. Optional. */
    val eventId: String? = null,
)

// ============================================
// Anticheat Ban Event
// ============================================

/**
 * Request: FiveM Anticheat sendet Ban Event
 */
data class AnticheatBanEvent(
    val data: AnticheatBanData,
    val banId: String?,              // Anticheat Ban-ID
    val correlationId: Long? = null, // UserBan.id bei Tool-initiierten Bans
    /** UTC in ms, vom Spielserver beim Entstehen gesetzt (Warteschlange in te_bridge). Optional. */
    val occurredAt: Long? = null,
    /** Eindeutig je Ereignis — Duplikat-Erkennung bei Wiederholung. Optional. */
    val eventId: String? = null,
)

/**
 * Anticheat Ban Daten
 */
data class AnticheatBanData(
    val ip: String?,                // IP-Adresse oder "Invalid"
    val steam: String?,             // Steam-ID oder "Invalid"
    val name: String?,              // Spielername
    val live: String?,              // Microsoft Live ID (z.B. "live:844425770871944")
    val discord: String?,           // Discord-ID als String
    val manual: Boolean?,           // Manueller Ban oder automatisch
    val screenshoturl: String?,     // Screenshot URL (kann leer sein)
    val license: String?,           // Rockstar License (z.B. "license:xxx")
    val reason: String?,            // Ban-Grund
    val tokens: List<String>?,      // Hardware-Tokens (z.B. "3:abc...", "4:xyz...")
    val xbl: String?,               // Xbox Live ID (z.B. "xbl:xxx")
    @JsonProperty("fg_ts")
    val fgTs: AnticheatFingerprint? // Fingerprint Timestamps
)

/**
 * Anticheat Fingerprint Daten
 */
data class AnticheatFingerprint(
    val t1: String?,                // Token 1 (oder "off")
    val t2: String?,                // Token 2 (oder "off")
    val t3: String?,                // Token 3 (Hash)
    val t4: String?                 // Token 4 (ID)
)

// ============================================
// Player Connect Check (Whitelist, Ban, Ban-Evasion)
// ============================================

/**
 * Request: FiveM sendet Player Connect Check
 * Enthält alle Identifier und Hardware-IDs für Ban-Evasion Check
 */
data class PlayerConnectRequest(
    val playerName: String,
    val discordId: String,
    val license1Id: String?,
    val license2Id: String?,
    val steamId: String?,
    val fiveMId: String?,
    val xblId: String?,
    val liveId: String?,
    val id: Int? = null,
    val hardwareIds: List<String> = emptyList()
)

/**
 * Response: Einheitliches Format für Player Connect Check
 */
data class PlayerConnectCheckResponse(
    val allowed: Boolean,

    // Grund-Flags (nur eines ist true wenn allowed=false)
    val notOnDiscord: Boolean = false,
    val notWhitelisted: Boolean = false,
    val banned: Boolean = false,
    val securityBan: Boolean = false,

    // Ban-Details (nur wenn banned=true oder securityBan=true)
    val permanent: Boolean? = null,
    val banEvasion: Boolean = false,
    val originalUser: String? = null,
    val reason: String? = null,
    val expiry: LocalDateTime? = null,       // nur bei TempBan
    val duration: String? = null,            // lesbar, nur bei TempBan

    // Nachricht für Spieler
    val message: String,

    // Adaptive Card für FiveM (JSON String)
    val adaptiveCard: String? = null,

    /**
     * Texts of the connect card from the templates (Settings → Discord → Vorlagen): upper line, title,
     * text, footer. te_staff builds the card of the connect window from it (adaptivecard.lua).
     */
    val card: de.topicelite.admin_panel.discord.templates.GameCard? = null,

    // Queue-Priorität (niedrigere Zahl = höhere Priorität, default = niedrigste)
    val queuePriority: Int = 500000,

    // Wartungsmodus: globaler Zustand + ob dieser Spieler ihn umgehen darf
    val maintenanceActive: Boolean = false,
    val maintenanceBypass: Boolean = false,

    /**
     * Minimum Discord account age (days) of the panel's account age check, 0 = no check. te_staff keeps the
     * last value and its fallback check (panel unreachable) uses it; older te_staff versions ignore it.
     */
    val accountAgeMinDays: Int = 0,
)


// ============================================
// Wartungsmodus – Kick-Filter (Lua -> Kotlin)
// ============================================

data class MaintenanceKickFilterRequest(
    val discordIds: List<String> = emptyList()
)

data class MaintenanceKickFilterResponse(
    val discordIds: List<String> = emptyList()
)


// ============================================
// Anticheat Media Callback (Lua -> Kotlin)
// ============================================

data class AnticheatMediaCallback(
    val discordId: Long,
    val url: String,
    val type: String, // "screenshot" oder "video"
    /** UTC in ms, vom Spielserver beim Entstehen gesetzt (Warteschlange in te_bridge). Optional. */
    val occurredAt: Long? = null,
    /** Eindeutig je Ereignis — Duplikat-Erkennung bei Wiederholung. Optional. */
    val eventId: String? = null,
)

data class ActivePlayerList(
    val playerName: String?,
    val playerId: Long?,
    val discordId: String?,
    val license1Id: String?,
    val license2Id: String?,
    val steamId: String?,
    val fiveMId: String?,
    val xblId: String?,
    val liveId: String?,
    val hardwareIds: List<String>,
    val charId: Int?,
)

// ============================================
// LiveMap – Spielerpositionen (Lua -> Kotlin)
// ============================================

data class PlayerPosition(
    val playerId: Long?,
    val discordId: String?,
    val worldX: Double,
    val worldY: Double,
    val heading: Double?,
    val ping: Int? = null,
    val inVehicle: Boolean? = null,
)

// LiveMap – angereicherte Sicht fürs Frontend (Lua-Daten + DB-Nachschlag), siehe LiveMapEnrichmentService
data class LiveMapPlayerView(
    val playerId: Long?,
    val discordId: String?,
    val worldX: Double,
    val worldY: Double,
    val heading: Double?,
    val ping: Int?,
    val inVehicle: Boolean?,
    val playerName: String,
    val livePlayTimeMinutes: Long,
    // Ohne @get:JsonProperty serialisiert Jackson den Kotlin-Getter isAdmin() als "admin"
    // -- das JS liest position.isAdmin und bekaeme sonst immer undefined (Filter "Nur Admins" tot).
    @get:JsonProperty("isAdmin")
    val isAdmin: Boolean,
    val adminGroupColor: String?,
    val recentlyConnected: Boolean,
)
