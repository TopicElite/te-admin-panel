-- What each integration area uses: checked once after the start (problems go to the console) and on the
-- console command `te_bridge integrations`. The panel gets the same list with the health answer.

local START_CHECK_DELAY_MS = 10000

local function pad(text, width)
    text = tostring(text or "")
    if #text >= width then return text end
    return text .. string.rep(" ", width - #text)
end

--- One line per area: area, side, setting, what answers, note.
function Integrations_lines()
    local lines = { pad("area", 12) .. pad("side", 8) .. pad("setting", 26) .. pad("uses", 34) .. "note" }
    for _, row in ipairs(Integrations.report()) do
        local uses = row.provider or "-"
        if row.resource and row.resource ~= row.provider then uses = uses .. " (" .. row.resource .. ")" end
        if row.version and row.version ~= "" then uses = uses .. " " .. row.version end
        local note = {}
        if row.fallback then note[#note + 1] = "fallback" end
        if row.problem then note[#note + 1] = row.problem end
        if not row.provider then note[#note + 1] = "off" end
        lines[#lines + 1] = pad(row.area, 12) .. pad(row.side, 8) .. pad(row.setting, 26) .. pad(uses, 34)
            .. table.concat(note, ", ")
    end
    return lines
end

TE.command("te_bridge", { restricted = true, text = CommandText }, function(source, args)
    if source ~= 0 then return end   -- server console only
    if args[1] == "integrations" then
        Integrations.invalidate()
        print("^2[te_bridge] integrations (config/config.default.lua / config/config.lua):^0")
        for _, line in ipairs(Integrations_lines()) do print("  " .. line) end
        for _, problem in ipairs(Integrations.problems()) do print("^3  " .. problem .. "^0") end
        -- resources whose manifest entry te_bridge_min this te_bridge does not meet (server/status/running.lua)
        for _, r in ipairs(RunningResources and RunningResources.incompatible() or {}) do
            print(("^1  %s %s needs te_bridge >= %s, this is %s^0"):format(r.name, r.version or "", r.bridgeMin, BridgeVersion))
        end
        return
    end
    if args[1] == "updates" then
        Updates.command()
        return
    end
    print("te_bridge integrations   what each area uses right now")
    print("te_bridge updates        newer releases of the running te_ resources (checks again at most once a minute)")
end)

Citizen.SetTimeout(START_CHECK_DELAY_MS, function()
    for _, problem in ipairs(Integrations.problems()) do
        print(("^3[te_bridge] integrations: %s^0"):format(problem))
    end
    -- resolving warns about every area whose setting does not work
    Integrations.report()
end)
