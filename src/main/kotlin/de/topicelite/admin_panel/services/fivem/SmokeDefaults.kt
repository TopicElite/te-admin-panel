package de.topicelite.admin_panel.services.fivem

import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper
import de.topicelite.admin_panel.enums.SmokeCategory

/**
 * Standardwerte für devcore_smoke-Items — die EINE Stelle dafür (wie [ConsumeDefaults]).
 *
 * Zwei Abnehmer, die nicht auseinanderlaufen dürfen:
 *  - `LuaGeneratorService.generateSmoke` setzt sie für leere Felder ein (Prop, Size, Ausatmen,
 *    Lua-Block …). So geht nie ein Item ohne Positions/Anims raus — das escrowed Script liest
 *    sie ungeprüft und würde beim Benutzen mit einem Lua-Fehler abbrechen.
 *  - `inventory/items.html` bekommt sie als JSON (`#smokeDefaults`) und belegt beim Wählen von
 *    Kategorie/Art die leeren Felder vor (`static/js/item-editor.js`).
 *
 * Jede Vorlage ist 1:1 ein Bestands-Item aus `devcore_smoke/configs/items.lua` (Stand 22.10.2026,
 * Dev = Prod), beim einmaligen Bestandsimport übernommen. Bewusst keine erfundenen
 * Werte: ein neues Item soll sich bewegen wie die bestehenden.
 *
 * Nicht vorbelegt: Status-Werte im Generator (leer heißt dort „keine Wirkung"), Husten (leer =
 * nie) und die Item-Listen (Befüllbar mit, Knospe → Joint, Inhalt der Schachtel).
 */
object SmokeDefaults {

    data class SmokePreset(
        /** Art (`SmokingItems.Type`) bzw. Kategorie bei den übrigen drei Tabellen. */
        val key: String,
        val label: String,
        /** Bestands-Item, aus dem die Werte stammen. */
        val source: String,
        val prop: String?,
        val propAlt: String?,
        val size: Double?,
        val burnAmount: Double?,
        val burnSeconds: Int?,
        val exhaleMin: Int?,
        val exhaleMax: Int?,
        val exhaleAmount: Double?,
        val screenIntensity: Int?,
        val stress: Int?,
        val armor: Int?,
        val high: Int?,
        val quantity: Int?,
        val durabilityMin: Int?,
        val durabilityMax: Int?,
        val lua: String,
    )

    val presets: List<SmokePreset> = listOf(
        SmokePreset(
            key = "NEED_LIGHTER", label = "Zigarette, Joint, Zigarre", source = "cig_redwood",
            prop = "prop_cs_ciggy_01", propAlt = "prop_cs_ciggy_01b",
            size = 100.0, burnAmount = 0.3, burnSeconds = 3,
            exhaleMin = 1, exhaleMax = 1, exhaleAmount = 5.0,
            screenIntensity = 60,
            stress = 1, armor = null, high = null,
            quantity = null, durabilityMin = null, durabilityMax = null,
            lua = """
Positions = {
	HAND = { BoneID = 64097, Offset = vec3(0.02, 0.02, -0.008), Rot = vec3(100.0, 0.0, 100.0) },
	MOUTH = { BoneID = 47419, Offset = vec3(0.014, -0.003, 0.008), Rot = vec3(55.0, 0.0, 110.0) },
	EAR = { BoneID = 12844, Offset = vec3(0.05, -0.03, -0.08), Rot = vec3(80.0, 7.0, -118.0) },
},
Particles = {
	Exhale = { particleName = 'exp_grd_bzgas_smoke', particleDict = 'core', Scale = 0.1, Offset = vec3(0.014, -0.003, 0.008), Rot = vec3(55.0, 0.0, 110.0) },
	Prop = { particleName = 'exp_grd_bzgas_smoke', particleDict = 'core', Scale = 0.02, Offset = vec3(-0.05, 0.0, 0.0), Rot = vec3(0.0, 0.0, 0.0) },
},
Anims = {
	USE = {
		{ anim = 'idle_a', dict = 'amb@world_human_aa_smoke@male@idle_a', params = { 1.0, -1.0, 2800, 49, 1 } },
		{ anim = 'idle_b', dict = 'amb@world_human_aa_smoke@male@idle_a', params = { 1.0, -1.0, 2800, 49, 1 } },
		{ anim = 'idle_c', dict = 'amb@world_human_aa_smoke@male@idle_a', params = { 1.0, -1.0, 2800, 49, 1 } },
		{ anim = 'take_mouth_c', dict = 'pos_mouth@devcore', params = { 1.0, -1.0, 1600, 49, 1 } },
	},
	MOUTH = {
		{ anim = 'take_mouth_c', dict = 'pos_mouth@devcore', params = { 1.0, -1.0, 1000, 49, 1 } },
	},
	EAR = {
		{ anim = 'takecig_clip', dict = 'takecig@devcore', params = { 1.0, -1.0, 1500, 49, 1 } },
	},
	COUGH = {
		{ anim = 'idle_cough', dict = 'timetable@gardener@smoking_joint', params = { 1.0, -1.0, 2500, 49, 1 } },
	},
	THROW = {
		{ anim = 'putdown_low', dict = 'pickup_object', params = { 1.0, -1.0, 1000, 49, 1 } },
	},
	GIVE = {
		{ anim = 'givetake1_a', dict = 'mp_common', params = { 1.0, -1.0, 1800, 49, 1 } },
	},
	TAKEOUT = {
		{ anim = 'enter', dict = 'amb@world_human_smoking@male@male_a@enter', params = { 1.0, -1.0, 1300, 49, 1 } },
	},
},
""".trimIndent(),
        ),
        SmokePreset(
            key = "BONG", label = "Bong", source = "bong",
            prop = "hei_heist_sh_bong_01", propAlt = null,
            size = 1.0, burnAmount = null, burnSeconds = null,
            exhaleMin = 2, exhaleMax = 2, exhaleAmount = 1.0,
            screenIntensity = 100,
            stress = null, armor = null, high = 5,
            quantity = null, durabilityMin = null, durabilityMax = null,
            lua = """
Positions = {
	HAND = { BoneID = 57005, Offset = vec3(0.14, -0.26, -0.1), Rot = vec3(-72.0, 0.0, 8.0) },
},
Particles = {
	Exhale = { particleName = 'exp_grd_bzgas_smoke', particleDict = 'core', Scale = 0.3, Offset = vec3(0.014, -0.003, 0.008), Rot = vec3(55.0, 0.0, 110.0) },
},
Anims = {
	USE = {
		{ anim = 'smokebong_c', dict = 'smokebong@devcore', params = { 1.0, -1.0, 4000, 49, 1 }, sound = { url = './sounds/devcore_bonghit_1.mp3', volume = 0.5, distance = 10 } },
	},
	CHARGE = {
		{ anim = 'a_uncuff', dict = 'mp_arresting', params = { 1.0, -1.0, 2000, 49, 1 } },
	},
	COUGH = {
		{ anim = 'idle_cough', dict = 'timetable@gardener@smoking_joint', params = { 1.0, -1.0, 2500, 49, 1 } },
	},
	GIVE = {
		{ anim = 'givetake1_a', dict = 'mp_common', params = { 1.0, -1.0, 1800, 49, 1 } },
	},
	TAKEOUT = {
		{ anim = 'enter', dict = 'amb@world_human_smoking@male@male_a@enter', params = { 1.0, -1.0, 1300, 49, 1 } },
	},
},
""".trimIndent(),
        ),
        SmokePreset(
            key = "VAPE", label = "Vape mit Liquid", source = "vape",
            prop = "xm3_prop_xm3_vape_01a", propAlt = null,
            size = 5.0, burnAmount = null, burnSeconds = null,
            exhaleMin = 1, exhaleMax = 2, exhaleAmount = 0.2,
            screenIntensity = 60,
            stress = 1, armor = null, high = null,
            quantity = null, durabilityMin = null, durabilityMax = null,
            lua = """
Positions = {
	HAND = { BoneID = 57005, Offset = vec3(0.1, 0.04, -0.01), Rot = vec3(0.0, 0.0, 0.0) },
},
Particles = {
	Exhale = { particleName = 'exp_grd_bzgas_smoke', particleDict = 'core', Scale = 0.2, Offset = vec3(0.014, -0.003, 0.008), Rot = vec3(55.0, 0.0, 110.0) },
},
Anims = {
	USE = {
		{ anim = 'smokevape_c', dict = 'smoke_vape@devcore', params = { 1.0, -1.0, 2000, 49, 1 }, sound = { url = './sounds/devcore_vape_1.mp3', volume = 0.5, distance = 5 } },
	},
	CHARGE = {
		{ anim = 'a_uncuff', dict = 'mp_arresting', params = { 1.0, -1.0, 2000, 49, 1 } },
	},
	COUGH = {
		{ anim = 'idle_cough', dict = 'timetable@gardener@smoking_joint', params = { 1.0, -1.0, 2500, 49, 1 } },
	},
	THROW = {
		{ anim = 'putdown_low', dict = 'pickup_object', params = { 1.0, -1.0, 1000, 49, 1 } },
	},
	GIVE = {
		{ anim = 'givetake1_a', dict = 'mp_common', params = { 1.0, -1.0, 1800, 49, 1 } },
	},
	TAKEOUT = {
		{ anim = 'enter', dict = 'amb@world_human_smoking@male@male_a@enter', params = { 1.0, -1.0, 1300, 49, 1 } },
	},
},
""".trimIndent(),
        ),
        SmokePreset(
            key = "VAPE-PUFF", label = "Einweg-Vape", source = "vape_apple_mint",
            prop = "ba_prop_battle_vape_01", propAlt = null,
            size = 25.0, burnAmount = null, burnSeconds = null,
            exhaleMin = 1, exhaleMax = 2, exhaleAmount = 1.0,
            screenIntensity = 60,
            stress = 1, armor = null, high = null,
            quantity = null, durabilityMin = null, durabilityMax = null,
            lua = """
Positions = {
	HAND = { BoneID = 57005, Offset = vec3(0.1, 0.0, -0.01), Rot = vec3(190.0, 0.0, 0.0) },
},
Particles = {
	Exhale = { particleName = 'exp_grd_bzgas_smoke', particleDict = 'core', Scale = 0.2, Offset = vec3(0.014, -0.003, 0.008), Rot = vec3(55.0, 0.0, 110.0) },
},
Anims = {
	USE = {
		{ anim = 'smokevape_c', dict = 'smoke_vape@devcore', params = { 1.0, -1.0, 2000, 49, 1 }, sound = { url = './sounds/devcore_vape_1.mp3', volume = 0.5, distance = 5 } },
	},
	COUGH = {
		{ anim = 'idle_cough', dict = 'timetable@gardener@smoking_joint', params = { 1.0, -1.0, 2500, 49, 1 } },
	},
	GIVE = {
		{ anim = 'givetake1_a', dict = 'mp_common', params = { 1.0, -1.0, 1800, 49, 1 } },
	},
	TAKEOUT = {
		{ anim = 'enter', dict = 'amb@world_human_smoking@male@male_a@enter', params = { 1.0, -1.0, 1300, 49, 1 } },
	},
},
""".trimIndent(),
        ),
        SmokePreset(
            key = "CIGARETTE_PACK", label = "Zigarettenschachtel", source = "redwood_pack",
            prop = "ng_proc_cigpak01a", propAlt = null,
            size = null, burnAmount = null, burnSeconds = null,
            exhaleMin = null, exhaleMax = null, exhaleAmount = null,
            screenIntensity = null,
            stress = null, armor = null, high = null,
            quantity = 20, durabilityMin = null, durabilityMax = null,
            lua = """
Positions = { BoneID = 57005, Offset = vec3(0.14, 0.02, 0.0), Rot = vec3(-89.0, 192.0, -6.0) },
Anims = {
	OPEN = {
		{ anim = 'a_uncuff', dict = 'mp_arresting', params = { 1.0, -1.0, 2000, 49, 1 } },
	},
	TAKEOUT = {
		{ anim = 'enter', dict = 'amb@world_human_smoking@male@male_a@enter', params = { 1.0, -1.0, 1300, 49, 1 } },
	},
},
""".trimIndent(),
        ),
        SmokePreset(
            key = "LIGHTER", label = "Feuerzeug", source = "classic_lighter",
            prop = "ex_prop_exec_lighter_01", propAlt = null,
            size = null, burnAmount = null, burnSeconds = null,
            exhaleMin = null, exhaleMax = null, exhaleAmount = null,
            screenIntensity = null,
            stress = null, armor = null, high = null,
            quantity = null, durabilityMin = 1, durabilityMax = 5,
            lua = """
Positions = {
	DEFAULT = { BoneID = 57005, Offset = vec3(0.14, 0.01, 0.0), Rot = vec3(-89.0, 192.0, -6.0) },
	BONG = { BoneID = 18905, Offset = vec3(0.12, 0.01, 0.02), Rot = vec3(-119.0, 36.0, -32.0) },
},
Particles = {
	Light = { particleName = 'ent_amb_torch_fire', particleDict = 'core', Scale = 0.03, Offset = vec3(0.0, 0.0, 0.05), Rot = vec3(0.0, 0.0, 0.0) },
},
Anims = {
	LIGHT = {
		{ anim = 'devcore_light_c_1', dict = 'lightcig_1@devcore', params = { 1.0, -1.0, 3000, 49, 1 }, sound = { url = './sounds/devcore_light_1.mp3', volume = 0.3, distance = 5 } },
		{ anim = 'devcore_light_c_2', dict = 'lightcig_2@devcore', params = { 1.0, -1.0, 3000, 49, 1 }, sound = { url = './sounds/devcore_light_1.mp3', volume = 0.3, distance = 5 } },
		{ anim = 'devcore_light_c', dict = 'lightcig@devcore', params = { 1.0, -1.0, 3000, 49, 1 }, sound = { url = './sounds/devcore_light_1.mp3', volume = 0.3, distance = 5 } },
	},
	TAKEOUT = {
		{ anim = 'enter', dict = 'amb@world_human_smoking@male@male_a@enter', params = { 1.0, -1.0, 1300, 49, 1 } },
	},
},
""".trimIndent(),
        ),
        SmokePreset(
            key = "ROLLING_PAPER", label = "Blättchen", source = "ocp_paper",
            prop = "p_cs_papers_02", propAlt = "bkr_prop_weed_bud_pruned_01a",
            size = null, burnAmount = null, burnSeconds = null,
            exhaleMin = null, exhaleMax = null, exhaleAmount = null,
            screenIntensity = null,
            stress = null, armor = null, high = null,
            quantity = 30, durabilityMin = null, durabilityMax = null,
            lua = """
Positions = {
	PAPER = { BoneID = 18905, Offset = vec3(0.12, 0.0, 0.02), Rot = vec3(180.0, -145.0, 120.0) },
	WEED = { BoneID = 57005, Offset = vec3(0.13, 0.07, -0.03), Rot = vec3(-89.0, 192.0, -6.0) },
	ROLL_ITEM = { BoneID = 64097, Offset = vec3(0.02, 0.0, 0.04), Rot = vec3(90.0, 0.0, -198.0) },
},
Anims = {
	ROLL = {
		{ anim = 'clip_rolling', dict = 'foxyando@rolling', params = { 1.0, -1.0, 14000, 49, 1 } },
	},
},
""".trimIndent(),
        ),
    )

    private val byKey = presets.associateBy { it.key }

    /** Vorlage zu Kategorie + Art; bei [SmokeCategory.SMOKING_ITEM] entscheidet die Art. */
    fun of(category: SmokeCategory?, type: String?): SmokePreset? = when (category) {
        null -> null
        SmokeCategory.SMOKING_ITEM -> byKey[type] ?: byKey.getValue("NEED_LIGHTER")
        else -> byKey[category.name]
    }

    /** Für `#smokeDefaults` (data-Attribut) — Schlüssel = Art bzw. Kategorie. */
    val json: String by lazy { jacksonObjectMapper().writeValueAsString(byKey) }
}
