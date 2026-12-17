package de.topicelite.admin_panel.models.fiveMDatabase

import de.topicelite.admin_panel.gameschema.CharacterId
import de.topicelite.admin_panel.gameschema.CharacterLinks
import java.time.LocalDate
import java.time.LocalDateTime

data class CharacterDetailModel(
    val identifier: String,
    /** The player's license hash; `null` if the game DB has none (then no user file). */
    val licenseHash: String?,
    /** Slot of the ESX key `char<n>:…`, otherwise `null`. */
    val charNum: Int?,
    val firstName: String,
    val lastName: String,
    val dateOfBirth: LocalDate,
    val phoneNumber: String?,
    val job: String,
    val jobLabel: String? = null,
    val jobGrade: Int,
    val jobGradeLabel: String? = null,
    val gang: String?,
    val gangRank: String?,
    val lastSeen: LocalDateTime?,
    /** Downed according to the ambulance script (open row in `ems_deaths`), see [EmsDeathStage]. */
    val isDead: Boolean,
    val account: Account,
    val inventory: List<InventoryItem> = emptyList(),
    val vehicles: List<OwnedVehicle> = emptyList(),
    val isOnline: Boolean = false,
    /** Downed stage, `null` = standing. */
    val deathStage: String? = null,
) {
    val deathLabel: String? get() = EmsDeathStage.label(deathStage)
    /** Message key of the stage (`fivem.death.*`), `null` while standing. */
    val deathLabelKey: String? get() = EmsDeathStage.labelKey(deathStage)
    /** `/fivem/character/<id>`; pages append `/view`, `/phone`, `/jobs/add` … */
    val path: String get() = CharacterLinks.path(CharacterId(identifier))
}
