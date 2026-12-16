package de.topicelite.admin_panel.driver.controllers

import de.topicelite.admin_panel.gameserver.GameDataPage
import de.topicelite.admin_panel.gameschema.CharacterId
import de.topicelite.admin_panel.i18n.PanelMessages
import de.topicelite.admin_panel.i18n.UiMessage
import de.topicelite.admin_panel.models.fiveMDatabase.CharacterJobsDto
import de.topicelite.admin_panel.models.fiveMDatabase.FiveMJobGradeInfo
import de.topicelite.admin_panel.models.fiveMDatabase.FiveMJobInfo
import de.topicelite.admin_panel.models.fiveMDatabase.MultiJobRow
import de.topicelite.admin_panel.repositories.FiveMUserRepository
import de.topicelite.admin_panel.services.database.UserService
import de.topicelite.admin_panel.services.fivem.CharacterChangeNoteService
import de.topicelite.admin_panel.services.fivem.CharacterJobService
import de.topicelite.admin_panel.services.fivem.FiveMCharacterService
import de.topicelite.admin_panel.services.fivem.FiveMUserService
import de.topicelite.admin_panel.services.fivem.JobChangeResult
import de.topicelite.admin_panel.services.login.DiscordOAuth2Service
import org.springframework.security.core.Authentication
import org.springframework.stereotype.Controller
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.ModelAttribute
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.ResponseBody
import org.springframework.web.servlet.mvc.support.RedirectAttributes

/**
 * Jobs of a character (multijob): every write goes through [CharacterJobService], which keeps the character
 * row and the employments together Plus the job lists for the dialogs.
 */
@Controller
@GameDataPage
@RequestMapping("/fivem")
class FiveMCharacterJobController(
    private val discordOAuth2Service: DiscordOAuth2Service,
    private val fiveMCharacterService: FiveMCharacterService,
    private val characterJobService: CharacterJobService,
    private val characterChangeNoteService: CharacterChangeNoteService,
    private val messages: PanelMessages,
    fiveMUserService: FiveMUserService,
    fiveMUserRepository: FiveMUserRepository,
    userService: UserService,
) {
    private val characters = CharacterRouteSupport(fiveMUserService, fiveMUserRepository, userService, messages)

    /** A `{character}` that is no URL token ends with 400, before every handler of this class. */
    @ModelAttribute
    fun requireValidCharacter(@PathVariable(required = false) character: String?) {
        if (character != null) characters.idOf(character)
    }

    @GetMapping("/api/jobs")
    @ResponseBody
    fun apiJobs(authentication: Authentication): List<FiveMJobInfo> {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!webUser.permissions.canViewFiveMCharacterDetails) return emptyList()
        return fiveMCharacterService.getAllJobs()
    }

    @GetMapping("/api/jobs/{name}/grades")
    @ResponseBody
    fun apiJobGrades(@PathVariable name: String, authentication: Authentication): List<FiveMJobGradeInfo> {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!webUser.permissions.canViewFiveMCharacterDetails) return emptyList()
        return fiveMCharacterService.getJobGrades(name)
    }

    /** Jobs of a character, for the refresh after a change. */
    @GetMapping("/character/{character}/jobs")
    @ResponseBody
    fun apiCharJobs(
        authentication: Authentication,
        @PathVariable character: String,
    ): CharacterJobsDto {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!webUser.permissions.canViewFiveMCharacterDetails) {
            return CharacterJobsDto(emptyList(), null, false)
        }
        return characterJobService.getJobs(characters.idOf(character))
    }

    @PostMapping("/character/{character}/jobs/add")
    fun postJobAdd(
        redirectAttributes: RedirectAttributes,
        authentication: Authentication,
        @PathVariable character: String,
        @RequestParam jobName: String,
        @RequestParam grade: Int,
    ): String = runJobChange(redirectAttributes, authentication, character,
        describe = { _ -> "Job hinzugefügt: $jobName (Rang $grade)" },
    ) { id ->
        characterJobService.addJob(id, jobName, grade)
    }

    @PostMapping("/character/{character}/jobs/remove")
    fun postJobRemove(
        redirectAttributes: RedirectAttributes,
        authentication: Authentication,
        @PathVariable character: String,
        @RequestParam jobName: String,
    ): String = runJobChange(redirectAttributes, authentication, character,
        describe = { before -> "Job entfernt: ${jobText(before.firstOrNull { it.jobName == jobName }, jobName)}" },
    ) { id ->
        characterJobService.removeJob(id, jobName)
    }

    @PostMapping("/character/{character}/jobs/grade")
    fun postJobGrade(
        redirectAttributes: RedirectAttributes,
        authentication: Authentication,
        @PathVariable character: String,
        @RequestParam jobName: String,
        @RequestParam grade: Int,
    ): String = runJobChange(redirectAttributes, authentication, character,
        describe = { before ->
            val row = before.firstOrNull { it.jobName == jobName }
            "Job-Rang geändert: ${row?.jobLabel ?: jobName}: Rang ${row?.let { gradeText(it) } ?: "—"} → Rang $grade"
        },
    ) { id ->
        characterJobService.changeGrade(id, jobName, grade)
    }

    @PostMapping("/character/{character}/jobs/active")
    fun postJobActive(
        redirectAttributes: RedirectAttributes,
        authentication: Authentication,
        @PathVariable character: String,
        @RequestParam jobName: String,
        @RequestParam grade: Int,
    ): String = setActiveJob(redirectAttributes, authentication, character, jobName, grade)

    /** Kept for existing links: "change job" is "set the active job", the employment is created if missing. */
    @PostMapping("/character/{character}/set-job")
    fun postSetJob(
        redirectAttributes: RedirectAttributes,
        authentication: Authentication,
        @PathVariable character: String,
        @RequestParam jobName: String,
        @RequestParam grade: Int,
    ): String = setActiveJob(redirectAttributes, authentication, character, jobName, grade)

    private fun setActiveJob(
        redirectAttributes: RedirectAttributes,
        authentication: Authentication,
        character: String,
        jobName: String,
        grade: Int,
    ): String = runJobChange(redirectAttributes, authentication, character,
        describe = { before -> "Aktiver Job gesetzt: ${jobText(before.firstOrNull { it.isActive }, "—")} → $jobName (Rang $grade)" },
    ) { id ->
        characterJobService.setActiveJob(id, jobName, grade)
    }

    /**
     * Right check, character id and result for all job routes. The result is a flash attribute, not a query
     * parameter: it can carry the reason the multijob script gave.
     */
    private fun runJobChange(
        redirectAttributes: RedirectAttributes,
        authentication: Authentication,
        character: String,
        describe: (before: List<MultiJobRow>) -> String,
        action: (id: CharacterId) -> JobChangeResult,
    ): String {
        val redirectBase = characters.redirectTo(character)
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!webUser.permissions.canChangeJobForFiveMCharacter) return "$redirectBase?noPermission"

        val id = characters.idOf(character)
        // State before the change, for the note "old → new" in the user file.
        val before = characterJobService.getJobs(id).rows
        val charName = characterChangeNoteService.charName(id)
        val result = try {
            action(id)
        } catch (e: IllegalArgumentException) {
            JobChangeResult(false, false, e.message?.let { UiMessage("fivem.common.text", it) } ?: UiMessage("fivem.common.invalid-input"))
        }
        if (result.success) {
            characterChangeNoteService.note(characters.licenseHashOf(character), id, charName, webUser.user, describe(before))
        }

        redirectAttributes.addFlashAttribute("jobMessage", messages.get(result.message))
        redirectAttributes.addFlashAttribute("jobMessageOk", result.success)
        return redirectBase
    }

    private fun gradeText(row: MultiJobRow) = row.gradeLabel?.let { "${row.jobGrade} – $it" } ?: row.jobGrade.toString()

    private fun jobText(row: MultiJobRow?, fallback: String) =
        row?.let { "${it.jobLabel} (Rang ${gradeText(it)})" } ?: fallback
}
