package de.topicelite.admin_panel.scriptmodules.world

import de.topicelite.admin_panel.entities.WebUser
import de.topicelite.admin_panel.i18n.PanelMessages
import de.topicelite.admin_panel.i18n.UiMessage
import de.topicelite.admin_panel.models.fiveMDatabase.BlipColors
import de.topicelite.admin_panel.services.fivem.FiveMCallResult
import de.topicelite.admin_panel.services.login.DiscordOAuth2Service
import org.slf4j.LoggerFactory
import org.springframework.security.core.Authentication
import de.topicelite.admin_panel.modules.ResourceState
import de.topicelite.admin_panel.modules.ScriptResources
import org.springframework.stereotype.Controller
import org.springframework.ui.Model
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.servlet.mvc.support.RedirectAttributes

/**
 * Welt aus `te_world` (`/fivem/world`): Karten-Blips, NPCs, Fahrstühle — `docs/jobs-world.md`.
 *
 * `canViewWorld` liest, `canManageWorld` schreibt und löscht, `canManagePopulation` stellt die
 * Bevölkerung ein (Reiter „Bevölkerung“, jede Änderung im [WorldActionLog]). Whether te_world controls the population
 * at all (`population.enabled`, [WorldSettingsService]) is switched by owners and admins only. **Jede Schreibaktion wirkt sofort**
 * auf dem verbundenen FiveM-Server; ist er nicht erreichbar, wird nichts geschrieben. Läuft `te_world` auf dem
 * Hauptserver nicht ([ScriptResources]), zeigt die Seite eine Hinweis-Karte statt Daten und schreibt nichts.
 */
@Controller
class WorldController(
    private val discordOAuth2Service: DiscordOAuth2Service,
    private val worldService: FiveMWorldService,
    private val worldSettings: WorldSettingsService,
    private val logRepository: WorldActionLogRepository,
    private val scriptResources: ScriptResources,
    private val messages: PanelMessages,
) {
    /** `te_world` läuft auf dem Hauptserver (laut letzter Meldung von te_bridge). */
    private fun running() = scriptResources.state(WorldModule.KEY) == ResourceState.RUNNING

    private fun notRunning(ra: RedirectAttributes): String {
        ra.addFlashAttribute("error", messages.get("world.error.not-running"))
        return "redirect:/fivem/world"
    }

    private val logger = LoggerFactory.getLogger(WorldController::class.java)
    private val tabs = setOf("blips", "npcs", "elevators", "population")

    private fun actor(webUser: WebUser) =
        FiveMWorldService.Actor("Panel: ${webUser.user.username}", "discord:${webUser.user.discordIdLong}")

    private fun back(tab: String) = "redirect:/fivem/world?tab=$tab"

    /** Message after a write; [ok] on success. The reason of a rejection comes from te_world as it is. */
    private fun flash(ra: RedirectAttributes, result: FiveMCallResult, ok: UiMessage) {
        when (result) {
            FiveMCallResult.Ok -> ra.addFlashAttribute("success", messages.get(ok))
            is FiveMCallResult.Rejected -> ra.addFlashAttribute("error", messages.get("world.error.rejected", result.reason))
            FiveMCallResult.Unreachable -> ra.addFlashAttribute("error", messages.get("world.error.unreachable"))
        }
    }

    @GetMapping("/fivem/world")
    fun view(@RequestParam(required = false) tab: String?, authentication: Authentication, model: Model): String {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!webUser.permissions.has("canViewWorld")) return "redirect:/dashboard?NoPermission"

        val resource = scriptResources.state(WorldModule.KEY)
        val installed = if (resource == ResourceState.RUNNING) worldService.installed() else false
        val blips = if (installed == true) worldService.blips() else null
        val npcs = if (installed == true) worldService.npcs() else null
        val elevators = if (installed == true) worldService.elevators() else null
        val population = if (installed == true) worldService.population() else null
        val settings = if (installed == true && tab == "population") worldSettings.read() else null

        model.addAttribute("webUser", webUser)
        model.addAttribute("tab", tab?.takeIf { it in tabs } ?: "blips")
        model.addAttribute("resourceState", resource.name)
        model.addAttribute("dbReachable", installed != null)
        model.addAttribute("installed", installed == true)
        model.addAttribute("canManage", webUser.permissions.has("canManageWorld"))
        model.addAttribute("blips", blips.orEmpty())
        model.addAttribute("npcs", npcs.orEmpty())
        model.addAttribute("elevators", elevators.orEmpty())
        model.addAttribute("population", population)
        model.addAttribute("canManagePopulation", webUser.permissions.has("canManagePopulation"))
        model.addAttribute("populationMax", WorldPopulation.MAX_PERCENT)
        model.addAttribute("worldSettings", settings)
        model.addAttribute("canEditWorldSettings", webUser.administrator && settings?.available == true)
        model.addAttribute("populationLog", if (tab == "population") logRepository.findTop20ByActionOrderByCreatedAtDescIdDesc(POPULATION) else emptyList())
        model.addAttribute("blipColors", BlipColors.all)
        model.addAttribute("blipColorMap", BlipColors.all.associateBy { it.id })
        return "fivem/world"
    }

    // ══════════════ Blips ══════════════

    @PostMapping("/fivem/world/blips")
    fun saveBlip(
        @RequestParam(required = false) id: Long?,
        @RequestParam(defaultValue = "") title: String,
        @RequestParam(defaultValue = "1") sprite: Int,
        @RequestParam(defaultValue = "0") colour: Int,
        @RequestParam(defaultValue = "0.8") scale: Double,
        @RequestParam(required = false) x: Double?,
        @RequestParam(required = false) y: Double?,
        @RequestParam(required = false) z: Double?,
        @RequestParam(defaultValue = "false") shortRange: Boolean,
        @RequestParam(defaultValue = "false") enabled: Boolean,
        authentication: Authentication, ra: RedirectAttributes,
    ): String {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!webUser.permissions.has("canManageWorld")) return "redirect:/dashboard?NoPermission"
        if (!running()) return notRunning(ra)
        if (x == null || y == null || z == null) {
            ra.addFlashAttribute("error", messages.get("world.error.position"))
            return back("blips")
        }
        val c = listOf(x, y, z)
        flash(ra, worldService.saveBlip(id, title.trim(), sprite, colour, scale, c, shortRange, enabled, actor(webUser)),
            if (id == null) UiMessage("world.blips.created") else UiMessage("world.blips.saved"))
        return back("blips")
    }

    // ══════════════ NPCs ══════════════

    @PostMapping("/fivem/world/npcs")
    fun saveNpc(
        @RequestParam(required = false) id: Long?,
        @RequestParam(defaultValue = "") label: String,
        @RequestParam(defaultValue = "") model: String,
        @RequestParam(required = false) x: Double?,
        @RequestParam(required = false) y: Double?,
        @RequestParam(required = false) z: Double?,
        @RequestParam(required = false) heading: Double?,
        @RequestParam(defaultValue = "") scenario: String,
        @RequestParam(defaultValue = "false") enabled: Boolean,
        authentication: Authentication, ra: RedirectAttributes,
    ): String {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!webUser.permissions.has("canManageWorld")) return "redirect:/dashboard?NoPermission"
        if (!running()) return notRunning(ra)
        if (x == null || y == null || z == null) {
            ra.addFlashAttribute("error", messages.get("world.error.position"))
            return back("npcs")
        }
        val c = listOf(x, y, z)
        // Custom-Peds tragen auch Bindestriche (z. B. ft-amakita)
        if (!Regex("^[A-Za-z0-9_-]+$").matches(model.trim())) {
            ra.addFlashAttribute("error", messages.get("world.error.model"))
            return back("npcs")
        }
        val h = heading ?: 0.0
        flash(ra, worldService.saveNpc(id, label.trim(), model.trim(), c, h, scenario.trim(), enabled, actor(webUser)),
            if (id == null) UiMessage("world.npcs.created") else UiMessage("world.npcs.saved"))
        return back("npcs")
    }

    // ══════════════ Fahrstühle ══════════════

    @PostMapping("/fivem/world/elevators")
    fun saveElevator(
        @RequestParam(required = false) id: Long?,
        @RequestParam(defaultValue = "") name: String,
        @RequestParam(defaultValue = "[]") floorsJson: String,
        @RequestParam(defaultValue = "false") direct: Boolean,
        @RequestParam(defaultValue = "false") enabled: Boolean,
        authentication: Authentication, ra: RedirectAttributes,
    ): String {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!webUser.permissions.has("canManageWorld")) return "redirect:/dashboard?NoPermission"
        if (!running()) return notRunning(ra)
        val floors = FiveMWorldService.parseFloorsJson(floorsJson) { messages.get("world.floor.default", it.toString()) }.getOrElse {
            ra.addFlashAttribute("error", messages.get((it as? FiveMWorldService.InvalidFloors)?.reason ?: UiMessage("world.error.floors-missing")))
            return back("elevators")
        }
        if (floors.size < 2) {
            ra.addFlashAttribute("error", messages.get("world.error.min-floors"))
            return back("elevators")
        }
        if (direct && floors.size != 2) {
            ra.addFlashAttribute("error", messages.get("world.error.direct-two"))
            return back("elevators")
        }
        flash(ra, worldService.saveElevator(id, name.trim(), floors, direct, enabled, actor(webUser)),
            if (id == null) UiMessage("world.elevators.created") else UiMessage("world.elevators.saved"))
        return back("elevators")
    }

    // ══════════════ Bevölkerung ══════════════

    @PostMapping("/fivem/world/population")
    fun savePopulation(
        @RequestParam(required = false) peds: Int?,
        @RequestParam(required = false) traffic: Int?,
        @RequestParam(required = false) parked: Int?,
        @RequestParam(required = false) scenario: Int?,
        @RequestParam(defaultValue = "false") boats: Boolean,
        @RequestParam(defaultValue = "false") garbage: Boolean,
        @RequestParam(defaultValue = "false") randomCops: Boolean,
        @RequestParam(defaultValue = "false") dispatchPolice: Boolean,
        @RequestParam(defaultValue = "false") dispatchAmbulance: Boolean,
        @RequestParam(defaultValue = "false") dispatchFire: Boolean,
        authentication: Authentication, ra: RedirectAttributes,
    ): String {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!webUser.permissions.has("canManagePopulation")) return "redirect:/dashboard?NoPermission"
        if (!running()) return notRunning(ra)
        val values = listOf(peds, traffic, parked, scenario)
        if (values.any { it == null || it !in 0..WorldPopulation.MAX_PERCENT }) {
            ra.addFlashAttribute("error", messages.get("world.error.percent", WorldPopulation.MAX_PERCENT))
            return back("population")
        }
        val before = worldService.population()
        val next = WorldPopulation(
            peds!!, traffic!!, parked!!, scenario!!, boats, garbage, randomCops,
            dispatchPolice, dispatchAmbulance, dispatchFire, before?.onesyncPopulation, null,
        )
        val result = worldService.savePopulation(next, actor(webUser))
        if (result == FiveMCallResult.Ok) {
            // Stored as text in the language of the person who saved; older entries stay as they are
            val detail = (before?.let { messages.get("world.population.log.before", it.summary()) + "\n" } ?: "") +
                messages.get("world.population.log.after", next.summary())
            runCatching { logRepository.save(WorldActionLog(action = POPULATION, detail = detail, createdBy = webUser.user)) }
                .onFailure { logger.error("[WORLD] log entry not saved: {}", it.message) }
            logger.info("[WORLD] population changed by {}: {}", webUser.user.username, next)
        }
        flash(ra, result, UiMessage("world.population.saved"))
        return back("population")
    }

    /**
     * Switches population control of te_world on or off (`te_world_settings.panel_value`, read by te_world within
     * 10 seconds). Off = te_world leaves density, traffic and the AI services alone. Owners and admins only.
     */
    @PostMapping("/fivem/world/population/control")
    fun savePopulationControl(
        @RequestParam(defaultValue = "false") enabled: Boolean,
        authentication: Authentication, ra: RedirectAttributes,
    ): String {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!webUser.administrator) return "redirect:/dashboard?NoPermission"
        if (!running()) return notRunning(ra)
        val before = worldSettings.read()?.takeIf { it.available } ?: run {
            ra.addFlashAttribute("error", messages.get("world.control.error.unavailable"))
            return back("population")
        }
        if (!worldSettings.savePopulationEnabled(enabled, actor(webUser).id)) {
            ra.addFlashAttribute("error", messages.get("world.control.error.db"))
            return back("population")
        }
        if (before.populationEnabled != enabled) {
            val detail = messages.get(if (enabled) "world.control.log.on" else "world.control.log.off")
            runCatching { logRepository.save(WorldActionLog(action = POPULATION, detail = detail, createdBy = webUser.user)) }
                .onFailure { logger.error("[WORLD] log entry not saved: {}", it.message) }
            logger.info("[WORLD] population control {} by {}", if (enabled) "on" else "off", webUser.user.username)
        }
        ra.addFlashAttribute("success", messages.get(if (enabled) "world.control.saved.on" else "world.control.saved.off"))
        return back("population")
    }

    // ══════════════ Löschen (nur hier, nicht ingame) ══════════════

    @PostMapping("/fivem/world/{kind}/{id}/delete")
    fun delete(
        @PathVariable kind: String, @PathVariable id: Long,
        authentication: Authentication, ra: RedirectAttributes,
    ): String {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!webUser.permissions.has("canManageWorld")) return "redirect:/dashboard?NoPermission"
        if (!running()) return notRunning(ra)
        val (luaKind, ok) = when (kind) {
            "blips" -> "blip" to UiMessage("world.blips.deleted")
            "npcs" -> "npc" to UiMessage("world.npcs.deleted")
            "elevators" -> "elevator" to UiMessage("world.elevators.deleted")
            else -> return "redirect:/fivem/world"
        }
        flash(ra, worldService.delete(luaKind, id, actor(webUser)), ok)
        return back(kind)
    }

    companion object {
        const val POPULATION = "POPULATION"
    }
}
