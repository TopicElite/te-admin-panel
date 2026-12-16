package de.topicelite.admin_panel.services.fivem

import de.topicelite.admin_panel.gameschema.CharacterIds
import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper
import de.topicelite.admin_panel.gameschema.GameVehicle
import de.topicelite.admin_panel.gameschema.GameStashRepository
import de.topicelite.admin_panel.gameschema.GameVehicleRepository
import de.topicelite.admin_panel.gameschema.VehiclePart
import de.topicelite.admin_panel.gameschema.VehicleEntity
import de.topicelite.admin_panel.i18n.UiMessage
import de.topicelite.admin_panel.models.fiveMDatabase.InventoryItem
import de.topicelite.admin_panel.models.fiveMDatabase.VehicleDetailModel
import de.topicelite.admin_panel.models.fiveMDatabase.VehicleListItem
import de.topicelite.admin_panel.utils.Paging
import de.topicelite.admin_panel.utils.LogRedaction
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Service
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

@Service
class FiveMVehicleService(
    private val vehicles: GameVehicleRepository,
    private val fiveMMySQLService: FiveMMySQLService,
    private val fiveMApiService: FiveMApiService,
    private val garageDirectory: GarageDirectory,
    private val characterIds: CharacterIds,
    private val stashes: GameStashRepository,
) {
    private val objectMapper = jacksonObjectMapper()
    private val logger = LoggerFactory.getLogger(this::class.java)

    fun searchVehiclesPaged(
        page: Int, size: Int,
        plate: String?, ownerName: String?
    ): Pair<List<VehicleListItem>, Long> {
        val total = vehicles.count(plate, ownerName) ?: 0L
        return Pair(listItems(vehicles.search(plate, ownerName, size, Paging.offset(page, size))), total)
    }

    /**
     * Nur die Trefferliste, ohne Gesamtzahl — fuer die Kommandopalette.
     *
     * [searchVehiclesPaged] rechnet immer zuerst ein `COUNT(*)` ueber die Fahrzeugtabelle. Das
     * Suchmuster `LIKE '%…%'` beginnt mit einem Platzhalter und kann deshalb keinen Index nutzen:
     * es ist ein voller Tabellenscan. In der Palette faellt der je Tastendruck an, und die Zahl
     * wird anschliessend weggeworfen. Hier entfaellt er — es bleibt eine Abfrage statt zweier.
     */
    fun searchPlatesQuick(plate: String, limit: Int): List<VehicleListItem> {
        if (plate.isBlank()) return emptyList()
        return listItems(vehicles.search(plate, null, limit))
    }

    /**
     * `stored` ist seit dem Umbau auf te_garage die Wahrheit (0 = ausgeparkt, 1 = eingeparkt, 2 = beschlagnahmt).
     * Die jg-Spalten in_garage/impound werden bewusst NICHT gelesen — sie laufen auseinander, sobald te_garage
     * schreibt. Labels EINMAL laden statt je Zeile nachzuschlagen: 211 Garagen passen in eine Map.
     */
    private fun listItems(rows: List<GameVehicle>?): List<VehicleListItem> {
        if (rows.isNullOrEmpty()) return emptyList()
        val labels = garageLabels()
        return rows.map { v ->
            val key = v.garage?.takeIf { it.isNotBlank() }
            VehicleListItem(
                plate = v.plate,
                spawnname = v.model,
                ownerIdentifier = v.owner,
                ownerName = v.ownerName(),
                garageKey = key,
                garageLabel = key?.let { labels[it] },
                vehicleType = v.type ?: "car",
                stored = v.stored == GameVehicleRepository.PARKED,
                isImpounded = v.stored == GameVehicleRepository.IMPOUNDED,
                modelHash = v.modelHash,
            )
        }
    }

    fun getVehicleDetail(plate: String): VehicleDetailModel? {
        val v = withVehicleStashes(vehicles.find(plate) ?: return null)
        val labels = garageLabels()
        val ownerIdentifier = v.owner
        val key = v.garage?.takeIf { it.isNotBlank() }
        return VehicleDetailModel(
            plate = plate,
            spawnname = v.model,
            ownerIdentifier = ownerIdentifier,
            ownerName = v.ownerName(),
            // QBCore/Qbox: the citizenid holds no license, playerLicenseHash reads players.license
            ownerLicenseHash = characterIds.playerLicenseHash(ownerIdentifier),
            garageKey = key,
            garageLabel = key?.let { labels[it] },
            vehicleType = v.type ?: "car",
            stored = v.stored == GameVehicleRepository.PARKED,
            isImpounded = v.stored == GameVehicleRepository.IMPOUNDED,
            impoundReason = v.impoundReason,
            // Read as text (wall clock of the game DB), then converted to UTC (docs/configuration.md#time-zone)
            impoundReleaseAt = v.impoundReleaseAt?.let { runCatching { LocalDateTime.parse(it.take(19), DATETIME) }.getOrNull() }
                ?.let(fiveMMySQLService::utc),
            impoundPermanent = v.impoundPermanent == 1,
            impoundFee = v.impoundFee?.toInt(),
            bodyHealth = v.body,
            engineHealth = v.engine,
            fuelLevel = v.fuel,
            gloveboxItems = parseItems(v.glovebox),
            trunkItems = parseItems(v.trunk),
            modelHash = v.modelHash,
        )
    }

    private fun GameVehicle.ownerName(): String? =
        if (ownerFirstName != null && ownerLastName != null) "$ownerFirstName $ownerLastName" else null

    /** Garagen-Keys → Anzeigename. Einmal je Request laden, nicht je Fahrzeugzeile. */
    private fun garageLabels(): Map<String, String> =
        runCatching { garageDirectory.labels() }.getOrDefault(emptyMap())

    /** [message] übersetzt der Controller für das Flash-Attribut. */
    data class VehicleActionResult(val ok: Boolean, val message: UiMessage)

    /**
     * Fahrzeug einparken (`stored = 1`), optional in eine bestimmte Garage.
     *
     * ⚠️ Ohne `garage_id` waere das Fahrzeug nirgends abholbar. Hat es noch keine, ist die
     * Garagen-Angabe deshalb **Pflicht** — vorher setzte das Panel nur `in_garage = 1` und das
     * Fahrzeug konnte in keiner Garage auftauchen.
     *
     * Der FiveM-Aufruf danach entfernt ein evtl. noch in der Welt stehendes Entity; schlaegt er
     * fehl (Server offline), bleibt der DB-Stand trotzdem korrekt.
     */
    fun storeVehicle(plate: String, target: GarageTarget?): VehicleActionResult {
        val current = getVehicleDetail(plate)
            ?: return VehicleActionResult(false, UiMessage("fivem.vehicle.action.not-found", plate))
        if (current.isImpounded) {
            return VehicleActionResult(false, UiMessage("fivem.vehicle.action.impounded", plate))
        }
        if (target == null && current.garageKey.isNullOrBlank()) {
            return VehicleActionResult(false, UiMessage("fivem.vehicle.action.no-garage", plate))
        }
        target?.let { g ->
            garageDirectory.rejectReason(g, current.vehicleType, current.fleetJob)
                ?.let { return VehicleActionResult(false, UiMessage("fivem.common.text", it)) }
        }

        val affected = vehicles.updateStored(plate, GameVehicleRepository.PARKED, target?.key) ?: -1
        if (affected <= 0) return VehicleActionResult(false, UiMessage("fivem.vehicle.action.store-failed"))

        fiveMApiService.storeVehicleViaFivem(plate)
        val where = target?.label ?: current.garageLabel ?: current.garageKey
        return VehicleActionResult(true, UiMessage("fivem.vehicle.action.stored", plate, where.orEmpty()))
    }

    /**
     * Fahrzeug in eine andere Garage verlegen. Nur bei `stored = 1` — ein ausgeparktes Fahrzeug
     * steht in der Welt und landete beim naechsten Einparken ohnehin dort, wo der Fahrer es
     * abstellt.
     */
    fun transferVehicle(plate: String, target: GarageTarget): VehicleActionResult {
        val current = getVehicleDetail(plate)
            ?: return VehicleActionResult(false, UiMessage("fivem.vehicle.action.not-found", plate))
        if (!current.transferable) {
            return VehicleActionResult(
                false,
                UiMessage("fivem.vehicle.action.not-transferable", plate, UiMessage(current.stateKey)),
            )
        }
        garageDirectory.rejectReason(target, current.vehicleType, current.fleetJob)
            ?.let { return VehicleActionResult(false, UiMessage("fivem.common.text", it)) }

        val affected = vehicles.updateGarageIfParked(plate, target.key) ?: -1
        return if (affected > 0) {
            logger.info("Vehicle {} moved to {}", LogRedaction.plate(plate), target.key)
            VehicleActionResult(true, UiMessage("fivem.vehicle.action.transferred", plate, target.label))
        } else {
            VehicleActionResult(false, UiMessage("fivem.vehicle.action.moved-out", plate))
        }
    }

    /**
     * Trunk and glovebox from the stash rows named after the plate where the inventory keeps them there
     * (qb-inventory `trunk-<plate>`); a vehicle row with its own columns stays as it is.
     */
    private fun withVehicleStashes(v: GameVehicle): GameVehicle {
        val parts = stashes.ofVehicles(listOf(v.plate))?.get(v.plate) ?: return v
        return v.copy(trunk = v.trunk ?: parts[VehiclePart.TRUNK], glovebox = v.glovebox ?: parts[VehiclePart.GLOVEBOX])
    }

    /**
     * Removes [removeCount] of the item in [slot]. Writes the column of the vehicle row, or, where the inventory keeps
     * trunk and glovebox as stash rows (qb-inventory), that row, only while it still holds what was read.
     *
     * @return Name des Items im Slot, wenn tatsächlich etwas geändert wurde — sonst `null`.
     */
    fun removeVehicleItem(plate: String, slot: Int, removeCount: Int, type: String): String? {
        val part = if (type == "trunk") VehiclePart.TRUNK else VehiclePart.GLOVEBOX
        val field = if (part == VehiclePart.TRUNK) VehicleEntity.trunk else VehicleEntity.glovebox
        val vehicle = vehicles.find(plate) ?: return null
        val column = if (part == VehiclePart.TRUNK) vehicle.trunk else vehicle.glovebox
        val stashName = vehicleStashName(vehicle.plate, part)
        val json = column ?: stashName?.let { stashes.ofVehicles(listOf(vehicle.plate))?.get(vehicle.plate)?.get(part) }

        val name = inventoryItemNameAtSlot(json, slot)
        val updatedJson = modifyVehicleInventoryJson(json, slot, removeCount) ?: return null
        val rows = if (column == null && stashName != null) {
            stashes.replaceData(stashName, "", json!!, updatedJson) ?: -1
        } else {
            vehicles.update(plate, mapOf(field to updatedJson)) ?: -1
        }
        return if (rows > 0) name ?: "?" else null
    }

    /** The stash name behind [part] of [plate] on the main server; `null` where the vehicle row holds it. */
    private fun vehicleStashName(plate: String, part: VehiclePart): String? = stashes.vehicleStashName(plate, part)

    private fun modifyVehicleInventoryJson(json: String?, slot: Int, removeCount: Int): String? {
        if (json.isNullOrBlank()) return null
        return runCatching {
            val node = objectMapper.readTree(json)
            when {
                node.isArray -> {
                    val arr = objectMapper.createArrayNode()
                    node.forEach { item ->
                        val itemSlot = item.get("slot")?.asInt() ?: 0
                        if (itemSlot != slot) {
                            arr.add(item)
                        } else {
                            val newCount = inventoryItemCount(item) - removeCount
                            if (newCount > 0) {
                                val updated = (item as com.fasterxml.jackson.databind.node.ObjectNode).deepCopy()
                                // qb-inventory keeps the number as "amount", ox_inventory as "count"
                                updated.put(if (item.has("count") || !item.has("amount")) "count" else "amount", newCount)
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
                            val newCount = inventoryItemCount(item) - removeCount
                            if (newCount > 0) {
                                val updated = (item as com.fasterxml.jackson.databind.node.ObjectNode).deepCopy()
                                // qb-inventory keeps the number as "amount", ox_inventory as "count"
                                updated.put(if (item.has("count") || !item.has("amount")) "count" else "amount", newCount)
                                obj.set<com.fasterxml.jackson.databind.JsonNode>(key, updated)
                            }
                        }
                    }
                    objectMapper.writeValueAsString(obj)
                }
                else -> null
            }
        }.getOrElse {
            logger.warn("Vehicle inventory JSON error while editing: ${it.message}")
            null
        }
    }

    private fun parseItems(json: String?): List<InventoryItem> {
        if (json.isNullOrBlank()) return emptyList()
        return runCatching {
            objectMapper.readTree(json)
                .filter { it.isObject }
                .mapNotNull { node ->
                    val name = node.get("name")?.asText() ?: return@mapNotNull null
                    val count = inventoryItemCount(node)
                    val slot = node.get("slot")?.asInt() ?: 0
                    InventoryItem(slot = slot, name = name, label = name, count = count)
                }
                .sortedBy { it.slot }
        }.getOrElse {
            logger.warn("Could not parse inventory JSON: ${it.message}")
            emptyList()
        }
    }

    private companion object {
        val DATETIME: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")
    }
}
