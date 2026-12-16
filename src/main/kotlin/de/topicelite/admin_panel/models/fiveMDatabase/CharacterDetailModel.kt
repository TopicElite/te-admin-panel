package de.topicelite.admin_panel.models.fiveMDatabase

import de.topicelite.admin_panel.gameschema.CharacterId
import de.topicelite.admin_panel.gameschema.CharacterLinks
import java.time.LocalDate
import java.time.LocalDateTime

data class CharacterDetailModel(
    val identifier: String,
    /** Lizenz-Hash des Spielers; `null`, wenn die Game-DB keinen nennt (dann keine Nutzerakte). */
    val licenseHash: String?,
    /** Slot des ESX-Schlüssels `char<n>:…`, sonst `null`. */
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
    /** Am Boden laut `ina_bl_ambulance` (offener Eintrag in `ems_deaths`), siehe [EmsDeathStage]. */
    val isDead: Boolean,
    val account: Account,
    val inventory: List<InventoryItem> = emptyList(),
    val vehicles: List<OwnedVehicle> = emptyList(),
    val isOnline: Boolean = false,
    /** Stufe am Boden, `null` = steht. */
    val deathStage: String? = null,
) {
    val deathLabel: String? get() = EmsDeathStage.label(deathStage)
    /** Message key of the stage (`fivem.death.*`), `null` while standing. */
    val deathLabelKey: String? get() = EmsDeathStage.labelKey(deathStage)
    /** `/fivem/character/<kennung>`, die Seiten hängen `/view`, `/phone`, `/jobs/add` … an. */
    val path: String get() = CharacterLinks.path(CharacterId(identifier))
}
