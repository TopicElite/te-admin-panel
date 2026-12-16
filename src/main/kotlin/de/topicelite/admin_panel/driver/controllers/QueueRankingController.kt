package de.topicelite.admin_panel.driver.controllers

import de.topicelite.admin_panel.entities.ConfigQueueRanking
import de.topicelite.admin_panel.i18n.PanelMessages
import de.topicelite.admin_panel.repositories.ConfigQueueRankingRepository
import de.topicelite.admin_panel.services.login.DiscordOAuth2Service
import org.springframework.security.core.Authentication
import org.springframework.stereotype.Controller
import org.springframework.ui.Model
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.servlet.mvc.support.RedirectAttributes

@Controller
class QueueRankingController(
    private val discordOAuth2Service: DiscordOAuth2Service,
    private val configQueueRankingRepository: ConfigQueueRankingRepository,
    private val messages: PanelMessages,
) {

    @GetMapping("/admin/queue-rankings")
    fun list(model: Model, authentication: Authentication): String {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!webUser.administrator) return NO_PERMISSION

        model.addAttribute("webUser", webUser)
        model.addAttribute("canEdit", webUser.administrator)
        model.addAttribute("rankings", configQueueRankingRepository.findAll().sortedBy { it.priority })

        return "admin/queue-rankings"
    }

    @PostMapping("/admin/queue-rankings")
    fun create(
        @RequestParam discordRoleId: Long,
        @RequestParam priority: Int,
        @RequestParam label: String,
        authentication: Authentication,
        redirectAttributes: RedirectAttributes
    ): String {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!webUser.administrator) return NO_PERMISSION

        if (configQueueRankingRepository.existsByDiscordRoleId(discordRoleId)) {
            redirectAttributes.addFlashAttribute("error", messages.get("team.queue.error.exists", discordRoleId.toString()))
            return "redirect:/admin/queue-rankings"
        }

        configQueueRankingRepository.save(
            ConfigQueueRanking(discordRoleId = discordRoleId, priority = priority, label = label.trim())
        )
        redirectAttributes.addFlashAttribute("success", messages.get("team.queue.added", label.trim(), discordRoleId.toString()))
        return "redirect:/admin/queue-rankings"
    }

    @PostMapping("/admin/queue-rankings/{id}/save")
    fun save(
        @PathVariable id: Long,
        @RequestParam discordRoleId: Long,
        @RequestParam priority: Int,
        @RequestParam label: String,
        authentication: Authentication,
        redirectAttributes: RedirectAttributes
    ): String {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!webUser.administrator) return NO_PERMISSION

        val ranking = configQueueRankingRepository.findById(id).orElse(null)
            ?: return "redirect:/admin/queue-rankings"

        if (configQueueRankingRepository.existsByDiscordRoleIdAndIdNot(discordRoleId, id)) {
            redirectAttributes.addFlashAttribute("error", messages.get("team.queue.error.in-use", discordRoleId.toString()))
            return "redirect:/admin/queue-rankings"
        }

        ranking.discordRoleId = discordRoleId
        ranking.priority = priority
        ranking.label = label.trim()
        configQueueRankingRepository.save(ranking)

        redirectAttributes.addFlashAttribute("success", messages.get("team.queue.saved"))
        return "redirect:/admin/queue-rankings"
    }

    @PostMapping("/admin/queue-rankings/{id}/delete")
    fun delete(
        @PathVariable id: Long,
        authentication: Authentication,
        redirectAttributes: RedirectAttributes
    ): String {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!webUser.administrator) return NO_PERMISSION

        configQueueRankingRepository.deleteById(id)
        redirectAttributes.addFlashAttribute("success", messages.get("team.queue.deleted"))
        return "redirect:/admin/queue-rankings"
    }
}
