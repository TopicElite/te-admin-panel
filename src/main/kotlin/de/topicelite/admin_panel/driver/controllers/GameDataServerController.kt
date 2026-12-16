package de.topicelite.admin_panel.driver.controllers

import de.topicelite.admin_panel.gameserver.GameDataServers
import de.topicelite.admin_panel.gameserver.ServerKey
import de.topicelite.admin_panel.utils.LocalRedirect
import jakarta.servlet.http.HttpServletRequest
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Controller
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestParam

/**
 * The server picker of the game data pages ([GameDataServers]): stores the pick in the session and goes back to the
 * list the form came from. Any signed-in user may pick; what the pages then show or change their rights decide.
 */
@Controller
class GameDataServerController(private val gameDataServers: GameDataServers) {

    private val log = LoggerFactory.getLogger(GameDataServerController::class.java)

    @PostMapping("/fivem/data-server")
    fun pick(@RequestParam server: String, @RequestParam(required = false) back: String?, request: HttpServletRequest): String {
        val key = ServerKey.parse(server)
        if (gameDataServers.pick(request.getSession(true), key)) log.info("Game data pages of {} now read from server {}", request.userPrincipal?.name, key)
        return "redirect:" + backTarget(back)
    }

    companion object {
        /** Only back to a game data page; anything else (or nothing) goes to the dashboard. */
        fun backTarget(back: String?): String =
            LocalRedirect.pathOf(back)?.takeIf { it.startsWith("/fivem/") } ?: "/"
    }
}
