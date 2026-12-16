package de.topicelite.admin_panel.models.fiveMDatabase

data class InventoryItem(
    val slot: Int,
    val name: String,
    val label: String,
    val count: Int,
)

data class OwnedVehicle(
    val plate: String,
    val spawnname: String?,
    val type: String,
    val stored: Boolean,
    val coOwner: String?,
    val coOwnerName: String?,
    val isImpounded: Boolean,
    val gang: String?,
    val job: String?,
    val trunk: List<InventoryItem>,
    val glovebox: List<InventoryItem>,
    /** Stored model hash without a known name (ESX without a vehicle list); the page shows „Hash …“. */
    val modelHash: Long? = null,
)

data class CharacterMetadata(
    val health: Int,
    val armor: Int,
    val lastPlaytime: Int,
    val onDuty: Boolean,
)

data class FiveMCharacterDetail(
    val character: User,
    val inventory: List<InventoryItem>,
    val vehicles: List<OwnedVehicle>,
    /** Am Boden laut `ina_bl_ambulance` (offener Eintrag in `ems_deaths`), siehe [EmsDeathStage]. */
    val isDead: Boolean,
    val metadata: CharacterMetadata,
    val charNumber: Int,
    /** Eingereist laut Schema-Zuordnung (`immigration`), `null` = unbekannt (nicht zugeordnet, keine Zeile, unbekannter Wert). */
    val immigration: Boolean? = null,
    /** Stufe am Boden, `null` = steht. */
    val deathStage: String? = null,
) {
    val charNum get() = charNumber
    /** Akte des Charakters (`CharacterLinks`). */
    val characterPath: String? get() = de.topicelite.admin_panel.gameschema.CharacterLinks.view(character.identifier)
    val deathLabel: String? get() = EmsDeathStage.label(deathStage)
    /** Message key of [deathLabel] for pages in the user's language. */
    val deathLabelKey: String? get() = EmsDeathStage.labelKey(deathStage)

    // Property delegation für Template-Kompatibilität mit bestehenden user/view.html Referenzen
    val identifier get() = character.identifier
    val firstName get() = character.firstName
    val lastName get() = character.lastName
    val dateOfBirth get() = character.dateOfBirth
    val phoneNumber get() = character.phoneNumber
    val job get() = character.job
    val jobLabel get() = character.jobLabel ?: character.job
    val jobGrade get() = character.jobGrade
    val gang get() = character.gang
    val gangRank get() = character.gangRank
    val lastLogin get() = character.lastLogin
    val account get() = character.account
}