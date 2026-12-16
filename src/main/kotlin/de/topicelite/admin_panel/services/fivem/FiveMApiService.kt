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
 * Aufrufe vom Panel an den laufenden FiveM-Server (`te_bridge` → Exports in `te_staff`).
 *
 * Drei Arten von Ergebnis:
 * - `Boolean` für Aufrufe ohne Alternative — geklappt oder nicht;
 * - [FiveMCallResult] für Routen mit Datenbank-Weg: der darf nur bei
 *   [FiveMCallResult.Unreachable] greifen, nie bei einer fachlichen Ablehnung (HTTP 4xx);
 * - [BundleGrantCallResult] und [StashRemoveCallResult] für schreibende Routen, bei denen ein
 *   Read-Timeout oder 5xx „Ausgang unbekannt“ heißt.
 */
@Service
class FiveMApiService(
    private val fiveMApiSettingsService: FiveMApiSettingsService,
) {

    private val logger = LoggerFactory.getLogger(FiveMApiService::class.java)

    private val bridge = BridgeClient(fiveMApiSettingsService)

    // Spieler und Server

    fun postRelogPlayer(source: String?, discordId: DiscordId?, reason: String): Boolean =
        send("/v1/player/relog", mapOf("source" to source, "discordId" to wire(discordId), "reason" to reason),
            sent = { logger.debug("[FiveM API] Relog sent") },
            failed = { logger.error("[FiveM API] Relog failed: ${it.message}") })

    fun postKickPlayer(source: String?, discordId: DiscordId?, reason: String?, kickedBy: String?): Boolean =
        send("/v1/player/kick",
            mapOf("source" to source, "discordId" to wire(discordId), "reason" to reason, "kickedBy" to kickedBy),
            sent = { logger.debug("[FiveM API] Kick sent") },
            failed = { logger.error("[FiveM API] Kick failed: ${it.message}") })

    /** @param type info, warning, error oder success */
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
     * Pusht den Wartungs-Zustand an den FiveM-Server. Wartende Spieler hängen im Deferral —
     * ohne diesen Push würden sie erst beim nächsten Reconnect vom Ende der Wartung erfahren.
     */
    fun postMaintenanceState(active: Boolean, title: String, message: String): Boolean =
        send("/v1/server/maintenance", mapOf("active" to active, "title" to title, "message" to message),
            sent = { logger.info("[FiveM API] Maintenance state pushed: active=$active") },
            failed = { logger.error("[FiveM API] Maintenance state push failed: ${it.message}") })

    /** Kickt alle Spieler ohne Wartungs-Bypass (Button auf der Wartungsseite). */
    fun postMaintenanceKick(reason: String): Boolean =
        send("/v1/server/maintenance/kick", mapOf("reason" to reason),
            sent = { logger.info("[FiveM API] Maintenance kick triggered") },
            failed = { logger.error("[FiveM API] Maintenance kick failed: ${it.message}") })

    /**
     * Informiert den FiveM-Server über eine Security-Whitelist-Änderung; er leitet sie per Event an
     * den Blacklist Enforcer weiter.
     */
    fun updateWhitelist(discordId: DiscordId, whitelisted: Boolean, updatedBy: String, reason: String? = null): Boolean =
        send("/v1/security/whitelist/update",
            mapOf("discordId" to discordId.value, "whitelisted" to whitelisted, "updatedBy" to updatedBy, "reason" to reason),
            sent = { logger.debug("[FiveM API] Security whitelist update sent") },
            failed = { logger.error("[FiveM API] Security whitelist update failed: ${it.message}") })

    // Anticheat (WaveShield)

    /**
     * Entbannt bei WaveShield (`exports["WaveShield"]:unbanPlayer`). te_staff antwortet immer mit
     * HTTP 200, der Ausgang steht im Body — siehe [AntiCheatUnbanStatus].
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

    // IC-Rechte und Design

    /**
     * Refresht die Rechte eines Spielers. Die Diff-Parameter wendet FiveM direkt an, ohne selbst
     * nachzufragen; [addAce]/[removeAce] im Format `ace|value` (z. B. `identifier.God|allow`).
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
     * Schiebt die im Web-Panel gewählte Design-Einstellung live an das IC-Menü des Spielers.
     * Fire-and-forget: schlägt es fehl (Spieler offline / Server weg), ist das egal — beim
     * nächsten Öffnen zieht das Menü die Werte ohnehin frisch aus der Rank-Antwort.
     */
    fun postDesignUpdate(discordId: DiscordId, theme: String, corners: String, accent: String): Boolean =
        send("/v1/design/update",
            mapOf("discordId" to discordId.value, "theme" to theme, "corners" to corners, "accent" to accent),
            sent = { logger.debug("[FiveM API] Design update sent for discordId: $discordId") },
            failed = { logger.debug("[FiveM API] Design update not delivered for discordId: $discordId: ${it.message}") })

    /** Synct die Rechte aller Online-Spieler der Gruppe, nach ACE-Änderungen an ihr. */
    fun postSyncGroupPermissions(groupName: String): Boolean =
        send("/v1/permissions/sync-group", mapOf("groupName" to groupName),
            sent = { logger.debug("[FiveM API] Sync group permissions sent for group: $groupName") },
            failed = { logger.warn("[FiveM API] Sync group permissions failed for group: $groupName: ${it.message}") })

    /**
     * Hängt eine Gruppe live in der FiveM-Principal-Vererbung um. Erwartet bereits **aufgelöste**
     * effektive Parent-Namen: [oldParent] wird per `remove_principal` entfernt, [newParent] per
     * `add_principal` gesetzt. Null/leer = keine entsprechende Aktion (Gruppe erbt von niemandem).
     */
    fun postSyncGroupParent(groupName: String, oldParent: String?, newParent: String?): Boolean =
        send("/v1/permissions/sync-group-parent",
            mapOf("groupName" to groupName, "oldParent" to oldParent, "newParent" to newParent),
            sent = { logger.debug("[FiveM API] Sync group parent: $groupName (old=$oldParent, new=$newParent)") },
            failed = { logger.warn("[FiveM API] Sync group parent failed for $groupName: ${it.message}") })

    // Einreise (te_bridge, Bereich immigration)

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
     * Wartende Spieler laut te_bridge (Liste des Anbieters, sonst aus den Ereignissen
     * `immigrationStarted`). `null`, wenn der Server nicht antwortet oder te_bridge die Liste nicht
     * kennt (`available = false`) — dann nutzt der Aufrufer die DB.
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

    /** Lässt einen Spieler über den Anbieter des Bereichs `immigration` einreisen. */
    fun admitImmigration(officerSrc: String, targetSrc: String, note: String): ImmigrationProcessResponse? {
        return try {
            bridge.get("/v1/immigration/admit", mapOf("officerSrc" to officerSrc, "targetSrc" to targetSrc, "note" to note))
                .body(ImmigrationProcessResponse::class.java)
        } catch (e: RestClientException) {
            logger.warn("[FiveM API] admitImmigration failed: ${e.message}")
            null
        }
    }

    // Fahrzeuge

    fun storeVehicleViaFivem(plate: String): Boolean =
        send("/v1/vehicle/store", mapOf("plate" to plate),
            sent = { logger.info("[FiveM API] Vehicle store sent for plate: {}", LogRedaction.plate(plate)) },
            failed = { logger.warn("[FiveM API] Vehicle store failed for plate {}: {}", LogRedaction.plate(plate), it.message) })

    /**
     * Zieht den `ox_inventory`-Cache nach einem Kennzeichen-Wechsel nach.
     *
     * `ox_inventory` führt Kofferraum und Handschuhfach unter `trunk<PLATE>` / `glove<PLATE>` und
     * hält sie nach dem Einparken bis zu fünf Minuten im Speicher. Ohne diesen Aufruf schriebe der
     * nächste Speicherlauf auf das **alte** Kennzeichen — die Zeile existiert dann nicht mehr, der
     * letzte Inventarstand wäre verloren. Die DB-Änderung selbst hängt nicht daran; ein `false`
     * heißt nur „FiveM-Server nicht erreichbar".
     */
    fun updateVehiclePlateViaFivem(oldPlate: String, newPlate: String): Boolean =
        send("/v1/vehicle/plate", mapOf("oldPlate" to oldPlate, "newPlate" to newPlate),
            sent = { logger.info("[FiveM API] Plate update sent: {} -> {}", LogRedaction.plate(oldPlate), LogRedaction.plate(newPlate)) },
            failed = { logger.warn("[FiveM API] Plate update failed ({} -> {}): {}", LogRedaction.plate(oldPlate), LogRedaction.plate(newPlate), it.message) })

    // Multijob

    /** Legt eine Anstellung an. Abgelehnt, wenn `maxJobs` erreicht ist oder der Job schon läuft. */
    fun multiJobAdd(id: CharacterId, jobName: String, grade: Int): FiveMCallResult =
        callMultiJob("/v1/multijob/add", mapOf("identifier" to id.value, "jobName" to jobName, "grade" to grade))

    /** Entfernt eine Anstellung. War es der aktive Job, setzt das Multijob-Skript auf seinen Standard-Job zurück. */
    fun multiJobRemove(id: CharacterId, jobName: String): FiveMCallResult =
        callMultiJob("/v1/multijob/remove", mapOf("identifier" to id.value, "jobName" to jobName))

    /** Ändert den Rang einer Anstellung (und den Rang im Framework, wenn es der aktive Job ist). */
    fun multiJobGrade(id: CharacterId, jobName: String, grade: Int): FiveMCallResult =
        callMultiJob("/v1/multijob/grade", mapOf("identifier" to id.value, "jobName" to jobName, "grade" to grade))

    /**
     * Zieht den **Laufzeit**-Job eines online Charakters nach (te_bridge, `setJob` des Frameworks).
     *
     * Ist der Charakter offline, meldet die Route Erfolg ohne etwas zu tun — `users` schreibt in
     * dem Fall das Panel selbst.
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

    // Bundle-Vergabe (Erstattung aus dem Panel)

    /**
     * Vergibt ein `te_bundle` über `te_staff:bundleGrant`; [itemsJson] = `[{name,count}]`.
     *
     * Die Route schreibt: kommt keine lesbare Antwort zurück, kann das Bundle trotzdem angekommen
     * sein ([BundleGrantCallResult.Uncertain]) — dann darf das Panel weder offline ablegen noch zum
     * Wiederholen ermuntern. Sicher „nichts passiert" heißt nur ein Fehler **beim Verbindungsaufbau**
     * oder HTTP 404 (die laufende `te_bridge` kennt die Route noch nicht).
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

    // Lager (ox_inventory-Stashes)

    /**
     * Entfernt ein Item aus einem Lager über `te_staff:stashRemoveItem`.
     *
     * ox_inventory hält geöffnete Lager im Speicher und schreibt sie beim nächsten Speicherlauf
     * zurück — ein Eingriff nur in der Datenbank ginge dabei verloren. Der Server entfernt deshalb
     * selbst, wenn das Lager geladen ist, und meldet sonst `loaded = false`; erst dann schreibt
     * [FiveMStashService] in die Tabelle.
     *
     * [item] ist der Item-Name, den die Oberfläche im Slot gezeigt hat. Die Lua-Seite prüft ihn
     * gegen den Live-Stand: liegt dort inzwischen etwas anderes, wird abgelehnt statt das Falsche
     * zu entfernen.
     *
     * @param owner leer bei geteilten Lagern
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

    // Jobs (te_jobs), Welt (te_world) und weitere Live-Routen

    /**
     * Schreibt über `/v1/jobs/…` bzw. `/v1/world/…` → `te_staff` → `exports.te_jobs` / `exports.te_world`.
     *
     * Bewusst **ohne** DB-Fallback: `te_jobs` hält Jobs und Standorte im Speicher und verteilt jede
     * Änderung an die Clients. Ein direkter DB-Write wäre im Spiel bis zum Neustart unsichtbar.
     *
     * Wie beim Multijob trennt das Ergebnis eine fachliche Ablehnung (HTTP 409, z. B. „Rang ist
     * belegt") von „nicht erreichbar". Ein Read-Timeout landet hier in [FiveMCallResult.Unreachable],
     * obwohl die Änderung angekommen sein kann; die UI sagt deshalb „Stand prüfen", nicht „nichts
     * passiert".
     */
    internal fun callJobs(path: String, params: Map<String, Any?>): FiveMCallResult =
        callWithVerdict("Jobs", path, params) { e ->
            if (isNotFound(e)) {
                logger.warn("[FiveM API] {} unknown (404) — te_bridge without jobs route?", path)
                FiveMCallResult.Rejected(OUTDATED_BRIDGE)
            } else rejected("Jobs", path, e)
        }

    /** Job anlegen/ändern inkl. Ränge (te_jobs schreibt sie über te_bridge ins Framework). [defJson]: `{name,label,whitelisted,grades:[{name,label,salary,from?}],bossGrades?}`. */
    fun jobSave(defJson: String, actorName: String, actorId: String): FiveMCallResult =
        callJobs("/v1/jobs/save", mapOf("def" to defJson, "actorName" to actorName, "actorId" to actorId))

    /** Job löschen (Ränge, Einstellungen, Standorte). 409 `job_in_use`, solange ihn jemand hat. */
    fun jobDelete(jobName: String, actorName: String, actorId: String): FiveMCallResult =
        callJobs("/v1/jobs/delete", mapOf("jobName" to jobName, "actorName" to actorName, "actorId" to actorId))

    /** Einstellungen eines Jobs — `{type, bossGrades}` wie `te_jobs.data`. */
    fun jobSettings(jobName: String, dataJson: String, actorName: String, actorId: String): FiveMCallResult =
        callJobs("/v1/jobs/settings", mapOf("jobName" to jobName, "data" to dataJson, "actorName" to actorName, "actorId" to actorId))

    /** Standort anlegen (ohne `id`) oder ändern. */
    fun jobPointUpsert(pointJson: String, actorName: String, actorId: String): FiveMCallResult =
        callJobs("/v1/jobs/point", mapOf("point" to pointJson, "actorName" to actorName, "actorId" to actorId))

    /** Fraktionssperre setzen (`exports.te_jobs:SetFactionBan`). */
    fun factionBanSet(id: CharacterId, days: Int, actorName: String, actorId: String): FiveMCallResult =
        callJobs("/v1/jobs/faction-ban/set", mapOf("identifier" to id.value, "days" to days, "actorName" to actorName, "actorId" to actorId))

    /** Fraktionssperre aufheben. 409 „keine Sperre" ist eine Ablehnung, kein Fehler. */
    fun factionBanRemove(id: CharacterId, actorName: String, actorId: String): FiveMCallResult =
        callJobs("/v1/jobs/faction-ban/remove", mapOf("identifier" to id.value, "actorName" to actorName, "actorId" to actorId))

    /** Standort löschen. Der Lagerinhalt in `ox_inventory` bleibt stehen. */
    fun jobPointDelete(id: Long, actorName: String, actorId: String): FiveMCallResult =
        callJobs("/v1/jobs/point/delete", mapOf("id" to id, "actorName" to actorName, "actorId" to actorId))

    /** Welt (te_world): Blip/NPC/Fahrstuhl/Bevölkerung anlegen oder ändern. [kind] = blip|npc|elevator, [dataJson] = Eintrag (mit id = ändern). */
    fun worldSave(kind: String, dataJson: String, actorName: String, actorId: String): FiveMCallResult =
        callJobs("/v1/world/save", mapOf("kind" to kind, "data" to dataJson, "actorName" to actorName, "actorId" to actorId))

    /** Welt (te_world): Eintrag löschen. */
    fun worldDelete(kind: String, id: Long, actorName: String, actorId: String): FiveMCallResult =
        callJobs("/v1/world/delete", mapOf("kind" to kind, "id" to id, "actorName" to actorName, "actorId" to actorId))

    /**
     * `/report`-Einstellungen neu laden (te_staff fragt `GET /api/fivem/report/config`). Scheitert
     * der Aufruf, gelten die Werte bis zum nächsten Resource-Start bzw. 10-Minuten-Abruf — das Panel
     * prüft beim Anlegen ohnehin selbst. Tiefe: `docs/handbook/discord.md#reports`.
     */
    fun reportConfigReload(): FiveMCallResult =
        callJobs("/v1/report/config/reload", emptyMap())

    // Transport

    /**
     * Ruft eine Route ohne Antwort-Body auf. `toBodilessEntity`, weil FiveM mit
     * `application/octet-stream` und leerem Body antwortet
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

    /** Ruft eine Route auf, deren Ergebnis ein [FiveMCallResult] ist; 4xx entscheidet [onClientError]. */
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
     * Den Ablehnungsgrund liefert der bereits gepufferte Fehler-Body
     * ([HttpClientErrorException.getResponseBodyAsString]) — kein MessageConverter, also nicht die
     * Falle von `.retrieve().body(String::class.java)`.
     */
    private fun rejected(label: String, path: String, e: HttpClientErrorException): FiveMCallResult {
        val reason = BridgeReplies.errorReason(e.responseBodyAsString)
        logger.info("[FiveM API] $label {} rejected: {}", path, reason)
        return FiveMCallResult.Rejected(reason)
    }

    /** Ruft eine schreibende Route auf und ordnet jeden Ausgang einem [WriteReply] zu. */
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

    /** Ausgang einer schreibenden Route, bevor ihn [bundleGrant] oder [stashRemoveItem] deuten. */
    private sealed interface WriteReply {
        data class Answered(val body: String?) : WriteReply
        /** HTTP 404 — die laufende `te_bridge` kennt die Route noch nicht. */
        data object RouteMissing : WriteReply
        data class Rejected(val reason: String) : WriteReply
        data class ServerError(val status: Int, val bodyPreview: String) : WriteReply
        /** Verbindungsaufbau gescheitert: der Server hat die Anfrage sicher nicht gesehen. */
        data class ConnectFailed(val message: String?) : WriteReply
        /** Verbunden, aber keine Antwort (Read-Timeout) — Ausgang unbekannt. */
        data class NoAnswer(val message: String?) : WriteReply
        data class Failed(val message: String?) : WriteReply
    }

    /**
     * Player routes take `source` or `discordId`; te_staff reads `0` as "no Discord id" (`resolvePlayer`). An unknown
     * id therefore goes out as `0`, the same query the panel sent before the id was typed.
     */
    private fun wire(discordId: DiscordId?): Long = discordId?.value ?: NO_DISCORD_ID

    private companion object {
        const val OUTDATED_BRIDGE = "Der FiveM-Server kennt diese Funktion noch nicht (te_bridge zu alt)."
        const val NO_DISCORD_ID = 0L
    }
}
