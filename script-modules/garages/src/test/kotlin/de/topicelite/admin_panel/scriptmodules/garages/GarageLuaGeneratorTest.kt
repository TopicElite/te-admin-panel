package de.topicelite.admin_panel.scriptmodules.garages

import de.topicelite.admin_panel.enums.PublishState
import de.topicelite.admin_panel.services.fivem.LuaGeneratorService
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** `garages.lua` from the garage definitions ([GarageLuaGenerator]). */
class GarageLuaGeneratorTest {

    private val generator = GarageLuaGenerator(LuaGeneratorService())

    private fun garage(
        key: String,
        label: String = key,
        vehicleType: GarageVehicleType = GarageVehicleType.CAR,
        kind: GarageKind = GarageKind.PUBLIC,
        coordsText: String? = "1.0|2.0|3.0",
        spawnText: String? = "4.0|5.0|6.0|90",
        jobsText: String? = null,
        blipSprite: Int? = null,
        blipColor: Int? = null,
        blipScale: Double? = null,
        previewText: String? = null,
        hallKey: String? = null,
        gateText: String? = null,
        publishState: PublishState = PublishState.PUBLISHED,
    ) = GarageDefinition(
        garageKey = key, label = label, vehicleType = vehicleType, kind = kind,
        coordsText = coordsText, spawnText = spawnText, jobsText = jobsText,
        blipSprite = blipSprite, blipColor = blipColor, blipScale = blipScale,
        previewText = previewText, hallKey = hallKey, gateText = gateText, publishState = publishState,
    )

    private fun garageLua(vararg garages: GarageDefinition) =
        generator.generateGarages(garages.toList(), includeDrafts = true)

    @Test
    fun `empty garage list keeps existing Config intact`() {
        val lua = generator.generateGarages(emptyList(), includeDrafts = true)
        // `Config = Config or {}` instead of `Config = {}`: the file loads after config/config.lua,
        // a reset would drop all global settings.
        assertContains(lua, "Config = Config or {}")
        assertContains(lua, "Config.Garages = {}")
    }

    @Test
    fun `output has the shape of te_garage config garages lua`() {
        // te_garage runs config/garages.lua through shared/garages.lua after config/config.lua and reads Config.Garages
        // keyed by garage_id, with label, type, kind, coords (vector3) and spawn (list of vector4).
        val lua = garageLua(garage("legion_square", label = "Legion Square", blipSprite = 357, blipColor = 2))
        assertTrue(lua.startsWith(GarageLuaGenerator.HEADER))
        assertContains(lua, "Config = Config or {}\n\nConfig.Garages = {\n")
        assertContains(
            lua,
            "\t['legion_square'] = {\n" +
                "\t\tlabel  = 'Legion Square',\n" +
                "\t\ttype   = 'car',\n" +
                "\t\tkind   = 'public',\n" +
                "\t\tcoords = vector3(1.0, 2.0, 3.0),\n" +
                "\t\tspawn  = {\n" +
                "\t\t\tvector4(4.0, 5.0, 6.0, 90),\n" +
                "\t\t},\n" +
                "\t\tblip   = { sprite = 357, color = 2 },\n" +
                "\t},\n",
        )
        assertTrue(lua.trimEnd().endsWith("}"))
    }

    @Test
    fun `garage uses vector3 and vector4 not vec3`() {
        val lua = garageLua(garage("legion_square", label = "Legion Square"))
        assertContains(lua, "coords = vector3(1.0, 2.0, 3.0),")
        assertContains(lua, "vector4(4.0, 5.0, 6.0, 90),")
        assertFalse(lua.contains("vec3("), "te_garage erwartet vector3, nicht das ox-übliche vec3")
    }

    @Test
    fun `coordinate tokens are emitted verbatim`() {
        // Integer headings must not become 315.0 and decimals must not be dropped, otherwise the
        // diff against the original file becomes unreadable.
        val lua = garageLua(garage("x", coordsText = "-566.23|-168.51|38.2118", spawnText = "-475.5873|5988.1025|30.7284|315"))
        assertContains(lua, "vector3(-566.23, -168.51, 38.2118)")
        assertContains(lua, "vector4(-475.5873, 5988.1025, 30.7284, 315)")
    }

    @Test
    fun `jobs are only emitted for job garages`() {
        val jobLua = garageLua(garage("j", kind = GarageKind.JOB, jobsText = "police|0\nsheriff|2"))
        assertContains(jobLua, "jobs   = { ['police'] = 0, ['sheriff'] = 2 },")

        // On a public garage a jobs block would pretend an access restriction that Garage.CanAccess
        // does not evaluate there.
        val publicLua = garageLua(garage("p", kind = GarageKind.PUBLIC, jobsText = "police|0"))
        assertFalse(publicLua.contains("jobs"), "jobs gehört ausschließlich an kind='job'")
    }

    @Test
    fun `hall and gate are emitted for public and job garages only`() {
        val lua = garageLua(garage("legion_square", hallKey = "eclipse", gateText = "-1.5|2|3.25|90"))
        assertContains(lua, "hall = 'eclipse',")
        assertContains(lua, "gate = vector4(-1.5, 2, 3.25, 90),")

        // Without hall and gate: no empty entries, te_garage then offers nothing.
        val plain = garageLua(garage("plain"))
        assertFalse(plain.contains("hall") || plain.contains("gate"))

        // Job: one shared hall per job and location, same hall types.
        val job = garageLua(garage("j", kind = GarageKind.JOB, jobsText = "police|0", hallKey = "garage10", gateText = "1|2|3|4"))
        assertContains(job, "hall = 'garage10',")
        assertContains(job, "gate = vector4(1, 2, 3, 4),")

        // Impound: fields stay on the record but do not go into the Lua.
        val impound = garageLua(garage("i", kind = GarageKind.IMPOUND, hallKey = "eclipse", gateText = "1|2|3|4"))
        assertFalse(impound.contains("hall") || impound.contains("gate"))
    }

    @Test
    fun `gate rejects code instead of numbers`() {
        assertFailsWith<IllegalArgumentException> {
            garageLua(garage("x", gateText = "1|2|os.exit()|4"))
        }
    }

    @Test
    fun `blip block is omitted entirely without a sprite`() {
        val without = garageLua(garage("a"))
        assertFalse(without.contains("blip"), "Ohne Sprite zeichnet te_garage bewusst keinen Blip")

        val with = garageLua(garage("b", blipSprite = 357, blipColor = 2))
        assertContains(with, "blip   = { sprite = 357, color = 2 },")
    }

    @Test
    fun `garages without spawn or coords are skipped`() {
        // Without a spawn point vehicles could be parked but never taken out; without coords
        // client/main.lua ignores the garage anyway.
        val lua = garageLua(
            garage("ok"),
            garage("kein_spawn", spawnText = null),
            garage("keine_coords", coordsText = null),
        )
        assertContains(lua, "['ok']")
        assertFalse(lua.contains("kein_spawn"))
        assertFalse(lua.contains("keine_coords"))
    }

    @Test
    fun `drafts are filtered when includeDrafts is false`() {
        val garages = listOf(garage("live"), garage("draft", publishState = PublishState.DRAFT))
        val published = generator.generateGarages(garages, includeDrafts = false)
        assertContains(published, "['live']")
        assertFalse(published.contains("draft"))
        assertContains(generator.generateGarages(garages, includeDrafts = true), "['draft']")
    }

    @Test
    fun `garages are sorted by key for stable diffs`() {
        val lua = garageLua(garage("zulu"), garage("alpha"), garage("mike"))
        assertTrue(lua.indexOf("['alpha']") < lua.indexOf("['mike']"))
        assertTrue(lua.indexOf("['mike']") < lua.indexOf("['zulu']"))
    }

    // ── Code injection ───────────────────────────────────────────────
    @Test
    fun `garage coordinates reject code instead of emitting it`() {
        val e = assertFailsWith<IllegalArgumentException> {
            garageLua(garage("x", coordsText = "1|2|os.execute('id') and 3"))
        }
        assertContains(e.message.orEmpty(), "garages.check.garage[x]")
        assertFailsWith<IllegalArgumentException> { garageLua(garage("x", spawnText = "1|2|3|0x10")) }
        assertFailsWith<IllegalArgumentException> { garageLua(garage("j", kind = GarageKind.JOB, jobsText = "police|0, os.exit()")) }
    }

    @Test
    fun `pedHeading must be a plain number`() {
        assertContains(garageLua(garage("x", coordsText = "1|2|3|230.5")), "pedHeading = 230.5,")
        // NaN/Infinity/1d would be a variable in Lua, not a number.
        listOf("NaN", "Infinity", "1d", "+5", "--5").forEach { h ->
            assertFailsWith<IllegalArgumentException>(h) { garageLua(garage("x", coordsText = "1|2|3|$h")) }
        }
    }
}
