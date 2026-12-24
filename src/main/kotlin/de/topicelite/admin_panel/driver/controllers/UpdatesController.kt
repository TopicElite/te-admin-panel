package de.topicelite.admin_panel.driver.controllers

import de.topicelite.admin_panel.entities.ResourceRestartMode
import de.topicelite.admin_panel.entities.ResourceUpdateStatus
import de.topicelite.admin_panel.gameserver.GameServerKind
import de.topicelite.admin_panel.gameserver.GameServerService
import de.topicelite.admin_panel.gameserver.ServerKey
import de.topicelite.admin_panel.i18n.PanelMessages
import de.topicelite.admin_panel.services.login.DiscordOAuth2Service
import de.topicelite.admin_panel.services.update.ResourceUpdatePlan
import de.topicelite.admin_panel.services.update.ResourceUpdateService
import de.topicelite.admin_panel.services.update.UpdateResult
import org.springframework.http.ResponseEntity
import org.springframework.security.core.Authentication
import org.springframework.stereotype.Controller
import org.springframework.ui.Model
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.ResponseBody
import org.springframework.web.servlet.mvc.support.RedirectAttributes

/**
 * `/fivem/updates`: the te resources of a server against the official releases, and one update from its plan to the
 * confirmation by te_bridge. All rights and checks are in [ResourceUpdateService]; this only shows and forwards.
 */
@Controller
class UpdatesController(
    private val discordOAuth2Service: DiscordOAuth2Service,
    private val servers: GameServerService,
    private val updates: ResourceUpdateService,
    private val messages: PanelMessages,
) {
    @GetMapping(PATH)
    fun page(@RequestParam(required = false) server: String?, model: Model, authentication: Authentication): String {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!updates.mayView(webUser)) return NO_PERMISSION
        val all = servers.all()
        val selected = servers.find(ServerKey.parse(server)) ?: all.firstOrNull { it.kind == GameServerKind.TEST } ?: all.firstOrNull()
        model.addAttribute("webUser", webUser)
        model.addAttribute("servers", all)
        model.addAttribute("selected", selected)
        if (selected != null) {
            model.addAttribute("rows", updates.rows(selected))
            model.addAttribute("history", updates.history(selected))
            model.addAttribute("mayUpdate", updates.mayUpdate(webUser, selected))
            model.addAttribute("mayUpdateUntested", updates.mayUpdateUntested(webUser, selected))
            model.addAttribute("maxReason", ResourceUpdateService.MAX_REASON)
        }
        return "fivem/updates"
    }

    @PostMapping("$PATH/{key}/plan")
    fun plan(
        @PathVariable key: String,
        @RequestParam resource: String,
        @RequestParam(required = false) reason: String?,
        authentication: Authentication,
        redirect: RedirectAttributes,
    ): String {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        val server = servers.find(ServerKey.parse(key)) ?: return "redirect:$PATH"
        return answer(updates.plan(server, resource, webUser, reason), redirect, "$PATH?server=${server.key}")
    }

    @GetMapping("$PATH/runs/{id}")
    fun run(@PathVariable id: Long, model: Model, authentication: Authentication): String {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!updates.mayView(webUser)) return NO_PERMISSION
        val run = updates.find(id) ?: return "redirect:$PATH"
        val server = servers.all().firstOrNull { it.id == run.serverId }
        model.addAttribute("webUser", webUser)
        model.addAttribute("run", run)
        model.addAttribute("server", server)
        model.addAttribute("plan", ResourceUpdatePlan.fromJson(run.plan))
        model.addAttribute("log", messages.stored(run.log))
        model.addAttribute("working", run.status in WORKING)
        model.addAttribute("mayInstall", run.status == ResourceUpdateStatus.VERIFIED && server != null && updates.mayUpdate(webUser, server))
        model.addAttribute("mayRestartNow", server != null && updates.mayRestartNow(webUser, server))
        model.addAttribute("mayRollBack", updates.mayRollBack(webUser, run))
        model.addAttribute("restartModes", ResourceRestartMode.entries)
        return "fivem/update-run"
    }

    /** What the run page polls while the update works in the background. */
    @GetMapping("$PATH/runs/{id}/status")
    @ResponseBody
    fun status(@PathVariable id: Long, authentication: Authentication): ResponseEntity<Map<String, Any?>> {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!updates.mayView(webUser)) return ResponseEntity.status(403).build()
        val run = updates.find(id) ?: return ResponseEntity.notFound().build()
        return ResponseEntity.ok(
            mapOf(
                "status" to run.status.name,
                "label" to messages.get("updates.status.${run.status.name.lowercase()}"),
                "working" to (run.status in WORKING),
                "log" to messages.stored(run.log).orEmpty(),
            )
        )
    }

    @PostMapping("$PATH/runs/{id}/install")
    fun install(
        @PathVariable id: Long,
        @RequestParam(required = false) takeNew: List<String>?,
        @RequestParam(defaultValue = "NEXT_RESTART") mode: ResourceRestartMode,
        authentication: Authentication,
        redirect: RedirectAttributes,
    ): String {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        return answer(updates.install(id, takeNew.orEmpty().toSet(), mode, webUser), redirect, "$PATH/runs/$id")
    }

    @PostMapping("$PATH/runs/{id}/rollback")
    fun rollback(@PathVariable id: Long, authentication: Authentication, redirect: RedirectAttributes): String {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        return answer(updates.rollBack(id, webUser), redirect, "$PATH/runs/$id")
    }

    private fun answer(result: UpdateResult, redirect: RedirectAttributes, otherwise: String): String {
        redirect.addFlashAttribute(if (result.ok) "success" else "error", messages.get(result.message))
        return "redirect:" + (result.runId?.let { "$PATH/runs/$it" } ?: otherwise)
    }

    companion object {
        const val PATH = "/fivem/updates"
        private val WORKING = setOf(ResourceUpdateStatus.PLANNED, ResourceUpdateStatus.DOWNLOADING, ResourceUpdateStatus.BACKED_UP)
    }
}
