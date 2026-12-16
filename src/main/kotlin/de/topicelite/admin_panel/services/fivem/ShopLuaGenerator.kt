package de.topicelite.admin_panel.services.fivem

import de.topicelite.admin_panel.entities.CraftCategory
import de.topicelite.admin_panel.entities.CraftIngredient
import de.topicelite.admin_panel.entities.CraftRecipe
import de.topicelite.admin_panel.entities.CraftWorkbench
import de.topicelite.admin_panel.entities.SellItem
import de.topicelite.admin_panel.entities.SellShop
import de.topicelite.admin_panel.entities.ShopDefinition
import de.topicelite.admin_panel.entities.ShopItem
import de.topicelite.admin_panel.enums.PublishState
import de.topicelite.admin_panel.enums.SellCurrency
import de.topicelite.admin_panel.services.fivem.LuaText.HEADER
import de.topicelite.admin_panel.services.fivem.LuaText.indentRaw
import de.topicelite.admin_panel.services.fivem.LuaText.luaStr
import de.topicelite.admin_panel.services.fivem.LuaText.rows
import de.topicelite.admin_panel.services.fivem.LuaText.tok
import de.topicelite.admin_panel.services.fivem.LuaText.vec3Of

/**
 * Erzeugt die Configs der Shops (`ox_inventory`), Ankauf-Shops und des Craftings (eigene Skripte, Pfad je
 * Server über `ItemFilePaths`). Rein funktional wie [LuaGeneratorService], der hierher weiterreicht.
 */
internal object ShopLuaGenerator {

    /** Ziel: `ox_inventory/data/shops.lua`. */
    fun generateShops(
        shops: List<ShopDefinition>,
        itemsByShopId: Map<Long, List<ShopItem>>,
        includeDrafts: Boolean,
    ): String {
        val filtered = shops
            .filter { includeDrafts || it.publishState == PublishState.PUBLISHED }
            .filter { it.shopKey.isNotBlank() }
            .sortedBy { it.shopKey }
        if (filtered.isEmpty()) return HEADER + "return {}\n"

        val sb = StringBuilder(HEADER)
        sb.append("return {\n")
        for (shop in filtered) {
            // Vorab, damit die Meldung den Shop nennt — tok() selbst weiß nicht, wo es steht.
            LuaGeneratorService.requireShopNumbers("Shop '${shop.shopKey}': ", shop.groupsText, shop.locationsText, shop.targetsText)
            sb.append("\t[").append(luaStr(shop.shopKey)).append("] = {\n")
            sb.append("\t\tname = ").append(luaStr(shop.label)).append(",\n")
            if (shop.blipId != null) {
                sb.append("\t\tblip = { id = ").append(shop.blipId)
                shop.blipColour?.let { sb.append(", colour = ").append(it) }
                shop.blipScale?.let { sb.append(", scale = ").append(it) }
                sb.append(" },\n")
            }
            appendGroups(sb, shop.groupsText)
            appendLocations(sb, shop.locationsText)
            appendTargets(sb, shop.targetsText)
            rows(shop.modelText).takeIf { it.isNotEmpty() }?.let { md ->
                sb.append("\t\tmodel = { ").append(md.joinToString(", ") { luaStr(it.trim()) }).append(" },\n")
            }
            appendInventory(sb, itemsByShopId[shop.id].orEmpty())
            shop.rawLua?.takeIf { it.isNotBlank() }?.let { raw ->
                indentRaw(raw, "\t\t").forEach { sb.append(it).append("\n") }
            }
            sb.append("\t},\n")
        }
        sb.append("}\n")
        return sb.toString()
    }

    /** `job|grade` je Zeile → `groups = { ['job'] = grade }`. */
    private fun appendGroups(sb: StringBuilder, groupsText: String?) {
        val groups = rows(groupsText).takeIf { it.isNotEmpty() } ?: return
        sb.append("\t\tgroups = {\n")
        for (r in groups) {
            val p = r.split("|")
            sb.append("\t\t\t[").append(luaStr(p[0].trim())).append("] = ").append(tok(p.getOrNull(1))).append(",\n")
        }
        sb.append("\t\t},\n")
    }

    /** `x|y|z` je Zeile → `locations = { vec3(…) }`. */
    private fun appendLocations(sb: StringBuilder, locationsText: String?) {
        val locations = rows(locationsText).takeIf { it.isNotEmpty() } ?: return
        sb.append("\t\tlocations = {\n")
        for (r in locations) sb.append("\t\t\t").append(vec3Of(r.split("|"))).append(",\n")
        sb.append("\t\t},\n")
    }

    /** `x|y|z|length|width|heading|minZ|maxZ|distance` je Zeile → Target-Zonen. */
    private fun appendTargets(sb: StringBuilder, targetsText: String?) {
        val targets = rows(targetsText).takeIf { it.isNotEmpty() } ?: return
        sb.append("\t\ttargets = {\n")
        for (r in targets) {
            val p = r.split("|").map { it.trim() }
            sb.append("\t\t\t{ loc = ").append(vec3Of(p))
                .append(", length = ").append(tok(p.getOrNull(3)))
                .append(", width = ").append(tok(p.getOrNull(4)))
                .append(", heading = ").append(tok(p.getOrNull(5)))
                .append(", minZ = ").append(tok(p.getOrNull(6)))
                .append(", maxZ = ").append(tok(p.getOrNull(7)))
                .append(", distance = ").append(tok(p.getOrNull(8)))
                .append(" },\n")
        }
        sb.append("\t\t},\n")
    }

    private fun appendInventory(sb: StringBuilder, items: List<ShopItem>) {
        sb.append("\t\tinventory = {\n")
        for (item in items) {
            if (item.itemName.isBlank()) continue
            sb.append("\t\t\t{ name = ").append(luaStr(item.itemName))
                .append(", price = ").append(item.price)
            item.grade?.let { sb.append(", grade = ").append(it) }
            luaMetadata(item.metadataText)?.let { sb.append(", metadata = ").append(it) }
            item.extraLua?.takeIf { it.isNotBlank() }?.let { sb.append(", ").append(it.trim().trimEnd(',')) }
            sb.append(" },\n")
        }
        sb.append("\t\t},\n")
    }

    /**
     * Ziel: Config des Ankauf-Skripts (`Config.Shops`).
     *
     * [catalogPrices] `null` = eingetragene Preise. Sonst bekommt jede Zeile ihren Katalog-Schlüssel
     * `key = 'sellitems.<shop>.<item>'`, und `price` ist der wirksame Katalogwert, falls der Katalog den
     * Schlüssel kennt — das Ankauf-Skript kommt so mit und ohne Preisabfrage beim Wirtschafts-Skript auf
     * denselben Betrag.
     */
    fun generateSellShops(
        shops: List<SellShop>,
        itemsByShopId: Map<Long, List<SellItem>>,
        includeDrafts: Boolean,
        catalogPrices: CatalogSellPrices? = null,
    ): String {
        val filtered = shops
            .filter { includeDrafts || it.publishState == PublishState.PUBLISHED }
            .filter { it.sellKey.isNotBlank() }
            .sortedBy { it.sortOrder }
        val sb = StringBuilder(HEADER)
        sb.append("Config = Config or {}\n")
        if (filtered.isEmpty()) return sb.append("Config.Shops = {}\n").toString()
        sb.append("Config.Shops = {\n")
        for (shop in filtered) {
            LuaGeneratorService.requireCoordNumbers("Ankauf-Shop '${shop.sellKey}': ", shop.coordsText)
            sb.append("\t{\n")
            sb.append("\t\tid = ").append(luaStr(shop.sellKey)).append(",\n")
            sb.append("\t\tlabel = ").append(luaStr(shop.label)).append(",\n")
            shop.ped?.takeIf { it.isNotBlank() }?.let { sb.append("\t\tped = ").append(luaStr(it)).append(",\n") }
            shop.coordsText?.takeIf { it.isNotBlank() }?.let { sb.append("\t\tcoords = ").append(vec3Of(it.split("|"))).append(",\n") }
            shop.heading?.let { sb.append("\t\theading = ").append(it).append(",\n") }
            shop.scenario?.takeIf { it.isNotBlank() }?.let { sb.append("\t\tscenario = ").append(luaStr(it)).append(",\n") }
            sb.append("\t\tuseBlip = ").append(shop.useBlip).append(",\n")
            if (shop.blipSprite != null || shop.blipColor != null || shop.blipScale != null || !shop.blipName.isNullOrBlank()) {
                sb.append("\t\tblip = {")
                val parts = mutableListOf<String>()
                shop.blipSprite?.let { parts += " sprite = $it" }
                shop.blipColor?.let { parts += " color = $it" }
                shop.blipScale?.let { parts += " scale = $it" }
                shop.blipName?.takeIf { it.isNotBlank() }?.let { parts += " name = ${luaStr(it)}" }
                sb.append(parts.joinToString(",")).append(" },\n")
            } else {
                sb.append("\t\tblip = {},\n")
            }
            sb.append("\t\tcurrency = ").append(luaStr(SellCurrency.of(shop.currency).lua)).append(",\n")
            sb.append("\t\titems = {\n")
            for (item in itemsByShopId[shop.id].orEmpty()) {
                if (item.itemName.isBlank()) continue
                if (catalogPrices == null) {
                    sb.append("\t\t\t{ name = ").append(luaStr(item.itemName))
                        .append(", price = ").append(item.price).append(" },\n")
                } else {
                    val key = catalogPrices.keyOf(shop.sellKey, item.itemName)
                    sb.append("\t\t\t{ name = ").append(luaStr(item.itemName))
                        .append(", price = ").append(catalogPrices.prices[key] ?: item.price)
                        .append(", key = ").append(luaStr(key)).append(" },\n")
                }
            }
            sb.append("\t\t},\n")
            shop.rawLua?.takeIf { it.isNotBlank() }?.let { raw ->
                indentRaw(raw, "\t\t").forEach { sb.append(it).append("\n") }
            }
            sb.append("\t},\n")
        }
        sb.append("}\n")
        return sb.toString()
    }

    /** Ziel: Config des Crafting-Skripts (`Config.Categories/Recipes/Workbenches`). */
    fun generateCrafting(
        categories: List<CraftCategory>,
        recipes: List<CraftRecipe>,
        ingredientsByRecipeId: Map<Long, List<CraftIngredient>>,
        workbenches: List<CraftWorkbench>,
        includeDrafts: Boolean,
    ): String {
        val cats = categories
            .filter { includeDrafts || it.publishState == PublishState.PUBLISHED }
            .filter { it.catKey.isNotBlank() }
            .sortedBy { it.sortOrder }
        val recs = recipes
            .filter { includeDrafts || it.publishState == PublishState.PUBLISHED }
            .filter { it.itemName.isNotBlank() && it.categoryKey.isNotBlank() }
            .sortedBy { it.sortOrder }

        val sb = StringBuilder(HEADER)
        sb.append("Config = Config or {}\n\n")

        sb.append("Config.Categories = {\n")
        for (cat in cats) {
            sb.append("\t[").append(luaStr(cat.catKey)).append("] = { Label = ")
                .append(luaStr(cat.label)).append(", Jobs = {} },\n")
        }
        sb.append("}\n\n")

        sb.append("Config.Recipes = {\n")
        for (rec in recs) {
            sb.append("\t{\n")
            sb.append("\t\tItemName = ").append(luaStr(rec.itemName)).append(",\n")
            sb.append("\t\tLabel = ").append(luaStr(rec.label)).append(",\n")
            sb.append("\t\tCategory = ").append(luaStr(rec.categoryKey)).append(",\n")
            rec.amount?.let { sb.append("\t\tAmount = ").append(it).append(",\n") }
            if (rec.amountMin != null || rec.amountMax != null) {
                sb.append("\t\tAmountRange = { min = ").append(rec.amountMin ?: 0)
                    .append(", max = ").append(rec.amountMax ?: 0).append(" },\n")
            }
            rec.time?.let { sb.append("\t\tTime = ").append(it).append(",\n") }
            rec.successRate?.let { sb.append("\t\tSuccessRate = ").append(it).append(",\n") }
            sb.append("\t\tIngredients = {\n")
            for (ing in ingredientsByRecipeId[rec.id].orEmpty()) {
                if (ing.itemName.isBlank()) continue
                sb.append("\t\t\t[").append(luaStr(ing.itemName)).append("] = ")
                    .append(ing.count).append(",\n")
            }
            sb.append("\t\t},\n")
            sb.append("\t},\n")
        }
        sb.append("}\n\n")

        val wbs = workbenches
            .filter { includeDrafts || it.publishState == PublishState.PUBLISHED }
            .filter { it.label.isNotBlank() }
            .sortedBy { it.sortOrder }
        sb.append("Config.Workbenches = {\n")
        for (wb in wbs) {
            LuaGeneratorService.requireCoordNumbers("Werkbank '${wb.label}': ", wb.coordsText)
            sb.append("\t{\n")
            sb.append("\t\tlabel = ").append(luaStr(wb.label)).append(",\n")
            wb.coordsText?.takeIf { it.isNotBlank() }?.let {
                sb.append("\t\tcoords = ").append(vec3Of(it.split("|"))).append(",\n")
            }
            sb.append("\t\tjobs = { ").append(rows(wb.jobsText).joinToString(", ") { luaStr(it) }).append(" },\n")
            sb.append("\t\tcategories = { ").append(rows(wb.categoriesText).joinToString(", ") { luaStr(it) }).append(" },\n")
            sb.append("\t\tnoCrime = ").append(wb.noCrime).append(",\n")
            sb.append("\t\tnoState = ").append(wb.noState).append(",\n")
            sb.append("\t\tblacklisted = {},\n")
            sb.append("\t},\n")
        }
        sb.append("}\n")
        return sb.toString()
    }

    /**
     * `registered=true; serial=PD` -> `{ registered = true, serial = 'PD' }`.
     * Trennt an `;` (und Zeilenumbrüchen), Schlüssel/Wert am **ersten** `=`. Gibt `null` zurück,
     * wenn nichts Verwertbares drinsteht — dann schreibt der Generator gar kein `metadata`.
     */
    private fun luaMetadata(text: String?): String? {
        val pairs = (text ?: "").split(";", "\n").mapNotNull { entry ->
            val trimmed = entry.trim()
            val sep = trimmed.indexOf('=')
            if (sep <= 0) return@mapNotNull null
            val key = trimmed.substring(0, sep).trim()
            val value = trimmed.substring(sep + 1).trim()
            if (key.isBlank() || value.isBlank()) null else "${luaKey(key)} = ${luaValue(value)}"
        }
        return pairs.takeIf { it.isNotEmpty() }?.joinToString(", ", "{ ", " }")
    }

    /**
     * Gültiger Bezeichner -> `key`, sonst `['key']` (Lua erlaubt beides). Lua-Schlüsselwörter sind
     * keine Bezeichner: `{ end = 1 }` wäre ein Syntaxfehler und die ganze shops.lua lüde nicht.
     */
    private fun luaKey(key: String): String =
        if (key.matches(LuaGeneratorService.LUA_IDENTIFIER) && key !in LuaGeneratorService.LUA_KEYWORDS) key else "[${luaStr(key)}]"

    /**
     * Typ eines metadata-Werts: `true`/`false` und Zahlen bleiben Literale, alles andere wird
     * String. Bereits quotierte Eingaben werden entquotet und sauber neu escaped — sonst stünde
     * bei `serial='PD'` am Ende `'\'PD\''` in der Lua.
     * Zahl heißt [LuaGeneratorService.LUA_NUMBER], nicht `toDoubleOrNull()`: das nimmt auch `+5`, `1d`, `NaN`, `Infinity`
     * und Hex-Floats an — unverpackt in der Lua ein Syntaxfehler bzw. ein Zugriff auf eine globale Variable.
     */
    private fun luaValue(raw: String): String = when {
        raw.equals("true", ignoreCase = true) || raw.equals("false", ignoreCase = true) -> raw.lowercase()
        raw.matches(LuaGeneratorService.LUA_NUMBER) -> raw
        raw.length >= 2 && (raw.startsWith("'") && raw.endsWith("'") || raw.startsWith("\"") && raw.endsWith("\"")) ->
            luaStr(raw.substring(1, raw.length - 1))
        else -> luaStr(raw)
    }
}
