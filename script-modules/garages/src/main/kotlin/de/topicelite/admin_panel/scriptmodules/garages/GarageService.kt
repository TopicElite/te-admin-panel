package de.topicelite.admin_panel.scriptmodules.garages

import de.topicelite.admin_panel.time.utcNow
import de.topicelite.admin_panel.services.fivem.PendingRemovalService
import de.topicelite.admin_panel.enums.PublishState
import de.topicelite.admin_panel.enums.RemovalScope
import de.topicelite.admin_panel.i18n.UiMessage
import de.topicelite.admin_panel.i18n.requireInput
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

/** Form data for saving a garage (same pattern as [ShopForm]). */
data class GarageForm(
    val garageKey: String,
    val label: String,
    val vehicleType: GarageVehicleType,
    val kind: GarageKind,
    val coordsText: String?,
    val spawnText: String?,
    val jobsText: String?,
    val blipSprite: Int?,
    val blipColor: Int?,
    val blipScale: Double?,
    val previewText: String?,
    /** `GarageHall.luaValue` or empty (no hall). */
    val hallKey: String?,
    val gateText: String?,
    val rawLua: String?,
)

/**
 * CRUD for the garage definitions of `te_garage/config/garages.lua`.
 *
 * Saving always sets **DRAFT**; the file is written by "generate on test server" ([GarageLuaDeployService])
 * and published through the deploy request flow, same as items/shops/crafting.
 */
@Service
class GarageService(
    private val repo: GarageDefinitionRepository,
    private val pendingRemovalService: PendingRemovalService,
    private val garageConfig: GarageConfig,
) {
    /** A deploy request brought `garages.lua` to the default target: mark the garages published. */
    @org.springframework.context.event.EventListener
    fun onFilesPublished(event: de.topicelite.admin_panel.services.deploy.FilesPublishedEvent) {
        val path = garageConfig.garagesRelativePath
        if (path.isNotBlank() && path in event.paths) markPublished()
    }

    fun all(): List<GarageDefinition> = repo.findAll().sortedBy { it.garageKey }
    fun get(id: Long): GarageDefinition? = repo.findById(id).orElse(null)
    fun byKey(key: String): GarageDefinition? = repo.findByGarageKey(key)

    /** Job garages only: basis of the fleet page (target garages, job assignment). */
    fun jobGarages(): List<GarageDefinition> = all().filter { it.kind == GarageKind.JOB }

    fun testing(): List<GarageDefinition> =
        repo.findAll().filter { it.publishState == PublishState.TESTING }.sortedBy { it.garageKey }

    /** Deleted garages whose removal is on the test server; they count when publishing. */
    fun testingRemovals() = pendingRemovalService.testing(RemovalScope.GARAGE)

    /** Job names of a garage (`jobsText`, one line `job|minGrade` each). */
    fun jobsOf(garage: GarageDefinition): List<String> =
        lines(garage.jobsText).mapNotNull { it.split("|").firstOrNull()?.trim()?.takeIf(String::isNotBlank) }

    /** Minimum grade per job; Kotlin counterpart of the access check in `Garage.CanAccess`. */
    fun jobGradesOf(garage: GarageDefinition): Map<String, Int> =
        lines(garage.jobsText).mapNotNull { line ->
            val p = line.split("|").map(String::trim)
            p.firstOrNull()?.takeIf(String::isNotBlank)?.let { it to (p.getOrNull(1)?.toIntOrNull() ?: 0) }
        }.toMap()

    /**
     * [canEditRawLua] = `canEditItemRawLua` or administrator. `rawLua` goes unchecked into the server Lua
     * state; without the right the stored value is kept (same as items).
     */
    @Transactional
    fun save(id: Long?, f: GarageForm, canEditRawLua: Boolean): GarageDefinition {
        val key = f.garageKey.trim()
        requireInput(key.isNotBlank()) { UiMessage("garages.save.key-empty") }
        // The key becomes garage_id in owned_vehicles and a Lua table key. Anything outside this
        // character set would need escaping in Lua and trip up SQL filters, so reject it here.
        requireInput(key.matches(Regex("[a-z0-9_]+"))) { UiMessage("garages.save.key-invalid", key) }
        val existing = repo.findByGarageKey(key)?.id
        requireInput(existing == null || existing == id) { UiMessage("garages.save.key-taken", key) }
        requireInput(f.label.isNotBlank()) { UiMessage("garages.save.label-empty") }
        requireInput(lines(f.coordsText).isNotEmpty()) { UiMessage("garages.save.location-missing") }
        // Coordinates, NPC heading, spawn points, preview and min grade go into the Lua unchanged,
        // so only real numbers pass (`toDoubleOrNull` would let `NaN`, `Infinity` and `1d` through).
        GarageLuaGenerator.requireNumbers(null, f.coordsText, f.spawnText, f.previewText, f.jobsText, f.gateText)
        // The selection only offers hall types from te_garage/config/config.default.lua. Any other key
        // comes from a tampered form; te_garage would not find the type and the hall would not open.
        val hall = f.hallKey?.trim()?.takeIf { it.isNotBlank() }
        val storedHall = id?.let { repo.findById(it).orElse(null)?.hallKey?.trim() }
        if (hall != null && hall != storedHall) {
            requireInput(GarageHall.fromLua(hall) != null) {
                UiMessage("garages.save.hall-unknown", hall, GarageHall.entries.joinToString { it.luaValue })
            }
            if (f.kind == GarageKind.PUBLIC || f.kind == GarageKind.JOB) {
                requireInput(GarageHall.isAllowed(hall, f.kind)) {
                    UiMessage("garages.save.hall-not-allowed", hall, UiMessage(f.kind.labelKey), GarageHall.forKind(f.kind).joinToString { it.luaValue })
                }
            }
        }
        requireInput(lines(f.spawnText).isNotEmpty()) { UiMessage("garages.save.spawn-missing") }
        if (f.kind == GarageKind.JOB) {
            requireInput(lines(f.jobsText).any { it.split("|").firstOrNull()?.isNotBlank() == true }) {
                UiMessage("garages.save.job-missing")
            }
        }

        // The key is the garage_id: renaming would leave every parked vehicle in a garage that no
        // longer exists. So renaming is refused (rename = create new + move vehicles).
        if (id != null) {
            val before = repo.findById(id).orElse(null)
            requireInput(before == null || before.garageKey == key) {
                UiMessage("garages.save.key-fixed", before?.garageKey.orEmpty(), key)
            }
        }

        val garage = (id?.let { repo.findById(it).orElse(null) } ?: GarageDefinition()).apply {
            garageKey = key
            label = f.label.trim()
            vehicleType = f.vehicleType
            kind = f.kind
            coordsText = f.coordsText?.takeIf { it.isNotBlank() }
            spawnText = f.spawnText?.takeIf { it.isNotBlank() }
            jobsText = f.jobsText?.takeIf { it.isNotBlank() }
            blipSprite = f.blipSprite
            blipColor = f.blipColor
            blipScale = f.blipScale
            previewText = f.previewText?.takeIf { it.isNotBlank() }
            // For IMPOUND hall and gate are kept (like jobsText) but not written out, so an
            // accidental kind change does not lose them.
            hallKey = hall
            gateText = f.gateText?.takeIf { it.isNotBlank() }
            if (canEditRawLua) rawLua = f.rawLua?.takeIf { it.isNotBlank() }
            publishState = PublishState.DRAFT
            updatedAt = utcNow()
        }
        if (id == null) pendingRemovalService.forget(RemovalScope.GARAGE, key)
        return repo.save(garage)
    }

    /**
     * Deletes and records the removal ([PendingRemovalService]); otherwise nothing would be in TESTING
     * and "publish" would refuse the deploy request for the changed `garages.lua`.
     */
    @Transactional
    fun delete(id: Long) {
        repo.findById(id).ifPresent { garage ->
            repo.delete(garage)
            pendingRemovalService.record(RemovalScope.GARAGE, garage.garageKey)
        }
    }

    /**
     * Moves only TESTING (really on the test server) to REVIEW, plus removals on the test server. Same as
     * `ShopCraftingService.publishShops`.
     */
    @Transactional
    fun publish(): Int {
        val testing = repo.findAll().filter { it.publishState == PublishState.TESTING }
        testing.forEach { it.publishState = PublishState.REVIEW }
        repo.saveAll(testing)
        return testing.size + pendingRemovalService.publish(RemovalScope.GARAGE)
    }

    /** After `garages.lua` reached the live server: REVIEW → PUBLISHED, completed removals cleared. */
    @Transactional
    fun markPublished(): Int {
        val review = repo.findAll().filter { it.publishState == PublishState.REVIEW }
        review.forEach { it.publishState = PublishState.PUBLISHED }
        repo.saveAll(review)
        return review.size + pendingRemovalService.clearPublished(setOf(RemovalScope.GARAGE))
    }

    /**
     * May this vehicle go into this garage? Returns `null` if yes, otherwise the reason as a message
     * ([UiMessage], language of the request).
     *
     * Kotlin counterpart of `Garage.GarageAcceptsVehicle` + `Garage.TypeMatches` + `Garage.ScopeOf` in
     * `te_garage/server/utils.lua`. One place for both callers (fleet page and vehicle detail page) so they
     * cannot drift apart.
     *
     * @param vehicleType `type` from `owned_vehicles` (`car`/`boat`/`air`, ESX default `vehicle`)
     * @param fleetJob    job name for fleet vehicles (`owner = 'job:x'`), otherwise `null`
     */
    fun rejectReason(target: GarageDefinition, vehicleType: String, fleetJob: String?): UiMessage? {
        // ESX stores purchased vehicles as 'vehicle'; it counts as car, otherwise no purchased
        // vehicle would fit any garage (Garage.TypeCondition).
        val typeOk = target.vehicleType.luaValue == vehicleType ||
            (target.vehicleType.luaValue == "car" && vehicleType in setOf("vehicle", "", "car"))
        if (!typeOk) {
            return UiMessage("garages.reject.type", vehicleType, target.label, target.vehicleType.luaValue)
        }

        return when {
            // Job garages hold only fleet vehicles, public garages only private vehicles.
            fleetJob != null && target.kind != GarageKind.JOB -> UiMessage("garages.reject.not-job", target.label)

            fleetJob != null && !jobGradesOf(target).containsKey(fleetJob) ->
                UiMessage("garages.reject.job-closed", target.label, fleetJob)

            fleetJob == null && target.kind == GarageKind.JOB -> UiMessage("garages.reject.job-garage", target.label)

            // Impound lots are filled only by the impound flow, never by a transfer.
            fleetJob == null && target.kind == GarageKind.IMPOUND -> UiMessage("garages.reject.impound", target.label)

            else -> null
        }
    }

    private fun lines(text: String?): List<String> =
        text?.lineSequence()?.map { it.trim() }?.filter { it.isNotBlank() && !it.startsWith("#") }?.toList()
            ?: emptyList()
}
