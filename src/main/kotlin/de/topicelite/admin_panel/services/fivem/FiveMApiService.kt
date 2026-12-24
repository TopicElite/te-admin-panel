package de.topicelite.admin_panel.services.fivem

import de.topicelite.admin_panel.discord.DiscordId
import de.topicelite.admin_panel.discord.discordId
import com.fasterxml.jackson.annotation.JsonIgnoreProperties
import de.topicelite.admin_panel.enums.AntiCheatUnbanStatus
import de.topicelite.admin_panel.gameschema.CharacterId
import de.topicelite.admin_panel.services.fivem.BridgeReplies.NO_ANSWER
import de.topicelite.admin_panel.services.fivem.BridgeReplies.PREVIEW_LENGTH
import de.topicelite.admin_panel.services.fivem.BridgeReplies.REQUEST_FAILED
import de.topicelite.admin_panel.services.fivem.BridgeReplies.UNREADABLE
import de.topicelite.admin_panel.services.fivem.BridgeReplies.serverErrorText
import de.topicelite.admin_panel.services.settings.FiveMApiSettingsService
import de.topicelite.admin_panel.utils.LogRedaction
import org.slf4j.LoggerFactory
import org.springframework.http.HttpStatus
import org.springframework.stereotype.Service
import org.springframework.web.client.HttpClientErrorException
import org.springframework.web.client.HttpServerErrorException
import org.springframework.web.client.ResourceAccessException
import org.springframework.web.client.RestClientException

/**
 * Calls from the panel to the running FiveM server (`te_bridge`, which answers itself, asks a script such as `te_jobs`, or hands over to `te_staff`).
 *
 * Three kinds of result:
 * - `Boolean` for calls without an alternative: worked or not;
 * - [FiveMCallResult] for routes with a database fallback: it may only apply on
 *   [FiveMCallResult.Unreachable], never on a business refusal (HTTP 4xx);
 * - [BundleGrantCallResult] and [StashRemoveCallResult] for writing routes, where a read timeout
 *   or 5xx means "outcome unknown".
 */
@Service
class FiveMApiService(
    private val fiveMApiSettingsService: FiveMApiSettingsService,
) {

    private val logger = LoggerFactory.getLogger(FiveMApiService::class.java)

    private val bridge = BridgeClient(fiveMApiSettingsService)

    // Players and server

    fun postRelogPlayer(source: String?, discordId: DiscordId?, reason: String): Boolean =
        send("/v1/player/relog", mapOf("source" to source, "discordId" to wire(discordId), "reason" to reason),
            sent = { logger.debug("[FiveM API] Relog sent") },
            failed = { logger.error("[FiveM API] Relog failed: ${it.message}") })

    fun postKickPlayer(source: String?, discordId: DiscordId?, reason: String?, kickedBy: String?): Boolean =
        send("/v1/player/kick",
            mapOf("source" to source, "discordId" to wire(discordId), "reason" to reason, "kickedBy" to kickedBy),
            sent = { logger.debug("[FiveM API] Kick sent") },
            failed = { logger.error("[FiveM API] Kick failed: ${it.message}") })

    /** @param type info, warning, error or success */
    fun postSendMessageToPlayer(source: String?, discordId: String?, title: String, message: String, type: String = "info"): Boolean =
        send("/v1/server/message",
            mapOf("source" to source, "discordId" to discordId, "title" to title, "message" to message, "type" to type),
            sent = { logger.debug("[FiveM API] Message sent") },
            failed = { logger.error("[FiveM API] Message send failed: ${it.message}") })

    fun postShowSanctionPresenter(source: String?, discordId: String?, reason: String, adminName: String): Boolean =
        send("/v1/server/message",
            mapOf(
                "source" to source, "discordId" to discordId, "presenter" to "true", "sanctionType" to "warn",
                "reason" to reason, "adminName" to adminName,
            ),
            sent = { logger.debug("[FiveM API] SanctionPresenter sent") },
            failed = { logger.error("[FiveM API] SanctionPresenter failed: ${it.message}") })

    /**
     * Waiting players hang in the deferral; without this push they would only learn about the end
     * of maintenance on their next reconnect.
     */
    fun postMaintenanceState(active: Boolean, title: String, message: String): Boolean =
        send("/v1/server/maintenance", mapOf("active" to active, "title" to title, "message" to message),
            sent = { logger.info("[FiveM API] Maintenance state pushed: active=$active") },
            failed = { logger.error("[FiveM API] Maintenance state push failed: ${it.message}") })

    /**
     * Tells te_bridge that the game UI settings changed; it fetches them again from `GET /api/fivem/server/ui-theme`.
     * A failure is harmless (te_bridge fetches at start and every 10 minutes anyway), so it is only debug-logged.
     */
    fun postUiThemeChanged(): Boolean =
        send("/v1/ui/theme", emptyMap(),
            sent = { logger.debug("[FiveM API] UI theme change pushed") },
            failed = { logger.debug("[FiveM API] UI theme push failed: {}", it.message) })

    /** Kicks all players without maintenance bypass. */
    fun postMaintenanceKick(reason: String): Boolean =
        send("/v1/server/maintenance/kick", mapOf("reason" to reason),
            sent = { logger.info("[FiveM API] Maintenance kick triggered") },
            failed = { logger.error("[FiveM API] Maintenance kick failed: ${it.message}") })

    /**
     * Tells the FiveM server about a security whitelist change; it forwards it via event to the
     * blacklist enforcer.
     */
    fun updateWhitelist(discordId: DiscordId, whitelisted: Boolean, updatedBy: String, reason: String? = null): Boolean =
        send("/v1/security/whitelist/update",
            mapOf("discordId" to discordId.value, "whitelisted" to whitelisted, "updatedBy" to updatedBy, "reason" to reason),
            sent = { logger.debug("[FiveM API] Security whitelist update sent") },
            failed = { logger.error("[FiveM API] Security whitelist update failed: ${it.message}") })

    // Anticheat (WaveShield)

    /**
     * Unbans at WaveShield (`exports["WaveShield"]:unbanPlayer`). te_staff always answers HTTP 200,
     * the outcome is in the body, see [AntiCheatUnbanStatus].
     */
    fun postAntiCheatUnban(antiCheatBanId: String, reason: String): AntiCheatUnbanResult {
        return try {
            val body = bridge.get("/v1/anticheat/unban", mapOf("banId" to antiCheatBanId, "reason" to reason))
                .toEntity(String::class.java)
                .body
            val result = BridgeReplies.antiCheatUnban(body)
            if (result.status == AntiCheatUnbanStatus.FAILED)
                logger.error("[FiveM API] Anticheat unban FAILED for banId: $antiCheatBanId: ${result.error}")
            else
                logger.info("[FiveM API] Anticheat unban for banId: $antiCheatBanId → ${result.status}")
            result
        } catch (e: RestClientException) {
            logger.error("[FiveM API] Anticheat unban failed for banId: $antiCheatBanId: ${e.message} (cause: ${e.cause?.javaClass?.simpleName}: ${e.cause?.message})", e)
            AntiCheatUnbanResult(AntiCheatUnbanStatus.FAILED, "FiveM-Server nicht erreichbar: ${e.message?.take(PREVIEW_LENGTH)}")
        }
    }

    data class AntiCheatUnbanResult(val status: AntiCheatUnbanStatus, val error: String? = null)

    fun postAntiCheatBan(source: String?, discordId: DiscordId?, reason: String, correlationId: Long): Boolean =
        send("/v1/anticheat/ban",
            mapOf("source" to source, "discordId" to wire(discordId), "reason" to reason, "correlationId" to correlationId),
            sent = { logger.info("[FiveM API] Anticheat ban triggered for discordId: $discordId, correlationId: $correlationId") },
            failed = { logger.error("[FiveM API] Anticheat ban failed for discordId: $discordId: ${it.message}") })

    fun postAnticheatScreenshot(source: String?, discordId: DiscordId): Boolean =
        send("/v1/anticheat/screenshot", mapOf("source" to source, "discordId" to discordId.value),
            sent = { logger.info("[FiveM API] Anticheat screenshot triggered for discordId: $discordId") },
            failed = { logger.error("[FiveM API] Anticheat screenshot failed for discordId: $discordId: ${it.message}") })

    fun postAnticheatVideo(source: String?, discordId: DiscordId, durationSeconds: Int): Boolean =
        send("/v1/anticheat/video",
            mapOf("source" to source, "discordId" to discordId.value, "durationSeconds" to durationSeconds),
            sent = { logger.info("[FiveM API] Anticheat video triggered for discordId: $discordId, duration: ${durationSeconds}s") },
            failed = { logger.error("[FiveM API] Anticheat video failed for discordId: $discordId: ${it.message}") })

    // IC permissions and design

    /**
     * FiveM applies the diff parameters directly without asking back; [addAce]/[removeAce] in the
     * format `ace|value` (e.g. `identifier.God|allow`).
     */
    fun postIcRefresh(
        discordId: DiscordId,
        addGroup: String? = null,
        removeGroup: String? = null,
        addAce: String? = null,
        removeAce: String? = null,
    ): Boolean =
        send("/v1/permissions/refresh",
            mapOf(
                "discordId" to discordId.value,
                "addGroup" to addGroup,
                "removeGroup" to removeGroup,
                "addAce" to addAce,
                "removeAce" to removeAce,
            ),
            sent = { logger.debug("[FiveM API] IC refresh sent for discordId: $discordId") },
            failed = { logger.warn("[FiveM API] IC refresh failed for discordId: $discordId: ${it.message}") })

    /**
     * Fire-and-forget: a failure does not matter, the menu reads the values from the rank reply
     * on its next opening anyway.
     */
    fun postDesignUpdate(discordId: DiscordId, theme: String, corners: String, accent: String): Boolean =
        send("/v1/design/update",
            mapOf("discordId" to discordId.value, "theme" to theme, "corners" to corners, "accent" to accent),
            sent = { logger.debug("[FiveM API] Design update sent for discordId: $discordId") },
            failed = { logger.debug("[FiveM API] Design update not delivered for discordId: $discordId: ${it.message}") })

    /** Syncs the permissions of all online players of the group after ACE changes to it. */
    fun postSyncGroupPermissions(groupName: String): Boolean =
        send("/v1/permissions/sync-group", mapOf("groupName" to groupName),
            sent = { logger.debug("[FiveM API] Sync group permissions sent for group: $groupName") },
            failed = { logger.warn("[FiveM API] Sync group permissions failed for group: $groupName: ${it.message}") })

    /**
     * Moves a group in the live FiveM principal inheritance. Expects already **resolved** effective
     * parent names: [oldParent] is removed via `remove_principal`, [newParent] set via
     * `add_principal`. Null/blank = no such action.
     */
    fun postSyncGroupParent(groupName: String, oldParent: String?, newParent: String?): Boolean =
        send("/v1/permissions/sync-group-parent",
            mapOf("groupName" to groupName, "oldParent" to oldParent, "newParent" to newParent),
            sent = { logger.debug("[FiveM API] Sync group parent: $groupName (old=$oldParent, new=$newParent)") },
            failed = { logger.warn("[FiveM API] Sync group parent failed for $groupName: ${it.message}") })

    // Immigration (te_bridge, area immigration)

    @JsonIgnoreProperties(ignoreUnknown = true)
    data class ImmigrationProcessResponse(val success: Boolean = false, val error: String? = null)

    @JsonIgnoreProperties(ignoreUnknown = true)
    data class ImmigrationWaitingPlayer(
        val id: Int = 0,
        val name: String = "",
        val characterName: String = "",
        val sessionSeconds: Long = 0,
        val identifier: String? = null,
        val discord: String? = null,
    )

    @JsonIgnoreProperties(ignoreUnknown = true)
    data class ImmigrationWaitingResponse(val available: Boolean = false, val players: List<ImmigrationWaitingPlayer> = emptyList())

    /**
     * Waiting players according to te_bridge. `null` when the server does not answer or te_bridge
     * does not know the list (`available = false`); the caller then uses the database.
     */
    fun fetchImmigrationWaiting(): List<ImmigrationWaitingPlayer>? {
        return try {
            bridge.get("/v1/immigration/waiting")
                .body(ImmigrationWaitingResponse::class.java)
                ?.takeIf { it.available }
                ?.players
        } catch (e: RestClientException) {
            logger.debug("[FiveM API] fetchImmigrationWaiting failed: ${e.message}")
            null
        }
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    data class OnlineCharacter(val id: String = "", val job: String? = null, val grade: Int? = null)

    @JsonIgnoreProperties(ignoreUnknown = true)
    data class OnlineCharactersResponse(val characters: List<OnlineCharacter> = emptyList())

    /**
     * The online characters with their live job (`/v1/jobs/online`, answered by te_bridge). ESX and QBCore save the job
     * of an online character late, so member counts take these live and leave them out of the database count.
     * `null` when the server does not answer or its te_bridge does not know the route yet.
     */
    fun fetchOnlineCharacters(): List<OnlineCharacter>? {
        return try {
            bridge.get("/v1/jobs/online")
                .body(OnlineCharactersResponse::class.java)
                ?.characters
                ?.filter { it.id.isNotBlank() }
        } catch (e: RestClientException) {
            logger.debug("[FiveM API] fetchOnlineCharacters failed: ${e.message}")
            null
        }
    }

    fun admitImmigration(officerSrc: String, targetSrc: String, note: String): ImmigrationProcessResponse? {
        return try {
            bridge.get("/v1/immigration/admit", mapOf("officerSrc" to officerSrc, "targetSrc" to targetSrc, "note" to note))
                .body(ImmigrationProcessResponse::class.java)
        } catch (e: RestClientException) {
            logger.warn("[FiveM API] admitImmigration failed: ${e.message}")
            null
        }
    }

    // Vehicles

    fun storeVehicleViaFivem(plate: String): Boolean =
        send("/v1/vehicle/store", mapOf("plate" to plate),
            sent = { logger.info("[FiveM API] Vehicle store sent for plate: {}", LogRedaction.plate(plate)) },
            failed = { logger.warn("[FiveM API] Vehicle store failed for plate {}: {}", LogRedaction.plate(plate), it.message) })

    /**
     * Updates the `ox_inventory` cache after a plate change.
     *
     * `ox_inventory` keeps trunk and glovebox as `trunk<PLATE>` / `glove<PLATE>` in memory for up to
     * five minutes after storing. Without this call the next save would write to the **old** plate,
     * whose row no longer exists, and the last inventory state would be lost. The database change
     * does not depend on it; `false` only means "server not reachable".
     */
    fun updateVehiclePlateViaFivem(oldPlate: String, newPlate: String): Boolean =
        send("/v1/vehicle/plate", mapOf("oldPlate" to oldPlate, "newPlate" to newPlate),
            sent = { logger.info("[FiveM API] Plate update sent: {} -> {}", LogRedaction.plate(oldPlate), LogRedaction.plate(newPlate)) },
            failed = { logger.warn("[FiveM API] Plate update failed ({} -> {}): {}", LogRedaction.plate(oldPlate), LogRedaction.plate(newPlate), it.message) })

    // Multijob

    /** Refused when `maxJobs` is reached or the job already exists. */
    fun multiJobAdd(id: CharacterId, jobName: String, grade: Int): FiveMCallResult =
        callMultiJob("/v1/multijob/add", mapOf("identifier" to id.value, "jobName" to jobName, "grade" to grade))

    /** If it was the active job, the multijob script falls back to its default job. */
    fun multiJobRemove(id: CharacterId, jobName: String): FiveMCallResult =
        callMultiJob("/v1/multijob/remove", mapOf("identifier" to id.value, "jobName" to jobName))

    /** Also changes the framework grade if it is the active job. */
    fun multiJobGrade(id: CharacterId, jobName: String, grade: Int): FiveMCallResult =
        callMultiJob("/v1/multijob/grade", mapOf("identifier" to id.value, "jobName" to jobName, "grade" to grade))

    /**
     * Updates the **runtime** job of an online character (te_bridge, framework `setJob`).
     *
     * For an offline character the route reports success without doing anything; the panel then
     * writes the database itself.
     */
    fun multiJobSetActive(id: CharacterId, jobName: String, grade: Int): FiveMCallResult =
        callMultiJob("/v1/multijob/active", mapOf("identifier" to id.value, "jobName" to jobName, "grade" to grade))

    /**
     * Limit of the multijob script (te_bridge `getMultijobLimit`, route `/v1/multijob/limit`).
     *
     * @return `null` when the server is not reachable or the script does not say — then the panel sets no limit
     *   and the script decides, instead of inventing one.
     */
    fun multiJobMaxJobs(): Int? {
        return try {
            BridgeReplies.maxJobs(bridge.get("/v1/multijob/limit").toEntity(String::class.java).body)
        } catch (e: Exception) {
            logger.debug("[FiveM API] maxJobs not available: ${e.message}")
            null
        }
    }

    /**
     * A refusal of the multijob script (HTTP 409, e.g. limit reached) must read differently from an unreachable
     * server: [CharacterJobService] shows the script's reason for the one and "nothing changed" for the other.
     */
    private fun callMultiJob(path: String, params: Map<String, Any?>): FiveMCallResult =
        callWithVerdict("Multijob", path, params) { rejected("Multijob", path, it) }

    // Bundle grants

    /**
     * Grants a `te_bundle` via `te_staff:bundleGrant`; [itemsJson] = `[{name,count}]`.
     *
     * Without a readable reply the bundle may still have arrived ([BundleGrantCallResult.Uncertain]);
     * then the panel must neither store it offline nor encourage a retry. Only a failure **while
     * connecting** or HTTP 404 (route unknown to the running `te_bridge`) means "nothing happened".
     */
    fun bundleGrant(
        id: CharacterId,
        itemsJson: String,
        reason: String,
        createdBy: String,
        createdByDiscordId: String?,
        bundleId: String,
    ): BundleGrantCallResult {
        val path = "/v1/bundle/grant"
        val params = mapOf(
            "identifier" to id.value,
            "items" to itemsJson,
            "reason" to reason,
            "createdBy" to createdBy,
            "createdByDiscordId" to createdByDiscordId,
            "bundleId" to bundleId,
        )
        return when (val reply = callWriteRoute(path, params)) {
            is WriteReply.Answered -> BridgeReplies.bundleGrant(reply.body) ?: run {
                logger.warn("[FiveM API] Bundle {} — reply not readable: {}", bundleId, reply.body?.take(PREVIEW_LENGTH))
                BundleGrantCallResult.Uncertain(UNREADABLE)
            }
            WriteReply.RouteMissing -> {
                logger.warn("[FiveM API] {} unknown (404) — te_bridge without bundle route?", path)
                BundleGrantCallResult.Unreachable
            }
            is WriteReply.Rejected -> {
                logger.info("[FiveM API] Bundle {} rejected: {}", bundleId, reply.reason)
                BundleGrantCallResult.Rejected(reply.reason)
            }
            is WriteReply.ServerError -> {
                logger.error("[FiveM API] Bundle {} — server error {}: {}", bundleId, reply.status, reply.bodyPreview)
                BundleGrantCallResult.Uncertain(serverErrorText(reply.status))
            }
            is WriteReply.ConnectFailed -> {
                logger.warn("[FiveM API] Bundle {} — server not reachable: {}", bundleId, reply.message)
                BundleGrantCallResult.Unreachable
            }
            is WriteReply.NoAnswer -> {
                logger.error("[FiveM API] Bundle {} — no reply: {}", bundleId, reply.message)
                BundleGrantCallResult.Uncertain(NO_ANSWER)
            }
            is WriteReply.Failed -> {
                logger.error("[FiveM API] Bundle {} — error: {}", bundleId, reply.message)
                BundleGrantCallResult.Uncertain(REQUEST_FAILED)
            }
        }
    }

    // Stashes (ox_inventory)

    /**
     * Removes an item from a stash via `te_bridge` (`/v1/stash/remove-item`).
     *
     * ox_inventory keeps open stashes in memory and writes them back on its next save, so a
     * database-only change would be lost. The server therefore removes it itself when the stash is
     * loaded and otherwise reports `loaded = false`; only then does [FiveMStashService] write the table.
     *
     * [item] is the item name the UI showed in the slot. The Lua side checks it against the live
     * state and refuses if something else is there now, instead of removing the wrong item.
     *
     * @param owner blank for shared stashes
     */
    fun stashRemoveItem(name: String, owner: String, slot: Int, count: Int, item: String): StashRemoveCallResult {
        val path = "/v1/stash/remove-item"
        val params = mapOf(
            "name" to name,
            "owner" to owner.takeIf { it.isNotBlank() },
            "slot" to slot,
            "count" to count,
            "item" to item,
        )
        return when (val reply = callWriteRoute(path, params)) {
            is WriteReply.Answered -> BridgeReplies.stashRemove(reply.body, count) ?: run {
                logger.warn("[FiveM API] Stash '{}' — reply not readable: {}", name, reply.body?.take(PREVIEW_LENGTH))
                StashRemoveCallResult.Uncertain(UNREADABLE)
            }
            WriteReply.RouteMissing -> {
                logger.warn("[FiveM API] {} unknown (404) — te_bridge without stash route?", path)
                StashRemoveCallResult.RouteMissing
            }
            is WriteReply.Rejected -> {
                logger.info("[FiveM API] Stash '{}' — rejected: {}", name, reply.reason)
                StashRemoveCallResult.Rejected(reply.reason)
            }
            is WriteReply.ServerError -> {
                logger.error("[FiveM API] Stash '{}' — server error {}: {}", name, reply.status, reply.bodyPreview)
                StashRemoveCallResult.Uncertain(serverErrorText(reply.status))
            }
            is WriteReply.ConnectFailed -> {
                logger.warn("[FiveM API] Stash '{}' — server not reachable: {}", name, reply.message)
                StashRemoveCallResult.Unreachable
            }
            is WriteReply.NoAnswer -> {
                logger.error("[FiveM API] Stash '{}' — no reply: {}", name, reply.message)
                StashRemoveCallResult.Uncertain(NO_ANSWER)
            }
            is WriteReply.Failed -> {
                logger.error("[FiveM API] Stash '{}' — error: {}", name, reply.message)
                StashRemoveCallResult.Uncertain(REQUEST_FAILED)
            }
        }
    }

    // Jobs (te_jobs), world (te_world) and other live routes

    /**
     * Writes via `/v1/jobs/…` or `/v1/world/…` → `te_bridge` → `exports.te_jobs` / `exports.te_world`.
     *
     * Deliberately **without** database fallback: `te_jobs` keeps jobs and points in memory and
     * pushes every change to the clients; a direct database write would stay invisible in game until
     * the next restart.
     *
     * The result separates a business refusal (HTTP 409) from "not reachable". A read timeout ends
     * up in [FiveMCallResult.Unreachable] although the change may have arrived, so the UI says
     * "check the state", not "nothing happened".
     */
    internal fun callJobs(path: String, params: Map<String, Any?>): FiveMCallResult =
        callWithVerdict("Jobs", path, params) { e ->
            if (isNotFound(e)) {
                logger.warn("[FiveM API] {} unknown (404) — te_bridge without jobs route?", path)
                FiveMCallResult.Rejected(OUTDATED_BRIDGE)
            } else rejected("Jobs", path, e)
        }

    /** Creates or updates a job with its grades. [defJson]: `{name,label,whitelisted,grades:[{name,label,salary,from?}],bossGrades?}`. */
    fun jobSave(defJson: String, actorName: String, actorId: String): FiveMCallResult =
        callJobs("/v1/jobs/save", mapOf("def" to defJson, "actorName" to actorName, "actorId" to actorId))

    /** Deletes grades, settings and points too. 409 `job_in_use` while anyone has the job. */
    fun jobDelete(jobName: String, actorName: String, actorId: String): FiveMCallResult =
        callJobs("/v1/jobs/delete", mapOf("jobName" to jobName, "actorName" to actorName, "actorId" to actorId))

    /** [dataJson]: `{type, bossGrades}` as in `te_jobs.data`. */
    fun jobSettings(jobName: String, dataJson: String, actorName: String, actorId: String): FiveMCallResult =
        callJobs("/v1/jobs/settings", mapOf("jobName" to jobName, "data" to dataJson, "actorName" to actorName, "actorId" to actorId))

    /** Creates (without `id`) or updates a point. */
    fun jobPointUpsert(pointJson: String, actorName: String, actorId: String): FiveMCallResult =
        callJobs("/v1/jobs/point", mapOf("point" to pointJson, "actorName" to actorName, "actorId" to actorId))

    fun factionBanSet(id: CharacterId, days: Int, actorName: String, actorId: String): FiveMCallResult =
        callJobs("/v1/jobs/faction-ban/set", mapOf("identifier" to id.value, "days" to days, "actorName" to actorName, "actorId" to actorId))

    /** 409 "no ban" is a refusal, not an error. */
    fun factionBanRemove(id: CharacterId, actorName: String, actorId: String): FiveMCallResult =
        callJobs("/v1/jobs/faction-ban/remove", mapOf("identifier" to id.value, "actorName" to actorName, "actorId" to actorId))

    /** The stash content in `ox_inventory` is kept. */
    fun jobPointDelete(id: Long, actorName: String, actorId: String): FiveMCallResult =
        callJobs("/v1/jobs/point/delete", mapOf("id" to id, "actorName" to actorName, "actorId" to actorId))

    /** [kind] = blip|npc|elevator, [dataJson] = entry (with id = update). */
    fun worldSave(kind: String, dataJson: String, actorName: String, actorId: String): FiveMCallResult =
        callJobs("/v1/world/save", mapOf("kind" to kind, "data" to dataJson, "actorName" to actorName, "actorId" to actorId))

    fun worldDelete(kind: String, id: Long, actorName: String, actorId: String): FiveMCallResult =
        callJobs("/v1/world/delete", mapOf("kind" to kind, "id" to id, "actorName" to actorName, "actorId" to actorId))

    /**
     * Reloads the `/report` settings (te_staff fetches `GET /api/fivem/report/config`). On failure
     * the old values apply until the next resource start or 10-minute poll; the panel checks itself
     * when creating a report anyway.
     */
    fun reportConfigReload(): FiveMCallResult =
        callJobs("/v1/report/config/reload", emptyMap())

    // Transport

    /**
     * `toBodilessEntity`, because FiveM answers with `application/octet-stream` and an empty body.
     */
    private inline fun send(
        path: String,
        params: Map<String, Any?>,
        sent: () -> Unit,
        failed: (RestClientException) -> Unit,
    ): Boolean = try {
        bridge.get(path, params).toBodilessEntity()
        sent()
        true
    } catch (e: RestClientException) {
        failed(e)
        false
    }

    /** 4xx is decided by [onClientError]. */
    private inline fun callWithVerdict(
        label: String,
        path: String,
        params: Map<String, Any?>,
        onClientError: (HttpClientErrorException) -> FiveMCallResult,
    ): FiveMCallResult = try {
        bridge.get(path, params).toBodilessEntity()
        logger.debug("[FiveM API] $label {} ok", path)
        FiveMCallResult.Ok
    } catch (e: HttpClientErrorException) {
        onClientError(e)
    } catch (e: RestClientException) {
        logger.warn("[FiveM API] $label {} not reachable: {}", path, e.message)
        FiveMCallResult.Unreachable
    }

    /**
     * The reason comes from the already buffered error body
     * ([HttpClientErrorException.getResponseBodyAsString]): no message converter, so not the pitfall
     * of `.retrieve().body(String::class.java)`.
     */
    private fun rejected(label: String, path: String, e: HttpClientErrorException): FiveMCallResult {
        val reason = BridgeReplies.errorReason(e.responseBodyAsString)
        logger.info("[FiveM API] $label {} rejected: {}", path, reason)
        return FiveMCallResult.Rejected(reason)
    }

    private fun callWriteRoute(path: String, params: Map<String, Any?>): WriteReply = try {
        WriteReply.Answered(bridge.get(path, params).toEntity(String::class.java).body)
    } catch (e: HttpClientErrorException) {
        if (isNotFound(e)) WriteReply.RouteMissing
        else WriteReply.Rejected(BridgeReplies.errorReason(e.responseBodyAsString))
    } catch (e: HttpServerErrorException) {
        WriteReply.ServerError(e.statusCode.value(), e.responseBodyAsString.take(PREVIEW_LENGTH))
    } catch (e: ResourceAccessException) {
        if (BridgeReplies.isConnectFailure(e)) WriteReply.ConnectFailed(e.message) else WriteReply.NoAnswer(e.message)
    } catch (e: RestClientException) {
        WriteReply.Failed(e.message)
    }

    private fun isNotFound(e: HttpClientErrorException) = e.statusCode.value() == HttpStatus.NOT_FOUND.value()

    /** Outcome of a writing route, before [bundleGrant] or [stashRemoveItem] interpret it. */
    private sealed interface WriteReply {
        data class Answered(val body: String?) : WriteReply
        /** HTTP 404: the running `te_bridge` does not know the route. */
        data object RouteMissing : WriteReply
        data class Rejected(val reason: String) : WriteReply
        data class ServerError(val status: Int, val bodyPreview: String) : WriteReply
        /** Connecting failed: the server certainly did not see the request. */
        data class ConnectFailed(val message: String?) : WriteReply
        /** Connected but no reply (read timeout): outcome unknown. */
        data class NoAnswer(val message: String?) : WriteReply
        data class Failed(val message: String?) : WriteReply
    }

    /**
     * Player routes take `source` or `discordId`; te_staff reads `0` as "no Discord id" (`resolvePlayer`). An unknown
     * id therefore goes out as `0`.
     */
    private fun wire(discordId: DiscordId?): Long = discordId?.value ?: NO_DISCORD_ID

    private companion object {
        const val OUTDATED_BRIDGE = "Der FiveM-Server kennt diese Funktion noch nicht (te_bridge zu alt)."
        const val NO_DISCORD_ID = 0L
    }
}
