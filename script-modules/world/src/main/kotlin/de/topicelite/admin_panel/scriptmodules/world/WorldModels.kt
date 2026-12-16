package de.topicelite.admin_panel.scriptmodules.world

import de.topicelite.admin_panel.i18n.UiMessage
import de.topicelite.admin_panel.models.fiveMDatabase.JobVec3

/** Welt aus `te_world` (Tabellen `te_world_blips`, `te_world_npcs`, `te_world_elevators`) — `docs/jobs-world.md`. */

data class WorldBlip(
    val id: Long,
    val title: String,
    val sprite: Int,
    val colour: Int,
    val scale: Double,
    val coords: JobVec3,
    val shortRange: Boolean,
    val enabled: Boolean,
    val updatedBy: String?,
)

data class WorldNpc(
    val id: Long,
    val label: String,
    val model: String,
    val coords: JobVec3,
    val heading: Double,
    val scenario: String,
    val enabled: Boolean,
    val updatedBy: String?,
)

/**
 * Eine Etage. [jobs] = Jobsperre (Jobname → Mindest-Rang), leer = jeder darf.
 * [arrivalOnly] = nur Ankunftsort, dort kann man nicht einsteigen.
 */
data class WorldFloor(
    val label: String,
    val coords: JobVec3,
    val heading: Double,
    val description: String = "",
    val jobs: Map<String, Int> = emptyMap(),
    val arrivalOnly: Boolean = false,
) {
    /** Jobsperre als Text fürs Formular: `ambulance:0, police:2`. */
    val jobsText: String get() = jobs.entries.sortedBy { it.key }.joinToString(", ") { "${it.key}:${it.value}" }
}

/** [direct] = Durchgang: genau zwei Punkte, die Option springt ohne Menü zum anderen. */
data class WorldElevator(
    val id: Long,
    val name: String,
    val floors: List<WorldFloor>,
    val direct: Boolean,
    val enabled: Boolean,
    val updatedBy: String?,
) {
    /** Für den Bearbeiten-Dialog (data-floors): `[{label,x,y,z,heading,description,jobs,arrivalOnly}]`, jobs als Text. */
    val floorsJson: String get() = com.fasterxml.jackson.module.kotlin.jacksonObjectMapper().writeValueAsString(
        floors.map {
            mapOf("label" to it.label, "x" to it.coords.x, "y" to it.coords.y, "z" to it.coords.z, "heading" to it.heading,
                "description" to it.description, "jobs" to it.jobsText, "arrivalOnly" to it.arrivalOnly)
        }
    )
}

/**
 * Bevölkerung aus `te_world_population` (eine Zeile). Prozent von GTA im Story-Modus (100 = normal),
 * 0–150. [onesyncPopulation] meldet `te_world` beim Start: `false` = Convar aus, nichts spawnt.
 */
data class WorldPopulation(
    val peds: Int,
    val traffic: Int,
    val parked: Int,
    val scenario: Int,
    val boats: Boolean,
    val garbage: Boolean,
    val randomCops: Boolean,
    val dispatchPolice: Boolean,
    val dispatchAmbulance: Boolean,
    val dispatchFire: Boolean,
    val onesyncPopulation: String?,
    val updatedBy: String?,
) {
    val populationOff: Boolean get() = onesyncPopulation == "false"

    /** One line for the log ([WorldActionLog]): the four values and the switches that are on. */
    fun summary(): UiMessage {
        val on = listOfNotNull(
            UiMessage("world.population.summary.boats").takeIf { boats },
            UiMessage("world.population.summary.garbage").takeIf { garbage },
            UiMessage("world.population.summary.random-cops").takeIf { randomCops },
            UiMessage("world.population.summary.dispatch-police").takeIf { dispatchPolice },
            UiMessage("world.population.summary.dispatch-ambulance").takeIf { dispatchAmbulance },
            UiMessage("world.population.summary.dispatch-fire").takeIf { dispatchFire },
        )
        return UiMessage(
            "world.population.summary", peds, traffic, parked, scenario,
            if (on.isEmpty()) "" else UiMessage("world.population.summary.on", ArrayList(on)),
        )
    }

    companion object {
        const val MAX_PERCENT = 150
    }
}
