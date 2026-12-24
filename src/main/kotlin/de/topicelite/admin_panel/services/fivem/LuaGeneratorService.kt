package de.topicelite.admin_panel.services.fivem

import de.topicelite.admin_panel.entities.CraftCategory
import de.topicelite.admin_panel.entities.CraftIngredient
import de.topicelite.admin_panel.entities.CraftRecipe
import de.topicelite.admin_panel.entities.CraftWorkbench
import de.topicelite.admin_panel.entities.ItemDefinition
import de.topicelite.admin_panel.entities.SellItem
import de.topicelite.admin_panel.entities.SellShop
import de.topicelite.admin_panel.entities.ShopDefinition
import de.topicelite.admin_panel.entities.ShopItem
import de.topicelite.admin_panel.enums.ConsumeType
import de.topicelite.admin_panel.enums.PublishState
import de.topicelite.admin_panel.enums.SmokeCategory
import com.fasterxml.jackson.databind.node.ObjectNode
import de.topicelite.admin_panel.i18n.InvalidInputException
import de.topicelite.admin_panel.i18n.UiMessage
import de.topicelite.admin_panel.i18n.requireInput
import de.topicelite.admin_panel.inventory.ItemOutputOptions
import de.topicelite.admin_panel.inventory.ItemRawLua
import de.topicelite.admin_panel.inventory.OxConsume
import org.springframework.stereotype.Service

/**
 * Generates the Lua files entirely from the panel definitions (single source: the panel). Pure, without side
 * effects, so unit-testable. Sorted by `name` for clean diffs. `includeDrafts=false` keeps only PUBLISHED.
 *
 * Consume: exactly one extension per server (`inventory/extensions/`): through ox_inventory itself
 * (`client.status` in the item file) or through esx_basicneeds (own file); both together are refused (no double
 * effects).
 */
@Service
class LuaGeneratorService {

    private val header = LuaText.HEADER

    /**
     * Default anim/prop position for food and drink (empty consumeAnimOverride ⇒ default). The values live in
     * [ConsumeDefaults], the same ones the items page prefills empty fields with, so generator and prefill never
     * drift apart.
     *
     * ⚠️ The format must match esx_basicneeds: `client/main.lua` reads `anim.name` (NOT `clip`) and passes
     * `anim.settings` to `TaskPlayAnim`. Without `settings`, `table.unpack(nil)` fails at runtime there: the prop
     * sticks to the ped, `IsAnimated` hangs on `true` and the player cannot consume anything until reconnecting.
     *
     * The last three numbers in `settings` are lockX/lockY/lockZ and become booleans in `esx_basicneeds` (in Lua the
     * number 0 is truthy).
     */
    private val defaultFoodAnim = ConsumeDefaults.food.animLines
    private val defaultDrinkAnim = ConsumeDefaults.drink.animLines

    /**
     * Target: `ox_inventory/data/te_panel_items.lua` (file route).
     *
     * The item file of the file route. [options] per server: with `consumeViaOx` the consume fields become
     * ox_inventory's own `client.status` & Co. ([OxConsume]); raw Lua with code goes only with `allowCode`, each such
     * item then in its own guarded block ([GUARD]), so that a broken item only switches off itself. Without
     * `allowCode` the item keeps its data fields, the code stays by hand in `data/items.lua`.
     */
    fun generateOxItems(
        items: List<ItemDefinition>,
        includeDrafts: Boolean,
        options: ItemOutputOptions = ItemOutputOptions.NONE,
    ): String {
        val filtered = filterAndSort(items, includeDrafts)
        if (filtered.isEmpty()) return header + "return {}\n"

        val table = StringBuilder()
        val guarded = StringBuilder()
        for (item in filtered) {
            val raw = try {
                ItemRawLua.split(item.rawLua)
            } catch (e: LuaSyntaxException) {
                throw InvalidInputException(inside(UiMessage("inventory.check.where.item", item.name), UiMessage("inventory.check.raw-lua", e.message)))
            }
            val base = StringBuilder()
            if (!item.rawOnly) {
                base.append("\t\tlabel = ").append(luaStr(item.label)).append(",\n")
                base.append("\t\tweight = ").append(item.weight).append(",\n")
                base.append("\t\tstack = ").append(item.stackable).append(",\n")
                base.append("\t\tclose = ").append(item.closeOnUse).append(",\n")
                item.description?.takeIf { it.isNotBlank() }?.let {
                    base.append("\t\tdescription = ").append(luaStr(it)).append(",\n")
                }
                item.degradeMinutes?.let { base.append("\t\tdegrade = ").append(it).append(",\n") }
                // ox_inventory uses <name>.png by default; client.image only for a different file name.
                val image = item.image?.takeIf { it.isNotBlank() && it != "${item.name}.png" }
                val consume = if (options.consumeViaOx && item.consumable) OxConsume.fields(item) else null
                if (consume == null && image != null) {
                    base.append("\t\tclient = { image = ").append(luaStr(image)).append(" },\n")
                } else if (consume != null) {
                    image?.let { (consume.get("client") as ObjectNode).put("image", it) }
                    base.append(LuaData.renderFields(consume, "\t\t"))
                }
            }
            if (raw.hasCode && options.allowCode) {
                guarded.append("guarded(").append(luaStr(item.name)).append(", ")
                if (item.rawOnly) guarded.append("nil") else guarded.append("{\n").append(base).append("\t}")
                guarded.append(", ").append(longString(item.rawLua!!)).append(")\n")
                continue
            }
            table.append("\t[").append(luaStr(item.name)).append("] = {\n").append(base)
            // Data only: the raw text as it is (keeps comments); with code just its data fields.
            val rawData = if (raw.hasCode) raw.dataSources.joinToString("\n") { "$it," } else item.rawLua
            rawData?.takeIf { it.isNotBlank() }?.let { text ->
                indentRaw(text, "\t\t").forEach { table.append(it).append("\n") }
            }
            table.append("\t},\n")
        }
        if (guarded.isEmpty()) return header + "return {\n" + table + "}\n"
        return header + "local items = {\n" + table + "}\n\n" + GUARD + "\n" + guarded + "\nreturn items\n"
    }

    /** Items whose raw Lua has code that [options] does not allow: name → code fields (for the notes of a run). */
    fun withheldCode(items: List<ItemDefinition>, options: ItemOutputOptions): Map<String, List<String>> =
        if (options.allowCode) emptyMap()
        else items.mapNotNull { item ->
            val raw = runCatching { ItemRawLua.split(item.rawLua) }.getOrNull() ?: return@mapNotNull null
            if (raw.hasCode) item.name to raw.codeKeys else null
        }.toMap()

    /** Lua long string `[==[ … ]==]` with a level that does not occur in [text]. */
    private fun longString(text: String): String {
        val body = text.replace("\r\n", "\n").replace("\r", "\n")
        var level = 1
        while (body.contains("]" + "=".repeat(level) + "]") || body.endsWith("]" + "=".repeat(level))) level++
        val eq = "=".repeat(level)
        return "[$eq[\n$body\n]$eq]"
    }

    /**
     * Target: `esx_basicneeds/config_items.lua`, loaded by the fxmanifest **after** `config.lua`.
     * Adds to `Config.Items` instead of replacing it: the operator's own entries in `config.lua` stay,
     * an item of the same name comes from the panel.
     */
    fun generateBasicneeds(items: List<ItemDefinition>, includeDrafts: Boolean): String {
        val filtered = filterAndSort(items, includeDrafts).filter { it.consumable }
        val sb = StringBuilder(header)
        sb.append("Config = Config or {}\n")
        sb.append("Config.Items = Config.Items or {}\n")
        for (item in filtered) {
            val type = if (item.consumeType == ConsumeType.DRINK) "drink" else "food"
            sb.append("\nConfig.Items[").append(luaStr(item.name)).append("] = {\n")
            sb.append("\ttype = ").append(luaStr(type)).append(",\n")
            item.consumeStatus?.let { sb.append("\tstatus = ").append(it).append(",\n") }
            sb.append("\tremove = ").append(item.consumeRemove).append(",\n")
            item.consumeProp?.takeIf { it.isNotBlank() }?.let {
                sb.append("\tprop = ").append(luaStr(it)).append(",\n")
            }
            val animLines = item.consumeAnimOverride?.takeIf { it.isNotBlank() }
                ?.let {
                    // Checked here too, not only on save: covers items stored before the check existed.
                    requireLuaData(UiMessage("inventory.check.field.anim-override"), it, UiMessage("inventory.check.where.item", item.name))
                    indentRaw(it, "\t")
                }
                ?: (if (item.consumeType == ConsumeType.DRINK) defaultDrinkAnim else defaultFoodAnim)
                    .map { "\t$it" }
            animLines.forEach { sb.append(it).append("\n") }
            sb.append("}\n")
        }
        return sb.toString()
    }

    /**
     * Target: `devcore_needs/configs/zzz_panel_consumeitems.lua`; the resource loads every Lua file in
     * `configs/` alphabetically, `zzz_` comes last. Adds to `Config.ConsumeItems` like [generateBasicneeds]: the
     * operator's own entries stay.
     */
    fun generateDevcore(items: List<ItemDefinition>, includeDrafts: Boolean): String {
        val filtered = filterAndSort(items, includeDrafts).filter { it.devcoreEnabled }
        val sb = StringBuilder(header)
        sb.append("Config = Config or {}\n")
        sb.append("Config.ConsumeItems = Config.ConsumeItems or {}\n")
        for (item in filtered) {
            sb.append("\nConfig.ConsumeItems[").append(luaStr(item.name)).append("] = {\n")
            item.devcoreSize?.let { sb.append("\tSize = ").append(it).append(",\n") }
            sb.append("\tType = ").append(luaStr(item.devcoreType ?: "DRINK")).append(",\n")
            val cparts = mutableListOf<String>()
            if (item.devcoreBiteMin != null || item.devcoreBiteMax != null) {
                cparts += "Bite = { min = ${item.devcoreBiteMin ?: 0}, max = ${item.devcoreBiteMax ?: 0} }"
            }
            item.devcoreStatus?.let { cparts += "Status = $it" }
            item.devcoreAlcohol?.let { cparts += "Alcohol = $it" }
            item.devcoreStress?.let { cparts += "Stress = $it" }
            sb.append("\tConsume = { ").append(cparts.joinToString(", ")).append(" },\n")
            item.devcorePropAnimLua?.takeIf { it.isNotBlank() }?.let { raw ->
                requireLuaData(UiMessage("inventory.check.field.prop-anim"), raw, UiMessage("inventory.check.where.item", item.name))
                indentRaw(raw, "\t").forEach { sb.append(it).append("\n") }
            }
            sb.append("}\n")
        }
        return sb.toString()
    }

    /**
     * Target: `devcore_smoke/configs` (RollingPapers, Lighters, CigarettePack, SmokingItems).
     *
     * Writes **all four** tables (empty ones as `= {}`) so the panel file fully replaces the hand-written config.
     * Empty fields come from [SmokeDefaults], except status (empty = no effect), cough (empty = never) and
     * `Prop.Light` (empty = one prop before and after).
     *
     * Item references (fillable with, bud → joint) to items that no longer exist are dropped; otherwise the script
     * would offer an item ox_inventory does not know. `ItemInPack` stays: without it the pack is useless, it is
     * checked on save.
     */
    fun generateSmoke(items: List<ItemDefinition>, includeDrafts: Boolean): String {
        val all = filterAndSort(items, includeDrafts)
        val known = all.associateBy { it.name }
        val sb = StringBuilder(header)
        sb.append("Config = Config or {}\n")
        for (cat in SmokeCategory.entries) {
            val list = all.filter { it.smokeCategory == cat }
            if (list.isEmpty()) {
                sb.append("Config.").append(cat.luaTable).append(" = {}\n")
                continue
            }
            sb.append("Config.").append(cat.luaTable).append(" = {\n")
            for (item in list) {
                val preset = SmokeDefaults.of(cat, item.smokeType)!!
                sb.append("\t[").append(luaStr(item.name)).append("] = {\n")
                smokeFields(item, cat, preset, known).forEach { sb.append("\t\t").append(it).append("\n") }
                val lua = item.smokeLua?.takeIf { it.isNotBlank() }
                    ?.also { requireLuaData(UiMessage("inventory.check.field.smoke"), it, UiMessage("inventory.check.where.item", item.name)) }
                    ?: preset.lua
                indentRaw(lua, "\t\t").forEach { sb.append(it).append("\n") }
                sb.append("\t},\n")
            }
            sb.append("}\n")
        }
        return sb.toString()
    }

    private fun smokeFields(
        item: ItemDefinition,
        cat: SmokeCategory,
        p: SmokeDefaults.SmokePreset,
        known: Map<String, ItemDefinition>,
    ): List<String> {
        val prop = item.smokeProp ?: p.prop
        return when (cat) {
            SmokeCategory.SMOKING_ITEM -> {
                val type = item.smokeType ?: p.key
                val lighter = type == "NEED_LIGHTER"
                val out = mutableListOf("Type = ${luaStr(type)},")
                val light = if (!lighter) null else item.smokePropAlt ?: if (item.smokeProp == null) p.propAlt else null
                out += "Prop = { Default = ${luaStr(prop ?: "")}" + (light?.let { ", Light = ${luaStr(it)}" } ?: "") + " },"
                val setting = mutableListOf("Size = ${luaNum(item.smokeSize ?: p.size ?: 1.0)}")
                if (lighter) {
                    (item.smokeBurnAmount ?: p.burnAmount)?.let { setting += "Remove = ${luaNum(it)}" }
                    (item.smokeBurnSeconds ?: p.burnSeconds)?.let { setting += "Time = $it" }
                }
                out += "Setting = { ${setting.joinToString(", ")} },"
                val status = listOfNotNull(
                    item.smokeArmor?.let { "ARMOR = $it" },
                    item.smokeStress?.let { "STRESS = $it" },
                    item.smokeHigh?.let { "HIGH = $it" },
                )
                out += "AfterExhale = {"
                out += "\tExhaleTime = { min = ${item.smokeExhaleMin ?: p.exhaleMin ?: 1}, max = ${item.smokeExhaleMax ?: p.exhaleMax ?: 1} },"
                out += "\tRemoveAfterExhale = ${luaNum(item.smokeExhaleAmount ?: p.exhaleAmount ?: 1.0)},"
                out += "\tExhaleEffect = { enable = ${item.smokeScreenEffect}, intensity = ${item.smokeScreenIntensity ?: p.screenIntensity ?: 60}, " +
                    "effect = ${item.smokeScreenFx?.takeIf { it.isNotBlank() }?.let { luaStr(it) } ?: "false"} },"
                out += "\tShakeCam = ${item.smokeShakeCam},"
                out += "\tCoughChance = ${item.smokeCoughChance ?: "false"},"
                out += "\tStatus = { ${status.joinToString(", ")} },".replace("{  }", "{}")
                out += "},"
                if (type == "BONG" || type == "VAPE") {
                    val allowed = rows(item.smokeAllowedItems).mapNotNull { line ->
                        val parts = line.split("|").map { it.trim() }
                        val target = known[parts[0]] ?: return@mapNotNull null
                        val label = parts.getOrNull(1)?.takeIf { it.isNotBlank() } ?: target.label.ifBlank { target.name }
                        "\t[${luaStr(target.name)}] = { label = ${luaStr(label)} },"
                    }
                    if (allowed.isEmpty()) out += "AllowedItems = {}," else { out += "AllowedItems = {"; out += allowed; out += "}," }
                }
                out
            }
            SmokeCategory.CIGARETTE_PACK -> listOf(
                "Prop = { Default = ${luaStr(prop ?: "")} },",
                "Quantity = ${item.smokeQuantity ?: p.quantity ?: 1},",
                "ItemInPack = ${luaStr(item.smokeItemInPack ?: "")},",
            )
            SmokeCategory.LIGHTER -> listOf(
                "Prop = { Default = ${luaStr(prop ?: "")} },",
                "Remove_Durability = { min = ${item.smokeDurabilityMin ?: p.durabilityMin ?: 0}, max = ${item.smokeDurabilityMax ?: p.durabilityMax ?: 0} },",
            )
            SmokeCategory.ROLLING_PAPER -> {
                val out = mutableListOf(
                    "Quantity = ${item.smokeQuantity ?: p.quantity ?: 1},",
                    "Prop = { Paper = ${luaStr(prop ?: "")}, Weed = ${luaStr(item.smokePropAlt ?: p.propAlt ?: "")} },",
                )
                val rolling = rows(item.smokeRollingItems).mapNotNull { line ->
                    val parts = line.split("|").map { it.trim() }
                    val bud = known[parts[0]] ?: return@mapNotNull null
                    val joint = parts.getOrNull(1)?.let { known[it] } ?: return@mapNotNull null
                    "\t[${luaStr(bud.name)}] = { joint = ${luaStr(joint.name)} },"
                }
                if (rolling.isEmpty()) out += "RollingItems = {}," else { out += "RollingItems = {"; out += rolling; out += "}," }
                out
            }
        }
    }

    /** Integer without `.0` (like the hand-written config), otherwise decimal. */
    private fun luaNum(v: Double): String =
        if (v % 1.0 == 0.0 && kotlin.math.abs(v) < 1e15) v.toLong().toString() else v.toString()

    /** Target: `ox_inventory/data/shops.lua` ([ShopLuaGenerator]). */
    fun generateShops(
        shops: List<ShopDefinition>,
        itemsByShopId: Map<Long, List<ShopItem>>,
        includeDrafts: Boolean,
    ): String = ShopLuaGenerator.generateShops(shops, itemsByShopId, includeDrafts)

    /** Target: config of the sell script (path per server, `InventoryFile.SELLSHOPS`) ([ShopLuaGenerator]). */
    fun generateSellShops(
        shops: List<SellShop>,
        itemsByShopId: Map<Long, List<SellItem>>,
        includeDrafts: Boolean,
        catalogPrices: CatalogSellPrices? = null,
    ): String = ShopLuaGenerator.generateSellShops(shops, itemsByShopId, includeDrafts, catalogPrices)

    /** Target: config of the crafting script (path per server, `InventoryFile.CRAFTING`) ([ShopLuaGenerator]). */
    fun generateCrafting(
        categories: List<CraftCategory>,
        recipes: List<CraftRecipe>,
        ingredientsByRecipeId: Map<Long, List<CraftIngredient>>,
        workbenches: List<CraftWorkbench>,
        includeDrafts: Boolean,
    ): String = ShopLuaGenerator.generateCrafting(categories, recipes, ingredientsByRecipeId, workbenches, includeDrafts)

    /** For the garage configs: the same building blocks as here ([LuaText]). */
    internal fun rows(text: String?): List<String> = LuaText.rows(text)
    internal fun tok(s: String?): String = LuaText.tok(s)
    internal fun luaStr(value: String): String = LuaText.luaStr(value)
    internal fun indentRaw(raw: String, indent: String): List<String> = LuaText.indentRaw(raw, indent)
    internal fun vector3Of(parts: List<String>): String = LuaText.vector3Of(parts)
    internal fun vector4Of(parts: List<String>): String = LuaText.vector4Of(parts)

    private fun filterAndSort(items: List<ItemDefinition>, includeDrafts: Boolean): List<ItemDefinition> =
        items.filter { includeDrafts || it.publishState == PublishState.PUBLISHED }
            .filter { it.name.isNotBlank() }
            .sortedBy { it.name }

    /**
     * Checks for values that go **unwrapped** into the Lua (number tokens, data blocks). In the companion because
     * the services call them on save with the same rules the generator uses; two versions would drift apart.
     *
     * The configs load as `shared_script` or via `lib.load` in the server Lua state; code slipping through here runs
     * there with `os`, `io`, `ExecuteCommand` and `exports.oxmysql`.
     */
    companion object {
        /**
         * Helper in front of the guarded items of an item file (file route here, database route in
         * `te_bridge/server/items/oxfiles.lua` — keep both the same). Each item with code is compiled and run on its
         * own: a syntax or runtime error leaves out only that item, prints it in the console of the server or client
         * and tells te_bridge on the server (event `te_bridge:itemCodeError`, shown on the item page).
         */
        val GUARD = """
            -- Items with code: each in its own guarded block. A broken item is left out and named in the console.
            local function guarded(name, base, source)
            	local chunk, err = load('return {\n' .. source .. '\n}', '@item:' .. name, 't', _ENV)
            	local ok, extra = chunk ~= nil, err
            	if chunk then ok, extra = pcall(chunk) end
            	if not ok or type(extra) ~= 'table' then
            		print(('^1[te_bridge] item "%s" is switched off, its code does not load: %s^0'):format(name, tostring(extra)))
            		if type(IsDuplicityVersion) == 'function' and IsDuplicityVersion() and type(TriggerEvent) == 'function' then
            			TriggerEvent('te_bridge:itemCodeError', name, tostring(extra))
            		end
            		return
            	end
            	local item = base or {}
            	for key, value in pairs(extra) do
            		if type(value) == 'table' and type(item[key]) == 'table' then
            			for k, v in pairs(value) do item[key][k] = v end
            		else
            			item[key] = value
            		end
            	end
            	items[name] = item
            end
        """.trimIndent() + "\n"

        /** Columns of a coordinate (X/Y/Z). */
        private const val COORD_COLUMNS = 3

        /** Columns of a target zone: X/Y/Z, length, width, heading, minZ, maxZ, distance. */
        private const val TARGET_ZONE_COLUMNS = 9

        /** Lua number as in the configs (`-262.9`, `315`, `.5`, `1e-3`). No `+`: Lua has no unary plus. */
        val LUA_NUMBER = Regex("-?(\\d+(\\.\\d*)?|\\.\\d+)([eE][-+]?\\d+)?")

        /** Lua identifier (no keywords, see [LUA_KEYWORDS]); may stand as a bare table key. */
        internal val LUA_IDENTIFIER = Regex("[A-Za-z_][A-Za-z0-9_]*")
        internal val LUA_KEYWORDS = setOf(
            "and", "break", "do", "else", "elseif", "end", "false", "for", "function", "goto", "if", "in",
            "local", "nil", "not", "or", "repeat", "return", "then", "true", "until", "while",
        )

        /**
         * [field] with the entry it belongs to in front ("Shop “ammu”: location 1"). The generator names the entry; a
         * form shows only one and passes `null`.
         */
        fun inside(entry: UiMessage?, field: UiMessage): UiMessage =
            if (entry == null) field else UiMessage("inventory.check.inside", entry, field)

        /** Empty is allowed (the generator then writes `0` or omits the field), otherwise only [LUA_NUMBER]. */
        fun requireLuaNumber(field: UiMessage, value: String?) {
            val t = value?.trim().orEmpty()
            if (t.isEmpty()) return
            requireInput(t.matches(LUA_NUMBER)) { UiMessage("inventory.check.number", field, t) }
        }

        /** Shop: grades of the job groups, locations (X/Y/Z) and target zones (9 numbers), as [generateShops] reads them. */
        fun requireShopNumbers(entry: UiMessage?, groupsText: String?, locationsText: String?, targetsText: String?) {
            LuaText.rows(groupsText).forEach { r ->
                val p = r.split("|")
                requireLuaNumber(inside(entry, UiMessage("inventory.check.field.job-group", p[0].trim())), p.getOrNull(1))
            }
            LuaText.rows(locationsText).forEachIndexed { i, r -> requireColumns(inside(entry, UiMessage("inventory.check.field.location", (i + 1).toString())), r, COORD_COLUMNS) }
            LuaText.rows(targetsText).forEachIndexed { i, r -> requireColumns(inside(entry, UiMessage("inventory.check.field.target-zone", (i + 1).toString())), r, TARGET_ZONE_COLUMNS) }
        }

        /** Sell shop and workbench: the generator splits the **whole** text at `|` (not per line). */
        fun requireCoordNumbers(entry: UiMessage?, coordsText: String?) {
            coordsText?.takeIf { it.isNotBlank() }?.let { requireColumns(inside(entry, UiMessage("inventory.check.field.coordinate")), it, COORD_COLUMNS) }
        }

        /**
         * Checks that a Lua block is pure **data**: `name = value`, `[key] = value` and list values of numbers, strings,
         * `true`/`false`/`nil`, tables and `vec2/3/4(…)` or `vector2/3/4(…)` with numbers. No other calls, operators or
         * block comments.
         *
         * For the item blocks (anim override, devcore prop/anim, devcore_smoke) that only need `canManageItems`; a bracket
         * check alone would let `os.execute('…')` through. `\r` becomes `\n` first exactly like in [indentRaw], otherwise a
         * `--` comment ended only by `\r` would hide code from the check that `indentRaw` then moves onto its own line.
         */
        fun requireLuaData(field: UiMessage, value: String?, entry: UiMessage? = null) {
            val text = value?.takeIf { it.isNotBlank() } ?: return
            val error = LuaData.problem(text) ?: return
            throw InvalidInputException(UiMessage("inventory.check.lua.data-only", inside(entry, field), error))
        }

        internal fun requireColumns(field: UiMessage, row: String, count: Int) {
            val p = row.split("|")
            for (i in 0 until count) requireLuaNumber(field, p.getOrNull(i))
        }

        /** Same line splitting as the generator ([LuaText.rows]); for the garage checks. */
        internal fun textRows(text: String?): List<String> = LuaText.rows(text)
    }
}
