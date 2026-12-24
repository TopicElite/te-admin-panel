package de.topicelite.admin_panel.scriptmodules.garages

import de.topicelite.admin_panel.modules.ModuleService
import org.springframework.stereotype.Component
import org.springframework.web.context.annotation.RequestScope
import org.springframework.web.util.UriUtils
import java.nio.charset.StandardCharsets

/**
 * Data of the fleet and garage parts of the job page (page slots `job.tabs`, `job.stats`, `job.tab`, `job.end`,
 * `job.points`; fragments `fragments/fleet-job`). Request scope: the five slots of one page share one query.
 */
@Component("fleetJobView")
@RequestScope
class FleetJobView(
    private val fleet: FiveMFleetService,
    private val garages: GarageService,
    private val config: GarageConfig,
    private val modules: ModuleService,
) {
    private val cache = mutableMapOf<String, Job>()

    fun of(job: String): Job = cache.getOrPut(job) { load(job) }

    private fun load(name: String): Job {
        val vehicles = if (modules.isEnabled(GaragesModule.FLEET)) runCatching { fleet.listFleet(jobName = name) }.getOrNull() else null
        val garagesOn = modules.isEnabled(GaragesModule.GARAGES)
        val allJobGarages = if (garagesOn) garages.jobGarages() else emptyList()
        val garageJobs = allJobGarages.associate { it.garageKey to garages.jobsOf(it) }
        return Job(
            name = name,
            vehicles = vehicles,
            garageRows = allJobGarages.mapNotNull { g -> garages.jobGradesOf(g)[name]?.let { min -> g to min } },
            jobGarages = allJobGarages,
            addGarages = allJobGarages.filter { name in garageJobs[it.garageKey].orEmpty() },
            garageLabels = allJobGarages.associate { it.garageKey to it.label },
            garageJobs = garageJobs,
            fleetSupported = runCatching { fleet.fleetSupported() }.getOrDefault(false),
            nativeTypes = fleet.nativeTypes,
            maxPerAdd = config.fleetMaxPerAdd,
            back = "/fivem/jobs/" + UriUtils.encodePathSegment(name, StandardCharsets.UTF_8) + "?tab=fleet",
        )
    }

    class Job(
        val name: String,
        /** `null` = game database not reachable or fleet module off. */
        val vehicles: List<FiveMFleetService.FleetVehicle>?,
        val garageRows: List<Pair<GarageDefinition, Int>>,
        val jobGarages: List<GarageDefinition>,
        val addGarages: List<GarageDefinition>,
        val garageLabels: Map<String, String>,
        val garageJobs: Map<String, List<String>>,
        val fleetSupported: Boolean,
        val nativeTypes: List<String>,
        val maxPerAdd: Int,
        val back: String,
    ) {
        val fleetCount: Int? get() = vehicles?.size
        val dbReachable: Boolean get() = vehicles != null
    }
}
