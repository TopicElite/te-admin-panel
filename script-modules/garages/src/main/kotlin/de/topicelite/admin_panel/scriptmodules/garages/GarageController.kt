package de.topicelite.admin_panel.scriptmodules.garages

import de.topicelite.admin_panel.services.deploy.DeployRouteException
import de.topicelite.admin_panel.services.deploy.DeployRoutes
import de.topicelite.admin_panel.utils.ChangelogLines
import de.topicelite.admin_panel.entities.WebUser
import de.topicelite.admin_panel.enums.ChangelogVisibility
import de.topicelite.admin_panel.enums.DeployCategory
import de.topicelite.admin_panel.enums.DeployChangeType
import de.topicelite.admin_panel.i18n.PanelMessages
import de.topicelite.admin_panel.i18n.InvalidInputException
import de.topicelite.admin_panel.i18n.UiMessage
import de.topicelite.admin_panel.services.database.DeployRequestService
import de.topicelite.admin_panel.services.fivem.FiveMCharacterService
import de.topicelite.admin_panel.services.login.DiscordOAuth2Service
import de.topicelite.admin_panel.utils.ConfirmName
import de.topicelite.admin_panel.utils.LogRedaction
import jakarta.servlet.http.HttpServletRequest
import org.slf4j.LoggerFactory
import org.springframework.dao.DataIntegrityViolationException
import org.springframework.security.core.Authentication
import org.springframework.stereotype.Controller
import org.springframework.ui.Model
import org.springframework.web.bind.annotation.ExceptionHandler
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.servlet.mvc.support.RedirectAttributes

/**
 * Garages (`/fivem/garages`) and job fleet (`/fivem/fleet`) of `te_garage`.
 *
 * The two pages use **two different rights** because they do different things: `canManageGarages`
 * maintains a config through the draft/deploy workflow, `canManageFleet` writes **immediately** into
 * `owned_vehicles` of the game database.
 */
@Controller
class GarageController(
    private val discordOAuth2Service: DiscordOAuth2Service,
    private val garageService: GarageService,
    private val fleetService: FiveMFleetService,
    private val garageLuaDeployService: GarageLuaDeployService,
    private val deployRequestService: DeployRequestService,
    private val deployRoutes: DeployRoutes,
    private val garageConfig: GarageConfig,
    private val fiveMCharacterService: FiveMCharacterService,
    private val messages: PanelMessages,
) {
    private val logger = LoggerFactory.getLogger(GarageController::class.java)

    /** Job names for the job datalists; empty on a database error so the page still loads. */
    private fun jobNames() = runCatching { fiveMCharacterService.getAllJobs() }.getOrDefault(emptyList())

    /** Raw Lua of a garage: same right as for items (`canEditItemRawLua`), checked again on save. */
    private fun canEditRawLua(webUser: WebUser): Boolean =
        webUser.permissions.canEditItemRawLua || webUser.administrator

    // ══════════════ Garages (config) ══════════════

    @GetMapping("/fivem/garages")
    fun garages(model: Model, authentication: Authentication, @RequestParam(required = false) selectedId: Long?): String {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!webUser.permissions.has("canManageGarages")) return "redirect:/dashboard?NoPermission"
        model.addAttribute("webUser", webUser)
        model.addAttribute("garages", garageService.all())
        val selected = selectedId?.let { garageService.get(it) }
        model.addAttribute("selected", selected)
        model.addAttribute("kinds", GarageKind.entries)
        model.addAttribute("halls", GarageHall.entries)
        model.addAttribute(
            "legacyHall",
            selected?.hallKey?.trim()?.takeIf { it.isNotBlank() && !GarageHall.isAllowed(it, selected.kind) },
        )
        model.addAttribute("vehicleTypes", GarageVehicleType.entries)
        model.addAttribute("jobNames", jobNames())
        model.addAttribute("testingGarages", garageService.testing())
        model.addAttribute("testingRemovals", garageService.testingRemovals())
        model.addAttribute("canEditRawLua", canEditRawLua(webUser))
        return "inventory/garages"
    }

    @PostMapping("/fivem/garages")
    fun saveGarage(
        @RequestParam(required = false) id: Long?,
        @RequestParam garageKey: String,
        @RequestParam label: String,
        @RequestParam vehicleType: GarageVehicleType,
        @RequestParam kind: GarageKind,
        @RequestParam(required = false) coordsText: String?,
        @RequestParam(required = false) spawnText: String?,
        @RequestParam(required = false) jobsText: String?,
        @RequestParam(required = false) blipSprite: String?,
        @RequestParam(required = false) blipColor: String?,
        @RequestParam(required = false) blipScale: String?,
        @RequestParam(required = false) previewText: String?,
        @RequestParam(required = false) hallKey: String?,
        @RequestParam(required = false) gateText: String?,
        @RequestParam(required = false) rawLua: String?,
        authentication: Authentication, ra: RedirectAttributes,
    ): String {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!webUser.permissions.has("canManageGarages")) return "redirect:/dashboard?NoPermission"
        val saved = garageService.save(
            id,
            GarageForm(
                garageKey, label, vehicleType, kind, coordsText, spawnText, jobsText,
                // NaN/Infinity would not be a number in Lua but an (empty) variable.
                blipSprite?.toIntOrNull(), blipColor?.toIntOrNull(), blipScale?.toDoubleOrNull()?.takeIf { it.isFinite() },
                previewText, hallKey, gateText, rawLua,
            ),
            canEditRawLua(webUser),
        )
        ra.addFlashAttribute("success", messages.get("garages.flash.saved", saved.garageKey))
        return "redirect:/fivem/garages?selectedId=${saved.id}"
    }

    @PostMapping("/fivem/garages/{id}/delete")
    fun deleteGarage(
        @PathVariable id: Long,
        @RequestParam(required = false) confirmName: String?,
        authentication: Authentication,
        ra: RedirectAttributes,
    ): String {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!webUser.permissions.has("canManageGarages")) return "redirect:/dashboard?NoPermission"
        val garage = garageService.get(id)
            ?: run { ra.addFlashAttribute("error", messages.get("garages.flash.not-found")); return "redirect:/fivem/garages" }

        // The browser disables the button until the key is typed; that is only convenience.
        // This line is the actual safeguard.
        if (!ConfirmName.matches(confirmName, garage.garageKey)) {
            ra.addFlashAttribute("error", messages.get("garages.flash.confirm-mismatch", garage.garageKey))
            return "redirect:/fivem/garages?selectedId=$id"
        }

        // Deleting a garage would orphan every vehicle parked there under a garage_id that no longer
        // exists. The check covers the fleet; private vehicles are only in kind='public'.
        val fleetHere = fleetService.listFleet(garageId = garage.garageKey)
        if (fleetHere == null) {
            ra.addFlashAttribute("error", messages.get("garages.flash.delete-db-down", garage.label))
            return "redirect:/fivem/garages?selectedId=$id"
        }
        if (fleetHere.isNotEmpty()) {
            ra.addFlashAttribute("error", messages.get("garages.flash.delete-fleet", garage.label, fleetHere.size))
            return "redirect:/fivem/garages?selectedId=$id"
        }

        garageService.delete(id)
        ra.addFlashAttribute("success", messages.get("garages.flash.deleted", garage.garageKey))
        return "redirect:/fivem/garages"
    }

    @PostMapping("/fivem/garages/regenerate")
    fun regenerateGarages(authentication: Authentication, ra: RedirectAttributes): String {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!webUser.permissions.has("canManageGarages")) return "redirect:/dashboard?NoPermission"
        // An invalid number aborts before the write: nothing written, nothing moved to testing.
        val result = try {
            garageLuaDeployService.regenerateDev()
        } catch (e: IllegalArgumentException) {
            GarageLuaDeployService.DevWriteResult(false, UiMessage("garages.generate.aborted", InvalidInputException.problemOf(e)))
        }
        ra.addFlashAttribute(if (result.written) "success" else "error", messages.get(result.message))
        return "redirect:/fivem/garages"
    }

    @PostMapping("/fivem/garages/publish")
    fun publishGarages(
        @RequestParam changelogMessage: String, @RequestParam(required = false) devNote: String?,
        @RequestParam(required = false, defaultValue = "false") changelogInternal: Boolean,
        authentication: Authentication, ra: RedirectAttributes,
    ): String {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!webUser.permissions.has("canManageGarages")) return "redirect:/dashboard?NoPermission"
        ChangelogLines.problemMessage(changelogMessage)?.let {
            ra.addFlashAttribute("error", messages.get(it))
            return "redirect:/fivem/garages"
        }
        val route = try {
            deployRoutes.publishing()
        } catch (e: DeployRouteException) {
            ra.addFlashAttribute("error", messages.get(e.ui))
            return "redirect:/fivem/garages"
        }
        val count = garageService.publish()
        if (count == 0) {
            ra.addFlashAttribute("error", messages.get("garages.flash.nothing-testing"))
            return "redirect:/fivem/garages"
        }
        deployRequestService.createRequest(
            garageConfig.garagesRelativePath, changelogMessage, devNote,
            DeployCategory.SCRIPT, DeployChangeType.CHANGED, webUser, route,
            visibility = ChangelogVisibility.of(changelogInternal),
        )
        ra.addFlashAttribute("success", messages.get("garages.flash.published", count))
        return "redirect:/fivem/garages"
    }

    // ══════════════ Job fleet (LIVE in the game database) ══════════════

    @GetMapping("/fivem/fleet")
    fun fleet(
        model: Model, authentication: Authentication,
        @RequestParam(required = false) job: String?,
        @RequestParam(required = false) garageId: String?,
    ): String {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!webUser.permissions.has("canManageFleet")) return "redirect:/dashboard?NoPermission"

        val jobGarages = garageService.jobGarages()
        val vehicles = fleetService.listFleet(job, garageId)
        model.addAttribute("webUser", webUser)
        // null (database unreachable) must not look like "no vehicles" in the UI, see dbReachable.
        model.addAttribute("vehicles", vehicles ?: emptyList<FiveMFleetService.FleetVehicle>())
        model.addAttribute("dbReachable", vehicles != null)
        // Without the te_garage schema there is no fleet at all; the page has to say so, otherwise
        // "not set up" looks like "no vehicles".
        model.addAttribute("fleetSupported", fleetService.fleetSupported())
        model.addAttribute("summary", fleetService.fleetSummary() ?: emptyList<FiveMFleetService.FleetJobSummary>())
        model.addAttribute("jobGarages", jobGarages)
        // Label per garage_id; unknown ids stay as raw values so they stand out, as they point to a
        // garage missing from the config.
        model.addAttribute("garageLabels", jobGarages.associate { it.garageKey to it.label })
        model.addAttribute("garageJobs", jobGarages.associate { it.garageKey to garageService.jobsOf(it) })
        model.addAttribute("nativeTypes", fleetService.nativeTypes)
        model.addAttribute("maxPerAdd", garageConfig.fleetMaxPerAdd)
        model.addAttribute("filterJob", job ?: "")
        model.addAttribute("filterGarage", garageId ?: "")
        model.addAttribute("fleetBack", "/fivem/fleet?job=${job ?: ""}&garageId=${garageId ?: ""}")
        model.addAttribute("jobNames", jobNames())
        return "inventory/fleet"
    }

    @PostMapping("/fivem/fleet/add")
    fun addFleet(
        @RequestParam garageKey: String,
        @RequestParam jobName: String,
        @RequestParam model: String,
        @RequestParam(required = false) nativeType: String?,
        @RequestParam(defaultValue = "1") count: Int,
        @RequestParam(defaultValue = "0") minGrade: Int,
        @RequestParam(required = false) platePrefix: String?,
        @RequestParam(required = false) nickname: String?,
        @RequestParam(defaultValue = "") back: String,
        authentication: Authentication, ra: RedirectAttributes,
    ): String {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!webUser.permissions.has("canManageFleet")) return "redirect:/dashboard?NoPermission"
        // The fleet tab of the job page sends `back`; the fleet page itself returns to the chosen garage.
        val backTo = if (back.startsWith("/fivem/jobs/")) safeBack(back) else "/fivem/fleet?garageId=$garageKey"

        val garage = garageService.byKey(garageKey)
            ?: run { ra.addFlashAttribute("error", messages.get("garages.flash.unknown-garage", garageKey)); return "redirect:/fivem/fleet" }
        // The job must be assigned to the garage, otherwise vehicles of one job could be created in
        // another job's garage without access (`resolveJob` in fleet.lua).
        val jobs = garageService.jobsOf(garage)
        if (jobName !in jobs) {
            ra.addFlashAttribute("error", messages.get("garages.flash.job-no-access", jobName, garage.label, jobs.joinToString(", ").ifBlank { "—" }))
            return "redirect:$backTo"
        }

        val result = fleetService.addVehicles(
            garage, jobName, model, nativeType?.takeIf { it.isNotBlank() }, count, minGrade, platePrefix, nickname,
        )
        if (result.ok) logger.info("Fleet: {} creates vehicles in {}", webUser.user.username, garageKey)
        ra.addFlashAttribute(if (result.ok) "success" else "error", messages.get(result.message))
        return "redirect:$backTo"
    }

    @PostMapping("/fivem/fleet/update")
    fun updateFleet(
        @RequestParam plate: String,
        @RequestParam(required = false) minGrade: String?,
        @RequestParam(required = false) nickname: String?,
        @RequestParam(defaultValue = "") back: String,
        authentication: Authentication, ra: RedirectAttributes,
    ): String {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!webUser.permissions.has("canManageFleet")) return "redirect:/dashboard?NoPermission"
        val result = fleetService.updateVehicle(plate, minGrade?.toIntOrNull(), nickname)
        ra.addFlashAttribute(if (result.ok) "success" else "error", messages.get(result.message))
        return "redirect:${safeBack(back)}"
    }

    @PostMapping("/fivem/fleet/move")
    fun moveFleet(
        @RequestParam plate: String,
        @RequestParam toGarageKey: String,
        @RequestParam(defaultValue = "") back: String,
        authentication: Authentication, ra: RedirectAttributes,
    ): String {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!webUser.permissions.has("canManageFleet")) return "redirect:/dashboard?NoPermission"
        val target = garageService.byKey(toGarageKey)
            ?: run { ra.addFlashAttribute("error", messages.get("garages.flash.unknown-target", toGarageKey)); return "redirect:${safeBack(back)}" }
        val result = fleetService.moveVehicle(plate, target) { type, job ->
            garageService.rejectReason(target, type, job)
        }
        ra.addFlashAttribute(if (result.ok) "success" else "error", messages.get(result.message))
        return "redirect:${safeBack(back)}"
    }

    @PostMapping("/fivem/fleet/remove")
    fun removeFleet(
        @RequestParam plate: String,
        @RequestParam(defaultValue = "") back: String,
        authentication: Authentication, ra: RedirectAttributes,
    ): String {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!webUser.permissions.has("canManageFleet")) return "redirect:/dashboard?NoPermission"
        val result = fleetService.removeVehicle(plate)
        if (result.ok) logger.info("Fleet: {} deletes vehicle {}", webUser.user.username, LogRedaction.plate(plate))
        ra.addFlashAttribute(if (result.ok) "success" else "error", messages.get(result.message))
        return "redirect:${safeBack(back)}"
    }

    /**
     * Prevents open redirects: only the fleet page and the fleet tab of the job page
     * (`/fivem/jobs/{name}?tab=fleet`) are allowed as return targets, both relative without `//`.
     */
    private fun safeBack(back: String): String =
        if ((back.startsWith("/fivem/fleet") || back.startsWith("/fivem/jobs/")) && !back.contains("//")) back
        else "/fivem/fleet"

    @ExceptionHandler(IllegalArgumentException::class)
    fun handleInvalidInput(e: IllegalArgumentException, request: HttpServletRequest, ra: RedirectAttributes): String {
        ra.addFlashAttribute("error", messages.get(InvalidInputException.problemOf(e)))
        val ref = request.getHeader("Referer")?.takeIf { it.isNotBlank() }
        return "redirect:${ref ?: "/fivem/garages"}"
    }

    /** Catches database constraint violations so the user does not get the whitelabel error page. */
    @ExceptionHandler(DataIntegrityViolationException::class)
    fun handleConstraintViolation(
        e: DataIntegrityViolationException, request: HttpServletRequest, ra: RedirectAttributes,
    ): String {
        logger.warn("Constraint violation while saving a garage: {}", e.mostSpecificCause.message)
        ra.addFlashAttribute("error", messages.get("garages.flash.constraint"))
        val ref = request.getHeader("Referer")?.takeIf { it.isNotBlank() }
        return "redirect:${ref ?: "/fivem/garages"}"
    }
}
