package de.topicelite.admin_panel.models

import de.topicelite.admin_panel.time.utcNow
import com.fasterxml.jackson.annotation.JsonProperty
import de.topicelite.admin_panel.entities.FiveMUser
import java.time.LocalDateTime

/** Standard API response wrapper. */
data class ApiResponse<T>(
    val success: Boolean,
    val message: String? = null,
    val data: T? = null,
    val timestamp: LocalDateTime = utcNow()
)

// ============================================
// Player data: FiveM -> panel
// ============================================

/** Request: FiveM sends a player's connection data. */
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
    /** UTC in ms, set by the game server when the event occurs (te_bridge queue). Optional. */
    val occurredAt: Long? = null,
    /** Unique per event, detects duplicates on retries. Optional. */
    val eventId: String? = null,
)

data class PlayerDrop(
    val playerName: String?,
    val playerId: Long?,
    val reason: String?,
    val resource: String?,
    val clientDropReason: String?,
    /** UTC in ms, set by the game server when the event occurs (te_bridge queue). Optional. */
    val occurredAt: Long? = null,
    /** Unique per event, detects duplicates on retries. Optional. */
    val eventId: String? = null,
)

// ============================================
// Panel -> FiveM (kick/ban commands)
// ============================================

/** Request: the panel sends a kick command to FiveM. */
data class KickPlayerRequest(
    val fiveMUser: FiveMUser,
    val reason: String,
    val kickedBy: String
)

/** Request: the panel sends a ban notification to FiveM. */
data class BanNotifyRequest(
    val discordId: Long,
    val reason: String,
    val bannedBy: String,
    val duration: String?, // null = permanent
    val expiresAt: LocalDateTime?
)

// ============================================
// Server status
// ============================================

/** Response: current server status. */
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
    val playTime: Int // in minutes
)

// ============================================
// Whitelist-Sync
// ============================================
// The whitelist update to FiveM is a GET with query params (`FiveMApiService.updateWhitelist`),
// not a request object.

/** Request: security whitelist import from the blacklist enforcer. */
data class SecurityWhitelistImportRequest(
    val discordId: String,
    val reason: String,
    val whitelistDate: String? = null,
    /** UTC in ms, set by the game server when the event occurs (te_bridge queue). Optional. */
    val occurredAt: Long? = null,
    /** Unique per event, detects duplicates on retries. Optional. */
    val eventId: String? = null,
)

// ============================================
// Character Join/Leave Events
// ============================================

/** Request: FiveM sends a character join/leave event. */
data class CharacterEventJoin(
    val playerName: String?,
    val playerId: Long?,
    val identifier: String?,
    val charId: Int?,
    /** UTC in ms, set by the game server when the event occurs (te_bridge queue). Optional. */
    val occurredAt: Long? = null,
    /** Unique per event, detects duplicates on retries. Optional. */
    val eventId: String? = null,
)

data class CharacterEventLeave(
    val playerName: String?,
    val playerId: Long?,
    val reason: String?,
    val resource: String?,
    val clientDropReason: String?,
    /** UTC in ms, set by the game server when the event occurs (te_bridge queue). Optional. */
    val occurredAt: Long? = null,
    /** Unique per event, detects duplicates on retries. Optional. */
    val eventId: String? = null,
)

// ============================================
// txAdmin Ban Event
// ============================================

/** Request: FiveM forwards the txAdmin event `txAdmin:events:playerBanned`. */
data class TxAdminBanEvent(
    val author: String?,           // name of the admin who issued the ban
    val reason: String?,           // ban reason
    val actionId: String?,         // unique action id
    val expiration: Long?,         // Unix timestamp or null (permanent)
    val durationInput: String?,    // duration input (e.g. "2 days", "permanent")
    val durationTranslated: String?, // readable duration or null
    val targetNetId: Int?,         // player's net id (null when banned offline)
    val targetIds: List<String>?,  // identifiers (discord, steam, license, etc.)
    val targetHwids: List<String>?, // hardware ids (may be empty)
    val targetName: String?,       // player name, or "identifiers" for legacy bans
    val kickMessage: String?,      // kick message shown
    /** UTC in ms, set by the game server when the event occurs (te_bridge queue). Optional. */
    val occurredAt: Long? = null,
    /** Unique per event, detects duplicates on retries. Optional. */
    val eventId: String? = null,
)

// ============================================
// Anticheat Ban Event
// ============================================

/** Request: the FiveM anti-cheat sends a ban event. */
data class AnticheatBanEvent(
    val data: AnticheatBanData,
    val banId: String?,              // anti-cheat ban id
    val correlationId: Long? = null, // UserBan.id for bans issued from the panel
    /** UTC in ms, set by the game server when the event occurs (te_bridge queue). Optional. */
    val occurredAt: Long? = null,
    /** Unique per event, detects duplicates on retries. Optional. */
    val eventId: String? = null,
)

/** Anti-cheat ban data. */
data class AnticheatBanData(
    val ip: String?,                // IP address or "Invalid"
    val steam: String?,             // Steam id or "Invalid"
    val name: String?,              // player name
    val live: String?,              // Microsoft Live id (e.g. "live:844425770871944")
    val discord: String?,           // Discord id as string
    val manual: Boolean?,           // manual or automatic ban
    val screenshoturl: String?,     // screenshot URL (may be empty)
    val license: String?,           // Rockstar license (e.g. "license:xxx")
    val reason: String?,            // ban reason
    val tokens: List<String>?,      // hardware tokens (e.g. "3:abc...", "4:xyz...")
    val xbl: String?,               // Xbox Live id (e.g. "xbl:xxx")
    @JsonProperty("fg_ts")
    val fgTs: AnticheatFingerprint? // fingerprint timestamps
)

/** Anti-cheat fingerprint data. */
data class AnticheatFingerprint(
    val t1: String?,                // token 1 (or "off")
    val t2: String?,                // token 2 (or "off")
    val t3: String?,                // token 3 (hash)
    val t4: String?                 // token 4 (id)
)

// ============================================
// Player connect check (whitelist, ban, ban evasion)
// ============================================

/** Request: FiveM sends the player connect check, with all identifiers and hardware ids for the ban evasion check. */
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

/** Response: uniform format of the player connect check. */
data class PlayerConnectCheckResponse(
    val allowed: Boolean,

    // reason flags (exactly one is true when allowed=false)
    val notOnDiscord: Boolean = false,
    val notWhitelisted: Boolean = false,
    val banned: Boolean = false,
    val securityBan: Boolean = false,

    // ban details (only when banned=true or securityBan=true)
    val permanent: Boolean? = null,
    val banEvasion: Boolean = false,
    val originalUser: String? = null,
    val reason: String? = null,
    val expiry: LocalDateTime? = null,       // temp bans only
    val duration: String? = null,            // readable, temp bans only

    // message for the player
    val message: String,

    // adaptive card for FiveM (JSON string)
    val adaptiveCard: String? = null,

    /**
     * Texts of the connect card from the templates (Settings → Discord → Templates): upper line, title,
     * text, footer. te_staff builds the card of the connect window from it (adaptivecard.lua).
     */
    val card: de.topicelite.admin_panel.discord.templates.GameCard? = null,

    // queue priority (lower number = higher priority, default = lowest)
    val queuePriority: Int = 500000,

    // maintenance mode: global state + whether this player may bypass it
    val maintenanceActive: Boolean = false,
    val maintenanceBypass: Boolean = false,

    /**
     * Minimum Discord account age (days) of the panel's account age check, 0 = no check. te_staff keeps the
     * last value and its fallback check (panel unreachable) uses it; older te_staff versions ignore it.
     */
    val accountAgeMinDays: Int = 0,
)


// ============================================
// Maintenance mode kick filter (Lua -> panel)
// ============================================

data class MaintenanceKickFilterRequest(
    val discordIds: List<String> = emptyList()
)

data class MaintenanceKickFilterResponse(
    val discordIds: List<String> = emptyList()
)


// ============================================
// Anti-cheat media callback (Lua -> panel)
// ============================================

data class AnticheatMediaCallback(
    val discordId: Long,
    val url: String,
    val type: String, // "screenshot" or "video"
    /** UTC in ms, set by the game server when the event occurs (te_bridge queue). Optional. */
    val occurredAt: Long? = null,
    /** Unique per event, detects duplicates on retries. Optional. */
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
// LiveMap player positions (Lua -> panel)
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

// LiveMap view for the frontend (Lua data + DB lookup), see LiveMapEnrichmentService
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
    // Without @get:JsonProperty Jackson serialises the getter isAdmin() as "admin"; the JS reads
    // position.isAdmin and would always get undefined (breaking the admins-only filter).
    @get:JsonProperty("isAdmin")
    val isAdmin: Boolean,
    val adminGroupColor: String?,
    val recentlyConnected: Boolean,
)
