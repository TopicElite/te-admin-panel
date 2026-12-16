package de.topicelite.admin_panel.services.fivem

import com.fasterxml.jackson.databind.JsonNode
import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper
import de.topicelite.admin_panel.gameschema.CharacterId
import de.topicelite.admin_panel.gameschema.GameCharacterRepository
import de.topicelite.admin_panel.gameschema.GameImmigrationRepository
import de.topicelite.admin_panel.gameschema.GameItemRepository
import de.topicelite.admin_panel.gameschema.ImmigrationEntity
import de.topicelite.admin_panel.gameschema.GameJobRepository
import de.topicelite.admin_panel.gameschema.GameStashRepository
import de.topicelite.admin_panel.gameschema.GameVehicleRepository
import de.topicelite.admin_panel.gameschema.VehiclePart
import de.topicelite.admin_panel.models.fiveMDatabase.CharacterMetadata
import de.topicelite.admin_panel.models.fiveMDatabase.FiveMCharacterDetail
import de.topicelite.admin_panel.models.fiveMDatabase.FiveMJobGradeInfo
import de.topicelite.admin_panel.models.fiveMDatabase.FiveMJobInfo
import de.topicelite.admin_panel.models.fiveMDatabase.InventoryItem
import de.topicelite.admin_panel.models.fiveMDatabase.OwnedVehicle
import de.topicelite.admin_panel.models.fiveMDatabase.User
import de.topicelite.admin_panel.repositories.FiveMUserRepository
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Service

@Service
class FiveMCharacterService(
    private val fiveMUserRepository: FiveMUserRepository,
    private val characters: GameCharacterRepository,
    private val vehicles: GameVehicleRepository,
    private val stashes: GameStashRepository,
    private val jobs: GameJobRepository,
    private val immigrations: GameImmigrationRepository,
    private val items: GameItemRepository,
    private val deathStages: EmsDeathStages,
) {

    private val objectMapper = jacksonObjectMapper()
    private val logger = LoggerFactory.getLogger(this::class.java)

    /**
     * Lightweight overview: the death stage ([EmsDeathStages]: `ems_deaths`, else the status document of the mapping),
     * the immigration status (schema mapping, entity `immigration`; `null` when not mapped or no row), no inventory,
     * no vehicles.
     */
    fun getCharacterOverviews(users: List<User>): List<FiveMCharacterDetail> {
        if (users.isEmpty()) return emptyList()
        val ids = users.map { it.identifier }
        val statusMap = deathStages.of(ids)
        val immigrationMap = immigrations.ofCharacters(ids).orEmpty()
        return users.map { user ->
            val deathStage = statusMap[user.identifier]
            val immigration = immigrationMap[user.identifier]?.status
            FiveMCharacterDetail(
                character    = user,
                inventory    = emptyList(),
                vehicles     = emptyList(),
                isDead   = deathStage != null,
                deathStage = deathStage,
                metadata = CharacterMetadata(0, 0, 0, false),
                charNumber   = user.slot ?: 1,
                immigration     = immigration?.let { it == ImmigrationEntity.ADMITTED },
            )
        }
    }

    fun getCharacterDetails(users: List<User>): List<FiveMCharacterDetail> {
        val itemLabels = loadItemLabels()
        return users.mapNotNull { user ->
            try {
                buildCharacterDetail(user, itemLabels)
            } catch (e: Exception) {
                logger.warn("[FiveMCharacterService] Error loading char ${user.identifier}: ${e.message}")
                null
            }
        }
    }

    fun getSingleCharacterDetail(user: User): FiveMCharacterDetail {
        val itemLabels = loadItemLabels()
        return buildCharacterDetail(user, itemLabels)
    }

    /**
     * Inventar und Fahrzeuge eines Charakters über die Schema-Zuordnung. Ein leeres Inventar
     * (`character.inventory`) fällt auf das erste Lager des Charakters zurück (ox_inventory).
     */
    fun getInventoryAndVehicles(id: CharacterId): Pair<List<InventoryItem>, List<OwnedVehicle>> {
        val itemLabels = loadItemLabels()
        val invJson = characters.inventory(id)
        val inventory = parseInventoryJson(if (isEmptyInventory(invJson)) stashes.dataOfOwner(id.value) else invJson, itemLabels)
        return Pair(inventory, loadVehicles(id.value, itemLabels))
    }

    private fun isEmptyInventory(json: String?) = json.isNullOrBlank() || json == "[]" || json == "{}"

    /**
     * Item-Name → Anzeigename über die Schema-Zuordnung (Entität `item`, ESX: Tabelle `items`); leer, wo die Items
     * in Lua stehen (QBCore, Qbox, ox_inventory). Auch von [FiveMStashService] genutzt.
     */
    fun loadItemLabels(): Map<String, String> = items.labels().orEmpty()

    /**
     * Inventory, status and vehicles of one character, all through the schema mapping: the inventory from
     * `character.inventory` (empty → the character's first stash, ox_inventory), health and armour from
     * `character.metadata`. Fields the server does not map stay empty.
     */
    private fun buildCharacterDetail(user: User, itemLabels: Map<String, String>): FiveMCharacterDetail {
        val id = CharacterId(user.identifier)
        val invJson = characters.inventory(id)
        val inventory = parseInventoryJson(if (isEmptyInventory(invJson)) stashes.dataOfOwner(id.value) else invJson, itemLabels)
        val metadataJson = characters.metadata(listOf(id))?.get(id.value)
        val metadata = parseMetadata(metadataJson)
        val deathStage = deathStages.of(listOf(id.value))[id.value]

        val vehicles = loadVehicles(user.identifier, itemLabels)

        return FiveMCharacterDetail(
            character = user,
            inventory = inventory,
            vehicles = vehicles,
            isDead = deathStage != null,
            metadata = metadata,
            deathStage = deathStage,
            charNumber = user.slot ?: 1,
        )
    }

    /** Fahrzeuge des Charakters über die Schema-Zuordnung; `stored` 0/1/2 wie in `FiveMVehicleService`. */
    private fun loadVehicles(identifier: String, itemLabels: Map<String, String>): List<OwnedVehicle> {
        val owned = vehicles.ownedBy(identifier).orEmpty()
        // qb-inventory: trunk and glovebox are stash rows named after the plate, not columns of the vehicle row
        val vehicleStashes = stashes.ofVehicles(owned.map { it.plate }).orEmpty()
        return owned.map { v ->
            val parts = vehicleStashes[v.plate].orEmpty()
            OwnedVehicle(
                plate = v.plate,
                spawnname = v.model,
                type = v.type ?: "automobile",
                stored = v.stored == GameVehicleRepository.PARKED,
                coOwner = null,
                coOwnerName = null,
                isImpounded = v.stored == GameVehicleRepository.IMPOUNDED,
                gang = null,
                job = null,
                trunk = parseInventoryJson(v.trunk ?: parts[VehiclePart.TRUNK], itemLabels),
                glovebox = parseInventoryJson(v.glovebox ?: parts[VehiclePart.GLOVEBOX], itemLabels),
                modelHash = v.modelHash,
            )
        }
    }

    fun parseInventoryJson(json: String?, itemLabels: Map<String, String>): List<InventoryItem> {
        if (json.isNullOrBlank() || json == "null") return emptyList()
        return try {
            val node = objectMapper.readTree(json)
            when {
                node.isArray -> node.mapNotNull { item ->
                    val name = item.get("name")?.asText()?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
                    InventoryItem(
                        slot = item.get("slot")?.asInt() ?: 0,
                        name = name,
                        label = itemLabels[name] ?: name,
                        count = inventoryItemCount(item),
                    )
                }
                node.isObject -> {
                    val result = mutableListOf<InventoryItem>()
                    val keys = node.fieldNames()
                    while (keys.hasNext()) {
                        val slotStr = keys.next()
                        val item = node.get(slotStr) ?: continue
                        val name = item.get("name")?.asText()?.takeIf { it.isNotBlank() } ?: continue
                        result.add(InventoryItem(
                            slot = slotStr.toIntOrNull() ?: 0,
                            name = name,
                            label = itemLabels[name] ?: name,
                            count = inventoryItemCount(item),
                        ))
                    }
                    result
                }
                else -> emptyList()
            }
        } catch (e: Exception) {
            logger.debug("[FiveMCharacterService] Inventory JSON not parsable: ${e.message}")
            emptyList()
        }
    }

    private fun parseMetadata(json: String?): CharacterMetadata {
        if (json.isNullOrBlank()) return CharacterMetadata(0, 0, 0, false)
        return try {
            val node = objectMapper.readTree(json)
            CharacterMetadata(
                health = node.get("health")?.asInt() ?: 0,
                armor = node.get("armor")?.asInt() ?: 0,
                lastPlaytime = node.get("lastPlaytime")?.asInt() ?: 0,
                onDuty = node.get("onDuty")?.asBoolean() ?: false,
            )
        } catch (e: Exception) {
            logger.debug("[FiveMCharacterService] Metadata JSON not parsable: ${e.message}")
            CharacterMetadata(0, 0, 0, false)
        }
    }

    fun isCharOnline(id: CharacterId): Boolean =
        fiveMUserRepository.existsByActiveChar(id.value)

    /** Jobs aus der Schema-Zuordnung (ESX `jobs`); QBCore führt sie in Lua, dort leer. */
    fun getAllJobs(): List<FiveMJobInfo> = jobs.all().orEmpty().map { FiveMJobInfo(name = it.name, label = it.label) }

    fun getJobGrades(jobName: String): List<FiveMJobGradeInfo> =
        jobs.grades(jobName).orEmpty().map { FiveMJobGradeInfo(grade = it.grade, label = it.label) }

    /** DB-Rückfall von [CharacterJobService]: nur wo Job und Rang einfache Spalten sind (ESX), sonst ohne Wirkung. */
    fun setCharJob(id: CharacterId, jobName: String, grade: Int) {
        if (characters.updateJob(id, jobName, grade) == null) {
            logger.warn("[FiveMCharacterService] Job of {} not set directly: job/grade are not plain columns in this mapping", id)
        }
    }

    /**
     * @return Name des Items im Slot, wenn tatsächlich etwas geändert wurde — sonst `null`
     *   (für die Notiz in der Nutzerakte, die nur echte Änderungen festhält).
     */
    fun removeCharInventoryItem(id: CharacterId, slot: Int, removeCount: Int): String? {
        val invJson = characters.inventory(id)
        val useStash = isEmptyInventory(invJson)
        val json = if (useStash) stashes.dataOfOwner(id.value) else invJson
        val name = inventoryItemNameAtSlot(json, slot)
        val updated = modifyInventoryJson(json, slot, removeCount) ?: return null
        val rows = (if (useStash) stashes.updateDataOfOwner(id.value, updated) else characters.updateInventory(id, updated)) ?: 0
        return if (rows > 0) name ?: "?" else null
    }

    fun modifyInventoryJson(json: String?, slot: Int, removeCount: Int): String? {
        if (json.isNullOrBlank() || json == "null") return null
        return try {
            val node = objectMapper.readTree(json)
            when {
                node.isArray -> {
                    val arr = objectMapper.createArrayNode()
                    node.forEach { item ->
                        val itemSlot = item.get("slot")?.asInt() ?: 0
                        if (itemSlot != slot) {
                            arr.add(item)
                        } else {
                            val newCount = (item.get("count")?.asInt() ?: 1) - removeCount
                            if (newCount > 0) {
                                val updated = (item as com.fasterxml.jackson.databind.node.ObjectNode).deepCopy()
                                updated.put("count", newCount)
                                arr.add(updated)
                            }
                        }
                    }
                    objectMapper.writeValueAsString(arr)
                }
                node.isObject -> {
                    val obj = objectMapper.createObjectNode()
                    node.properties().forEach { (key, item) ->
                        val itemSlot = key.toIntOrNull() ?: item.get("slot")?.asInt() ?: 0
                        if (itemSlot != slot) {
                            obj.set<com.fasterxml.jackson.databind.JsonNode>(key, item)
                        } else {
                            val newCount = (item.get("count")?.asInt() ?: 1) - removeCount
                            if (newCount > 0) {
                                val updated = (item as com.fasterxml.jackson.databind.node.ObjectNode).deepCopy()
                                updated.put("count", newCount)
                                obj.set<com.fasterxml.jackson.databind.JsonNode>(key, updated)
                            }
                        }
                    }
                    objectMapper.writeValueAsString(obj)
                }
                else -> null
            }
        } catch (e: Exception) {
            logger.warn("[FiveMCharacterService] Inventory JSON error while editing: ${e.message}")
            null
        }
    }

}

/**
 * Name des Items in [slot] eines Inventar-JSON (Array oder Objekt mit Slot-Schlüsseln, wie
 * `modifyInventoryJson`). `null`, wenn der Slot leer oder das JSON unlesbar ist.
 */
internal fun inventoryItemNameAtSlot(json: String?, slot: Int): String? {
    if (json.isNullOrBlank() || json == "null") return null
    return runCatching {
        val node = com.fasterxml.jackson.databind.ObjectMapper().readTree(json)
        val items = when {
            node.isArray -> node.toList().map { (it.get("slot")?.asInt() ?: 0) to it }
            node.isObject -> node.properties().map { (k, v) -> (k.toIntOrNull() ?: v.get("slot")?.asInt() ?: 0) to v }
            else -> emptyList()
        }
        items.firstOrNull { it.first == slot }?.second?.get("name")?.asText()
    }.getOrNull()
}

/**
 * Amount of one inventory entry: ESX and ox_inventory store `count`, qb-inventory (and qs-inventory) `amount`;
 * neither means one.
 */
internal fun inventoryItemCount(item: JsonNode): Int =
    (item.get("count") ?: item.get("amount"))?.takeIf { it.isNumber }?.asInt() ?: 1

/**
 * Death stage out of a status document (`character.metadata`): QBCore/Qbox set `isdead` when a character died and
 * `inlaststand` while it lies on the ground. `null` for a standing character, another document (ESX) or unreadable
 * text.
 */
internal fun metadataDeathStage(json: String?): String? {
    if (json.isNullOrBlank()) return null
    val node = runCatching { com.fasterxml.jackson.databind.ObjectMapper().readTree(json) }.getOrNull() ?: return null
    if (!node.isObject) return null
    return when {
        node.get("isdead")?.asBoolean() == true -> "dead"
        node.get("inlaststand")?.asBoolean() == true -> "downed"
        else -> null
    }
}
