package de.topicelite.admin_panel.driver.controllers.api

import de.topicelite.admin_panel.discord.enums.DiscordUserRoles
import de.topicelite.admin_panel.entities.User
import de.topicelite.admin_panel.repositories.FiveMUserRepository
import de.topicelite.admin_panel.repositories.UserRepository
import de.topicelite.admin_panel.services.fivem.FiveMUserService
import de.topicelite.admin_panel.services.login.DiscordOAuth2Service
import org.springframework.data.domain.PageRequest
import org.springframework.data.domain.Pageable
import org.springframework.data.domain.Sort
import org.springframework.http.ResponseEntity
import org.springframework.security.core.Authentication
import org.springframework.transaction.annotation.Transactional
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RestController
import java.time.LocalDateTime

/** The user list (`/user`): filtered, sorted and paged in the database. */
@RestController
@RequestMapping("/api/users")
class UserApiController(
    private val userRepository: UserRepository,
    private val fiveMUserRepository: FiveMUserRepository,
    private val fiveMUserService: FiveMUserService,
    private val discordOAuth2Service: DiscordOAuth2Service
) {
    companion object {
        private const val PAGE_SIZE = 50

        /** ID list for a filter that is not in use: the query lets every user through. */
        private const val NO_FILTER = -1L

        /** ID list for a filter without any hit: no user has this ID. */
        private const val NO_MATCH = 0L

        private val IDENTIFIER_PREFIXES = listOf("license2:", "license:", "steam:", "fivem:", "live:", "xbl:", "discord:")
        private val NUMERIC_PREFIX = Regex("^\\d+:")

        /** Allowed sort columns → JPQL path; anything else sorts by name. */
        internal fun sortColumn(sortBy: String): String = when (sortBy.trim().lowercase()) {
            "discordtag" -> "discordTag"
            "discordid" -> "discordIdLong"
            "firstjoin" -> "fiveMUser.firstJoin"
            "lastjoin" -> "fiveMUser.lastJoin"
            "playtime" -> "fiveMUser.playTime"
            "status" -> "fiveMUser.activeIdNumeric"
            else -> "username"
        }

        /** `license:abc` → `abc`, `3:abc` (hardware ID) → `abc`; the identifiers are stored without type. */
        internal fun stripIdentifierPrefix(search: String): String {
            IDENTIFIER_PREFIXES.firstOrNull { search.lowercase().startsWith(it) }?.let { return search.substring(it.length) }
            return search.replace(NUMERIC_PREFIX, "")
        }
    }

    @Transactional
    @GetMapping
    fun getUsers(
        authentication: Authentication,
        @RequestParam(defaultValue = "0") page: Int,
        @RequestParam(required = false) search: String?,
        @RequestParam(required = false) role: String?,
        @RequestParam(required = false) online: Boolean?,
        @RequestParam(required = false) observation: Boolean?,
        @RequestParam(required = false) observationAnalyse: Boolean?,
        @RequestParam(defaultValue = "username") sortBy: String,
        @RequestParam(defaultValue = "asc") sortDir: String,
        @RequestParam(required = false) licenses: String?
    ): ResponseEntity<PagedUserResponse> {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!webUser.permissions.canViewUser) {
            return ResponseEntity.status(403).build()
        }
        val canViewObservationAnalyse = webUser.permissions.canChangeObservationAnalyse
        val searchTerm = search?.trim()?.takeIf { it.isNotEmpty() }

        // Two queries: first the paged IDs, then the users with their roles.
        val idsPage = userRepository.findUserIdsPageable(
            searchTerm,
            identifierMatches(searchTerm),
            licenseMatches(licenses),
            roleOf(role),
            online,
            observation,
            if (canViewObservationAnalyse) observationAnalyse else null,
            pageOf(page, sortBy, sortDir)
        )
        val users = if (idsPage.content.isEmpty()) emptyList() else usersInOrder(idsPage.content)
        return ResponseEntity.ok(PagedUserResponse(
            content = users.map { userDto(it, canViewObservationAnalyse) },
            totalPages = idsPage.totalPages,
            totalElements = idsPage.totalElements,
            currentPage = idsPage.number,
            canViewObservationAnalyse = canViewObservationAnalyse
        ))
    }

    /** Users without a FiveM user always come last. */
    private fun pageOf(page: Int, sortBy: String, sortDir: String): Pageable {
        val direction = if (sortDir.trim().lowercase() == "desc") Sort.Direction.DESC else Sort.Direction.ASC
        return PageRequest.of(page, PAGE_SIZE, Sort.by(Sort.Order(direction, sortColumn(sortBy), Sort.NullHandling.NULLS_LAST)))
    }

    private fun roleOf(role: String?): DiscordUserRoles? =
        role?.takeIf { it.isNotEmpty() }?.let { runCatching { DiscordUserRoles.valueOf(it) }.getOrNull() }

    /** License filter of the FiveM search, an AND filter of its own beside the text search. */
    private fun licenseMatches(licenses: String?): List<Long> {
        val licenseList = licenses?.split(",")?.map { it.trim() }?.filter { it.isNotEmpty() }
        if (licenseList.isNullOrEmpty()) return listOf(NO_FILTER)
        return fiveMUserRepository.findUserIdsByLicenseIds(licenseList).ifEmpty { listOf(NO_MATCH) }
    }

    /** Users whose FiveM identifiers match the search text; no hit leaves the text search alone. */
    private fun identifierMatches(searchTerm: String?): List<Long> {
        if (searchTerm.isNullOrEmpty()) return listOf(NO_FILTER)
        return fiveMUserRepository.searchUserIdsByIdentifier(searchTerm, stripIdentifierPrefix(searchTerm)).ifEmpty { listOf(NO_FILTER) }
    }

    /** FiveM users are loaded separately: LEFT JOIN FETCH does not work on the inverse side of a OneToOne. */
    private fun usersInOrder(ids: List<Long>): List<User> {
        val users = userRepository.findByIdsWithRoles(ids)
        val fiveMUserByUserId = fiveMUserRepository.findByUserIdIn(ids).associateBy { it.user.id }
        users.forEach { user -> user.fiveMUser = fiveMUserByUserId[user.id] }
        val position = ids.withIndex().associate { it.value to it.index }
        return users.sortedBy { position[it.id] }
    }

    private fun userDto(user: User, canViewObservationAnalyse: Boolean) = UserDto(
        discordId = user.discordIdLong.toString(),
        username = user.username,
        discordTag = user.discordTag,
        roles = user.userRoles.sortedBy { it.ordinal }.map { RoleDto(it.displayName, it.color) },
        online = user.fiveMUser?.activeId != null,
        activeId = user.fiveMUser?.activeId,
        activeName = user.fiveMUser?.activeName,
        observation = user.observation,
        observationAnalyse = if (canViewObservationAnalyse) user.observationAnalyse else null,
        firstJoin = user.fiveMUser?.firstJoin,
        lastJoin = user.fiveMUser?.lastJoin,
        playTimeMinutes = user.fiveMUser?.playTime,
        bot = user.bot,
    )

    @Transactional
    @GetMapping("/fivem-search")
    fun fivemSearch(
        authentication: Authentication,
        @RequestParam(required = false) firstName: String?,
        @RequestParam(required = false) lastName: String?,
        @RequestParam(required = false) job: String?,
        @RequestParam(required = false) gang: String?
    ): ResponseEntity<FiveMSearchResponse> {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!webUser.permissions.canViewUser) return ResponseEntity.status(403).build()

        if (listOf(firstName, lastName, job, gang).all { it.isNullOrBlank() }) {
            return ResponseEntity.badRequest().build()
        }

        val results = fiveMUserService.searchCharactersByFilter(firstName, lastName, job, gang)
        val licenses = results.map { it.licenseId }.distinct()
        val characters = results.map {
            CharacterDto(
                name = "${it.firstName} ${it.lastName}".trim(),
                job = it.job,
                gang = it.gang
            )
        }

        return ResponseEntity.ok(FiveMSearchResponse(licenses = licenses, characters = characters))
    }

    data class PagedUserResponse(
        val content: List<UserDto>,
        val totalPages: Int,
        val totalElements: Long,
        val currentPage: Int,
        val canViewObservationAnalyse: Boolean = false
    )

    data class RoleDto(
        val name: String,
        val color: String
    )

    data class UserDto(
        val discordId: String,
        val username: String,
        val discordTag: String,
        val roles: List<RoleDto>,
        val online: Boolean = false,
        val activeId: String? = null,
        val activeName: String? = null,
        val observation: Boolean = false,
        val observationAnalyse: Boolean? = null,
        val firstJoin: LocalDateTime? = null,
        val lastJoin: LocalDateTime? = null,
        val playTimeMinutes: Long? = null,
        val bot: Boolean = false,
    )

    data class FiveMSearchResponse(
        val licenses: List<String>,
        val characters: List<CharacterDto>
    )

    data class CharacterDto(
        val name: String,
        val job: String,
        val gang: String?
    )
}
