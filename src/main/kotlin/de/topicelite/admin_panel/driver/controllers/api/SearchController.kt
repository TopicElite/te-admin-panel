package de.topicelite.admin_panel.driver.controllers.api

import de.topicelite.admin_panel.gameschema.CharacterLinks
import de.topicelite.admin_panel.i18n.PanelMessages
import de.topicelite.admin_panel.modules.ModuleService
import de.topicelite.admin_panel.repositories.UserRepository
import de.topicelite.admin_panel.services.fivem.FiveMFactionQueryService
import de.topicelite.admin_panel.services.fivem.FiveMPhoneNumberService
import de.topicelite.admin_panel.services.fivem.FiveMVehicleService
import de.topicelite.admin_panel.services.login.DiscordOAuth2Service
import org.springframework.beans.factory.ObjectProvider
import org.springframework.data.domain.PageRequest
import org.springframework.security.core.Authentication
import org.springframework.transaction.annotation.Transactional
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RestController
import org.springframework.web.util.UriUtils
import java.nio.charset.StandardCharsets

/**
 * Data source of the command palette (`static/js/command-palette.js`, `Ctrl`/`Cmd`+`K`).
 *
 * Searches four sets at once: web users, FiveM characters, plates, phone numbers; script modules
 * add more groups ([SearchSource], active modules only, only with the right).
 * The palette's **page jumps** are deliberately not here — the script reads them at runtime from
 * the rendered sidebar (`#sidebarNav`), so navigation has no second rights source that could drift
 * from `layout.html`.
 *
 * That does not work for **search**, so this endpoint checks each group against exactly the right the
 * target page requires (`UserController`, `FiveMDataController`, `FiveMVehicleController`): if it is
 * missing, the group is left out — a `403` would be wrong, since the caller may see the other groups.
 */
@RestController
@RequestMapping("/api/search")
class SearchController(
    private val userRepository: UserRepository,
    private val fiveMFactionQueryService: FiveMFactionQueryService,
    private val fiveMVehicleService: FiveMVehicleService,
    private val fiveMPhoneNumberService: FiveMPhoneNumberService,
    private val discordOAuth2Service: DiscordOAuth2Service,
    private val moduleService: ModuleService,
    private val sources: ObjectProvider<SearchSource>,
    private val messages: PanelMessages,
) {
    companion object {
        /** Below two characters a LIKE search hits half the tables — the script respects this too. */
        private const val MIN_QUERY_LENGTH = 2

        /** The palette shows only the head of each group; the list page has the rest. */
        private const val LIMIT_PER_GROUP = 6
    }

    @Transactional(readOnly = true)
    @GetMapping
    fun search(authentication: Authentication, @RequestParam(required = false) q: String?): SearchResponse {
        val term = q?.trim().orEmpty()
        if (term.length < MIN_QUERY_LENGTH) return SearchResponse(emptyList())

        val webUser = discordOAuth2Service.getWebUser(authentication)
        val permissions = webUser.permissions
        val groups = mutableListOf<SearchGroup>()

        if (permissions.canViewUser) {
            groups.addGroup(messages.get("search.group.users"), searchUsers(term))
        }
        if (permissions.canViewFiveMCharacterDetails) {
            groups.addGroup(messages.get("search.group.characters"), searchCharacters(term))
            groups.addGroup(messages.get("search.group.plates"), searchPlates(term))
            groups.addGroup(messages.get("search.group.phone-numbers"), searchPhoneNumbers(term))
        }
        sources.orderedStream().toList().filter { moduleService.isEnabled(it.module) && it.visible(webUser) }.forEach { source ->
            groups.addGroup(messages.get(source.labelKey), runCatching { source.search(term, LIMIT_PER_GROUP) }.getOrDefault(emptyList()))
        }
        return SearchResponse(groups)
    }

    /** [label] is already in the request's language. Empty groups are not sent, so the palette need not filter them. */
    private fun MutableList<SearchGroup>.addGroup(label: String, items: List<SearchItem>) {
        if (items.isNotEmpty()) add(SearchGroup(label, items))
    }

    private fun searchUsers(term: String): List<SearchItem> =
        userRepository.searchUsersByNameOrDiscord(term, PageRequest.of(0, LIMIT_PER_GROUP)).map { user ->
            SearchItem(
                kind = "user",
                label = user.username,
                hint = user.discordTag.ifBlank { user.discordIdLong.toString() },
                url = "/user/${user.discordIdLong}/view",
            )
        }

    /**
     * Reuses the faction management autocomplete query — it already searches
     * `firstname + lastname` **and** the identifier, exactly what is needed here.
     */
    private fun searchCharacters(term: String): List<SearchItem> =
        fiveMFactionQueryService.searchCharactersForLink(term).take(LIMIT_PER_GROUP).mapNotNull { member ->
            SearchItem(
                kind = "character",
                label = member.fullName,
                hint = member.jobLabel,
                url = CharacterLinks.view(member.identifier) ?: return@mapNotNull null,
            )
        }

    private fun searchPlates(term: String): List<SearchItem> {
        val vehicles = fiveMVehicleService.searchPlatesQuick(term, LIMIT_PER_GROUP)
        return vehicles.map { vehicle ->
            SearchItem(
                kind = "plate",
                label = vehicle.plate,
                hint = vehicle.ownerName ?: vehicle.fleetJob ?: vehicle.spawnname,
                // Plates may contain spaces — unencoded, the path breaks.
                url = "/fivem/vehicle/${UriUtils.encodePathSegment(vehicle.plate, StandardCharsets.UTF_8)}/view",
            )
        }
    }

    /** A phone number has no page of its own — the hit leads to its owner. */
    private fun searchPhoneNumbers(term: String): List<SearchItem> =
        fiveMPhoneNumberService.searchByNumber(term, LIMIT_PER_GROUP).mapNotNull { hit ->
            SearchItem(
                kind = "phone",
                label = hit.phoneNumber,
                hint = hit.fullName,
                url = CharacterLinks.view(hit.identifier) ?: return@mapNotNull null,
            )
        }

    data class SearchResponse(val groups: List<SearchGroup>)

    data class SearchGroup(val label: String, val items: List<SearchItem>)

    /** @param kind type marker for icon/styling in the palette (`user`, `character`, `plate`, `phone`). */
    data class SearchItem(
        val kind: String,
        val label: String,
        val hint: String?,
        val url: String,
    )
}
