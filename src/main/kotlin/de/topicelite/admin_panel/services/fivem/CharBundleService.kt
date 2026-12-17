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
 * Grants a bundle (`te_bundle`) to a character: refunds from the web panel, out of character, whether or not the
 * player is online.
 *
 * FiveM is asked first; only when the character is not loaded (or the server certainly saw nothing and the panel
 * lists the character as offline) the service writes itself, in one transaction into the inventory field of the
 * schema mapping (`character.inventory`, ESX `users.inventory`, QBCore/Qbox `players.inventory`), never into the
 * `ox_inventory` table (it only holds stashes).
 *
 * ⚠️ Race: if the player logs in exactly between check and `UPDATE`, ox_inventory overwrites the column on its
 * next save. Re-checking `active_char` right before the write narrows the window but does not close it.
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
         * Upper limit per item in a bundle, high on purpose so money refunds do not stop at 10,000.
         *
         * ⚠️ Not to be confused with `MenuShared.clampCount` (`te_staff/server/menu/shared.lua`, limit 10,000): that is
         * the in-game menu path. The online grant checks against `GRANT_MAX_COUNT` in `bundleGrant`; **both constants
         * must stay equal**.
         *
         * Must stay below `Int.MAX_VALUE`: `parseItems` sums in `Long` and casts to `Int` afterwards.
         */
        const val MAX_COUNT = 1_000_000_000

        const val REASON_MIN = 10
        const val REASON_MAX = 500

        /** `MAX_DESCRIPTION` in `bundle.lua`. */
        private const val MAX_DESCRIPTION = 300

        /** `utf8Cut(createdBy, 64)` in `bundleGrant` (itemgive.lua). */
        private const val MAX_CREATED_BY = 64

    }

    /** One bundle entry: the fields of `contents` in the metadata. */
    private data class BundleContent(val name: String, val count: Int, val label: String, val weight: Int)

    private sealed interface OfflineOutcome {
        data class Written(val slot: Int) : OfflineOutcome
        data class Failed(val message: UiMessage) : OfflineOutcome
    }

    /**
     * Choices in the modal: every `ItemDefinition` (regardless of `PublishState`) plus weapons, except `te_bundle`.
     * Not the game database table `items`: it lacks a reliable weight, which the offline path needs.
     */
    fun itemOptions(): List<BundleItemOption> =
        allDefinitions().values
            .filter { it.name.isNotBlank() && it.name != BUNDLE_ITEM }
            .map { BundleItemOption(it.name, it.label.ifBlank { it.name }, it.weight) }
            .sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.label })

    /**
     * Panel items **plus** weapons/ammo/attachments from `weapons.lua` ([WeaponCatalogService]): the panel does not
     * maintain those, but ox_inventory treats them as ordinary items. The weapon entries are **unsaved**
     * `ItemDefinition`s (name/label/weight only) for selection, validation and weight. On a name clash (even by case
     * only) the panel item wins.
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
     * @param charName display name of the character (`First Last`), `ownerName` in the metadata.
     * @param itemsJson `[{"name":"water","count":5}, …]` from the modal.
     * @param affectedUser panel user of the license for the `UserNote`; may be `null`.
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

        // Taken before the FiveM call: only a switch offline → online during the grant is a login. An active_char set
        // earlier that FiveM knows no loaded player for is orphaned (crash without logout); there the server's answer counts.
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

    /** Returns the contents, or `null` and an error text. Duplicate names are summed up. */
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

    /**
     * **Mirror of `BuildBundleMetadataFrom` in `te_staff/server/features/bundle.lua`.** Field names, formats and
     * calculation must stay identical in both. Label and unit weight come from `ItemDefinition` here (Lua: the ox
     * catalog), the same source, because `items.lua` is generated from it.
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
            // Like Lua, where `createdByDiscordId = nil` leaves the field out of the JSON.
            if (createdByDiscordId != null) put("createdByDiscordId", createdByDiscordId)
            put("createdAt", createdAt)
            put("bundleId", bundleId)
            put("weight", contents.sumOf { it.weight.toLong() * it.count })
            put("description", description)
        }
    }

    /** Format of `_newBundleId()` in `bundle.lua`: `<unix seconds hex>-<counter hex>-<24-bit random hex>`. */
    private fun newBundleId(): String {
        val seq = bundleSeq.updateAndGet { if (it >= 0xFFFFFF) 1 else it + 1 }
        return "%x-%x-%x".format(Instant.now().epochSecond, seq, Random.nextInt(0, 0x1000000))
    }

    /** Truncates by **characters** like `PanelShared.utf8Cut`, not by UTF-16 units. */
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

        // Right before the write: has the player logged in since the first check?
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
     * The inventory (`character.inventory`) in ox_inventory's `minimal()` format: an array of
     * `{name, count, slot, metadata?}`. Empty/`null`/`{}` ⇒ empty array. Anything else, especially the old ESX format
     * `{name: count}` or entries **without** `slot`, ⇒ `null`: ox_inventory would run `convertInventory` over the
     * whole inventory on load, leaving no place for an appended entry.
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
     * Approximates `Inventory.SlotWeight` (ox_inventory): unit weight × count + `metadata.weight` × count. ox also adds
     * ammo and weapon components, the panel does not, so a full inventory with weapons may look slightly lighter than
     * ox sees it. ox drops unknown items on load; they count as 0 here.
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
        // The note answers four questions: by whom, to whom, what, why. The slot is left out on purpose: it only says
        // where in the inventory it landed and is outdated the next day. The grant table records that.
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

        // The bundle IS delivered: a logging error must not come back as a failure, or someone grants it a second time.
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
