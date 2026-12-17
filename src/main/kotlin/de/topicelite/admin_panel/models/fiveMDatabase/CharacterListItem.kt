package de.topicelite.admin_panel.models.fiveMDatabase

import de.topicelite.admin_panel.gameschema.CharacterId
import de.topicelite.admin_panel.gameschema.CharacterLinks
import java.time.LocalDateTime

data class CharacterListItem(
    val identifier: String,
    /** Slot of the ESX key `char<n>:…`, otherwise `null` (QBCore `citizenid`). */
    val charNum: Int?,
    val firstName: String,
    val lastName: String,
    val job: String,
    val jobLabel: String,
    val gang: String?,
    val lastSeen: LocalDateTime?,
    /** Downed according to the ambulance script (open row in `ems_deaths`), see [EmsDeathStage]. */
    val isDead: Boolean,
    /** Downed stage, `null` = standing. */
    val deathStage: String? = null,
) {
    val deathLabel: String? get() = EmsDeathStage.label(deathStage)
    /** Message key of the stage (`fivem.death.*`), `null` while standing. */
    val deathLabelKey: String? get() = EmsDeathStage.labelKey(deathStage)
    /** `/fivem/character/<id>`; pages append `/view` etc. */
    val path: String get() = CharacterLinks.path(CharacterId(identifier))
}
