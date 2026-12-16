package de.topicelite.admin_panel.driver.controllers

import de.topicelite.admin_panel.gameserver.GameDataPage
import de.topicelite.admin_panel.driver.controllers.FiveMDataController.Companion.PAGE_SIZE
import de.topicelite.admin_panel.driver.controllers.FiveMDataController.Companion.pageCount
import de.topicelite.admin_panel.entities.User
import de.topicelite.admin_panel.gameschema.CharacterId
import de.topicelite.admin_panel.gameschema.GameFeature
import de.topicelite.admin_panel.gameschema.GameFeatures
import de.topicelite.admin_panel.i18n.PanelMessages
import de.topicelite.admin_panel.i18n.UiMessage
import de.topicelite.admin_panel.models.fiveMDatabase.VehicleDetailModel
import de.topicelite.admin_panel.repositories.FiveMUserRepository
import de.topicelite.admin_panel.services.database.UserService
import de.topicelite.admin_panel.services.fivem.CharacterChangeNoteService
import de.topicelite.admin_panel.services.fivem.FiveMUserService
import de.topicelite.admin_panel.services.fivem.FiveMVehicleDeleteService
import de.topicelite.admin_panel.services.fivem.FiveMVehiclePlateService
import de.topicelite.admin_panel.services.fivem.FiveMVehicleService
import de.topicelite.admin_panel.services.fivem.GarageDirectory
import de.topicelite.admin_panel.services.login.DiscordOAuth2Service
import org.springframework.security.core.Authentication
import org.springframework.stereotype.Controller
import org.springframework.ui.Model
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.ResponseBody
import org.springframework.web.servlet.mvc.support.RedirectAttributes

/**
 * Vehicles under `/fivem/vehicle…`: list, detail page, items, park, move to another garage, change the plate
 * and delete. Results come as flash attributes `vehicleMessage`/`vehicleMessageOk`; the messages name garage,
 * reason or backup file.
 */
@Controller
@GameDataPage
@RequestMapping("/fivem")
class FiveMVehicleController(
    private val discordOAuth2Service: DiscordOAuth2Service,
    private val fiveMVehicleService: FiveMVehicleService,
    private val fiveMVehiclePlateService: FiveMVehiclePlateService,
    private val fiveMVehicleDeleteService: FiveMVehicleDeleteService,
    private val garageDirectory: GarageDirectory,
    private val characterChangeNoteService: CharacterChangeNoteService,
    private val gameFeatures: GameFeatures,
    private val messages: PanelMessages,
    fiveMUserService: FiveMUserService,
    fiveMUserRepository: FiveMUserRepository,
    userService: UserService,
) {
    private val characters = CharacterRouteSupport(fiveMUserService, fiveMUserRepository, userService, messages)

    @GetMapping("/vehicles")
    fun vehicles(
        model: Model,
        authentication: Authentication,
        @RequestParam(defaultValue = "0") page: Int,
        @RequestParam(required = false) plate: String?,
        @RequestParam(required = false) ownerName: String?,
    ): String {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!webUser.permissions.canViewFiveMCharacterDetails) return NO_PERMISSION

        val hasFilter = !plate.isNullOrBlank() || !ownerName.isNullOrBlank()
        val (vehicles, total) = fiveMVehicleService.searchVehiclesPaged(page, PAGE_SIZE, plate, ownerName)

        model.addAttribute("webUser", webUser)
        model.addAttribute("vehicles", vehicles)
        model.addAttribute("total", total)
        model.addAttribute("currentPage", page)
        model.addAttribute("totalPages", pageCount(total, PAGE_SIZE))
        model.addAttribute("pageSize", PAGE_SIZE)
        model.addAttribute("hasFilter", hasFilter)
        model.addAttribute("filter_plate", plate ?: "")
        model.addAttribute("filter_ownerName", ownerName ?: "")
        model.addAttribute("featureGap", gameFeatures.gap(GameFeature.VEHICLES))
        model.addAttribute("modelHint", gameFeatures.vehicleModelHint(vehicles.filter { it.spawnname == null }.map { it.modelHash }))
        return "fivem/vehicles"
    }

    @GetMapping("/vehicle/{plate}/view")
    fun vehicleDetail(
        model: Model,
        authentication: Authentication,
        @PathVariable plate: String,
    ): String {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!webUser.permissions.canViewFiveMCharacterDetails) return NO_PERMISSION

        if (gameFeatures.gap(GameFeature.VEHICLES) != null) return "redirect:/fivem/vehicles"
        val vehicle = fiveMVehicleService.getVehicleDetail(plate)
            ?: return "redirect:/fivem/vehicles?notFound"

        model.addAttribute("webUser", webUser)
        model.addAttribute("vehicle", vehicle)
        model.addAttribute("modelHint", gameFeatures.vehicleModelHint(if (vehicle.spawnname == null) listOf(vehicle.modelHash) else emptyList()))
        model.addAttribute("targetGarages", targetGarages(vehicle))
        model.addAttribute("canTransfer", garageDirectory.mayMove(webUser.permissions, vehicle.fleetJob))
        return "fivem/vehicle-detail"
    }

    /**
     * Only garages that may take this vehicle, so the dialog offers no target the server then refuses.
     * [FiveMVehicleService.transferVehicle] checks again, a direct POST bypasses the choice.
     */
    private fun targetGarages(vehicle: VehicleDetailModel) =
        garageDirectory.all().filter {
            it.key != vehicle.garageKey &&
                garageDirectory.rejectReason(it, vehicle.vehicleType, vehicle.fleetJob) == null
        }

    @PostMapping("/vehicle/{plate}/remove-item")
    fun postRemoveVehicleItem(
        authentication: Authentication,
        @PathVariable plate: String,
        @RequestParam slot: Int,
        @RequestParam count: Int,
        @RequestParam type: String,
    ): String {
        val redirectBase = view(plate)
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!webUser.permissions.canRemoveItemForFiveMCharacter) return "$redirectBase?noPermission"
        val vehicle = fiveMVehicleService.getVehicleDetail(plate)
            ?: return "$redirectBase?notFound"
        if (!vehicle.stored && !vehicle.isImpounded) return "$redirectBase?notStoredError"
        val safeType = if (type == TRUNK) TRUNK else GLOVEBOX
        val removed = fiveMVehicleService.removeVehicleItem(plate, slot, count, safeType)
        if (removed != null) {
            noteVehicle(vehicle, webUser.user,
                "Item aus Fahrzeug entfernt: ${count}x $removed (${if (safeType == TRUNK) "Kofferraum" else "Handschuhfach"}, Slot $slot) — Fahrzeug $plate")
        }
        return "$redirectBase?successRemoveItem"
    }

    @PostMapping("/vehicle/{plate}/store")
    fun vehicleStore(
        authentication: Authentication,
        @PathVariable plate: String,
        @RequestParam(required = false) garageKey: String?,
        ra: RedirectAttributes,
    ): String {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!webUser.permissions.canStoreFiveMVehicle) return NO_PERMISSION
        val target = garageKey?.takeIf { it.isNotBlank() }?.let { key ->
            garageDirectory.find(key)
                ?: return flashResult(ra, plate, UiMessage("fivem.vehicle.action.unknown-garage", key), false)
        }
        val before = fiveMVehicleService.getVehicleDetail(plate)
        val result = fiveMVehicleService.storeVehicle(plate, target)
        if (result.ok && before != null) {
            noteVehicle(before, webUser.user,
                "Fahrzeug eingeparkt: $plate (${before.spawnname ?: "—"}) → ${target?.label ?: before.garageLabel ?: before.garageKey ?: "Standardgarage"}")
        }
        return flashResult(ra, plate, result.message, result.ok)
    }

    /**
     * Moves a vehicle to another garage. Who may move which vehicle decides [GarageDirectory.mayMove]: private
     * vehicles need `canStoreFiveMVehicle`, fleet vehicles (with the garages module) the fleet right, because
     * they belong to the faction.
     */
    @PostMapping("/vehicle/{plate}/transfer")
    fun vehicleTransfer(
        authentication: Authentication,
        @PathVariable plate: String,
        @RequestParam garageKey: String,
        ra: RedirectAttributes,
    ): String {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        val vehicle = fiveMVehicleService.getVehicleDetail(plate)
            ?: return "redirect:/fivem/vehicles?notFound"

        if (!garageDirectory.mayMove(webUser.permissions, vehicle.fleetJob)) return NO_PERMISSION

        val target = garageDirectory.find(garageKey)
        val result = if (target == null) {
            FiveMVehicleService.VehicleActionResult(false, UiMessage("fivem.vehicle.action.unknown-target", garageKey))
        } else {
            fiveMVehicleService.transferVehicle(plate, target)
        }
        if (result.ok && target != null) {
            noteVehicle(vehicle, webUser.user,
                "Fahrzeug verlegt: $plate (${vehicle.spawnname ?: "—"}): ${vehicle.garageLabel ?: vehicle.garageKey ?: "—"} → ${target.label}")
        }
        return flashResult(ra, plate, result.message, result.ok)
    }

    /**
     * Live check of the input field: format and whether the plate is taken, **without** changing anything.
     * Answers on every key press and therefore does not search the whole schema; the binding check runs in
     * [FiveMVehiclePlateService.changePlate].
     */
    @GetMapping("/vehicle/{plate}/plate/check")
    @ResponseBody
    fun checkPlate(
        authentication: Authentication,
        @PathVariable plate: String,
        @RequestParam(required = false) candidate: String?,
    ): Map<String, Any> {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!webUser.permissions.canChangePlateForFiveMVehicle) {
            return mapOf("ok" to false, "normalized" to "", "message" to messages.get("fivem.common.no-permission"))
        }
        val result = fiveMVehiclePlateService.checkCandidate(candidate, plate)
        return mapOf("ok" to result.ok, "normalized" to result.normalized, "message" to messages.get(result.message))
    }

    /** Where the **current** plate appears in the game DB, the preview in the dialog (scans the whole schema, slow). */
    @GetMapping("/vehicle/{plate}/plate/scan")
    @ResponseBody
    fun scanPlate(
        authentication: Authentication,
        @PathVariable plate: String,
    ): Map<String, Any?> {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!webUser.permissions.canChangePlateForFiveMVehicle) return refusal("fivem.common.no-permission")
        val scan = fiveMVehiclePlateService.scanPlates(listOf(plate))?.get(plate)
            ?: return refusal("fivem.common.db-unreachable")
        val rules = fiveMVehiclePlateService.rules()
        val forced = fiveMVehiclePlateService.forcedLabels()
        val foreign = fiveMVehiclePlateService.foreignLabels()
        return mapOf(
            "reachable" to true,
            "plate" to scan.plate,
            "scannedColumns" to scan.scannedColumns,
            "totalRows" to scan.totalRows,
            "occurrences" to scan.occurrences.map {
                mapOf(
                    "label" to it.label, "rows" to it.rows, "embedded" to it.embedded,
                    // false = the server's plate settings leave this place on the old plate
                    "rewritten" to fiveMVehiclePlateService.rewrites(it, rules, forced, foreign),
                )
            },
        )
    }

    /** Changes the plate. The redirect goes to the **new** plate, the old detail page no longer exists. */
    @PostMapping("/vehicle/{plate}/plate/change")
    fun postChangePlate(
        authentication: Authentication,
        @PathVariable plate: String,
        @RequestParam newPlate: String,
        ra: RedirectAttributes,
    ): String {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!webUser.permissions.canChangePlateForFiveMVehicle) return NO_PERMISSION

        val vehicle = fiveMVehicleService.getVehicleDetail(plate)
            ?: return "redirect:/fivem/vehicles?notFound"

        val result = fiveMVehiclePlateService.changePlate(
            currentPlate = plate,
            requestedPlate = newPlate,
            affectedUser = vehicle.ownerLicenseHash?.let { characters.affectedUserOf(it) },
            fromUser = webUser.user,
        )
        val target = if (result.success) result.newPlate ?: plate else plate
        return flashResult(ra, target, result.message, result.success)
    }

    /**
     * Preview for the delete dialog: every place of the plate with what deleting does to it
     * (`FORCED`/`OPTIONAL`/`UNTOUCHED`). [FiveMVehicleDeleteService.deleteVehicle] scans again on submit.
     */
    @GetMapping("/vehicle/{plate}/delete/scan")
    @ResponseBody
    fun scanVehicleDelete(
        authentication: Authentication,
        @PathVariable plate: String,
    ): Map<String, Any?> {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!webUser.permissions.canDeleteFiveMVehicle) return refusal("fivem.common.no-permission")
        val targets = fiveMVehicleDeleteService.preview(plate)
            ?: return refusal("fivem.common.db-unreachable")
        val keptByDefault = fiveMVehicleDeleteService.keptByDefault()
        return mapOf(
            "reachable" to true,
            "targets" to targets.map {
                mapOf(
                    "label" to it.occurrence.label, "rows" to it.occurrence.rows, "mode" to it.mode.name,
                    // deselected up front: the server's plate settings keep this place on a plate change too
                    "keptByDefault" to (it.occurrence.label in keptByDefault),
                )
            },
        )
    }

    /**
     * Deletes a vehicle. `keep` = deselected places (`table.column`) that stay. Success leads to the vehicle
     * search, the detail page no longer exists.
     */
    @PostMapping("/vehicle/{plate}/delete")
    fun postDeleteVehicle(
        authentication: Authentication,
        @PathVariable plate: String,
        @RequestParam(required = false) keep: List<String>?,
        @RequestParam(required = false) confirmPlate: String?,
        ra: RedirectAttributes,
    ): String {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!webUser.permissions.canDeleteFiveMVehicle) return NO_PERMISSION

        val vehicle = fiveMVehicleService.getVehicleDetail(plate)
            ?: return "redirect:/fivem/vehicles?notFound"

        // The typed confirmation from the dialog; without this check it would be a dummy.
        if (!confirmPlate.orEmpty().trim().equals(vehicle.plate.trim(), ignoreCase = true)) {
            return flashResult(ra, plate, UiMessage("fivem.vehicle.delete.confirm-mismatch"), false)
        }

        val result = fiveMVehicleDeleteService.deleteVehicle(plate, keep.orEmpty().toSet(), webUser.user)
        if (result.success) {
            noteVehicle(vehicle, webUser.user,
                "Fahrzeug gelöscht: ${result.plate} (${vehicle.spawnname ?: "—"}, ${vehicle.statusLabel.lowercase()}) — " +
                    "${result.deletedRows} Datensätze in ${result.tables.size} Tabellen (${result.tables.joinToString(", ")}) | " +
                    "Backup: ${result.backupFileName}")
        }
        ra.addFlashAttribute("vehicleMessage", messages.get(result.message))
        ra.addFlashAttribute("vehicleMessageOk", result.success)
        return if (result.success) "redirect:/fivem/vehicles" else view(plate)
    }

    /**
     * Note on the **owning character** of a vehicle. Fleet vehicles belong to a faction, not a character:
     * there is no user file and so no note.
     */
    private fun noteVehicle(vehicle: VehicleDetailModel, fromUser: User, change: String) {
        val hash = vehicle.ownerLicenseHash ?: return
        val id = CharacterId.orNull(vehicle.ownerIdentifier) ?: return
        characterChangeNoteService.note(hash, id, vehicle.ownerName, fromUser, change)
    }

    private fun flashResult(ra: RedirectAttributes, plate: String, message: UiMessage, ok: Boolean): String {
        ra.addFlashAttribute("vehicleMessage", messages.get(message))
        ra.addFlashAttribute("vehicleMessageOk", ok)
        return view(plate)
    }

    /** The JSON answer without data: no 403, so the page can show the message. */
    private fun refusal(key: String): Map<String, Any?> = mapOf("reachable" to false, "error" to messages.get(key))

    private fun view(plate: String) = "redirect:/fivem/vehicle/$plate/view"

    private companion object {
        const val TRUNK = "trunk"
        const val GLOVEBOX = "glovebox"
    }
}
