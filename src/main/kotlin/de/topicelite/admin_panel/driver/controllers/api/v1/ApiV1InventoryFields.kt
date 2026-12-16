package de.topicelite.admin_panel.driver.controllers.api.v1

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
import de.topicelite.admin_panel.enums.SellCurrency
import de.topicelite.admin_panel.enums.SmokeCategory
import de.topicelite.admin_panel.services.apitoken.ApiPrincipal
import de.topicelite.admin_panel.services.apitoken.ApiRequestException
import de.topicelite.admin_panel.services.fivem.ItemForm
import de.topicelite.admin_panel.services.fivem.RecipeForm
import de.topicelite.admin_panel.services.fivem.SellForm
import de.topicelite.admin_panel.services.fivem.ShopForm

/**
 * Inventar per Token (`docs/api.md#inventory`): JSON-Rumpf ⇄ dieselben Formular-Objekte, die
 * auch die Browser-Controller an `ItemDefinitionService`/`ShopCraftingService` geben. Die fachlichen Prüfungen
 * (Namensregel, Klammern, Daten-Lua, Zahlen, Item-Verweise) laufen danach unverändert im Service.
 *
 * Hier nur, was der Browser über die Form-Felder sicherstellt: Typen, Pflichtfelder, unbekannte Felder und die
 * Zeilen der Zeilen-Editoren (`|` trennt die Spalten, ein Zeilenumbruch die Zeilen — beides darf in keinem Wert stehen).
 *
 * **PATCH** = gespeicherte Werte ([itemValues] usw.) + Rumpf, danach wie POST. So gilt für beide derselbe Weg.
 * Raw-Lua steht in den Werten nur mit dem Recht, ohne bleibt es im Service unangetastet.
 */
object ApiV1InventoryFields {

    val ITEM_FIELDS: Set<String> = linkedSetOf(
        "name", "label", "weight", "stackable", "closeOnUse", "description", "degradeMinutes", "rawLua",
        "consumable", "consumeType", "consumeStatus", "consumeProp", "consumeRemove", "consumeAnimOverride",
        "devcoreEnabled", "devcoreType", "devcoreSize", "devcoreStatus", "devcoreAlcohol", "devcoreStress",
        "devcoreBiteMin", "devcoreBiteMax", "devcorePropAnimLua",
        "smokeCategory", "smokeType", "smokeProp", "smokePropAlt", "smokeSize", "smokeBurnAmount", "smokeBurnSeconds",
        "smokeExhaleMin", "smokeExhaleMax", "smokeExhaleAmount", "smokeScreenEffect", "smokeScreenIntensity",
        "smokeScreenFx", "smokeShakeCam", "smokeCoughChance", "smokeStress", "smokeArmor", "smokeHigh",
        "smokeAllowedItems", "smokeQuantity", "smokeItemInPack", "smokeDurabilityMin", "smokeDurabilityMax",
        "smokeRollingItems", "smokeLua",
    )
    val SHOP_FIELDS: Set<String> = linkedSetOf(
        "shopKey", "label", "blipId", "blipColour", "blipScale", "groupsText", "locationsText", "targetsText",
        "modelText", "rawLua", "items",
    )
    val SELL_FIELDS: Set<String> = linkedSetOf(
        "sellKey", "label", "ped", "coordsText", "heading", "scenario", "useBlip", "currency", "blipSprite",
        "blipColor", "blipScale", "blipName", "rawLua", "items",
    )
    /** Nur für die Anfrage, nicht gespeichert: Kommentar und Bestätigung für den Wirtschafts-Katalog (wie im Browser). */
    val SELL_REQUEST_FIELDS: Set<String> = setOf("economyComment", "economyConfirmed")
    val CATEGORY_FIELDS: Set<String> = linkedSetOf("catKey", "label")
    val RECIPE_FIELDS: Set<String> = linkedSetOf(
        "categoryKey", "itemName", "label", "amount", "amountMin", "amountMax", "time", "successRate", "ingredients",
    )
    val WORKBENCH_FIELDS: Set<String> = linkedSetOf("label", "coordsText", "jobs", "categories", "noCrime", "noState")

    const val MAX_ROWS = 500
    private const val MAX_TEXT = 20_000

    fun str(body: Map<String, Any?>, field: String, required: Boolean = false): String? {
        val raw = body[field]
        val text = when (raw) {
            null -> null
            is String -> raw.trim()
            else -> throw ApiV1.invalid(field, "Text")
        }
        if (text != null && text.length > MAX_TEXT) throw ApiV1.invalid(field, "höchstens $MAX_TEXT Zeichen")
        if (text.isNullOrEmpty()) {
            if (required) throw ApiV1.invalid(field, "Pflichtfeld, darf nicht leer sein")
            return null
        }
        return text
    }

    fun int(body: Map<String, Any?>, field: String): Int? = when (val raw = body[field]) {
        null -> null
        is Number -> wholeInt(field, raw)
        else -> throw ApiV1.invalid(field, "ganze Zahl")
    }

    fun dbl(body: Map<String, Any?>, field: String): Double? = when (val raw = body[field]) {
        null -> null
        is Number -> raw.toDouble().takeIf { it.isFinite() } ?: throw ApiV1.invalid(field, "endliche Zahl")
        else -> throw ApiV1.invalid(field, "Zahl")
    }

    /** Fehlt = false, wie eine nicht angehakte Checkbox im Browser. */
    fun flag(body: Map<String, Any?>, field: String): Boolean = ApiV1.bool(body, field) ?: false

    inline fun <reified E : Enum<E>> enumOrNull(body: Map<String, Any?>, field: String): E? =
        ApiV1.enumValue<E>(body, field, required = false)

    /** Liste von Texten oder Text mit Zeilenumbrüchen → ein Eintrag je Zeile (Format der Textareas). */
    fun lines(body: Map<String, Any?>, field: String): String? {
        val entries = when (val raw = body[field]) {
            null -> return null
            is String -> raw.lines()
            is List<*> -> raw.map { (it as? String) ?: throw ApiV1.invalid(field, "Liste von Texten") }
            else -> throw ApiV1.invalid(field, "Liste von Texten oder Text mit einem Eintrag je Zeile")
        }.map { it.trim() }.filter { it.isNotEmpty() }
        entries.firstOrNull { it.contains('\n') || it.contains('\r') }?.let { throw ApiV1.invalid(field, "Eintrag mit Zeilenumbruch") }
        return entries.joinToString("\n").takeIf { it.isNotEmpty() }
    }

    private fun wholeInt(field: String, n: Number): Int {
        val d = n.toDouble()
        if (!d.isFinite() || d != Math.floor(d) || d < Int.MIN_VALUE || d > Int.MAX_VALUE) {
            throw ApiV1.invalid(field, "ganze Zahl")
        }
        return d.toInt()
    }

    @Suppress("UNCHECKED_CAST")
    private fun rows(body: Map<String, Any?>, field: String, hint: String): List<Map<String, Any?>>? {
        val raw = body[field] ?: return null
        val list = raw as? List<*> ?: throw ApiV1.invalid(field, "Liste von Objekten ($hint)")
        if (list.size > MAX_ROWS) throw ApiV1.invalid(field, "höchstens $MAX_ROWS Zeilen")
        return list.mapIndexed { i, row ->
            row as? Map<String, Any?> ?: throw ApiV1.invalid("$field[$i]", "Objekt ($hint)")
        }
    }

    /** Ein Zellenwert: weder `|` (Spaltentrenner) noch Zeilenumbruch, ein Item-Name auch nicht mit `#` (Kommentar). */
    private fun cell(field: String, value: String, allowPipe: Boolean = false): String {
        if (!allowPipe && value.contains('|')) throw ApiV1.invalid(field, "darf kein „|“ enthalten (trennt die Spalten)")
        if (value.contains('\n') || value.contains('\r')) throw ApiV1.invalid(field, "darf keinen Zeilenumbruch enthalten")
        return value
    }

    private fun itemName(row: Map<String, Any?>, field: String): String {
        val name = cell(field, (row["item"] as? String)?.trim()?.takeIf { it.isNotEmpty() }
            ?: throw ApiV1.invalid(field, "Pflichtfeld, Item-Name"))
        if (name.startsWith("#")) throw ApiV1.invalid(field, "darf nicht mit „#“ beginnen")
        return name
    }

    private fun nonNegative(row: Map<String, Any?>, key: String, field: String, required: Boolean): Int? {
        val v = when (val raw = row[key]) {
            null -> if (required) throw ApiV1.invalid(field, "Pflichtfeld, ganze Zahl") else return null
            is Number -> wholeInt(field, raw)
            else -> throw ApiV1.invalid(field, "ganze Zahl")
        }
        if (v < 0) throw ApiV1.invalid(field, "darf nicht negativ sein")
        return v
    }

    /** `metadata`: Text `key=value;key2=value2` oder Objekt `{"key": "value"}` → Text wie im Browser. */
    private fun metadata(raw: Any?, field: String): String? = when (raw) {
        null -> null
        is String -> raw.trim().takeIf { it.isNotEmpty() }?.let { cell(field, it) }
        is Map<*, *> -> raw.entries.joinToString(";") { (k, v) ->
            val key = (k as? String)?.trim()?.takeIf { it.isNotEmpty() && !it.contains('=') && !it.contains(';') }
                ?: throw ApiV1.invalid(field, "Schlüssel ohne „=“ und „;“")
            val value = when (v) {
                is String, is Number, is Boolean -> v.toString()
                else -> throw ApiV1.invalid("$field.$key", "Text, Zahl oder true/false")
            }
            if (value.contains(';')) throw ApiV1.invalid("$field.$key", "darf kein „;“ enthalten")
            cell("$field.$key", "$key=$value")
        }.takeIf { it.isNotEmpty() }
        else -> throw ApiV1.invalid(field, "Text key=value;… oder Objekt")
    }

    private val SHOP_ROW_FIELDS = setOf("item", "price", "grade", "metadata", "extraLua")
    private val PRICE_ROW_FIELDS = setOf("item", "price")
    private val INGREDIENT_ROW_FIELDS = setOf("item", "count")

    /** Shop-Zeilen → `name|preis|grade|metadata|rest-lua` (`ShopLineFormat.shopItems`, `parseLines(…, 5)`). */
    fun shopItemsText(body: Map<String, Any?>): String? = rows(body, "items", "item, price, grade?, metadata?, extraLua?")
        ?.mapIndexed { i, row ->
            val f = "items[$i]"
            ApiV1.rejectUnknown(row, SHOP_ROW_FIELDS)
            listOf(
                itemName(row, "$f.item"),
                nonNegative(row, "price", "$f.price", required = true).toString(),
                int(row, "grade")?.toString() ?: "",
                metadata(row["metadata"], "$f.metadata") ?: "",
                // Rest-Spalte: `|` bleibt erlaubt (parseLines mit limit 5), ein Zeilenumbruch nicht
                str(row, "extraLua")?.let { cell("$f.extraLua", it, allowPipe = true) } ?: "",
            ).dropLastWhile { it.isBlank() }.joinToString("|")
        }?.joinToString("\n")

    /** Zusatz-Lua der Zeilen in [itemsText] (5. Spalte), für die Rechte-Prüfung vor dem Speichern. */
    fun shopExtras(itemsText: String): List<String> =
        itemsText.lines().mapNotNull { it.split("|", limit = 5).getOrNull(4)?.trim()?.takeIf(String::isNotBlank) }

    fun sellItemsText(body: Map<String, Any?>): String? = rows(body, "items", "item, price")
        ?.mapIndexed { i, row ->
            ApiV1.rejectUnknown(row, PRICE_ROW_FIELDS)
            "${itemName(row, "items[$i].item")}|${nonNegative(row, "price", "items[$i].price", required = true)}"
        }?.joinToString("\n")

    fun ingredientsText(body: Map<String, Any?>): String? = rows(body, "ingredients", "item, count")
        ?.mapIndexed { i, row ->
            ApiV1.rejectUnknown(row, INGREDIENT_ROW_FIELDS)
            "${itemName(row, "ingredients[$i].item")}|${nonNegative(row, "count", "ingredients[$i].count", required = true)}"
        }?.joinToString("\n")

    fun itemForm(b: Map<String, Any?>): ItemForm = ItemForm(
        name = str(b, "name", required = true)!!,
        label = str(b, "label", required = true)!!,
        weight = int(b, "weight") ?: 0,
        stackable = flag(b, "stackable"),
        closeOnUse = flag(b, "closeOnUse"),
        description = str(b, "description"),
        degradeMinutes = int(b, "degradeMinutes"),
        rawLua = str(b, "rawLua"),
        consumable = flag(b, "consumable"),
        consumeType = enumOrNull<ConsumeType>(b, "consumeType"),
        consumeStatus = int(b, "consumeStatus"),
        consumeProp = str(b, "consumeProp"),
        consumeRemove = flag(b, "consumeRemove"),
        consumeAnimOverride = str(b, "consumeAnimOverride"),
        devcoreEnabled = flag(b, "devcoreEnabled"),
        devcoreType = str(b, "devcoreType"),
        devcoreSize = int(b, "devcoreSize"),
        devcoreStatus = int(b, "devcoreStatus"),
        devcoreAlcohol = dbl(b, "devcoreAlcohol"),
        devcoreStress = int(b, "devcoreStress"),
        devcoreBiteMin = int(b, "devcoreBiteMin"),
        devcoreBiteMax = int(b, "devcoreBiteMax"),
        devcorePropAnimLua = str(b, "devcorePropAnimLua"),
        smokeCategory = enumOrNull<SmokeCategory>(b, "smokeCategory"),
        smokeType = str(b, "smokeType"),
        smokeProp = str(b, "smokeProp"),
        smokePropAlt = str(b, "smokePropAlt"),
        smokeSize = dbl(b, "smokeSize"),
        smokeBurnAmount = dbl(b, "smokeBurnAmount"),
        smokeBurnSeconds = int(b, "smokeBurnSeconds"),
        smokeExhaleMin = int(b, "smokeExhaleMin"),
        smokeExhaleMax = int(b, "smokeExhaleMax"),
        smokeExhaleAmount = dbl(b, "smokeExhaleAmount"),
        smokeScreenEffect = flag(b, "smokeScreenEffect"),
        smokeScreenIntensity = int(b, "smokeScreenIntensity"),
        smokeScreenFx = str(b, "smokeScreenFx"),
        smokeShakeCam = flag(b, "smokeShakeCam"),
        smokeCoughChance = int(b, "smokeCoughChance"),
        smokeStress = int(b, "smokeStress"),
        smokeArmor = int(b, "smokeArmor"),
        smokeHigh = int(b, "smokeHigh"),
        smokeAllowedItems = lines(b, "smokeAllowedItems"),
        smokeQuantity = int(b, "smokeQuantity"),
        smokeItemInPack = str(b, "smokeItemInPack"),
        smokeDurabilityMin = int(b, "smokeDurabilityMin"),
        smokeDurabilityMax = int(b, "smokeDurabilityMax"),
        smokeRollingItems = lines(b, "smokeRollingItems"),
        smokeLua = str(b, "smokeLua"),
    )

    fun shopForm(b: Map<String, Any?>): ShopForm = ShopForm(
        shopKey = str(b, "shopKey", required = true)!!,
        label = str(b, "label", required = true)!!,
        blipId = int(b, "blipId"), blipColour = int(b, "blipColour"), blipScale = dbl(b, "blipScale"),
        groupsText = lines(b, "groupsText"), locationsText = lines(b, "locationsText"),
        targetsText = lines(b, "targetsText"), modelText = lines(b, "modelText"),
        rawLua = str(b, "rawLua"),
        itemsText = shopItemsText(b) ?: "",
    )

    fun sellForm(b: Map<String, Any?>): SellForm {
        val currency = str(b, "currency")?.let { raw ->
            SellCurrency.entries.firstOrNull { it.lua.equals(raw, ignoreCase = true) || it.name.equals(raw, ignoreCase = true) }
                ?: throw ApiV1.invalid("currency", "erlaubt: cash (Bargeld) oder black (Schwarzgeld)")
        }
        return SellForm(
            sellKey = str(b, "sellKey", required = true)!!,
            label = str(b, "label", required = true)!!,
            ped = str(b, "ped"), coordsText = str(b, "coordsText"), heading = dbl(b, "heading"),
            scenario = str(b, "scenario"), useBlip = flag(b, "useBlip"), currency = currency?.lua,
            blipSprite = int(b, "blipSprite"), blipColor = int(b, "blipColor"), blipScale = dbl(b, "blipScale"),
            blipName = str(b, "blipName"), rawLua = str(b, "rawLua"),
            itemsText = sellItemsText(b) ?: "",
        )
    }

    fun recipeForm(b: Map<String, Any?>): RecipeForm = RecipeForm(
        categoryKey = str(b, "categoryKey", required = true)!!,
        itemName = str(b, "itemName", required = true)!!,
        label = str(b, "label") ?: "",
        amount = int(b, "amount"), amountMin = int(b, "amountMin"), amountMax = int(b, "amountMax"),
        time = int(b, "time"), successRate = int(b, "successRate"),
        ingredientsText = ingredientsText(b) ?: "",
    )

    /** Schreibbare Felder eines Items. [withRawLua] = Recht `canEditItemRawLua`; ohne fehlt `rawLua`. */
    fun itemValues(i: ItemDefinition, withRawLua: Boolean): Map<String, Any?> = linkedMapOf<String, Any?>(
        "name" to i.name, "label" to i.label, "weight" to i.weight, "stackable" to i.stackable,
        "closeOnUse" to i.closeOnUse, "description" to i.description, "degradeMinutes" to i.degradeMinutes,
    ).apply {
        if (withRawLua) put("rawLua", i.rawLua)
        putAll(linkedMapOf(
            "consumable" to i.consumable, "consumeType" to i.consumeType?.name, "consumeStatus" to i.consumeStatus,
            "consumeProp" to i.consumeProp, "consumeRemove" to i.consumeRemove, "consumeAnimOverride" to i.consumeAnimOverride,
            "devcoreEnabled" to i.devcoreEnabled, "devcoreType" to i.devcoreType, "devcoreSize" to i.devcoreSize,
            "devcoreStatus" to i.devcoreStatus, "devcoreAlcohol" to i.devcoreAlcohol, "devcoreStress" to i.devcoreStress,
            "devcoreBiteMin" to i.devcoreBiteMin, "devcoreBiteMax" to i.devcoreBiteMax, "devcorePropAnimLua" to i.devcorePropAnimLua,
            "smokeCategory" to i.smokeCategory?.name, "smokeType" to i.smokeType, "smokeProp" to i.smokeProp,
            "smokePropAlt" to i.smokePropAlt, "smokeSize" to i.smokeSize, "smokeBurnAmount" to i.smokeBurnAmount,
            "smokeBurnSeconds" to i.smokeBurnSeconds, "smokeExhaleMin" to i.smokeExhaleMin, "smokeExhaleMax" to i.smokeExhaleMax,
            "smokeExhaleAmount" to i.smokeExhaleAmount, "smokeScreenEffect" to i.smokeScreenEffect,
            "smokeScreenIntensity" to i.smokeScreenIntensity, "smokeScreenFx" to i.smokeScreenFx, "smokeShakeCam" to i.smokeShakeCam,
            "smokeCoughChance" to i.smokeCoughChance, "smokeStress" to i.smokeStress, "smokeArmor" to i.smokeArmor,
            "smokeHigh" to i.smokeHigh, "smokeAllowedItems" to i.smokeAllowedItems, "smokeQuantity" to i.smokeQuantity,
            "smokeItemInPack" to i.smokeItemInPack, "smokeDurabilityMin" to i.smokeDurabilityMin,
            "smokeDurabilityMax" to i.smokeDurabilityMax, "smokeRollingItems" to i.smokeRollingItems, "smokeLua" to i.smokeLua,
        ))
    }

    fun shopRow(r: ShopItem): Map<String, Any?> = linkedMapOf<String, Any?>("item" to r.itemName, "price" to r.price).apply {
        r.grade?.let { put("grade", it) }
        r.metadataText?.let { put("metadata", it) }
        r.extraLua?.let { put("extraLua", it) }
    }

    /** [withRawLua] wie bei [itemValues]. Das Zusatz-Lua der Zeilen steht immer drin (der Browser reicht es ebenso durch). */
    fun shopValues(s: ShopDefinition, rows: List<ShopItem>, withRawLua: Boolean): Map<String, Any?> = linkedMapOf<String, Any?>(
        "shopKey" to s.shopKey, "label" to s.label, "blipId" to s.blipId, "blipColour" to s.blipColour,
        "blipScale" to s.blipScale, "groupsText" to s.groupsText, "locationsText" to s.locationsText,
        "targetsText" to s.targetsText, "modelText" to s.modelText,
    ).apply {
        if (withRawLua) put("rawLua", s.rawLua)
        put("items", rows.map(::shopRow))
    }

    fun sellValues(s: SellShop, rows: List<SellItem>, withRawLua: Boolean): Map<String, Any?> = linkedMapOf<String, Any?>(
        "sellKey" to s.sellKey, "label" to s.label, "ped" to s.ped, "coordsText" to s.coordsText, "heading" to s.heading,
        "scenario" to s.scenario, "useBlip" to s.useBlip, "currency" to SellCurrency.of(s.currency).lua,
        "blipSprite" to s.blipSprite, "blipColor" to s.blipColor, "blipScale" to s.blipScale, "blipName" to s.blipName,
    ).apply {
        if (withRawLua) put("rawLua", s.rawLua)
        put("items", rows.map { linkedMapOf("item" to it.itemName, "price" to it.price) })
    }

    fun categoryValues(c: CraftCategory): Map<String, Any?> = linkedMapOf("catKey" to c.catKey, "label" to c.label)

    fun recipeValues(r: CraftRecipe, ingredients: List<CraftIngredient>): Map<String, Any?> = linkedMapOf(
        "categoryKey" to r.categoryKey, "itemName" to r.itemName, "label" to r.label, "amount" to r.amount,
        "amountMin" to r.amountMin, "amountMax" to r.amountMax, "time" to r.time, "successRate" to r.successRate,
        "ingredients" to ingredients.map { linkedMapOf("item" to it.itemName, "count" to it.count) },
    )

    fun workbenchValues(w: CraftWorkbench): Map<String, Any?> = linkedMapOf(
        "label" to w.label, "coordsText" to w.coordsText,
        "jobs" to splitLines(w.jobsText), "categories" to splitLines(w.categoriesText),
        "noCrime" to w.noCrime, "noState" to w.noState,
    )

    fun splitLines(text: String?): List<String> =
        text?.lineSequence()?.map { it.trim() }?.filter { it.isNotEmpty() }?.toList() ?: emptyList()

    const val DRAFT_HINT = "Gespeichert als Entwurf (DRAFT), noch nicht auf dem Testserver. " +
        "Mit POST /api/v1/inventory/generate-dev schreiben, danach POST /api/v1/inventory/publish."

    /** Wie `ItemManagementController.canEditRawLua`: eigenes Recht oder Administrator. */
    fun canEditRawLua(p: ApiPrincipal): Boolean = p.permissions.canEditItemRawLua || p.administrator

    /**
     * Raw-Lua ohne Recht: der Browser blendet das Feld aus und der Service übergeht es still. Über die API gibt es
     * stattdessen eine klare 403, sonst hielte ein Aufrufer seine Änderung für gespeichert.
     */
    fun requireRawLuaRight(p: ApiPrincipal, sent: Boolean, what: String = "Raw-Lua (rawLua)") {
        if (sent && !canEditRawLua(p)) {
            throw ApiRequestException(403, "NO_PERMISSION",
                "$what braucht im Panel das Recht „Raw-Lua bearbeiten“ (canEditItemRawLua). Lass das Feld weg, dann bleibt der gespeicherte Wert stehen.")
        }
    }

    /**
     * Shop-Zeilen: ohne Recht darf nur Zusatz-Lua stehen, das vorher schon an einer Zeile des Shops stand
     * (dieselbe Regel wie `ShopCraftingService.saveShop`, hier vorab für die 403).
     */
    fun requireExtraLuaRight(p: ApiPrincipal, itemsText: String, oldExtras: List<String>) {
        if (canEditRawLua(p)) return
        val remaining = oldExtras.map { it.trim() }.toMutableList()
        shopExtras(itemsText).firstOrNull { !remaining.remove(it) }?.let {
            requireRawLuaRight(p, sent = true, what = "Neues Zusatz-Lua einer Shop-Zeile (items[].extraLua)")
        }
    }

    /** Prüfungen der Services (`require(…)`) → `422 VALIDATION_FAILED` mit derselben Meldung wie im Browser. */
    inline fun <T> validated(block: () -> T): T = try {
        block()
    } catch (e: IllegalArgumentException) {
        throw ApiRequestException(422, "VALIDATION_FAILED", e.message ?: "Ungültige Eingabe.")
    }

    fun notFound(what: String, key: Any): Nothing = throw ApiRequestException(404, "NOT_FOUND", "$what „$key“ nicht gefunden.")

    /** PATCH: gespeicherte Werte + Rumpf. Ein leerer Rumpf ändert nichts und wird abgewiesen. */
    fun merge(current: Map<String, Any?>, body: Map<String, Any?>, allowed: Set<String>): Map<String, Any?> {
        ApiV1.rejectUnknown(body, allowed)
        if (body.isEmpty()) {
            throw ApiRequestException(400, "EMPTY_BODY", "Nichts zu ändern. Erlaubt: ${allowed.sorted().joinToString(", ")}")
        }
        return current + body
    }
}
