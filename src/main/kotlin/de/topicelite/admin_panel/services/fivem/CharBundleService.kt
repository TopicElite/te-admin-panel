package de.topicelite.admin_panel.services.fivem

import com.fasterxml.jackson.databind.JsonNode
import com.fasterxml.jackson.databind.node.ArrayNode
import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper
import de.topicelite.admin_panel.configs.FiveMInventoryConfig
import de.topicelite.admin_panel.entities.CharBundleGrant
import de.topicelite.admin_panel.entities.ItemDefinition
import de.topicelite.admin_panel.entities.User
import de.topicelite.admin_panel.entities.UserNote
import de.topicelite.admin_panel.enums.BundleDelivery
import de.topicelite.admin_panel.gameschema.CharacterId
import de.topicelite.admin_panel.gameschema.CharacterIds
import de.topicelite.admin_panel.gameschema.GameCharacterRepository
import de.topicelite.admin_panel.gameschema.InventoryChange
import de.topicelite.admin_panel.i18n.UiMessage
import de.topicelite.admin_panel.models.fiveMDatabase.BundleGrantResult
import de.topicelite.admin_panel.models.fiveMDatabase.BundleItemOption
import de.topicelite.admin_panel.repositories.CharBundleGrantRepository
import de.topicelite.admin_panel.repositories.ItemDefinitionRepository
import de.topicelite.admin_panel.services.database.UserNoteService
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Service
import java.time.Instant
import java.util.concurrent.atomic.AtomicInteger
import kotlin.random.Random

/**
 * Vergibt ein Bundle (`te_bundle`) an einen Charakter — Erstattungen aus dem Web-Panel, ohne IC zu
 * sein, egal ob der Spieler online ist.
 *
 * Zuerst wird FiveM gefragt; nur wenn der Charakter nicht geladen ist (oder der Server sicher nichts
 * gesehen hat und der Charakter laut Panel offline ist), schreibt der Service selbst — in einer
 * Transaktion ins Inventar-Feld der Schema-Zuordnung (`character.inventory`, ESX `users.inventory`, QBCore/Qbox
 * `players.inventory`), nie in die Tabelle `ox_inventory` (die hält nur Stashes).
 *
 * ⚠️ Race-Grenze: Loggt sich der Spieler genau zwischen Prüfung und `UPDATE` ein, überschreibt
 * ox_inventory die Spalte beim nächsten Speichern. Die erneute `active_char`-Prüfung direkt vor dem
 * Schreiben verkleinert das Fenster, schließt es aber nicht.
 */
@Service
class CharBundleService(
    private val fiveMApiService: FiveMApiService,
    private val fiveMCharacterService: FiveMCharacterService,
    private val characters: GameCharacterRepository,
    private val itemDefinitionRepository: ItemDefinitionRepository,
    private val charBundleGrantRepository: CharBundleGrantRepository,
    private val userNoteService: UserNoteService,
    private val inventoryConfig: FiveMInventoryConfig,
    private val weaponCatalogService: WeaponCatalogService,
    private val characterIds: CharacterIds,
    private val gameDataAudit: GameDataAuditTrail,
) {
    private val logger = LoggerFactory.getLogger(CharBundleService::class.java)
    private val objectMapper = jacksonObjectMapper()
    private val bundleSeq = AtomicInteger(0)

    companion object {
        /** `BUNDLE_ITEM` in `te_staff/server/features/bundle.lua`. */
        const val BUNDLE_ITEM = "te_bundle"

        /** `MAX_GIVE_ITEMS` in `te_staff/server/features/itemgive.lua`. */
        const val MAX_ITEMS = 20

        /**
         * Obergrenze je Item im Bundle — bewusst hoch, damit Geld-Erstattungen nicht bei 10.000
         * hängen bleiben.
         *
         * ⚠️ Nicht mit `MenuShared.clampCount` (`te_staff/server/menu/shared.lua`, Grenze 10.000) verwechseln: das
         * ist der **IC-Menü**-Weg. Die Online-Vergabe prüft in `bundleGrant` gegen `GRANT_MAX_COUNT`
         * — **beide Konstanten müssen gleich bleiben**.
         *
         * Sie darf `Int.MAX_VALUE` nicht erreichen: `parseItems` summiert in `Long` und castet
         * danach auf `Int`.
         */
        const val MAX_COUNT = 1_000_000_000

        const val REASON_MIN = 10
        const val REASON_MAX = 500

        /** `MAX_DESCRIPTION` in `bundle.lua`. */
        private const val MAX_DESCRIPTION = 300

        /** `utf8Cut(createdBy, 64)` in `bundleGrant` (itemgive.lua). */
        private const val MAX_CREATED_BY = 64

    }

    /** Ein Eintrag im Bundle — die Felder von `contents` in den Metadaten. */
    private data class BundleContent(val name: String, val count: Int, val label: String, val weight: Int)

    private sealed interface OfflineOutcome {
        data class Written(val slot: Int) : OfflineOutcome
        data class Failed(val message: UiMessage) : OfflineOutcome
    }

    /**
     * Auswahl im Modal: alle Items aus `ItemDefinition` (ohne Filter nach `PublishState`) plus Waffen,
     * außer `te_bundle`. Nicht die Game-DB-Tabelle `items`: ihr fehlt ein verlässliches Gewicht, das der
     * Offline-Weg braucht.
     */
    fun itemOptions(): List<BundleItemOption> =
        allDefinitions().values
            .filter { it.name.isNotBlank() && it.name != BUNDLE_ITEM }
            .map { BundleItemOption(it.name, it.label.ifBlank { it.name }, it.weight) }
            .sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.label })

    /**
     * Panel-Items **plus** Waffen/Munition/Aufsätze aus `weapons.lua` ([WeaponCatalogService]) —
     * die pflegt das Panel nicht, ox_inventory führt sie aber als ganz normale Items. Ohne sie ließ
     * sich keine Waffe in ein Bundle legen. Die Waffen-Einträge sind **nicht gespeicherte**
     * `ItemDefinition`s (nur Name/Label/Gewicht) und dienen Auswahl, Prüfung und Gewichtsrechnung.
     * Bei Namensgleichheit (auch nur in der Schreibweise) gewinnt das Panel-Item.
     */
    private fun allDefinitions(): Map<String, ItemDefinition> {
        val defs = itemDefinitionRepository.findAll().associateByTo(LinkedHashMap()) { it.name }
        val known = defs.keys.map { it.lowercase() }.toHashSet()
        weaponCatalogService.entries()
            .filter { it.name.lowercase() !in known }
            .forEach { defs[it.name] = ItemDefinition(name = it.name, label = it.label, weight = it.weight) }
        return defs
    }

    fun recentGrants(id: CharacterId): List<CharBundleGrant> =
        charBundleGrantRepository.findTop50ByIdentifierOrderByCreatedAtDesc(id.value)

    /**
     * @param charName Anzeigename des Charakters (`Vorname Nachname`) — `ownerName` der Metadaten.
     * @param itemsJson `[{"name":"water","count":5}, …]` aus dem Modal.
     * @param affectedUser Panel-User zur Lizenz für die `UserNote`; `null` ist erlaubt.
     */
    fun grant(
        id: CharacterId,
        charName: String,
        itemsJson: String?,
        reason: String?,
        fromUser: User,
        affectedUser: User?,
    ): BundleGrantResult {
        val cleanReason = reason?.trim().orEmpty()
        val reasonLength = cleanReason.codePointCount(0, cleanReason.length)
        if (reasonLength < REASON_MIN) return fail(UiMessage("fivem.bundle.reason-short", REASON_MIN))
        if (reasonLength > REASON_MAX) return fail(UiMessage("fivem.bundle.reason-long", REASON_MAX))

        val defs = allDefinitions()
        val bundleDef = defs[BUNDLE_ITEM]
            ?: return fail(UiMessage("fivem.bundle.item-missing", BUNDLE_ITEM))
        val (contents, itemError) = parseItems(itemsJson, defs)
        if (contents == null) return fail(itemError ?: UiMessage("fivem.bundle.no-items"))

        val bundleId = newBundleId()
        val createdBy = cutCodePoints("${fromUser.username.ifBlank { "Panel" }} (Panel)", MAX_CREATED_BY)
        val createdByDiscordId = fromUser.discordIdLong.takeIf { it > 0 }?.toString()
        val apiItems = objectMapper.writeValueAsString(contents.map { mapOf("name" to it.name, "count" to it.count) })

        // Vor dem FiveM-Aufruf merken: nur ein Wechsel offline → online während des Vorgangs ist ein
        // Login. Ein schon vorher gesetztes active_char, zu dem FiveM keinen geladenen Spieler kennt,
        // ist verwaist (Absturz ohne Logout) — dort gilt die Auskunft des Servers.
        val identifier = id.value
        val wasOnline = fiveMCharacterService.isCharOnline(id)

        when (val call = fiveMApiService.bundleGrant(id, apiItems, cleanReason, createdBy, createdByDiscordId, bundleId)) {
            is BundleGrantCallResult.Ok -> if (call.online) {
                return finish(BundleDelivery.ONLINE, call.slot, bundleId, identifier, charName, contents, cleanReason, fromUser, affectedUser)
            }
            is BundleGrantCallResult.Rejected -> return fail(UiMessage("fivem.bundle.rejected", call.reason))
            is BundleGrantCallResult.Uncertain -> {
                logger.error("[Bundle] Outcome unknown — {} to {}: {}", bundleId, characterIds.masked(identifier), call.reason)
                return fail(UiMessage("fivem.bundle.uncertain", call.reason, bundleId))
            }
            is BundleGrantCallResult.Unreachable -> if (wasOnline) return fail(UiMessage("fivem.bundle.online-unreachable"))
        }

        val meta = buildMetadata(identifier, charName, contents, createdBy, createdByDiscordId, bundleId, Instant.now().epochSecond)
        val outcome = writeOffline(id, wasOnline, meta, bundleDef, defs)
            ?: return fail(UiMessage("fivem.bundle.write-failed"))
        return when (outcome) {
            is OfflineOutcome.Failed -> fail(outcome.message)
            is OfflineOutcome.Written ->
                finish(BundleDelivery.OFFLINE, outcome.slot, bundleId, identifier, charName, contents, cleanReason, fromUser, affectedUser)
        }
    }

    /** Rückgabe: Inhalt oder `null` + Fehlertext. Doppelte Namen werden zusammengezählt. */
    private fun parseItems(itemsJson: String?, defs: Map<String, ItemDefinition>): Pair<List<BundleContent>?, UiMessage?> {
        val root = runCatching { objectMapper.readTree(itemsJson.orEmpty()) }.getOrNull()
        if (root == null || !root.isArray) return null to UiMessage("fivem.bundle.list-unreadable")

        val counts = LinkedHashMap<String, Long>()
        for (entry in root) {
            val name = entry.get("name")?.takeIf { it.isTextual }?.asText()?.trim().orEmpty()
            val countNode = entry.get("count")
            if (name.isEmpty() || countNode == null || !countNode.isIntegralNumber) {
                return null to UiMessage("fivem.bundle.list-invalid")
            }
            if (name == BUNDLE_ITEM) return null to UiMessage("fivem.bundle.nested")
            val count = countNode.asLong()
            if (count < 1 || count > MAX_COUNT) return null to UiMessage("fivem.bundle.count-range", name, MAX_COUNT)
            if (!counts.containsKey(name) && counts.size >= MAX_ITEMS) {
                return null to UiMessage("fivem.bundle.too-many", MAX_ITEMS)
            }
            val sum = (counts[name] ?: 0L) + count
            if (sum > MAX_COUNT) return null to UiMessage("fivem.bundle.count-range", name, MAX_COUNT)
            counts[name] = sum
        }
        if (counts.isEmpty()) return null to UiMessage("fivem.bundle.no-items")

        val contents = counts.map { (name, count) ->
            val def = defs[name] ?: return null to UiMessage("fivem.bundle.unknown-item", name)
            BundleContent(name, count.toInt(), def.label.ifBlank { name }, def.weight)
        }
        return contents to null
    }

    // Metadaten (Nachbau von BuildBundleMetadataFrom)

    /**
     * **Nachbau von `BuildBundleMetadataFrom` in `te_staff/server/features/bundle.lua`.** Feldnamen, Formate und
     * Rechenweg müssen dort und hier gleich bleiben. Label und Stückgewicht kommen hier aus
     * `ItemDefinition` (Lua: ox-Katalog) — dieselbe Quelle, weil die `items.lua` daraus generiert wird.
     */
    private fun buildMetadata(
        owner: String,
        ownerName: String,
        contents: List<BundleContent>,
        createdBy: String,
        createdByDiscordId: String?,
        bundleId: String,
        createdAt: Long,
    ): LinkedHashMap<String, Any> {
        val entries = contents.map {
            linkedMapOf<String, Any>("name" to it.name, "count" to it.count, "label" to it.label, "weight" to it.weight)
        }
        val description = cutCodePoints(
            "Für ${ownerName.ifBlank { "?" }}\n\n" + contents.joinToString(", ") { "${it.count}x ${it.label}" },
            MAX_DESCRIPTION,
        )
        return linkedMapOf<String, Any>(
            "owner" to owner,
            "ownerName" to ownerName,
            "contents" to entries,
            "createdBy" to createdBy,
        ).apply {
            // Lua: `createdByDiscordId = nil` fehlt im JSON ganz — hier genauso.
            if (createdByDiscordId != null) put("createdByDiscordId", createdByDiscordId)
            put("createdAt", createdAt)
            put("bundleId", bundleId)
            put("weight", contents.sumOf { it.weight.toLong() * it.count })
            put("description", description)
        }
    }

    /** Format von `_newBundleId()` in `bundle.lua`: `<Unix-Sekunden hex>-<Zähler hex>-<24-Bit-Zufall hex>`. */
    private fun newBundleId(): String {
        val seq = bundleSeq.updateAndGet { if (it >= 0xFFFFFF) 1 else it + 1 }
        return "%x-%x-%x".format(Instant.now().epochSecond, seq, Random.nextInt(0, 0x1000000))
    }

    /** Kürzt nach **Zeichen** wie `PanelShared.utf8Cut` — nicht nach UTF-16-Einheiten. */
    private fun cutCodePoints(text: String, max: Int): String {
        if (text.codePointCount(0, text.length) <= max) return text
        return text.substring(0, text.offsetByCodePoints(0, max))
    }

    /**
     * Writes into the character's inventory field of the schema mapping (`character.inventory`), read locked in one
     * transaction. `null` = not written: the field is no plain column there, or the transaction failed.
     */
    private fun writeOffline(
        id: CharacterId,
        wasOnline: Boolean,
        meta: Map<String, Any>,
        bundleDef: ItemDefinition,
        defs: Map<String, ItemDefinition>,
    ): OfflineOutcome? = characters.changeInventory<OfflineOutcome>(id) { raw ->
        fun failed(message: UiMessage) = InventoryChange<OfflineOutcome>(null, OfflineOutcome.Failed(message))
        if (raw == null) return@changeInventory failed(UiMessage("fivem.bundle.char-not-found"))

        // Direkt vor dem Schreiben: hat sich der Spieler seit der ersten Prüfung eingeloggt?
        if (!wasOnline && fiveMCharacterService.isCharOnline(id)) return@changeInventory failed(UiMessage("fivem.bundle.login-race"))

        val entries = parseInventory(raw) ?: return@changeInventory failed(UiMessage("fivem.bundle.legacy-format"))

        val occupied = entries.map { it.get("slot").asInt() }.toSet()
        val slot = (1..inventoryConfig.slots).firstOrNull { it !in occupied }
            ?: return@changeInventory failed(UiMessage("fivem.bundle.no-slot", inventoryConfig.slots))

        val current = entries.sumOf { slotWeight(it, defs) }
        val bundleWeight = bundleDef.weight + (meta["weight"] as Number).toDouble()
        if (current + bundleWeight > inventoryConfig.maxWeight) {
            return@changeInventory failed(
                UiMessage("fivem.bundle.too-heavy", grams(current), grams(bundleWeight), grams(inventoryConfig.maxWeight.toDouble())),
            )
        }

        entries.add(objectMapper.createObjectNode().apply {
            put("name", BUNDLE_ITEM)
            put("count", 1)
            put("slot", slot)
            set<JsonNode>("metadata", objectMapper.valueToTree(meta))
        })
        // The repository checks that exactly one row changed, else it rolls back and answers null
        InventoryChange(objectMapper.writeValueAsString(entries), OfflineOutcome.Written(slot))
    }

    /**
     * Das Inventar (`character.inventory`) im Format von ox_inventory `minimal()`: Array aus `{name, count, slot, metadata?}`.
     * Leer/`null`/`{}` ⇒ leeres Array. Alles andere — insbesondere das ESX-Altformat `{name: count}`
     * oder Einträge **ohne** `slot` — ⇒ `null`: ox_inventory würde beim Laden `convertInventory`
     * über das ganze Inventar laufen lassen, ein angehängter Eintrag hätte darin keinen Platz.
     */
    private fun parseInventory(raw: String): ArrayNode? {
        val text = raw.trim()
        if (text.isEmpty() || text == "null" || text == "[]" || text == "{}") return objectMapper.createArrayNode()
        val node = runCatching { objectMapper.readTree(text) }.getOrNull() ?: return null
        if (!node.isArray) return null
        val valid = node.all { e ->
            e.isObject && e.get("name")?.isTextual == true && e.get("slot")?.isIntegralNumber == true
        }
        return if (valid) node as ArrayNode else null
    }

    /**
     * Näherung von `Inventory.SlotWeight` (ox_inventory): Stückgewicht × Menge + `metadata.weight` × Menge.
     * Munition und Waffen-Komponenten rechnet ox zusätzlich dazu, das Panel nicht — ein voll
     * beladenes Inventar mit Waffen kann dadurch minimal leichter erscheinen, als ox es sieht.
     * Unbekannte Items verwirft ox beim Laden, sie zählen hier mit 0.
     */
    private fun slotWeight(entry: JsonNode, defs: Map<String, ItemDefinition>): Double {
        val count = entry.get("count")?.asDouble(1.0) ?: 1.0
        val unit = defs[entry.get("name").asText()]?.weight?.toDouble() ?: return 0.0
        val metaWeight = entry.get("metadata")?.get("weight")?.takeIf { it.isNumber }?.asDouble() ?: 0.0
        return (unit + metaWeight) * count
    }

    private fun grams(value: Double): String = "%.1f kg".format(value / 1000.0)

    private fun finish(
        delivery: BundleDelivery,
        slot: Int?,
        bundleId: String,
        identifier: String,
        charName: String,
        contents: List<BundleContent>,
        reason: String,
        fromUser: User,
        affectedUser: User?,
    ): BundleGrantResult {
        val summary = contents.joinToString(", ") { "${it.count}x ${it.label}" }
        // Die Notiz beantwortet vier Fragen: von wem, an wen, was, warum. Der Slot steht bewusst
        // NICHT drin (Team-Wunsch 09/2026) — er sagt nur, wo im Inventar es landete, und ist am
        // nächsten Tag ohnehin falsch. Wo es landete, hält die Protokolltabelle fest.
        val noteText = buildString {
            append("[Bundle-Erstattung] ").append(delivery.noteText).append('\n')
            append("Von: ").append(fromUser.username).append('\n')
            append("An: ").append(charName).append(" (").append(identifier).append(")").append('\n')
            append("Inhalt: ").append(summary).append('\n')
            append("Grund: ").append(reason).append('\n')
            append("Bundle-ID: ").append(bundleId)
        }
        // Recipient, contents and reason are in the grant table and the note; the log line names the bundle only.
        logger.info("[Bundle] {} ({}) by {} to {}: {} item(s)", bundleId, delivery, fromUser.username, characterIds.masked(identifier), contents.size)

        // Das Bundle IST zugestellt — ein Fehler beim Protokollieren darf nicht als Fehlschlag
        // zurückkommen, sonst vergibt der Nächste es ein zweites Mal.
        var hint: UiMessage? = null
        try {
            charBundleGrantRepository.save(CharBundleGrant(
                bundleId = bundleId,
                identifier = identifier,
                charName = charName,
                itemsJson = objectMapper.writeValueAsString(
                    contents.map { mapOf("name" to it.name, "count" to it.count, "label" to it.label) },
                ),
                itemsSummary = summary,
                reason = reason,
                delivery = delivery,
                slot = slot,
                createdBy = fromUser,
            ))
            if (affectedUser != null) {
                userNoteService.save(UserNote(affectedUser = affectedUser, fromUser = fromUser, note = noteText))
            } else {
                gameDataAudit.noteWithoutUser(identifier, noteText, fromUser)
                logger.info("[Bundle] No panel user for {} — note kept in the panel audit log", characterIds.masked(identifier))
                hint = UiMessage("fivem.bundle.hint.no-user")
            }
        } catch (e: Exception) {
            logger.error("[Bundle] Log for {} failed — bundle was delivered anyway: {}", bundleId, e.message)
            // Last try to keep the record (the grant table or the note failed): the panel audit log.
            runCatching { gameDataAudit.noteWithoutUser(identifier, noteText, fromUser) }
                .onFailure { logger.error("[Bundle] Audit record for {} failed as well: {}", bundleId, it.message) }
            hint = UiMessage("fivem.bundle.hint.log-failed")
        }

        val head = when (delivery) {
            BundleDelivery.ONLINE -> if (slot != null) UiMessage("fivem.bundle.done.online.slot", slot) else UiMessage("fivem.bundle.done.online")
            BundleDelivery.OFFLINE -> if (slot != null) UiMessage("fivem.bundle.done.offline.slot", slot) else UiMessage("fivem.bundle.done.offline")
        }
        val text = UiMessage("fivem.bundle.done", head, summary)
        return BundleGrantResult(true, hint?.let { UiMessage("fivem.common.two-sentences", text, it) } ?: text)
    }

    private fun fail(message: UiMessage) = BundleGrantResult(false, message)
}
