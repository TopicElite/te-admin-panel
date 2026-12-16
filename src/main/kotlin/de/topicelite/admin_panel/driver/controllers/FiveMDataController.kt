package de.topicelite.admin_panel.driver.controllers

import de.topicelite.admin_panel.gameserver.GameDataPage
import de.topicelite.admin_panel.discord.DiscordId
import de.topicelite.admin_panel.discord.discordId
import de.topicelite.admin_panel.driver.controllers.CharacterRouteSupport.Companion.withMessage
import de.topicelite.admin_panel.entities.User
import de.topicelite.admin_panel.entities.WebUser
import de.topicelite.admin_panel.gameschema.CharacterId
import de.topicelite.admin_panel.gameschema.CharacterIds
import de.topicelite.admin_panel.gameschema.CharacterLinks
import de.topicelite.admin_panel.gameschema.GameFeature
import de.topicelite.admin_panel.gameschema.GameFeatures
import de.topicelite.admin_panel.i18n.PanelMessages
import de.topicelite.admin_panel.models.fiveMDatabase.BundleItemOption
import de.topicelite.admin_panel.models.fiveMDatabase.CharacterNameModel
import de.topicelite.admin_panel.modules.ModuleService
import de.topicelite.admin_panel.modules.PanelModules
import de.topicelite.admin_panel.repositories.FiveMUserRepository
import de.topicelite.admin_panel.services.database.UserService
import de.topicelite.admin_panel.services.fivem.CharBundleService
import de.topicelite.admin_panel.services.fivem.CharacterChangeNoteService
import de.topicelite.admin_panel.services.fivem.CharacterJobService
import de.topicelite.admin_panel.services.fivem.FiveMCharacterDeleteService
import de.topicelite.admin_panel.services.fivem.FiveMCharacterService
import de.topicelite.admin_panel.services.fivem.FiveMPhoneNumberService
import de.topicelite.admin_panel.services.fivem.FiveMStashService
import de.topicelite.admin_panel.services.fivem.FiveMUserService
import de.topicelite.admin_panel.services.login.DiscordOAuth2Service
import de.topicelite.admin_panel.settings.HouseRuleSettings
import de.topicelite.admin_panel.settings.SettingsService
import de.topicelite.admin_panel.utils.LocalRedirect
import jakarta.servlet.http.HttpServletRequest
import org.springframework.http.HttpStatus
import org.springframework.security.core.Authentication
import org.springframework.stereotype.Controller
import org.springframework.ui.Model
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.ModelAttribute
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.ResponseBody
import org.springframework.web.server.ResponseStatusException
import org.springframework.web.servlet.mvc.support.RedirectAttributes
import java.time.LocalDate

/**
 * Characters under `/fivem`: list, detail page and the edits on it (name, birth date, items, bundle, phone,
 * delete, stashed vehicles). Jobs of a character are in [FiveMCharacterJobController], vehicles in
 * [FiveMVehicleController].
 */
@Controller
@GameDataPage
@RequestMapping("/fivem")
class FiveMDataController(
    private val discordOAuth2Service: DiscordOAuth2Service,
    private val fiveMUserService: FiveMUserService,
    private val fiveMCharacterService: FiveMCharacterService,
    private val fiveMCharacterDeleteService: FiveMCharacterDeleteService,
    private val fiveMPhoneNumberService: FiveMPhoneNumberService,
    private val characterJobService: CharacterJobService,
    private val charBundleService: CharBundleService,
    fiveMUserRepository: FiveMUserRepository,
    userService: UserService,
    private val characterChangeNoteService: CharacterChangeNoteService,
    private val characterIds: CharacterIds,
    private val fiveMStashService: FiveMStashService,
    private val gameFeatures: GameFeatures,
    private val settings: SettingsService,
    private val modules: ModuleService,
    private val messages: PanelMessages,
) {
    private val characters = CharacterRouteSupport(fiveMUserService, fiveMUserRepository, userService, messages)

    /**
     * Runs before **every** handler of this class (also `@ResponseBody`): a `{character}` that is no URL token
     * ends with 400. Routes without the path variable see `null`.
     */
    @ModelAttribute
    fun requireValidCharacter(@PathVariable(required = false) character: String?) {
        if (character != null) characters.idOf(character)
    }

    /**
     * Old addresses `/character/{hash}/{n}/…` (bookmarks, links in Discord) → new form; the server's id format
     * builds the id from licence and slot (no old form for `{citizenid}` → 404). GET only: the forms already
     * point to the new form.
     */
    @GetMapping("/character/{licenseHash}/{slot:\\d+}/{*rest}")
    fun legacyCharacterRoute(
        @PathVariable licenseHash: String,
        @PathVariable slot: Int,
        @PathVariable rest: String,
        request: HttpServletRequest,
    ): String {
        if (!LICENSE_HASH.matches(licenseHash) || slot !in LEGACY_SLOTS) throw ResponseStatusException(HttpStatus.NOT_FOUND)
        val query = request.queryString?.let { "?$it" }.orEmpty()
        val id = characterIds.of(slot, licenseHash.lowercase()) ?: throw ResponseStatusException(HttpStatus.NOT_FOUND)
        // Rest and query come from the caller: only a target inside the panel.
        val target = LocalRedirect.pathOf("${CharacterLinks.path(id)}$rest$query")
            ?: throw ResponseStatusException(HttpStatus.NOT_FOUND)
        return "redirect:$target"
    }

    @GetMapping("/characters")
    fun characters(
        model: Model,
        authentication: Authentication,
        @RequestParam(defaultValue = "0") page: Int,
        @RequestParam(required = false) firstName: String?,
        @RequestParam(required = false) lastName: String?,
        @RequestParam(required = false) job: String?,
        @RequestParam(required = false) gang: String?,
        @RequestParam(required = false) licenseHash: String?,
    ): String {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!webUser.permissions.canViewFiveMCharacterDetails) return NO_PERMISSION

        val hasFilter = listOf(firstName, lastName, job, gang, licenseHash).any { !it.isNullOrBlank() }
        val (chars, total) = fiveMUserService.searchCharactersPaged(page, PAGE_SIZE, firstName, lastName, job, gang, licenseHash)

        model.addAttribute("webUser", webUser)
        model.addAttribute("chars", chars)
        addPaging(model, total, page)
        model.addAttribute("hasFilter", hasFilter)
        model.addAttribute("filter_firstName", firstName ?: "")
        model.addAttribute("filter_lastName", lastName ?: "")
        model.addAttribute("filter_job", job ?: "")
        model.addAttribute("filter_gang", gang ?: "")
        model.addAttribute("filter_licenseHash", licenseHash ?: "")
        model.addAttribute("featureGap", gameFeatures.gap(GameFeature.CHARACTERS))
        return "fivem/characters"
    }

    @GetMapping("/character/{character}/view")
    fun characterDetail(
        model: Model,
        authentication: Authentication,
        @PathVariable character: String,
    ): String {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!webUser.permissions.canViewFiveMCharacterDetails) return NO_PERMISSION

        // Without a required field the list explains why; the detail page would only say "not found".
        if (gameFeatures.gap(GameFeature.CHARACTERS) != null) return "redirect:/fivem/characters"
        val id = characters.idOf(character)
        val char = fiveMUserService.getCharacterDetail(id)
            ?: return "redirect:/fivem/characters?notFound"
        val licenseHash = char.licenseHash

        val stashedVehicles = if (webUser.permissions.canDeleteFiveMCharacter && licenseHash != null)
            fiveMCharacterDeleteService.getStashedVehicles(licenseHash) else emptyList()

        model.addAttribute("webUser", webUser)
        model.addAttribute("char", char)
        model.addAttribute("discordIdLong", characters.discordIdOf(licenseHash)?.value)
        model.addAttribute("stashedVehicles", stashedVehicles)
        addEmployments(model, id)
        addBundles(model, id)
        model.addAttribute("keepPlatePattern", settings.get(HouseRuleSettings.KEEP_PLATE_PATTERN))
        model.addAttribute("birthdateGap", gameFeatures.gap(GameFeature.CHANGE_BIRTHDATE))
        // Change/remove number and the phone apps work on LB-Phone only; without it no buttons
        model.addAttribute("lbPhone", fiveMPhoneNumberService.available())
        model.addAttribute(
            "charStashes",
            if (webUser.permissions.canViewFiveMStashes) fiveMStashService.stashesOfOwner(id) else emptyList(),
        )
        return "fivem/character-detail"
    }

    /**
     * Employments (entity `employment` of the schema mapping) only with the module multijob; without it the section
     * is missing. With the module but without a mapping the section shows the note of the mapping.
     */
    private fun addEmployments(model: Model, id: CharacterId) {
        val multijob = modules.isEnabled(PanelModules.MULTIJOB)
        model.addAttribute("multijobEnabled", multijob)
        if (multijob) model.addAttribute("charJobs", characterJobService.getJobs(id))
    }

    /**
     * "Granted bundles" are visible with the read right of the page: the list is the evidence against double
     * refunds, also for team members who may not grant.
     */
    private fun addBundles(model: Model, id: CharacterId) {
        model.addAttribute("bundleGrants", charBundleService.recentGrants(id))
        model.addAttribute("bundleMaxItems", CharBundleService.MAX_ITEMS)
        model.addAttribute("bundleMaxCount", CharBundleService.MAX_COUNT)
        model.addAttribute("bundleReasonMin", CharBundleService.REASON_MIN)
        model.addAttribute("bundleReasonMax", CharBundleService.REASON_MAX)
    }

    /** Item choice in the dialog "grant bundle"; an empty list without the right. */
    @GetMapping("/api/bundle-items")
    @ResponseBody
    fun apiBundleItems(authentication: Authentication): List<BundleItemOption> {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!webUser.permissions.canGiveBundleToFiveMCharacter) return emptyList()
        return charBundleService.itemOptions()
    }

    /**
     * Grants a bundle: online through the FiveM server, offline straight into the stored inventory
     * ([CharBundleService]). The result comes as flash attribute (`bundleMessage`/`bundleMessageOk`).
     */
    @PostMapping("/character/{character}/bundle/grant")
    fun postGrantBundle(
        redirectAttributes: RedirectAttributes,
        authentication: Authentication,
        @PathVariable character: String,
        @RequestParam(required = false) items: String?,
        @RequestParam(required = false) reason: String?,
    ): String {
        val redirectBase = characters.redirectTo(character)
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!webUser.permissions.canGiveBundleToFiveMCharacter) return "$redirectBase?noPermission"

        val id = characters.idOf(character)
        val char = fiveMUserService.getCharacterDetail(id)
            ?: return "redirect:/fivem/characters?notFound"

        val result = charBundleService.grant(
            id = id,
            charName = "${char.firstName} ${char.lastName}".trim(),
            itemsJson = items,
            reason = reason,
            fromUser = webUser.user,
            affectedUser = characters.affectedUserOf(characters.licenseHashOf(character)),
        )
        redirectAttributes.addFlashAttribute("bundleMessage", messages.get(result.message))
        redirectAttributes.addFlashAttribute("bundleMessageOk", result.success)
        return redirectBase
    }

    @PostMapping("/character/{character}/change/name")
    fun postChangeCharName(
        characterNameModel: CharacterNameModel,
        authentication: Authentication,
        @PathVariable character: String,
    ): String {
        val redirectUrl = characters.redirectTo(character)
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!webUser.permissions.canChangeNameForFiveMCharacter) return "$redirectUrl?noPermission"
        gameFeatures.gap(GameFeature.CHARACTERS)?.let { return withMessage(redirectUrl, "errorChangeCharacterName", it.message) }

        val id = characters.idOf(character)
        if (characterNameModel.firstName.isBlank() || characterNameModel.lastName.isBlank()) return "$redirectUrl?errorChangeCharacterName"

        val (discordId, affectedUser) = playerOf(character)
        val change = fiveMUserService.changeCharacterName(id, characterNameModel.firstName, characterNameModel.lastName, affectedUser?.fiveMUser?.activeId, discordId, webUser.user)
        val flag = if (change.ok) "successChangeCharacterName" else "errorChangeCharacterName"
        return withMessage(redirectUrl, flag, messages.get(change.message))
    }

    @PostMapping("/character/{character}/change/birthdate")
    fun postChangeCharBirthdate(
        @RequestParam(required = false) newBirthDate: LocalDate?,
        authentication: Authentication,
        @PathVariable character: String,
    ): String {
        val redirectUrl = characters.redirectTo(character)
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!webUser.permissions.canChangeBirthdateForFiveMCharacter) return "$redirectUrl?noPermission"
        gameFeatures.gap(GameFeature.CHANGE_BIRTHDATE)?.let { return withMessage(redirectUrl, "errorChangeCharacterBirthdate", it.message) }

        if (newBirthDate == null) return "$redirectUrl?errorChangeCharacterBirthdate"
        val id = characters.idOf(character)
        val (discordId, affectedUser) = playerOf(character)
        val change = fiveMUserService.changeCharacterBirthdate(id, newBirthDate, affectedUser?.fiveMUser?.activeId, discordId, webUser.user)
        val flag = if (change.ok) "successChangeCharacterBirthdate" else "errorChangeCharacterBirthdate"
        return withMessage(redirectUrl, flag, messages.get(change.message))
    }

    /** Discord id and panel user of the player behind the character, for the user note of a change. */
    private fun playerOf(character: String): Pair<DiscordId?, User?> {
        val discordId = characters.discordIdOf(characters.licenseHashOf(character))
        return discordId to characters.userOf(discordId)
    }

    @PostMapping("/character/{character}/remove-item")
    fun postRemoveCharItem(
        authentication: Authentication,
        @PathVariable character: String,
        @RequestParam slot: Int,
        @RequestParam count: Int,
    ): String {
        val redirectBase = characters.redirectTo(character)
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!webUser.permissions.canRemoveItemForFiveMCharacter) return "$redirectBase?noPermission"
        val id = characters.idOf(character)
        if (fiveMCharacterService.isCharOnline(id)) return "$redirectBase?charOnline"
        val removed = fiveMCharacterService.removeCharInventoryItem(id, slot, count)
        if (removed != null) {
            note(character, webUser, "Item entfernt: ${count}x $removed (Slot $slot)")
        }
        return "$redirectBase?successRemoveItem"
    }

    @PostMapping("/character/{character}/delete")
    fun postDeleteCharacter(
        authentication: Authentication,
        @PathVariable character: String,
        @RequestParam(required = false) keepPlates: List<String>?,
        @RequestParam confirmName: String,
    ): String {
        val redirectBase = characters.redirectTo(character)
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!webUser.permissions.canDeleteFiveMCharacter) return "$redirectBase?noPermission"
        val id = characters.idOf(character)
        if (fiveMCharacterService.isCharOnline(id)) return "$redirectBase?charOnline"

        val result = fiveMCharacterDeleteService.deleteCharacter(
            id = id,
            keepPlates = keepPlates ?: emptyList(),
            confirmName = confirmName,
            affectedUser = characters.affectedUserOf(characters.licenseHashOf(character)),
            fromUser = webUser.user,
        )
        // Capped: an overlong redirect URL breaks the proxy header limits (Bad Gateway).
        val text = messages.get(result.message).take(MAX_REDIRECT_MESSAGE)
        // On success the detail page no longer exists.
        return if (result.success) withMessage("redirect:/fivem/characters", "charDeleted", text)
        else withMessage(redirectBase, "errorDeleteChar", text)
    }

    /**
     * Both phone routes answer with a **flash attribute**, not `?success…`: the message names old and new
     * number, table count and backup file, which URL-encoded already broke the proxy headers once.
     */
    @PostMapping("/character/{character}/phone/change")
    fun postChangePhoneNumber(
        redirectAttributes: RedirectAttributes,
        authentication: Authentication,
        @PathVariable character: String,
        @RequestParam(required = false) newNumber: String?,
        @RequestParam(defaultValue = "false") keepData: Boolean,
    ): String {
        val redirectBase = characters.redirectTo(character)
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!webUser.permissions.canChangePhoneNumberForFiveMCharacter) return "$redirectBase?noPermission"
        if (fiveMCharacterService.isCharOnline(characters.idOf(character))) return "$redirectBase?charOnline"

        val result = fiveMPhoneNumberService.changeNumber(
            id = characters.idOf(character),
            requestedNumber = newNumber,
            keepData = keepData,
            affectedUser = characters.affectedUserOf(characters.licenseHashOf(character)),
            fromUser = webUser.user,
        )
        redirectAttributes.addFlashAttribute("phoneMessage", messages.get(result.message))
        redirectAttributes.addFlashAttribute("phoneMessageOk", result.success)
        return redirectBase
    }

    @PostMapping("/character/{character}/phone/remove")
    fun postRemovePhone(
        redirectAttributes: RedirectAttributes,
        authentication: Authentication,
        @PathVariable character: String,
        @RequestParam confirmNumber: String,
    ): String {
        val redirectBase = characters.redirectTo(character)
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!webUser.permissions.canChangePhoneNumberForFiveMCharacter) return "$redirectBase?noPermission"
        if (fiveMCharacterService.isCharOnline(characters.idOf(character))) return "$redirectBase?charOnline"

        val result = fiveMPhoneNumberService.removePhone(
            id = characters.idOf(character),
            confirmNumber = confirmNumber,
            affectedUser = characters.affectedUserOf(characters.licenseHashOf(character)),
            fromUser = webUser.user,
        )
        redirectAttributes.addFlashAttribute("phoneMessage", messages.get(result.message))
        redirectAttributes.addFlashAttribute("phoneMessageOk", result.success)
        return redirectBase
    }

    @PostMapping("/character/{character}/assign-stashed")
    fun postAssignStashedVehicle(
        authentication: Authentication,
        @PathVariable character: String,
        @RequestParam plate: String,
    ): String {
        val redirectBase = characters.redirectTo(character)
        val webUser = discordOAuth2Service.getWebUser(authentication)
        // The same strict right as deleting: assigning transfers ownership bought with real money.
        if (!webUser.permissions.canDeleteFiveMCharacter) return "$redirectBase?noPermission"
        val success = fiveMCharacterDeleteService.assignStashedVehicle(characters.idOf(character), plate)
        if (success) note(character, webUser, "Geparktes Fahrzeug zugewiesen: $plate")
        return if (success) "$redirectBase?successAssignVehicle" else "$redirectBase?assignError"
    }

    private fun note(character: String, webUser: WebUser, change: String) {
        val id = characters.idOf(character)
        characterChangeNoteService.note(
            characters.licenseHashOf(character), id, characterChangeNoteService.charName(id), webUser.user, change,
        )
    }

    private fun addPaging(model: Model, total: Long, page: Int) {
        model.addAttribute("total", total)
        model.addAttribute("currentPage", page)
        model.addAttribute("totalPages", pageCount(total, PAGE_SIZE))
        model.addAttribute("pageSize", PAGE_SIZE)
    }

    companion object {
        const val PAGE_SIZE = 25

        /** Longest result message in a redirect URL. */
        private const val MAX_REDIRECT_MESSAGE = 400

        /** FiveM licence hash of the old addresses: always 40 hex characters (as in `users.identifier`). */
        private val LICENSE_HASH = Regex("^[a-fA-F0-9]{40}$")
        private val LEGACY_SLOTS = 1..99

        fun pageCount(total: Long, pageSize: Int): Int = if (total == 0L) 0 else ((total - 1) / pageSize + 1).toInt()
    }
}
