package de.topicelite.admin_panel.scriptmodules.jobs

import de.topicelite.admin_panel.gameschema.CharacterId
import de.topicelite.admin_panel.gameschema.CharacterLinks
import de.topicelite.admin_panel.i18n.PanelMessages
import de.topicelite.admin_panel.modules.ResourceState
import de.topicelite.admin_panel.modules.ScriptResources
import de.topicelite.admin_panel.services.fivem.CharacterChangeNoteService
import de.topicelite.admin_panel.services.fivem.FiveMCallResult
import de.topicelite.admin_panel.services.fivem.FiveMUserService
import de.topicelite.admin_panel.services.login.DiscordOAuth2Service
import org.springframework.http.HttpStatus
import org.springframework.security.core.Authentication
import org.springframework.stereotype.Component
import org.springframework.stereotype.Controller
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.server.ResponseStatusException
import org.springframework.web.servlet.mvc.support.RedirectAttributes
import java.time.LocalDateTime

/**
 * Faction ban of a character (te_jobs), on the character page as a row of the card "Character data" (page slot
 * `character.data`, fragment `fivem/job-slots :: faction-ban`) with its dialog in the slot `character.dialogs`
 * (`fivem/job-slots :: faction-ban-dialog`). Same right as changing jobs (`canChangeJobForFiveMCharacter`).
 * Duration limits and the switch come from the game rules of te_jobs ([JobRulesService]); te_jobs checks them again.
 */
@Controller
class JobFactionBanController(
    private val discordOAuth2Service: DiscordOAuth2Service,
    private val jobService: FiveMJobService,
    private val fiveMUserService: FiveMUserService,
    private val characterChangeNoteService: CharacterChangeNoteService,
    private val rules: JobRulesService,
    private val messages: PanelMessages,
) {
    private fun idOf(token: String): CharacterId =
        CharacterId.fromUrlToken(token) ?: throw ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid character id")

    private fun redirectTo(token: String) = "redirect:${CharacterLinks.view(idOf(token))}"

    private fun licenseHashOf(token: String): String? = fiveMUserService.licenseHashOf(idOf(token))

    // Same right as changing jobs. Written only through the game server (exports.te_jobs:SetFactionBan/
    // RemoveFactionBan): te_jobs tells the character when online.

    @PostMapping("/fivem/character/{character}/faction-ban")
    fun postFactionBanSet(
        redirectAttributes: RedirectAttributes,
        authentication: Authentication,
        @PathVariable character: String,
        @RequestParam days: Int,
    ): String = runFactionBan(redirectAttributes, authentication, character,
        okText = messages.get("jobs.faction-ban.set-ok", days), note = "Fraktionssperre gesetzt: $days Tag(e)",
    ) { id, actor ->
        val current = rules.read() ?: JobRules()
        when {
            !current.factionBanEnabled -> FiveMCallResult.Rejected("faction_ban_off")
            days !in 1..current.maxDays -> FiveMCallResult.Rejected("bad_days")
            else -> jobService.setFactionBan(id, days, actor)
        }
    }

    @PostMapping("/fivem/character/{character}/faction-ban/remove")
    fun postFactionBanRemove(
        redirectAttributes: RedirectAttributes,
        authentication: Authentication,
        @PathVariable character: String,
    ): String = runFactionBan(redirectAttributes, authentication, character,
        okText = messages.get("jobs.faction-ban.remove-ok"), note = "Fraktionssperre aufgehoben",
    ) { id, actor -> jobService.removeFactionBan(id, actor) }

    private fun runFactionBan(
        redirectAttributes: RedirectAttributes,
        authentication: Authentication,
        character: String,
        okText: String,
        note: String,
        action: (id: CharacterId, actor: FiveMJobService.Actor) -> FiveMCallResult,
    ): String {
        val redirectBase = redirectTo(character)
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!webUser.permissions.canChangeJobForFiveMCharacter) return "$redirectBase?noPermission"

        val id = idOf(character)
        val actor = FiveMJobService.Actor("Panel: ${webUser.user.username}", "discord:${webUser.user.discordIdLong}")
        val (ok, message) = when (val r = action(id, actor)) {
            FiveMCallResult.Ok -> true to okText
            is FiveMCallResult.Rejected -> false to messages.get("jobs.faction-ban.rejected", when (r.reason) {
                "no_ban" -> messages.get("jobs.faction-ban.no-ban")
                "bad_days" -> messages.get("jobs.faction-ban.bad-days", (rules.read() ?: JobRules()).maxDays)
                "faction_ban_off" -> messages.get("jobs.faction-ban.off")
                else -> r.reason
            })
            FiveMCallResult.Unreachable -> false to messages.get("jobs.faction-ban.unreachable")
        }
        // The note is stored data (change notes of the character) and stays as it is.
        if (ok) {
            characterChangeNoteService.note(licenseHashOf(character), id, characterChangeNoteService.charName(id), webUser.user, note)
        }
        redirectAttributes.addFlashAttribute("jobMessage", message)
        redirectAttributes.addFlashAttribute("jobMessageOk", ok)
        return redirectBase
    }
}

/**
 * Bean `jobFactionBans`: state of the faction ban for the fragments on the character page. Nothing to show
 * (`reachable = false`, [dialog] `null`) while te_jobs does not run, faction bans are switched off or the database
 * is not reachable.
 */
@Component("jobFactionBans")
class JobFactionBans(
    private val jobService: FiveMJobService,
    private val rules: JobRulesService,
    private val scriptResources: ScriptResources,
    private val messages: PanelMessages,
) {
    /**
     * [hint] = the sentence naming the job types the ban keeps the character out of, [types] = only those types
     * (short, for the row), both in the user's language. [hitsNoJob] = the ban is on, but no job has one of its
     * types ([factionBanHitsNoJob]).
     */
    data class View(
        val state: FiveMJobService.FactionBanState,
        val rules: JobRules,
        val hint: String,
        val hitsNoJob: Boolean = false,
        val types: String = "",
    ) {
        val reachable: Boolean get() = state.reachable
        val until: LocalDateTime? get() = state.until
    }

    fun state(identifier: String): View {
        val hidden = View(FiveMJobService.FactionBanState(false, null), JobRules(), "")
        if (scriptResources.state(JobsModule.KEY) != ResourceState.RUNNING) return hidden
        val current = runCatching { rules.read() }.getOrNull() ?: return hidden
        if (!current.factionBanEnabled) return hidden
        val ban = runCatching { jobService.getFactionBan(identifier) }.getOrDefault(FiveMJobService.FactionBanState(false, null))
        val types = if (ban.reachable) runCatching { jobService.jobTypes() }.getOrNull() else null
        return View(ban, current, factionBanHint(current, messages), types != null && factionBanHitsNoJob(current, types),
            typeLabels(current))
    }

    /** Rules and hint for the dialog "Set faction ban"; no read of the ban itself. `null` when the row is hidden. */
    data class Dialog(val rules: JobRules, val hint: String)

    fun dialog(): Dialog? {
        if (scriptResources.state(JobsModule.KEY) != ResourceState.RUNNING) return null
        val current = runCatching { rules.read() }.getOrNull() ?: return null
        if (!current.factionBanEnabled) return null
        return Dialog(current, factionBanHint(current, messages))
    }

    private fun typeLabels(rules: JobRules): String = rules.factionBanTypeList.joinToString(", ") { messages.get(it.labelKey) }
}
