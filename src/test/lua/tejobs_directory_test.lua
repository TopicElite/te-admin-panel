-- Entries of the app "Dienste" in te_jobs (te_jobs/server/directory.lua) outside of FiveM: job data from the
-- panel over Config.services.directory, fallback to the config entry. Start from the repository root:
-- lua5.3 src/test/lua/tejobs_directory_test.lua

local failures = 0
local function check(ok, what)
    if not ok then
        failures = failures + 1
        print("FAILED: " .. what)
    end
end

dofile("te_jobs/server/directory.lua")

-- The shipped default directory is empty: nobody is listed without own data.
local source = assert(io.open("te_jobs/config.default.lua")):read("a")
local defaults = assert(load(source, "@te_jobs/config.default.lua", "t", {}))()
check(type(defaults.services.directory) == "table" and next(defaults.services.directory) == nil, "default directory empty")
check(#TeJobsDirectory.names(defaults.services.directory, {}) == 0, "no names without entries")

-- clean: defaults, trimming, bounds
check(TeJobsDirectory.clean(nil) == nil and TeJobsDirectory.clean("x") == nil, "no table, no entry")
local c = TeJobsDirectory.clean({})
check(c.show and c.call and c.message and c.place == "" and #c.blips == 0, "empty table = listed, call and message on")
c = TeJobsDirectory.clean({ show = false, call = false, message = false, place = "  Mission Row  " })
check(not c.show and not c.call and not c.message, "switches off")
check(c.place == "Mission Row", "place trimmed")
check(#TeJobsDirectory.clean({ place = string.rep("a", 80) }).place == TeJobsDirectory.MAX_PLACE, "place cut")
c = TeJobsDirectory.clean({ blips = {
    { x = 428.0, y = "-981.5", title = " MRPD " },
    { x = 99999, y = 1 },            -- off the map
    { x = 1 },                       -- y missing
    "no table",
} })
check(#c.blips == 1, "only valid blips")
check(c.blips[1].x == 428.0 and c.blips[1].y == -981.5 and c.blips[1].title == "MRPD", "blip numbers and title")
local many = {}
for i = 1, 20 do many[i] = { x = i, y = i } end
check(#TeJobsDirectory.clean({ blips = many }).blips == TeJobsDirectory.MAX_BLIPS, "blips capped")

-- entry: fallback to the config entry without job data
local config = { police = { place = "Mission Row", call = true, top = true, shop = false,
    blips = { { x = 1, y = 2, title = "A" } } } }
check(TeJobsDirectory.entry(config.police, nil) == config.police, "no job data = config entry")
check(TeJobsDirectory.entry(nil, nil) == nil, "neither = no entry")

-- job data wins for its fields, the config keeps the rest
local own = TeJobsDirectory.clean({ call = false, place = "Vespucci", blips = { { x = 5, y = 6, title = "B" } } })
local e = TeJobsDirectory.entry(config.police, own)
check(e.call == false and e.message == true and e.show == true, "switches from the job data")
check(e.place == "Vespucci" and e.blips[1].title == "B", "place and blips from the job data")
check(e.top == true and e.shop == false, "top and shop stay from the config")
check(config.police.place == "Mission Row" and config.police.call == true, "config entry not changed")

-- job data alone (no config entry)
e = TeJobsDirectory.entry(nil, TeJobsDirectory.clean({ show = false }))
check(e and e.show == false and e.top == nil, "job data without config entry")

-- optional fields: missing = config value, set = own value (also false over a config true)
c = TeJobsDirectory.clean({})
check(c.label == nil and c.logo == nil and c.top == nil and c.shop == nil and c.menu == nil and c.autoDuty == nil,
    "optional fields missing by default")
c = TeJobsDirectory.clean({ label = "  LSPD  ", logo = "https://cdn.example.org/lspd.png",
    top = false, shop = true, menu = true, autoDuty = false })
check(c.label == "LSPD" and c.logo == "https://cdn.example.org/lspd.png", "label trimmed, https logo kept")
check(c.top == false and c.shop == true and c.menu == true and c.autoDuty == false, "flags kept as set")
check(#TeJobsDirectory.clean({ label = string.rep("b", 80) }).label == TeJobsDirectory.MAX_LABEL, "label cut")
c = TeJobsDirectory.clean({ label = "   ", top = "yes", shop = 1, menu = "true", autoDuty = 0 })
check(c.label == nil and c.top == nil and c.shop == nil and c.menu == nil and c.autoDuty == nil,
    "blank label and non-boolean flags = config value")
for _, bad in ipairs({ "http://cdn.example.org/a.png", "javascript:alert(1)", "https://", "https://a b/x",
        "data:image/png;base64,AAAA", "https://cdn.example.org/" .. string.rep("x", 600), 5 }) do
    check(TeJobsDirectory.clean({ logo = bad }).logo == nil, "logo rejected: " .. tostring(bad):sub(1, 40))
end
check(TeJobsDirectory.isLink("https://cdn.example.org/a.png") and not TeJobsDirectory.isLink("http://cdn.example.org/a.png"),
    "isLink https only")

local full = { label = "Police", logo = "https://cdn.example.org/cfg.png", top = true, shop = true, menu = true,
    autoDuty = true, place = "Mission Row" }
e = TeJobsDirectory.entry(full, TeJobsDirectory.clean({}))
check(e.label == "Police" and e.logo == "https://cdn.example.org/cfg.png" and e.top and e.shop and e.menu and e.autoDuty,
    "unset optional fields keep the config values")
e = TeJobsDirectory.entry(full, TeJobsDirectory.clean({ label = "LSPD", logo = "https://cdn.example.org/own.png",
    top = false, shop = false, menu = false, autoDuty = false }))
check(e.label == "LSPD" and e.logo == "https://cdn.example.org/own.png", "own label and logo win")
check(e.top == false and e.shop == false and e.menu == false and e.autoDuty == false, "own false wins over config true")
check(full.label == "Police" and full.top == true, "config entry not changed by optional fields")
e = TeJobsDirectory.entry(nil, TeJobsDirectory.clean({ label = "Taxi", shop = true }))
check(e.label == "Taxi" and e.shop == true and e.menu == nil, "optional fields without config entry")

-- names: config entries plus jobs with own data, each once
local names = TeJobsDirectory.names(config, {
    police = { services = own },
    mechanic = { services = TeJobsDirectory.clean({}) },
    taxi = {},
})
check(#names == 2 and names[1] == "mechanic" and names[2] == "police", "names from both sources, sorted, no duplicates")

if failures > 0 then
    print(("%d check(s) failed"):format(failures))
    os.exit(1)
end
print("tejobs_directory_test: all checks passed")
