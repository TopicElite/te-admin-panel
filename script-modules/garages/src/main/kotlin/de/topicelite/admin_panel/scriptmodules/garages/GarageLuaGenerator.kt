package de.topicelite.admin_panel.scriptmodules.garages

import de.topicelite.admin_panel.enums.PublishState
import de.topicelite.admin_panel.i18n.UiMessage
import de.topicelite.admin_panel.services.fivem.LuaGeneratorService
import org.springframework.stereotype.Component

/**
 * Generates `te_garage/config/garages.lua` from the panel's garage definitions. The Lua helpers (strings, numbers,
 * vectors, raw Lua) are the core generator's ([LuaGeneratorService]), so the same checks apply as for items and shops.
 */
@Component
class GarageLuaGenerator(private val lua: LuaGeneratorService) {

    /**
     * Generates `Config.Garages` as the whole file. `Config = Config or {}` comes first because the file is
     * loaded as `shared_script` after `config/config.lua`; a `Config = {}` here would drop all global settings.
     *
     * Numbers are taken **unchanged** from the text fields (see [GarageDefinition]) so the diff against the
     * original file stays readable. `vector3`/`vector4` instead of ox's `vec3` because the original config uses them.
     */
    fun generateGarages(garages: List<GarageDefinition>, includeDrafts: Boolean): String {
        val filtered = garages
            .filter { includeDrafts || it.publishState == PublishState.PUBLISHED }
            .filter { it.garageKey.isNotBlank() }
            // Without a spawn point vehicles could be parked but never taken out; without coords
            // client/main.lua ignores the garage anyway and logs a warning.
            .filter { lua.rows(it.spawnText).isNotEmpty() && lua.rows(it.coordsText).isNotEmpty() }
            .sortedBy { it.garageKey }

        val sb = StringBuilder(HEADER)
        sb.append("Config = Config or {}\n\n")
        if (filtered.isEmpty()) return sb.append("Config.Garages = {}\n").toString()

        sb.append("Config.Garages = {\n")
        for (g in filtered) {
            requireNumbers(UiMessage("garages.check.garage", g.garageKey), g.coordsText, g.spawnText, g.previewText, g.jobsText, g.gateText)
            sb.append("\t[").append(lua.luaStr(g.garageKey)).append("] = {\n")
            sb.append("\t\tlabel  = ").append(lua.luaStr(g.label)).append(",\n")
            sb.append("\t\ttype   = ").append(lua.luaStr(g.vehicleType.luaValue)).append(",\n")
            sb.append("\t\tkind   = ").append(lua.luaStr(g.kind.luaValue)).append(",\n")
            // Garage.CanAccess reads jobs only for job garages; on a public garage the entry would
            // pretend an access restriction that does not exist.
            if (g.kind == GarageKind.JOB) {
                val jobs = lua.rows(g.jobsText).map { it.split("|").map(String::trim) }.filter { it[0].isNotBlank() }
                sb.append("\t\tjobs   = { ")
                    .append(jobs.joinToString(", ") { "[${lua.luaStr(it[0])}] = ${lua.tok(it.getOrNull(1))}" })
                    .append(" },\n")
            }
            val coordParts = lua.rows(g.coordsText).first().split("|")
            sb.append("\t\tcoords = ").append(lua.vector3Of(coordParts)).append(",\n")
            // Fourth value of the location line = heading of the garage NPC. Empty = field omitted,
            // the NPC then faces the first spawn point.
            coordParts.getOrNull(3)?.trim()?.takeIf { it.isNotBlank() }?.let {
                sb.append("\t\tpedHeading = ").append(lua.tok(it)).append(",\n")
            }
            sb.append("\t\tspawn  = {\n")
            for (s in lua.rows(g.spawnText)) sb.append("\t\t\t").append(lua.vector4Of(s.split("|"))).append(",\n")
            sb.append("\t\t},\n")
            lua.rows(g.previewText).firstOrNull()?.let {
                sb.append("\t\tpreview = ").append(lua.vector4Of(it.split("|"))).append(",\n")
            }
            // Walk-in hall only for public and job garages (one shared hall per job and location).
            // Impound keeps the fields on the record (like jobs) but does not write them.
            if (g.kind == GarageKind.PUBLIC || g.kind == GarageKind.JOB) {
                g.hallKey?.trim()?.takeIf { it.isNotBlank() }?.let {
                    sb.append("\t\thall = ").append(lua.luaStr(it)).append(",\n")
                }
                lua.rows(g.gateText).firstOrNull()?.let {
                    sb.append("\t\tgate = ").append(lua.vector4Of(it.split("|"))).append(",\n")
                }
            }
            // No sprite = no blip block: client/main.lua then shows the garage without a map entry
            // (`if not g.blip then return nil end`).
            g.blipSprite?.let { sprite ->
                sb.append("\t\tblip   = { sprite = ").append(sprite)
                g.blipColor?.let { sb.append(", color = ").append(it) }
                g.blipScale?.let { sb.append(", scale = ").append(it) }
                sb.append(" },\n")
            }
            g.rawLua?.takeIf { it.isNotBlank() }?.let { raw ->
                lua.indentRaw(raw, "\t\t").forEach { sb.append(it).append("\n") }
            }
            sb.append("\t},\n")
        }
        sb.append("}\n")
        return sb.toString()
    }

    companion object {
        const val HEADER = "-- GENERATED by the admin panel (module garages). Do not edit by hand.\n" +
            "-- Source: garage_definitions (Panel -> Garages). Make changes in the panel.\n" +
            "--\n" +
            "-- The table key is the garage_id in the vehicle table: a changed label breaks nothing, a changed key\n" +
            "-- does.\n" +
            "--\n" +
            "-- Job vehicles are not listed here: they belong to the job (owner = 'job:<name>') and are kept in the\n" +
            "-- panel under 'Fleet' or in the tab 'Fleet' in the game.\n\n"

        /** Validates the numbers of location (first line, 4th value = NPC heading), spawn points, preview, min grade and gate. */
        fun requireNumbers(
            entry: UiMessage?, coordsText: String?, spawnText: String?, previewText: String?, jobsText: String?, gateText: String?,
        ) {
            LuaGeneratorService.textRows(coordsText).firstOrNull()?.split("|")?.let { p ->
                for (i in 0..2) LuaGeneratorService.requireLuaNumber(LuaGeneratorService.inside(entry, UiMessage("garages.check.location")), p.getOrNull(i))
                LuaGeneratorService.requireLuaNumber(LuaGeneratorService.inside(entry, UiMessage("garages.check.heading")), p.getOrNull(3))
            }
            LuaGeneratorService.textRows(spawnText).forEachIndexed { i, r -> LuaGeneratorService.requireColumns(LuaGeneratorService.inside(entry, UiMessage("garages.check.spawn", (i + 1).toString())), r, 4) }
            LuaGeneratorService.textRows(previewText).firstOrNull()?.let { LuaGeneratorService.requireColumns(LuaGeneratorService.inside(entry, UiMessage("garages.check.preview")), it, 4) }
            LuaGeneratorService.textRows(gateText).firstOrNull()?.let { LuaGeneratorService.requireColumns(LuaGeneratorService.inside(entry, UiMessage("garages.check.gate")), it, 4) }
            LuaGeneratorService.textRows(jobsText).forEach { r ->
                val p = r.split("|")
                LuaGeneratorService.requireLuaNumber(LuaGeneratorService.inside(entry, UiMessage("garages.check.job", p[0].trim())), p.getOrNull(1))
            }
        }
    }
}
