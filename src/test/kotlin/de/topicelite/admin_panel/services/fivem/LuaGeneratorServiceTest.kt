package de.topicelite.admin_panel.services.fivem

import de.topicelite.admin_panel.entities.ItemDefinition
import de.topicelite.admin_panel.entities.ShopDefinition
import de.topicelite.admin_panel.entities.ShopItem
import de.topicelite.admin_panel.enums.ConsumeType
import de.topicelite.admin_panel.enums.PublishState
import de.topicelite.admin_panel.enums.SmokeCategory
import de.topicelite.admin_panel.inventory.ItemOutputOptions
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class LuaGeneratorServiceTest {

    private val service = LuaGeneratorService()

    private fun item(
        name: String,
        label: String = name,
        publishState: PublishState = PublishState.PUBLISHED,
        consumable: Boolean = false,
        consumeType: ConsumeType? = null,
        consumeStatus: Int? = null,
        rawLua: String? = null,
    ) = ItemDefinition(
        name = name,
        label = label,
        weight = 100,
        publishState = publishState,
        consumable = consumable,
        consumeType = consumeType,
        consumeStatus = consumeStatus,
        rawLua = rawLua,
    )

    @Test
    fun `empty list yields empty return table`() {
        val lua = service.generateOxItems(emptyList(), includeDrafts = true)
        assertContains(lua, "return {}")
    }

    @Test
    fun `empty basicneeds leaves Config Items of the resource alone`() {
        val lua = service.generateBasicneeds(emptyList(), includeDrafts = true)
        assertContains(lua, "Config.Items = Config.Items or {}")
        assertFalse(lua.contains("Config.Items = {"), "an empty table would wipe the operator's items")
    }

    @Test
    fun `basicneeds adds to Config Items instead of replacing it`() {
        // Loaded after config.lua of esx_basicneeds: bread and water of the operator must stay (DOK-005).
        val lua = service.generateBasicneeds(
            listOf(item("cola", consumable = true, consumeType = ConsumeType.DRINK, consumeStatus = 150000)),
            includeDrafts = true,
        )
        assertContains(lua, "Config.Items = Config.Items or {}")
        assertContains(lua, "Config.Items['cola'] = {")
        assertFalse(lua.contains("Config.Items = {"), "a table constructor would replace the operator's items")
        LuaSyntax.checkChunk(lua)
    }

    @Test
    fun `devcore needs adds to Config ConsumeItems instead of replacing it`() {
        val beer = item("beer").apply { devcoreEnabled = true; devcoreType = "DRINK"; devcoreAlcohol = 5.0 }
        val lua = service.generateDevcore(listOf(beer, item("phone")), includeDrafts = true)
        assertContains(lua, "Config.ConsumeItems = Config.ConsumeItems or {}")
        assertContains(lua, "Config.ConsumeItems['beer'] = {")
        assertFalse(lua.contains("Config.ConsumeItems = {"))
        assertFalse(lua.contains("'phone'"))
        LuaSyntax.checkChunk(lua)
        assertContains(service.generateDevcore(emptyList(), includeDrafts = true), "Config.ConsumeItems = Config.ConsumeItems or {}")
    }

    @Test
    fun `oxItems is deterministic and sorted by name`() {
        val lua = service.generateOxItems(
            listOf(item("water"), item("apple"), item("bread")),
            includeDrafts = true,
        )
        val posApple = lua.indexOf("['apple']")
        val posBread = lua.indexOf("['bread']")
        val posWater = lua.indexOf("['water']")
        assertTrue(posApple in 0 until posBread && posBread < posWater, "Items müssen nach name sortiert sein")
    }

    @Test
    fun `single quotes in name and label are escaped`() {
        val lua = service.generateOxItems(
            listOf(item(name = "d'ohnut", label = "D'oh Nut")),
            includeDrafts = true,
        )
        assertContains(lua, "['d\\'ohnut']")
        assertContains(lua, "label = 'D\\'oh Nut'")
    }

    @Test
    fun `includeDrafts false filters out draft items`() {
        val items = listOf(
            item("published_item", publishState = PublishState.PUBLISHED),
            item("draft_item", publishState = PublishState.DRAFT),
        )
        val prod = service.generateOxItems(items, includeDrafts = false)
        assertContains(prod, "['published_item']")
        assertFalse(prod.contains("['draft_item']"), "Draft darf in Prod-Generierung nicht erscheinen")

        val dev = service.generateOxItems(items, includeDrafts = true)
        assertContains(dev, "['draft_item']")
    }

    @Test
    fun `basicneeds only includes consumable items`() {
        val items = listOf(
            item("bread", consumable = true, consumeType = ConsumeType.FOOD, consumeStatus = 200000),
            item("phone", consumable = false),
        )
        val lua = service.generateBasicneeds(items, includeDrafts = true)
        assertContains(lua, "['bread']")
        assertContains(lua, "type = 'food'")
        assertContains(lua, "status = 200000")
        assertFalse(lua.contains("['phone']"), "Nicht-konsumierbare Items dürfen nicht in basicneeds landen")
    }

    @Test
    fun `basicneeds Default-Anim nutzt name und settings, niemals clip`() {
        // esx_basicneeds/client/main.lua liest anim.name und reicht anim.settings an
        // TaskPlayAnim durch. Mit clip und ohne settings laeuft dort table.unpack(nil)
        // in einen Laufzeitfehler und der Spieler kann bis zum Reconnect nichts mehr
        // konsumieren (Vorfall 22.08.2026).
        val items = listOf(
            item("bread", consumable = true, consumeType = ConsumeType.FOOD, consumeStatus = 200000),
            item("cola", consumable = true, consumeType = ConsumeType.DRINK, consumeStatus = 150000),
        )
        val lua = service.generateBasicneeds(items, includeDrafts = true)

        // _fp wie bei allen importierten Burger-Items (ConsumeDefaults)
        assertContains(lua, "name = 'mp_player_int_eat_burger_fp',")
        assertContains(lua, "name = 'loop_bottle',")
        assertFalse(lua.contains("clip = "), "esx_basicneeds liest anim.name, nicht anim.clip")

        // settings ist Pflicht: es wird via table.unpack an TaskPlayAnim gereicht
        val settingsCount = lua.split("settings = { 8, -8, -1, 49, 0, 0, 0, 0 },").size - 1
        assertTrue(
            settingsCount == 2,
            "jedes Item ohne Anim-Override braucht ein vollstaendiges settings (gefunden: $settingsCount)",
        )
    }

    @Test
    fun `rawLua is embedded into item definition`() {
        val lua = service.generateOxItems(
            listOf(item("radio", rawLua = "buttons = {\n\t{ label = 'An' },\n},")),
            includeDrafts = true,
        )
        assertContains(lua, "buttons = {")
        assertContains(lua, "{ label = 'An' },")
    }

    // ── Raw-Lua mit Code und Item-Erweiterungen ──────────────────────
    private val codeRaw = "client = { export = 'radio.use' },\nbuttons = { { label = 'An', action = function(slot) print(slot) end } },"

    @Test
    fun `code without permission keeps only the data part in the plain table`() {
        val lua = service.generateOxItems(listOf(item("radio", rawLua = codeRaw), item("water")), includeDrafts = true)
        assertTrue(lua.contains("return {\n"), "no guarded block without code")
        assertContains(lua, "export = 'radio.use'")
        assertFalse(lua.contains("function("), "functions never go out without the setting")
        assertFalse(lua.contains("guarded("))
        assertTrue(service.withheldCode(listOf(item("radio", rawLua = codeRaw)), ItemOutputOptions.NONE).getValue("radio") == listOf("buttons"))
    }

    @Test
    fun `code with permission goes into its own guarded block`() {
        val options = ItemOutputOptions(consumeViaOx = false, allowCode = true)
        val lua = service.generateOxItems(listOf(item("radio", rawLua = codeRaw), item("water")), includeDrafts = true, options)
        assertContains(lua, "local items = {")
        assertContains(lua, "['water'] = {")
        assertFalse(lua.contains("['radio'] = {"), "the code item is not in the plain table")
        assertContains(lua, "local function guarded(name, base, source)")
        assertContains(lua, "guarded('radio', {")
        assertContains(lua, "action = function(slot) print(slot) end")
        assertContains(lua, "pcall(chunk)")
        assertTrue(lua.trimEnd().endsWith("return items"))
        assertTrue(service.withheldCode(listOf(item("radio", rawLua = codeRaw)), options).isEmpty())
    }

    @Test
    fun `the guard of the file route is the same as the one te_bridge writes`() {
        val lua = java.io.File("te_bridge/server/items/oxfiles.lua").readText().replace("\r\n", "\n")
        val start = lua.indexOf("OxFiles.GUARD = [==[\n") + "OxFiles.GUARD = [==[\n".length
        val bridge = lua.substring(start, lua.indexOf("]==]", start))
        kotlin.test.assertEquals(bridge.trim(), LuaGeneratorService.GUARD.trim())
    }

    @Test
    fun `the long string of a guarded block survives closing brackets in the code`() {
        val options = ItemOutputOptions(consumeViaOx = false, allowCode = true)
        val lua = service.generateOxItems(listOf(item("x", rawLua = "cb = function() return t[a[1]] end,\ns = [=[x]=],")), includeDrafts = true, options)
        assertContains(lua, "[==[\ncb = function()")
        assertContains(lua, "\n]==])")
    }

    @Test
    fun `consumption through ox_inventory writes client status, anim and prop`() {
        val food = item("burger", consumable = true, consumeType = ConsumeType.FOOD, consumeStatus = 200000)
        val off = service.generateOxItems(listOf(food), includeDrafts = true)
        assertFalse(off.contains("status"), "without the extension the ox file has no consumption")

        val on = service.generateOxItems(listOf(food), includeDrafts = true, ItemOutputOptions(consumeViaOx = true, allowCode = false))
        assertContains(on, "hunger = 200000")
        assertContains(on, "mp_player_inteat@burger")
        assertContains(on, "usetime = 2500")
    }

    @Test
    fun `invalid raw Lua stops the generation with the item name`() {
        val e = assertFailsWith<IllegalArgumentException> {
            service.generateOxItems(listOf(item("broken", rawLua = "buttons = { function( }")), includeDrafts = true)
        }
        assertContains(e.message!!, "broken")
    }

    // ── Shops: grade + metadata je Inventar-Zeile ────────────────────
    private fun shop() = ShopDefinition(shopKey = "PoliceArmoury", label = "Waffenschrank", id = 1L)

    private fun shopItem(
        name: String,
        price: Int = 0,
        grade: Int? = null,
        metadataText: String? = null,
        extraLua: String? = null,
    ) = ShopItem(itemName = name, price = price, grade = grade, metadataText = metadataText, extraLua = extraLua)

    private fun shopLua(vararg items: ShopItem) =
        service.generateShops(listOf(shop()), mapOf(1L to items.toList()), includeDrafts = true)

    @Test
    fun `shop item without grade or metadata stays a plain line`() {
        val lua = shopLua(shopItem("phone", price = 500))
        assertContains(lua, "{ name = 'phone', price = 500 },")
        assertFalse(lua.contains("grade"), "Ohne Grade darf kein grade-Key entstehen")
        assertFalse(lua.contains("metadata"), "Ohne Metadata darf kein metadata-Key entstehen")
    }

    @Test
    fun `shop item renders grade and typed metadata values`() {
        val lua = shopLua(shopItem("WEAPON_PISTOL", grade = 5, metadataText = "registered=true; serial=PD"))
        assertContains(lua, "{ name = 'WEAPON_PISTOL', price = 0, grade = 5, " +
            "metadata = { registered = true, serial = 'PD' } },")
    }

    @Test
    fun `metadata keeps numbers unquoted and quotes free text`() {
        val lua = shopLua(shopItem("autowachs", price = 2500, metadataText = "label=1D - Autowachs; tier=wax_1d; stufe=3"))
        assertContains(lua, "metadata = { label = '1D - Autowachs', tier = 'wax_1d', stufe = 3 }")
    }

    @Test
    fun `already quoted metadata values are not double quoted`() {
        val lua = shopLua(shopItem("radio", metadataText = "serial='FIB'"))
        assertContains(lua, "metadata = { serial = 'FIB' }")
    }

    @Test
    fun `blank metadata pairs are skipped entirely`() {
        val lua = shopLua(shopItem("gps", grade = 1, metadataText = " ; = ; serial= "))
        assertContains(lua, "{ name = 'gps', price = 0, grade = 1 },")
        assertFalse(lua.contains("metadata"), "Leere Paare dürfen kein leeres metadata erzeugen")
    }

    @Test
    fun `metadata values Kotlin parses as numbers but Lua does not are quoted`() {
        // toDoubleOrNull() nimmt all das an — unverpackt wäre es in der Lua ein Syntaxfehler bzw. eine globale Variable
        val lua = shopLua(shopItem("radio", metadataText = "a=+5; b=1d; c=NaN; d=-Infinity; e=0x1p3; f=-2.5e3"))
        assertContains(lua, "metadata = { a = '+5', b = '1d', c = 'NaN', d = '-Infinity', e = '0x1p3', f = -2.5e3 }")
    }

    @Test
    fun `metadata keys that are Lua keywords are bracketed`() {
        val lua = shopLua(shopItem("radio", metadataText = "end=1; and=x; tier=2"))
        assertContains(lua, "metadata = { ['end'] = 1, ['and'] = 'x', tier = 2 }")
    }

    @Test
    fun `extraLua is appended after grade and metadata`() {
        val lua = shopLua(shopItem("lockpick", grade = 2, metadataText = "serial=SD", extraLua = "currency = 'black_money'"))
        assertContains(lua, "grade = 2, metadata = { serial = 'SD' }, currency = 'black_money' },")
    }


    private fun smoke(name: String, category: SmokeCategory, type: String? = null) =
        ItemDefinition(name = name, label = name, weight = 10, smokeCategory = category, smokeType = type)

    @Test
    fun `smoke writes all four tables even when empty`() {
        val lua = service.generateSmoke(emptyList(), includeDrafts = true)
        listOf("RollingPapers", "Lighters", "CigarettePack", "SmokingItems").forEach {
            assertContains(lua, "Config.$it = {}")
        }
    }

    @Test
    fun `smoke item without values falls back to preset`() {
        // Ohne Positions/Anims bricht das escrowed Script beim Benutzen ab — leer heißt Vorlage.
        val lua = service.generateSmoke(listOf(smoke("kippe", SmokeCategory.SMOKING_ITEM, "NEED_LIGHTER")), includeDrafts = true)
        assertContains(lua, "['kippe'] = {")
        assertContains(lua, "Type = 'NEED_LIGHTER',")
        assertContains(lua, "Prop = { Default = 'prop_cs_ciggy_01', Light = 'prop_cs_ciggy_01b' },")
        assertContains(lua, "Setting = { Size = 100, Remove = 0.3, Time = 3 },")
        assertContains(lua, "Positions = {")
        assertContains(lua, "Anims = {")
        // Wirkung und Husten werden NICHT vorbelegt: leer heißt keine Wirkung / nie
        assertContains(lua, "Status = {},")
        assertContains(lua, "CoughChance = false,")
    }

    @Test
    fun `smoke drops references to unknown items`() {
        val bong = smoke("bong", SmokeCategory.SMOKING_ITEM, "BONG").apply {
            smokeAllowedItems = "knospe|Gute Knospe\ngibtsnicht|Weg"
        }
        val paper = smoke("blaettchen", SmokeCategory.ROLLING_PAPER).apply {
            smokeRollingItems = "knospe|joint\nknospe2|fehlt"
        }
        val lua = service.generateSmoke(
            listOf(bong, paper, item("knospe"), item("knospe2"), item("joint")),
            includeDrafts = true,
        )
        assertContains(lua, "['knospe'] = { label = 'Gute Knospe' },")
        assertFalse(lua.contains("gibtsnicht"))
        assertContains(lua, "['knospe'] = { joint = 'joint' },")
        assertFalse(lua.contains("knospe2"))
    }

    @Test
    fun `smoke puts each category in its own table`() {
        val lua = service.generateSmoke(
            listOf(
                smoke("packung", SmokeCategory.CIGARETTE_PACK).apply { smokeItemInPack = "kippe"; smokeQuantity = 20 },
                smoke("zippo", SmokeCategory.LIGHTER),
            ),
            includeDrafts = true,
        )
        assertTrue(lua.indexOf("Config.CigarettePack = {") < lua.indexOf("['packung']"))
        assertContains(lua, "ItemInPack = 'kippe',")
        assertContains(lua, "Quantity = 20,")
        assertTrue(lua.indexOf("Config.Lighters = {") < lua.indexOf("['zippo']"))
        assertContains(lua, "Remove_Durability = { min = 1, max = 5 },")
        assertContains(lua, "Config.SmokingItems = {}")
    }

    // ── Zahlen-Tokens und Daten-Lua: kein Code in den Configs ────────
    @Test
    fun `shop groups locations and targets reject code`() {
        fun lua(s: ShopDefinition) = service.generateShops(listOf(s), emptyMap(), includeDrafts = true)
        assertContains(lua(shop().apply { groupsText = "police|2\nsheriff|"; locationsText = "-262.9|.5|1e3" }), "['sheriff'] = 0,")
        assertFailsWith<IllegalArgumentException> { lua(shop().apply { groupsText = "police|0, os.execute('x')" }) }
        assertFailsWith<IllegalArgumentException> { lua(shop().apply { locationsText = "1|2|load('x')()" }) }
        assertFailsWith<IllegalArgumentException> { lua(shop().apply { targetsText = "1|2|3|1|1|0|0|0|io.open('x')" }) }
    }

    @Test
    fun `data lua accepts the presets`() {
        LuaGeneratorService.requireLuaData("food", ConsumeDefaults.food.animLua)
        LuaGeneratorService.requireLuaData("drink", ConsumeDefaults.drink.animLua)
        SmokeDefaults.presets.forEach { LuaGeneratorService.requireLuaData(it.key, it.lua) }
        LuaGeneratorService.requireLuaData(
            "devcore",
            "Anim = { Use = { anim = 'loop_bottle', dict = 'mp_player_intdrink', params = { [3] = 2000, [4] = 49 } } },\r\n" +
                "Prop = { Main = { BoneID = 18905, Model = 'x', Offset = vec3(0.12, -0.028, .001), Rot = vec3(-80.0, 115.0, 0.0) } }, -- ok",
        )
    }

    @Test
    fun `data lua rejects code`() {
        listOf(
            "anim = os.execute('id')",
            "anim = load('x')()",
            "anim = function() end",
            "label = 'a' .. 'b'",
            "}, os.execute('x'), {",
            "pos = vec3(1, 2, os.time())",
            "pos = vec3(1, 2, 3).x",
            "x = 1 --[[\nos.exit()]]",
            // Kommentar nur mit \r beendet: indentRaw macht daraus eine eigene Zeile mit dem Code
            "pos = vec3(1, 2, 3), -- c\ros.execute('x')",
            "x = 'a\\z\n b'",
            "x = " + "{".repeat(60) + "}".repeat(60),
        ).forEach { bad ->
            assertFailsWith<IllegalArgumentException>(bad) { LuaGeneratorService.requireLuaData("field", bad) }
        }
    }

    @Test
    fun `generator refuses code in item data blocks`() {
        val burger = item("burger", consumable = true).apply { consumeAnimOverride = "anim = os.execute('id')," }
        val e = assertFailsWith<IllegalArgumentException> { service.generateBasicneeds(listOf(burger), includeDrafts = true) }
        assertContains(e.message.orEmpty(), "Item 'burger'")
    }
}
