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
import de.topicelite.admin_panel.inventory.ItemOutputOptions
import de.topicelite.admin_panel.inventory.ItemRawLua
import de.topicelite.admin_panel.inventory.OxConsume
import org.springframework.stereotype.Service

/**
 * Generiert die Lua-Dateien vollständig aus den Panel-Definitionen (Single-Source: Panel).
 * Rein funktional/ohne Seiteneffekte → unit-testbar. Deterministische Sortierung nach `name`
 * für saubere Diffs. `includeDrafts=false` filtert auf PUBLISHED.
 *
 * Konsum: je Server genau eine Erweiterung (`inventory/extensions/`): über ox_inventory selbst (`client.status` in
 * der Item-Datei) oder über esx_basicneeds (eigene Datei) — beide zusammen sind gesperrt (keine Doppel-Effekte).
 */
@Service
class LuaGeneratorService {

    private val header = LuaText.HEADER

    /**
     * Standard-Anim/Prop-Position für Essen bzw. Trinken (leerer consumeAnimOverride ⇒ Default).
     * Die Werte selbst stehen in [ConsumeDefaults] — dieselben, mit denen die Items-Seite leere
     * Felder vorbelegt. Hier nur der Verweis, damit Generator und Vorbelegung nie auseinanderlaufen.
     *
     * ⚠️ Das Format muss zu esx_basicneeds passen — `client/main.lua` liest `anim.name` (NICHT
     * `clip`) und reicht `anim.settings` an `TaskPlayAnim` durch. Fehlt `settings`, läuft dort
     * `table.unpack(nil)` in einen Laufzeitfehler: der Prop bleibt am Ped kleben, `IsAnimated`
     * hängt auf `true` und der Spieler kann bis zum Reconnect gar nichts mehr konsumieren.
     *
     * Die letzten drei Zahlen in `settings` sind lockX/lockY/lockZ und werden in
     * `esx_basicneeds` zu Booleans umgewandelt (in Lua ist die Zahl 0 truthy).
     */
    private val defaultFoodAnim = ConsumeDefaults.food.animLines
    private val defaultDrinkAnim = ConsumeDefaults.drink.animLines

    /**
     * Ziel: `ox_inventory/data/te_panel_items.lua (file route)`.
     *
     * The item file of the file route. [options] per server: with `consumeViaOx` the consume fields become
     * ox_inventory's own `client.status` & Co. ([OxConsume]); raw Lua with code goes only with `allowCode`, each such
     * item then in its own guarded block ([GUARD]), so that a broken item only switches off itself. Without
     * `allowCode` the item keeps its data fields, the code stays by hand in `data/items.lua` (docs/items.md).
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
                throw IllegalArgumentException("Item '${item.name}': Raw-Lua ist kein gültiges Lua (${e.message})")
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
                // ox_inventory nutzt standardmäßig <name>.png. client.image nur bei abweichendem Dateinamen.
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
                    // Auch hier prüfen, nicht nur beim Speichern: deckt Altbestand von vor der Prüfung ab.
                    requireLuaData("Item '${item.name}': Animations-Override (esx_basicneeds)", it)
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
                requireLuaData("Item '${item.name}': Prop/Anim-Lua (devcore_needs)", raw)
                indentRaw(raw, "\t").forEach { sb.append(it).append("\n") }
            }
            sb.append("}\n")
        }
        return sb.toString()
    }

    /**
     * Ziel: `devcore_smoke/configs (RollingPapers, Lighters, CigarettePack, SmokingItems)`.
     *
     * Schreibt **alle vier** Tabellen (leere als `= {}`), damit die Panel-Datei die Hand-Config
     * vollständig ersetzt. Leere Felder kommen aus [SmokeDefaults] — außer Status (leer = keine
     * Wirkung), Husten (leer = nie) und `Prop.Light` (leer = ein Prop für vorher und nachher).
     *
     * Item-Verweise (Befüllbar mit, Knospe → Joint) auf Items, die es nicht (mehr) gibt, fallen
     * weg — das Script würde sonst ein Item anbieten, das ox_inventory nicht kennt.
     * `ItemInPack` bleibt stehen: ohne ihn ist die Schachtel nutzlos, geprüft wird er beim Speichern.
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
                    ?.also { requireLuaData("Item '${item.name}': Positionen, Partikel & Animationen (devcore_smoke)", it) }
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

    /** Ganze Zahl ohne `.0` (wie in der Hand-Config), sonst Dezimal. */
    private fun luaNum(v: Double): String =
        if (v % 1.0 == 0.0 && kotlin.math.abs(v) < 1e15) v.toLong().toString() else v.toString()

    /** Ziel: `ox_inventory/data/shops.lua` ([ShopLuaGenerator]). */
    fun generateShops(
        shops: List<ShopDefinition>,
        itemsByShopId: Map<Long, List<ShopItem>>,
        includeDrafts: Boolean,
    ): String = ShopLuaGenerator.generateShops(shops, itemsByShopId, includeDrafts)

    /** Ziel: Config des Ankauf-Skripts (Pfad je Server, `InventoryFile.SELLSHOPS`) ([ShopLuaGenerator]). */
    fun generateSellShops(
        shops: List<SellShop>,
        itemsByShopId: Map<Long, List<SellItem>>,
        includeDrafts: Boolean,
        catalogPrices: CatalogSellPrices? = null,
    ): String = ShopLuaGenerator.generateSellShops(shops, itemsByShopId, includeDrafts, catalogPrices)

    /** Ziel: Config des Crafting-Skripts (Pfad je Server, `InventoryFile.CRAFTING`) ([ShopLuaGenerator]). */
    fun generateCrafting(
        categories: List<CraftCategory>,
        recipes: List<CraftRecipe>,
        ingredientsByRecipeId: Map<Long, List<CraftIngredient>>,
        workbenches: List<CraftWorkbench>,
        includeDrafts: Boolean,
    ): String = ShopLuaGenerator.generateCrafting(categories, recipes, ingredientsByRecipeId, workbenches, includeDrafts)

    /** Für die Garagen-Configs: dieselben Bausteine wie hier ([LuaText]). */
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
     * Prüfungen für Werte, die **unverpackt** in die Lua gehen (Zahlen-Tokens, Daten-Blöcke).
     * Im Companion, weil die Services sie beim Speichern mit denselben Regeln aufrufen wie der
     * Generator beim Erzeugen — zwei Fassungen liefen irgendwann auseinander.
     *
     * Die Configs laden als `shared_script` bzw. per `lib.load` im Server-Lua-State; was hier als
     * Code durchrutscht, läuft dort mit `os`, `io`, `ExecuteCommand` und `exports.oxmysql`.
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

        /** Spalten einer Koordinate (X/Y/Z). */
        private const val COORD_COLUMNS = 3

        /** Spalten einer Target-Zone: X/Y/Z, Länge, Breite, Heading, minZ, maxZ, Distanz. */
        private const val TARGET_ZONE_COLUMNS = 9

        /** Lua-Zahl wie in den Configs (`-262.9`, `315`, `.5`, `1e-3`). Kein `+`: Lua kennt kein unäres Plus. */
        val LUA_NUMBER = Regex("-?(\\d+(\\.\\d*)?|\\.\\d+)([eE][-+]?\\d+)?")

        /** Lua-Bezeichner (ohne Schlüsselwörter, siehe [LUA_KEYWORDS]) — darf als nackter Tabellenschlüssel stehen. */
        internal val LUA_IDENTIFIER = Regex("[A-Za-z_][A-Za-z0-9_]*")
        internal val LUA_KEYWORDS = setOf(
            "and", "break", "do", "else", "elseif", "end", "false", "for", "function", "goto", "if", "in",
            "local", "nil", "not", "or", "repeat", "return", "then", "true", "until", "while",
        )

        /** Leer ist erlaubt (der Generator schreibt dann `0` bzw. lässt das Feld weg), sonst nur [LUA_NUMBER]. */
        fun requireLuaNumber(field: String, value: String?) {
            val t = value?.trim().orEmpty()
            if (t.isEmpty()) return
            require(t.matches(LUA_NUMBER)) { "$field: '$t' ist keine Zahl (erwartet z. B. -262.9 oder 315)." }
        }

        /** Shop: Grade der Job-Gruppen, Standorte (X/Y/Z) und Target-Zonen (9 Zahlen) — wie [generateShops] sie liest. */
        fun requireShopNumbers(wo: String, groupsText: String?, locationsText: String?, targetsText: String?) {
            LuaText.rows(groupsText).forEach { r ->
                val p = r.split("|")
                requireLuaNumber("${wo}Job-Gruppe '${p[0].trim()}' (Grade)", p.getOrNull(1))
            }
            LuaText.rows(locationsText).forEachIndexed { i, r -> requireColumns("${wo}Standort ${i + 1}", r, COORD_COLUMNS) }
            LuaText.rows(targetsText).forEachIndexed { i, r -> requireColumns("${wo}Target-Zone ${i + 1}", r, TARGET_ZONE_COLUMNS) }
        }

        /** Ankauf-Shop und Werkbank: der Generator trennt den **ganzen** Text an `|` (nicht zeilenweise). */
        fun requireCoordNumbers(wo: String, coordsText: String?) {
            coordsText?.takeIf { it.isNotBlank() }?.let { requireColumns("${wo}Koordinate", it, COORD_COLUMNS) }
        }

        /**
         * Prüft, dass ein Lua-Block reine **Daten** ist: `name = wert`, `[schlüssel] = wert` und
         * Listenwerte aus Zahlen, Strings, `true`/`false`/`nil`, Tabellen und `vec2/3/4(…)` bzw.
         * `vector2/3/4(…)` mit Zahlen. Keine anderen Aufrufe, Operatoren oder Block-Kommentare.
         *
         * Für die Item-Blöcke (Anim-Override, devcore-Prop/Anim, devcore_smoke), die nur
         * `canManageItems` brauchen. Die Klammer-Prüfung allein ließ `os.execute('…')` durch.
         * `\r` wird vorher genau wie in [indentRaw] zu `\n` — sonst versteckte ein nur mit `\r`
         * beendeter `--`-Kommentar Code vor der Prüfung, den `indentRaw` dann in eine eigene Zeile hebt.
         */
        fun requireLuaData(field: String, value: String?) {
            val text = value?.takeIf { it.isNotBlank() } ?: return
            val error = LuaData.problem(text) ?: return
            throw IllegalArgumentException(
                "$field: $error. Erlaubt sind hier nur Daten — Zahlen, Strings, true/false/nil, " +
                    "Tabellen und vec3(…); kein Code.",
            )
        }

        internal fun requireColumns(field: String, row: String, count: Int) {
            val p = row.split("|")
            for (i in 0 until count) requireLuaNumber(field, p.getOrNull(i))
        }

        /** Dieselbe Zeilen-Zerlegung wie im Generator ([LuaText.rows]); für die Garagen-Prüfungen. */
        internal fun textRows(text: String?): List<String> = LuaText.rows(text)
    }
}
