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
 * Datenquelle der Kommando-Palette (`static/js/command-palette.js`, `Ctrl`/`Cmd`+`K`).
 *
 * Sucht über vier Bestände auf einmal: WebUser, FiveM-Charaktere, Kennzeichen, Telefonnummern; Skript-Module
 * hängen weitere Gruppen an ([SearchSource], nur aktive Module, nur mit Recht).
 * Die **Seitensprünge** der Palette stehen bewusst nicht hier — die liest das Skript zur Laufzeit
 * aus der gerenderten Sidebar (`#sidebarNav`). So gibt es für die Navigation keine zweite
 * Rechtequelle, die mit `layout.html` auseinanderlaufen könnte.
 *
 * Für die **Suche** geht das nicht, also prüft dieser Endpunkt jede Gruppe einzeln gegen genau das
 * Recht, das auch die Zielseite verlangt (`UserController`, `FiveMDataController`, `FiveMVehicleController`): fehlt es,
 * fehlt die Gruppe in der Antwort — ein `403` wäre falsch, denn die übrigen Gruppen darf der
 * Aufrufer ja sehen.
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
        /** Unter zwei Zeichen trifft eine LIKE-Suche halbe Tabellen — das Skript hält sich daran ebenfalls. */
        private const val MIN_QUERY_LENGTH = 2

        /** Die Palette zeigt je Gruppe nur den Kopf der Liste; wer mehr will, geht auf die Listenseite. */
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

    /** [label] ist schon in der Sprache der Anfrage. Leere Gruppen gar nicht erst ausliefern — die Palette müsste sie sonst selbst wegfiltern. */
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
     * Nutzt die Autocomplete-Abfrage der Fraktionsverwaltung — sie sucht bereits über
     * `firstname + lastname` **und** den Identifier, also genau das, was hier gebraucht wird.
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
                // Kennzeichen dürfen Leerzeichen enthalten — ungekodiert bricht der Pfad.
                url = "/fivem/vehicle/${UriUtils.encodePathSegment(vehicle.plate, StandardCharsets.UTF_8)}/view",
            )
        }
    }

    /** Eine Telefonnummer hat keine eigene Seite — der Treffer führt auf ihren Besitzer. */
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

    /** @param kind Typmarke für Icon/Styling in der Palette (`user`, `character`, `plate`, `phone`). */
    data class SearchItem(
        val kind: String,
        val label: String,
        val hint: String?,
        val url: String,
    )
}
