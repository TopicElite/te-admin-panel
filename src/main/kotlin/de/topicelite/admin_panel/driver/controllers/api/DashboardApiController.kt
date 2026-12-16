package de.topicelite.admin_panel.driver.controllers.api

import de.topicelite.admin_panel.entities.FiveMUser
import de.topicelite.admin_panel.entities.WebUserPermissions
import de.topicelite.admin_panel.services.dashboard.DashboardSseService
import de.topicelite.admin_panel.services.database.DeployRequestService
import de.topicelite.admin_panel.services.database.ImmigrationService
import de.topicelite.admin_panel.services.database.StaffDutyService
import de.topicelite.admin_panel.services.database.UserService
import de.topicelite.admin_panel.services.fivem.FiveMUserService
import de.topicelite.admin_panel.services.login.DiscordOAuth2Service
import org.springframework.http.HttpStatus
import org.springframework.http.MediaType
import org.springframework.http.ResponseEntity
import org.springframework.security.core.Authentication
import org.springframework.transaction.annotation.Transactional
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RestController
import org.springframework.web.server.ResponseStatusException
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter

/** Numbers and lists for the dashboard cards; `dashboard.js` polls the counts. */
@RestController
@RequestMapping("/api/dashboard")
class DashboardApiController(
    private val fiveMUserService: FiveMUserService,
    private val discordOAuth2Service: DiscordOAuth2Service,
    private val userService: UserService,
    private val dashboardSseService: DashboardSseService,
    private val immigrationService: ImmigrationService,
    private val staffDutyService: StaffDutyService,
    private val deployRequestService: DeployRequestService,
) {
    companion object {
        private const val PAGE_SIZE = 50
    }

    /** Live online count. */
    @GetMapping("/sse/online", produces = [MediaType.TEXT_EVENT_STREAM_VALUE])
    fun subscribeOnlineCount(authentication: Authentication): SseEmitter {
        if (!allowed(authentication) { it.canViewUser }) throw ResponseStatusException(HttpStatus.FORBIDDEN)
        return dashboardSseService.subscribe()
    }

    @GetMapping("/counts/online")
    fun getOnlineCount(authentication: Authentication): ResponseEntity<CountResponse> =
        count(authentication, { it.canViewUser }) { fiveMUserService.countAllOnlineFiveMUsers() }

    /** Slow: counts over all identifiers. */
    @GetMapping("/counts/multipleids")
    fun getMultipleIdsCount(authentication: Authentication): ResponseEntity<CountResponse> =
        count(authentication, { it.canViewUser }) { fiveMUserService.countUsersWithMultipleIds() }

    /** Slow: counts over all identifiers. */
    @GetMapping("/counts/sharedids")
    fun getSharedIdsCount(authentication: Authentication): ResponseEntity<CountResponse> =
        count(authentication, { it.canViewUser }) { fiveMUserService.countUsersWithAnySharedIds() }

    @GetMapping("/counts/observation")
    fun getObservationCount(authentication: Authentication): ResponseEntity<CountResponse> =
        count(authentication, { it.canViewUser }) { userService.countByObservation(true) }

    @GetMapping("/counts/observationanalyse")
    fun getObservationAnalyseCount(authentication: Authentication): ResponseEntity<CountResponse> =
        count(authentication, { it.canChangeObservationAnalyse }) { userService.countByObservationAnalyse(true) }

    /** Immigration service, separate from the duty mode below. */
    @GetMapping("/counts/immigration")
    fun getImmigrationCounts(authentication: Authentication): ResponseEntity<ImmigrationCountResponse> {
        if (!allowed(authentication) { it.canWhitelist }) return ResponseEntity.status(403).build()
        val pendingCount = try { immigrationService.getPendingChars().size } catch (_: Exception) { 0 }
        val onDutyAdmins = try { immigrationService.getOnDutyAdmins() } catch (_: Exception) { emptyList() }
        return ResponseEntity.ok(ImmigrationCountResponse(
            immigration = pendingCount,
            duty = onDutyAdmins.size,
            dutyAdmins = onDutyAdmins.mapNotNull { it.user.username },
        ))
    }

    /** Duty mode of the IC menu (te_staff), separate from the immigration service. */
    @GetMapping("/counts/staffduty")
    fun getStaffDutyCounts(authentication: Authentication): ResponseEntity<StaffDutyCountResponse> {
        if (!allowed(authentication) { it.canViewUser }) return ResponseEntity.status(403).build()
        val onDuty = try { staffDutyService.getOnDutyStaff() } catch (_: Exception) { emptyList() }
        return ResponseEntity.ok(StaffDutyCountResponse(
            duty = onDuty.size,
            dutyStaff = onDuty.mapNotNull { it.user.username }.sorted(),
        ))
    }

    @GetMapping("/counts/deploy")
    fun getDeployCount(authentication: Authentication): ResponseEntity<DeployCountResponse> {
        if (!allowed(authentication) { it.canManageDeployRequests }) return ResponseEntity.status(403).build()
        return ResponseEntity.ok(DeployCountResponse(
            pending = deployRequestService.countPending(),
            deployed = deployRequestService.countDeployed(),
        ))
    }

    @Transactional
    @GetMapping("/multipleids")
    fun getMultipleIds(
        authentication: Authentication,
        @RequestParam(defaultValue = "0") page: Int,
        @RequestParam(required = false) filter: String?
    ): ResponseEntity<PagedFiveMUserResponse> {
        if (!allowed(authentication) { it.canViewUser }) return ResponseEntity.status(403).build()
        return ResponseEntity.ok(paged(fiveMUserService.findUsersWithMultipleIdsPaginated(page, PAGE_SIZE, filter), page))
    }

    @Transactional
    @GetMapping("/sharedids")
    fun getSharedIds(
        authentication: Authentication,
        @RequestParam(defaultValue = "0") page: Int
    ): ResponseEntity<PagedFiveMUserResponse> {
        if (!allowed(authentication) { it.canViewUser }) return ResponseEntity.status(403).build()
        return ResponseEntity.ok(paged(fiveMUserService.findUsersWithSharedIdsPaginated(page, PAGE_SIZE), page))
    }

    private fun allowed(authentication: Authentication, right: (WebUserPermissions) -> Boolean): Boolean =
        right(discordOAuth2Service.getWebUser(authentication).permissions)

    private fun count(
        authentication: Authentication,
        right: (WebUserPermissions) -> Boolean,
        count: () -> Long,
    ): ResponseEntity<CountResponse> {
        if (!allowed(authentication, right)) return ResponseEntity.status(403).build()
        return ResponseEntity.ok(CountResponse(count()))
    }

    private fun paged(result: Pair<List<FiveMUser>, Long>, page: Int): PagedFiveMUserResponse {
        val (users, totalElements) = result
        return PagedFiveMUserResponse(
            content = users.map(FiveMUserDto::of),
            totalPages = ((totalElements + PAGE_SIZE - 1) / PAGE_SIZE).toInt(),
            totalElements = totalElements,
            currentPage = page
        )
    }

    data class CountResponse(
        val count: Long
    )

    data class DeployCountResponse(val pending: Long, val deployed: Long)

    data class StaffDutyCountResponse(val duty: Int, val dutyStaff: List<String> = emptyList())

    data class ImmigrationCountResponse(
        val immigration: Int,
        val duty: Int,
        val dutyAdmins: List<String> = emptyList(),
    )

    data class PagedFiveMUserResponse(
        val content: List<FiveMUserDto>,
        val totalPages: Int,
        val totalElements: Long,
        val currentPage: Int
    )

    data class FiveMUserDto(
        val discordId: String,
        val username: String,
        val license1Count: Int,
        val license2Count: Int,
        val steamCount: Int,
        val liveCount: Int,
        val xblCount: Int,
        val fivemCount: Int
    ) {
        companion object {
            fun of(fiveMUser: FiveMUser) = FiveMUserDto(
                discordId = fiveMUser.user.discordIdLong.toString(),
                username = fiveMUser.user.username,
                license1Count = fiveMUser.licenses1Ids.size,
                license2Count = fiveMUser.licenses2Ids.size,
                steamCount = fiveMUser.steamIds.size,
                liveCount = fiveMUser.liveIds.size,
                xblCount = fiveMUser.xblIds.size,
                fivemCount = fiveMUser.fiveMIds.size
            )
        }
    }
}
