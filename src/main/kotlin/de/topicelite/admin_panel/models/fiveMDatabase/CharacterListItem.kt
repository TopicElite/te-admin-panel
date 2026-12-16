package de.topicelite.admin_panel.models.fiveMDatabase

import de.topicelite.admin_panel.gameschema.CharacterId
import de.topicelite.admin_panel.gameschema.CharacterLinks
import java.time.LocalDateTime

data class CharacterListItem(
    val identifier: String,
    /** Slot des ESX-Schlüssels `char<n>:…`, sonst `null` (QBCore `citizenid`). */
    val charNum: Int?,
    val firstName: String,
    val lastName: String,
    val job: String,
    val jobLabel: String,
    val gang: String?,
    val lastSeen: LocalDateTime?,
    /** Am Boden laut `ina_bl_ambulance` (offener Eintrag in `ems_deaths`), siehe [EmsDeathStage]. */
    val isDead: Boolean,
    /** Stufe am Boden, `null` = steht. */
    val deathStage: String? = null,
) {
    val deathLabel: String? get() = EmsDeathStage.label(deathStage)
    /** Message key of the stage (`fivem.death.*`), `null` while standing. */
    val deathLabelKey: String? get() = EmsDeathStage.labelKey(deathStage)
    /** `/fivem/character/<kennung>`, die Seiten hängen `/view` usw. an. */
    val path: String get() = CharacterLinks.path(CharacterId(identifier))
}
