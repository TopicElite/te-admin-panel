-- Runs the settings and the integrations of te_bridge outside of FiveM (CI job "Lua": lua5.3 from the
-- luacheck image). Natives are stubs; each boot loads the files like the manifest does on one side.
-- Start from the repository root: lua5.3 src/test/lua/integrations_test.lua

local AREA_FILES = {
    "framework", "inventory", "notify", "announce", "fuel", "repair", "keys", "persistence", "garage",
    "clothing", "needs", "invincible", "revive", "log", "logout", "immigration", "voice", "target", "menu",
    "hud", "multijob", "whitelist", "ban", "banking", "billing", "progress", "minigame", "dispatch", "licenses", "duty", "anticheat", "society", "vehicleprops", "screenshot", "textui", "input", "skillcheck", "weather", "prices", "admin",
}
local VOICE_PROVIDERS = { "mumble", "pma", "saltychat", "yaca" }   -- integrations/areas/voice/*.lua, as the glob loads them

local realPrint = print
local started, calls, events, toClient, printed, registered = {}, {}, {}, {}, {}, {}
local handlers = {}         -- [event] = { handlers added with AddEventHandler }
local files = {}            -- [resource/path] = source, instead of the disk
local resources = {}        -- exports of other resources
local alive = true

local function log(what) calls[#calls + 1] = what end

local function readDisk(path)
    local f = io.open(path, "r")
    if not f then return nil end
    local s = f:read("a")
    f:close()
    return s
end

-- ---- stubs ----
GetCurrentResourceName = function() return "te_bridge" end
LoadResourceFile = function(resource, path)
    local key = resource .. "/" .. path
    if files[key] ~= nil then return files[key] or nil end
    if resource == "te_bridge" and path == "config/config.default.lua" then return readDisk("te_bridge/config/config.default.lua") end
    return nil   -- never the private te_bridge/config/config.lua
end
GetResourceState = function(name) return started[name] and "started" or "missing" end
GetResourceMetadata = function(name) return name == "ox_fuel" and "1.5.0" or nil end
local notified   -- the last te_bridge:notified, apart from the events a provider gets
TriggerEvent = function(name, ...)
    if name == "te_bridge:notified" then notified = { ... } return end
    events[#events + 1] = { name = name, args = { ... } }
end
TriggerServerEvent = function(name, ...) events[#events + 1] = { name = name, args = { ... }, server = true } end
TriggerClientEvent = function(name, target, ...) toClient[#toClient + 1] = { name = name, target = target, args = { ... } } end
RegisterNetEvent = function(name, fn)   -- several files may listen to one event
    local before = registered["event:" .. name]
    registered["event:" .. name] = before and function(...) before(...) fn(...) end or fn
end
AddEventHandler = function(name, fn)
    handlers[name] = handlers[name] or {}
    table.insert(handlers[name], fn)
end
local function fire(name, ...)
    for _, fn in ipairs(handlers[name] or {}) do fn(...) end
end
RegisterCommand = function(name, fn) registered["command:" .. name] = fn end
AddStateBagChangeHandler = function() end
PlayerId = function() return 1 end
GetPlayerServerId = function() return 1 end
LocalPlayer = { state = {} }
IsPlayerAceAllowed = function() return false end
IsPrincipalAceAllowed = function() return false end
CreateThread = function() end
Citizen = { SetTimeout = function() end, CreateThread = function() end }
local clock = 0
GetGameTimer = function() return clock end
GetConvar = function(_, default) return default end
GetConvarInt = function(_, default) return default end
GetInvokingResource = function() return "te_jobs" end
print = function(text) printed[#printed + 1] = tostring(text) end
consolePrint = function(fmt, ...) printed[#printed + 1] = fmt:format(...) end
errorPrint = consolePrint
GetPlayerName = function(id) return (id == 7 or id == 8) and "Player" or nil end
GetPlayers = function() return { "7", "8" } end
GetPlayerIdentifierByType = function(id, kind)
    if kind == "discord" then return ({ [7] = "discord:123", [8] = "discord:456" })[id] end
    if kind == "license" then return id == 7 and "license:abc" or nil end
    return nil
end
debugPrint = function() end
local reported, dutyLists = {}, {}
Panel = { reportImmigration = function(data) reported[#reported + 1] = data end,
    syncImmigrationDuty = function(ids) dutyLists[#dutyLists + 1] = table.concat(ids, ",") end }

DropPlayer = function(id, reason) log("kick " .. id .. " " .. reason) end
DoesEntityExist = function() return alive end
local pedHealth = 200
GetPlayerPed = function(id) return id == 7 and 70 or 0 end
PlayerPedId = PlayerPedId or function() return 70 end
IsEntityDead = IsEntityDead or function() return false end
GetEntityHealth = function() return pedHealth end
GetVehicleNumberPlateText = function() return " AB 123  " end
GetEntityModel = function() return 77 end
GetDisplayNameFromVehicleModel = function() return "ADDER" end
GetVehicleFuelLevel = function() return 42.0 end
SetVehicleFuelLevel = function(_, level) log("native fuel " .. level) end
SetVehicleFixed = function() log("native repair") end
SetVehicleDeformationFixed = function() end
SetVehicleEngineHealth = function() end
SetVehicleBodyHealth = function() end
SetVehiclePetrolTankHealth = function() end
SetVehicleUndriveable = function() end
SetEntityAsMissionEntity = function() end
DeleteVehicle = function() alive = false; log("native delete") end
DeleteEntity = function(v) alive = false; log("delete entity " .. tostring(v)) end
GetAllVehicles = function() return { 11, 12 } end
Entity = function()
    return { state = { set = function(_, key, value) log("statebag " .. key .. "=" .. value) end } }
end

local fx = dofile("src/test/lua/fx_exports.lua")   -- calls between resources lose what FiveM loses
exports = fx.exports(setmetatable({}, {
    __call = function(_, name, fn) registered[name] = fx.cross(fn) end,
    __index = function(_, resource) return resources[resource] end,
}))

local side
IsDuplicityVersion = function() return side == "server" end

--- Loads te_bridge like the manifest on one side. config = source of config/config.lua or nil,
--- legacy = source of the operator's file at its old place (te_bridge/config.lua) or nil.
local function boot(newSide, config, newStarted, legacy)
    side = newSide
    started, calls, events, toClient, printed, registered = newStarted or {}, {}, {}, {}, {}, {}
    handlers = {}
    files = { ["te_bridge/config/config.lua"] = config or false, ["te_bridge/config.lua"] = legacy or false }
    Config, Integrations, Framework, Inventory, Immigration = nil, nil, nil, nil, nil
    reported, dutyLists = {}, {}
    dofile("te_bridge/shared/framework_object.lua")
    dofile("te_bridge/shared/config.lua")
    dofile("te_bridge/shared/secrets.lua")
    dofile("te_bridge/integrations/registry.lua")
    dofile("te_bridge/integrations/areas/inventory/slots.lua")
    dofile("te_bridge/integrations/areas/inventory/qb.lua")
    for _, name in ipairs(AREA_FILES) do dofile("te_bridge/integrations/areas/" .. name .. ".lua") end
    for _, name in ipairs(VOICE_PROVIDERS) do dofile("te_bridge/integrations/areas/voice/" .. name .. ".lua") end
    if side == "server" then
        TE = nil
        dofile("te_bridge/imports/lib.lua")   -- first server script of the manifest: TE.command
        dofile("te_bridge/server/framework/init.lua")
        dofile("te_bridge/server/api/inventory.lua")
        dofile("te_bridge/server/status/integrations.lua")
    end
end

--- Changes what runs or what is chosen without booting again.
local function set(choices, newStarted)
    for area, value in pairs(choices or {}) do Config.integrations[area] = value end
    started = newStarted or started
    calls, events, toClient, printed = {}, {}, {}, {}
    Integrations.invalidate()
end

local failures = 0
local function check(ok, what)
    if ok then
        io.write("ok   " .. what .. "\n")
    else
        failures = failures + 1
        io.write("FAIL " .. what .. "\n")
    end
end
local function has(entry)
    for _, c in ipairs(calls) do if c == entry then return true end end
    return false
end
local function printedMatch(pattern)
    for _, line in ipairs(printed) do if line:find(pattern) then return true end end
    return false
end
local function reportOf(area)
    for _, row in ipairs(Integrations.report()) do if row.area == area then return row end end
    return nil
end

-- ======================================================================
-- Settings: config.default.lua + config.lua
-- ======================================================================

boot("client")
check(Config.integrations.fuel == "auto" and Config.Debug == false and #printed == 0,
    "without config.lua the defaults apply, silently")

boot("client", 'return { debug = true, integrations = { fuel = "LegacyFuel" }, typo = 1 }')
check(Config.Debug == true and Config.integrations.fuel == "LegacyFuel" and Config.integrations.keys == "auto",
    "config.lua overrides single keys, the rest stays default")
check(printedMatch("unknown setting typo"), "an unknown key in config.lua is reported")

boot("client", "return {")
check(Config.integrations.fuel == "auto" and printedMatch("config.lua is ignored"),
    "a broken config.lua is reported and ignored as a whole")

boot("client", 'return { integrations = "LegacyFuel" }')
check(type(Config.integrations) == "table" and printedMatch("integrations must be a table"),
    "a value of the wrong type keeps the default")

boot("client", 'return { integrations = { fuel = os.exit } }')
check(printedMatch("config.lua is ignored"), "config.lua runs without globals (no os, no functions)")

boot("server", nil, nil, 'return { integrations = { fuel = "LegacyFuel" } }')
check(Config.integrations.fuel == "LegacyFuel" and printedMatch("config.lua has moved to config/config.lua"),
    "the operator's file at its old place is still read on the server, with a warning")

boot("server", 'return { integrations = { fuel = "ox_fuel" } }', nil, 'return { integrations = { fuel = "LegacyFuel" } }')
check(Config.integrations.fuel == "ox_fuel" and printedMatch("te_bridge/config.lua is ignored"),
    "with both files config/config.lua wins and the old one is reported")

files["my_res/config/config.default.lua"] = 'return { debug = false, ignored = { "1" }, url = "" }'
files["my_res/config/config.lua"] = 'return { ignored = { "2", "3" }, url = "https://example.com" }'
local other = registered.loadConfig("my_res", "config/")
check(other.url == "https://example.com" and #other.ignored == 2 and other.ignored[1] == "2" and other.debug == false,
    "export loadConfig reads another resource; a list replaces the default list")

files["my_res/config/config.default.lua"] = [[return {
    shops = { a = { label = "A", price = 1 } },
    prices = { adder = 100 },
    peds = {},
    groups = { cars = { x = { n = 1 } } },
}]]
files["my_res/config/config.lua"] = [[return {
    shops = { b = { label = "B", price = 2 } },
    prices = { zentorno = 200 },
    peds = { garage1 = { model = "m" } },
    groups = { cars = { y = { n = 2 } } },
}]]
printed = {}
local merged = registered.loadConfig("my_res", "config/", { "shops", "groups.*" })
check(merged.shops.b and merged.shops.b.price == 2 and merged.shops.a == nil,
    "a map named in whole is replaced by the operator's map")
check(merged.groups.cars.y and merged.groups.cars.x == nil, "* in whole stands for any one key")
check(merged.prices.adder == 100 and merged.prices.zentorno == nil and printedMatch("unknown setting prices.zentorno"),
    "a map not named in whole still merges key by key and reports unknown keys")
check(merged.peds.garage1 and merged.peds.garage1.model == "m", "an empty table of the defaults takes the operator's table")

-- ======================================================================
-- Register: contract, pending providers, priority, custom values
-- ======================================================================

boot("client")
check(Integrations.provide("fuel", { id = "broken_fuel", resources = { "broken_fuel" } }) == false
    and printedMatch("broken_fuel lacks set"), "a provider without the required function is refused")

Integrations.provide("future", { id = "early", resources = {}, run = function() end })
check(#Integrations.problems() == 1 and Integrations.problems()[1]:find("unknown area 'future'"),
    "a provider for an unknown area is listed as a problem")
Integrations.area("future", { side = "client", required = { "run" }, fallback = "early" })
check(#Integrations.problems() == 0 and Integrations.get("future").id == "early",
    "a provider registered before its area is attached when the area comes")

set({}, { ox_fuel = true, my_fuel = true })
Integrations.provide("fuel", { id = "my_fuel", resources = { "my_fuel" }, priority = 1, set = function() log("my_fuel") end })
registered.setFuel(5, 50)
check(has("my_fuel") and not has("statebag fuel=50.0"), "a provider with a lower priority wins under auto")

boot("client", 'return { integrations = { fooo = "x" } }')
check(printedMatch("unknown setting integrations.fooo"), "an unknown area in config.lua is reported")

-- ======================================================================
-- Client areas
-- ======================================================================

local resourceStubs = {
    LegacyFuel = { SetFuel = function(_, _, level) log("LegacyFuel " .. level) end },
    my_mechanic = { Fix = function(_, vehicle) log("my_mechanic " .. vehicle) end },
    broken = { Fix = function() error("boom") end },
    wasabi_carlock = { GiveKey = function(_, plate) log("wasabi " .. plate) end },
    AdvancedParking = { DeleteVehicle = function(_, v) log("advancedparking " .. v) end },
    my_medical = { setGodmode = function(_, on) log("godmode " .. tostring(on)) end },
}
for k, v in pairs(resourceStubs) do resources[k] = v end

boot("client")
check(registered.setFuel(5, 150) and has("native fuel 100.0"), "fuel: auto without fuel script sets the native level, capped at 100")
check(registered.getIntegration("fuel") == "native", "getIntegration names the fallback")
local row = reportOf("fuel")
check(row.mode == "auto" and row.provider == "native" and row.fallback == true and row.side == "client",
    "report: fuel on auto answers with the fallback")

set({}, { LegacyFuel = true, ox_fuel = true })
registered.setFuel(5, 80)
check(has("statebag fuel=80.0") and has("native fuel 80.0") and not has("LegacyFuel 80.0"),
    "fuel: auto prefers ox_fuel (state bag) over LegacyFuel")
row = reportOf("fuel")
check(row.provider == "ox_fuel" and row.resource == "ox_fuel" and row.version == "1.5.0" and not row.fallback,
    "report: resource and version of the provider")

set({ fuel = "LegacyFuel" })
registered.setFuel(5, 60)
check(has("LegacyFuel 60.0") and not has("statebag fuel=60.0"), "fuel = LegacyFuel calls its export")

set({ fuel = "LegacyFuel" }, {})
registered.setFuel(5, 60)
row = reportOf("fuel")
check(has("native fuel 60.0") and row.mode == "fixed" and row.fallback and row.problem:find("not started"),
    "a fixed script that does not run falls back and says why")

set({ fuel = "none" }, { ox_fuel = true })
registered.setFuel(5, 60)
check(has("native fuel 60.0") and not has("statebag fuel=60.0"), "fuel = none uses only the built-in fallback")

set({ fuel = "nope" })
registered.setFuel(5, 70)
check(has("native fuel 70.0") and printedMatch("unknown value 'nope'"), "an unknown value uses the fallback and warns")

set({ fuel = "auto", repair = "export:my_mechanic:Fix" }, { my_mechanic = true })
registered.repairVehicle(9)
check(has("my_mechanic 9") and not has("native repair") and has("native fuel 42.0"),
    "repair: export:<resource>:<function> gets the vehicle and the tank stays")
check(reportOf("repair").mode == "custom" and reportOf("repair").provider == "export:my_mechanic:Fix",
    "report: a custom export is named as it is set")

set({ repair = "export:broken:Fix" }, { broken = true })
registered.repairVehicle(9)
check(has("native repair") and printedMatch("failed"), "repair: a failing export falls back to native, once in the console")

set({ repair = "export:my_mechanic:Fix" }, {})
registered.repairVehicle(9)
check(has("native repair") and not has("my_mechanic 9"), "repair: export of a stopped resource falls back to native")

set({ keys = "auto" }, {})
check(registered.giveKeys(3) == false and #calls == 0 and #events == 0, "keys: auto without key script does nothing")

set({}, { wasabi_carlock = true })
registered.giveKeys(3)
check(has("wasabi AB 123"), "keys: wasabi_carlock gets the trimmed plate")

set({ keys = "event:my_keys:give" })
registered.giveKeys(3)
check(#events == 1 and events[1].name == "my_keys:give" and events[1].args[1] == 3
    and events[1].args[2] == "AB 123" and events[1].args[3] == 77, "keys: event:<name> gets vehicle, plate and model")

set({ keys = "auto" }, { ["qb-vehiclekeys"] = true })
registered.giveKeys(3)
check(#events == 1 and events[1].name == "vehiclekeys:client:SetOwner" and events[1].args[1] == "AB 123",
    "keys: qb-vehiclekeys gets vehiclekeys:client:SetOwner with the plate")

resources.te_garage = { GiveKeys = function(_, vehicle) log("te_garage give " .. vehicle) return true end }
set({ keys = "auto" }, { te_garage = true, ["qb-vehiclekeys"] = true })
registered.giveKeys(3)
check(has("te_garage give 3") and #events == 0, "keys: auto prefers te_garage over other key scripts")

-- target (client): providers, the prompt fallback, the options
set({}, {})
check(Integrations.get("target").id == "prompt", "target: without a target script the prompt answers")
set({}, { ox_target = true, ["qb-target"] = true })
check(Integrations.get("target").id == "ox_target", "target: auto prefers ox_target")
set({}, { ["qb-target"] = true })
check(Integrations.get("target").id == "qb-target", "target: auto finds qb-target")
set({ target = "ox_target" }, {})
check(Integrations.get("target").id == "prompt" and reportOf("target").problem, "target: a fixed script that does not run falls back to the prompt")
local selected = 0
local targetOptions = Target_cleanOptions({
    { label = "Open stash", icon = "box", distance = 2.5, onSelect = function() selected = selected + 1 end },
    { label = "", onSelect = function() end },
    { label = "No action" },
    { label = "Locked", canInteract = function() return false end, onSelect = function() end },
})
check(#targetOptions == 2 and targetOptions[1].distance == 2.5 and targetOptions[2].distance == 2.0,
    "target: options without label or action fall away, distance defaults to 2 m")
check(Target_cleanOptions({ { label = "x" } }) == nil and Target_cleanOptions("x") == nil, "target: nothing usable, nil")
check(Target_promptOption(targetOptions, 1.0) == targetOptions[1], "target: the prompt offers the first option in reach")
check(Target_promptOption(targetOptions, 2.6) == nil, "target: out of reach, no prompt")
check(Target_promptOption({ targetOptions[2] }, 1.0) == nil, "target: canInteract false, no prompt")
do
    local nothing = Target_cleanOptions({ { label = "Clean", canInteract = function() return nil end, onSelect = function() end } })
    check(Target_promptOption(nothing, 1.0) == nil and Target_toOx(nothing)[1].canInteract(1) == false
        and Target_toQbTarget(nothing).options[1].canInteract(1) == false, "target: a check that finds nothing hides the option everywhere")
    local plain = Target_cleanOptions({ { label = "Trade", onSelect = function() end },
        { label = "Respawn", whenDown = true, onSelect = function() end } })
    local before = Revive_selfDown
    Revive_selfDown = function() return true end -- luacheck: ignore 111 121 122
    local ox = Target_toOx(plain)
    check(ox[1].canInteract(1) == false and ox[2].canInteract(1) == true and Target_promptOption(plain, 1.0) == plain[2],
        "target: who is down gets only what says whenDown")
    Revive_selfDown = before -- luacheck: ignore 111 121 122
    check(Target_toOx(plain)[1].canInteract(1) == true, "target: standing again, everything is back")
end
local qb = Target_toQbTarget(targetOptions)
qb.options[1].action()
check(#qb.options == 2 and qb.distance == 2.5 and selected == 1 and qb.options[1].icon == "box",
    "target: qb-target gets its options with action and the largest distance")
check(registered.addTargetPoint("p:1", { x = 1, y = 2, z = 3 }, { { label = "x" } }) == false,
    "target: a point without a usable option is refused")
local oxOptions = Target_toOx(targetOptions, "res:key")
local picked
targetOptions[1].onSelect = function(entity) picked = entity end
Target_toOx(targetOptions)[1].onSelect({ entity = 42 })
check(oxOptions[1].name == "res:key:1" and oxOptions[2].name == "res:key:2" and picked == 42,
    "target: ox_target gets unique names per caller and onSelect gets the entity")
check(Target_promptOption({ { label = "x", distance = 2.0, canInteract = function(e) return e == 7 end,
    onSelect = function() end } }, 1.0, 7) ~= nil, "target: canInteract of an entity target gets the entity")
local always = { label = "Bank", distance = 3.0, onSelect = function() end }
local situational = { label = "Deliver", distance = 2.0, canInteract = function() return true end, onSelect = function() end }
check(Target_promptOption({ always, situational }, 1.0) == situational and Target_promptOption({ always, situational }, 2.5) == always,
    "target: the prompt prefers an allowed conditional option, the unconditional one stays the fallback")

-- target entities: several resources on one entity
local record = Target_entitySet(nil, "te_banking", Target_cleanOptions({ { label = "Bank", distance = 3.0, onSelect = function() end } }))
record = Target_entitySet(record, "te_transport", Target_cleanOptions({ { label = "Deliver", onSelect = function() end },
    { label = "Turn in", onSelect = function() end } }))
check(#record.options == 3 and record.options[1].label == "Bank" and record.options[3].label == "Turn in" and record.reach == 3.0,
    "target entity: the options of both resources are merged, first owner first, reach = largest distance")
record = Target_entitySet(record, "te_banking", Target_cleanOptions({ { label = "Bank 2", onSelect = function() end } }))
check(#record.options == 3 and record.options[1].label == "Bank 2" and record.reach == 2.0,
    "target entity: adding again replaces only the own options and keeps the place")
record = Target_entityDrop(record, "te_banking")
check(record and #record.options == 2 and record.options[1].label == "Deliver", "target entity: removing one owner keeps the others")
check(Target_entityDrop(record, "nobody") == record, "target entity: an unknown owner changes nothing")
check(Target_entityDrop(record, "te_transport") == nil, "target entity: without owners the record goes")

alive = true
local oxSeen = {}
resources.ox_target = {
    addLocalEntity = function(_, entity, options)
        local labels = {}
        for _, o in ipairs(options) do labels[#labels + 1] = o.label end
        oxSeen[#oxSeen + 1] = ("add %d %s"):format(entity, table.concat(labels, ","))
    end,
    removeLocalEntity = function(_, entity) oxSeen[#oxSeen + 1] = "remove " .. entity end,
}
set({}, { ox_target = true })
local invoking = GetInvokingResource
GetInvokingResource = function() return "te_banking" end
check(registered.addTargetEntity(50, { { label = "Bank", onSelect = function() end } }) == true, "target entity: added")
GetInvokingResource = function() return "te_transport" end
registered.addTargetEntity(50, { { label = "Deliver", onSelect = function() end } })
check(oxSeen[1] == "add 50 Bank" and oxSeen[2] == "remove 50" and oxSeen[3] == "add 50 Bank,Deliver",
    "target entity: ox_target gets the merged list of both resources at once")
oxSeen = {}
GetInvokingResource = function() return "te_banking" end
registered.removeTargetEntity(50)
check(oxSeen[1] == "remove 50" and oxSeen[2] == "add 50 Deliver" and Target.entities[50] ~= nil,
    "target entity: removing the options of one resource leaves the other's on the entity")
registered.addTargetEntity(50, { { label = "Bank", onSelect = function() end } })
oxSeen = {}
fire("onClientResourceStop", "te_transport")
check(oxSeen[1] == "remove 50" and oxSeen[2] == "add 50 Bank", "target entity: a stopping resource takes only its own options")
oxSeen = {}
fire("onClientResourceStop", "te_banking")
check(#oxSeen == 1 and oxSeen[1] == "remove 50" and Target.entities[50] == nil, "target entity: the last owner gone, the entity is free")
GetInvokingResource = invoking
resources.ox_target = nil
set({}, {})

-- target: interaction mode (auto | target | prompt)
local tmode, twarn = Target_mode(nil, nil)
check(tmode == "auto" and #twarn == 0, "interaction: nothing set, auto")
check(Target_mode("prompt", "target") == "prompt", "interaction: the panel wins over Config.interaction")
tmode, twarn = Target_mode("E", "target")
check(tmode == "target" and #twarn == 1 and twarn[1]:find("panel"), "interaction: an invalid panel value is skipped with a warning")
tmode, twarn = Target_mode("", "bogus")
check(tmode == "auto" and #twarn == 1, "interaction: an invalid config value falls back to auto")
local oxProvider = { id = "ox_target" }
check(Target_backend("prompt", oxProvider) == Target.PROMPT, "interaction: prompt takes the prompt while a target script runs")
check(Target_backend("auto", oxProvider) == oxProvider and Target_backend("auto", nil) == Target.PROMPT,
    "interaction: auto keeps the target script, without one the prompt")
check(Target_backend("target", oxProvider) == oxProvider and Target_backend("target", Target.PROMPT) == Target.PROMPT,
    "interaction: target without a target script uses the prompt")

-- target: the prompt with several options
local picks = {}
-- prompt: distance to bones and to the box of large models (a stockade is about 8.4 m long, its middle 4.2 m from the rear)
do
    local truck = Target_shape({ x = -1.4, y = -4.2, z = -1.2 }, { x = 1.4, y = 3.4, z = 1.8 })
    check(truck.large and not Target_shape({ x = -0.4, y = -0.3, z = -1.0 }, { x = 0.4, y = 0.3, z = 1.0 }).large,
        "prompt: a truck is measured to its box, a ped to its middle")
    check(Target_boxDistance({ x = 0, y = 0, z = 0 }, truck) == 0
        and math.abs(Target_boxDistance({ x = 0, y = -5.2, z = 0 }, truck) - 1.0) < 1e-6
        and math.abs(Target_boxDistance({ x = 4.4, y = 7.4, z = 0 }, truck) - 5.0) < 1e-6,
        "prompt: distance to the box, inside 0, behind the rear, off a corner")

    local deposit = { label = "Store", distance = 4.0, canInteract = function() return true end }
    local tyre = { label = "Tyre", distance = 1.0 }
    local car = { options = { deposit, tyre }, entity = 5, key = 4.6,
        distance = function(o) return o == deposit end }
    local ped = { options = { { label = "Talk", distance = 2.0, canInteract = function() return false end } }, entity = 6,
        key = 1.0, distance = 1.0 }
    local list, entities, entity = Target_promptPick({ car, ped })
    check(entity == 5 and entities[deposit] == 5 and #list == 1 and list[1] == deposit,
        "prompt: a closer entity that offers nothing does not hide the next one; only the option at its bone is offered")
    local wax = { options = { { label = "Wax", distance = 2.0 } }, entity = 5, key = 4.6, distance = function() return true end }
    list = Target_promptPick({ car, { options = { { label = "Far" } }, entity = 9, key = 9, distance = function() return true end }, wax })
    check(#list == 3 and list[2].label == "Wax" and list[3].label == "Far", "prompt: another group on the same entity comes with it, then another place in reach")
    check(Target_promptPick({}) == nil, "prompt: nothing in reach, nothing offered")
end

local promptList = Target_cleanOptions({
    { label = "Bank", onSelect = function(e) picks[#picks + 1] = "bank " .. tostring(e) end },
    { label = "Deliver", canInteract = function(e) return e == 9 end, onSelect = function(e) picks[#picks + 1] = "deliver " .. tostring(e) end },
    { label = "Far", distance = 0.5, onSelect = function() picks[#picks + 1] = "far" end },
})
local offered = Target_promptOptions(promptList, 1.0, 9)
check(#offered == 2 and offered[1].label == "Deliver" and offered[2].label == "Bank",
    "prompt: every allowed option in reach, the conditional one first")
check(#Target_promptOptions(promptList, 1.0, 8) == 1, "prompt: canInteract still filters")
check(Target_promptText({ offered[2] }) == "[E] Bank" and Target_promptText(offered, nil, offered[1]) == "[E] Deliver (+1)",
    "prompt: the text names the lead option and how many more")
check(Target_promptText(offered) == "[E] Interact (+1)", "prompt: without a lead a neutral text")
check(Target_promptLead(offered, nil) == offered[1], "prompt: options of one resource, the first one names it")
do
    local bankOption = { label = "Bank", onSelect = function() end }
    local record = Target_entitySet(nil, "te_transport", Target_cleanOptions({
        { label = "Deliver", canInteract = function() return true end, onSelect = function() end } }))
    record = Target_entitySet(record, "te_banking", Target_cleanOptions({ bankOption }))
    local list = Target_promptOptions(record.options, 1.0, 9)
    check(list[1].label == "Deliver", "prompt: the conditional option stays the one E takes without a menu")
    check(Target_promptText(list, nil, Target_promptLead(list, "te_banking")) == "[E] Bank (+1)",
        "prompt: the resource that created the ped names the prompt")
    check(Target_promptLead(list, nil) == nil and Target_promptLead(list, "someone") == nil,
        "prompt: several resources and an unknown creator, no lead")
    check(Target_promptLead({ list[1] }, "te_banking") == list[1], "prompt: the creator's option is not offered, only the other one")
    local line, text = Target_promptLine(list, "te_banking", true)
    check(#line == 2 and line[1].label == "Bank" and line[2].label == list[1].label and text == "[E] Bank (+1)",
        "prompt: the option the hint names is the first line of the menu")
    line, text = Target_promptLine(list, "te_banking", false)
    check(line[1] == list[1] and text == ("[E] %s (+1)"):format(list[1].label), "prompt: without a menu the hint names what E runs")

    -- the property behind both, with random lists: a hint that names an option names the first one, and nothing gets lost
    math.randomseed(22)
    local owners, broken = { "a", "b", "c" }, nil
    for n = 1, 500 do
        local all, on = {}, {}
        for i = 1, math.random(1, 5) do
            all[i] = { label = n .. "." .. i, owner = owners[math.random(1, 3)], first = i == 1 and math.random() < 0.2 or nil }
            on[all[i]] = math.random(1, 2)
        end
        local ordered, hint = Target_promptLine(all, owners[math.random(1, 4)], math.random() < 0.7, nil, on, 1)
        local named = hint:match("(%d+%.%d+)")
        local seen = {}
        for _, o in ipairs(ordered) do seen[o] = true end
        for _, o in ipairs(all) do if not seen[o] then broken = "lost " .. o.label end end
        if #ordered ~= #all or (named and named ~= ordered[1].label) then broken = hint end
    end
    check(broken == nil, "prompt: hint and first line always agree (" .. tostring(broken) .. ")")
end
local shownMenu
Target_promptSelect(offered, 9, function(menu) shownMenu = menu; return true end)
check(shownMenu and #shownMenu.options == 2 and shownMenu.options[1].title == "Deliver" and #picks == 0,
    "prompt: several options open a menu, nothing runs yet")
shownMenu.options[2].onSelect()
check(picks[1] == "bank 9", "prompt: a menu entry runs its option with the entity")
picks = {}
Target_promptSelect(offered, 9, function() return false end)
check(picks[1] == "deliver 9", "prompt: without a menu script the first option runs")
picks = {}
Target_promptSelect({ offered[2] }, 4, function() error("no menu for one option") end)
check(picks[1] == "bank 4", "prompt: one option runs at once")
for _, lang in ipairs({ "en", "de" }) do
    local source = readDisk("te_bridge/locales/" .. lang .. ".json") or ""
    local complete = true
    for key in pairs(Target.TEXTS) do if not source:find('"' .. key .. '"', 1, true) then complete = false end end
    check(complete, "prompt: locales/" .. lang .. ".json has every text of the prompt")
end

-- target: switching the mode moves the entities between target script and prompt
local bagHandlers = {}
local bagStub = AddStateBagChangeHandler
AddStateBagChangeHandler = function(key, _, fn) bagHandlers[key] = fn end
boot("client")
AddStateBagChangeHandler = bagStub
alive = true
oxSeen = {}
resources.ox_target = {
    addLocalEntity = function(_, entity) oxSeen[#oxSeen + 1] = "add " .. entity end,
    removeLocalEntity = function(_, entity) oxSeen[#oxSeen + 1] = "remove " .. entity end,
}
set({}, { ox_target = true })
registered.addTargetEntity(60, { { label = "Talk", onSelect = function() end } })
check(oxSeen[1] == "add 60" and Target.entities[60].provider.id == "ox_target", "interaction: auto hands the entity to ox_target")
oxSeen = {}
bagHandlers.teInteraction("global", "teInteraction", "prompt")
check(oxSeen[1] == "remove 60" and #oxSeen == 1 and Target.entities[60].provider == nil,
    "interaction: switching to prompt takes the entity from ox_target at once")
oxSeen = {}
registered.addTargetEntity(60, { { label = "Talk 2", onSelect = function() end } })
check(#oxSeen == 0, "interaction: in prompt mode nothing new goes to ox_target")
bagHandlers.teInteraction("global", "teInteraction", "auto")
check(oxSeen[1] == "add 60" and Target.entities[60].provider.id == "ox_target", "interaction: back to auto, ox_target gets it again")
oxSeen = {}
bagHandlers.teInteraction("global", "teInteraction", "auto")
check(#oxSeen == 0, "interaction: the same mode again changes nothing")
resources.ox_target = nil
set({}, {})

-- progress, minigame, dispatch (clean-up of what callers send)
check(Progress_clean({ duration = 0 }) == nil and Progress_clean({ duration = 1500, label = "x", canCancel = true }).canCancel == true,
    "progress: a bar needs a duration, canCancel = true lets it be cancelled")
check(Progress_clean({ duration = 10, anim = { dict = "a" } }).anim == nil, "progress: an animation without clip falls away")
check(Minigame_cleanResult(nil).why == "silent" and Minigame_cleanResult({ won = true, score = "3" }).score == 3,
    "minigame: no answer means silent, the score is a number")
local call = Dispatch_clean({ text = "Shots", coords = { x = 1, y = 2 }, priority = 9, jobs = { "police", 3 } })
check(call.title == "Shots" and call.priority == 3 and call.coords.z == 0.0 and #call.jobs == 1,
    "dispatch: title from the text, priority 1 to 3, only job names")
check(Dispatch_clean({}) == nil, "dispatch: nothing to say, nil")

-- voice: radio frequencies as strings, "0" = none
check(Voice_frequency(911) == "911" and Voice_frequency("961.0") == "961.0", "voice: a frequency stays a string")
check(Voice_frequency(nil) == "0" and Voice_frequency(false) == "0" and Voice_frequency("abc") == "0",
    "voice: no or a broken frequency is 0")

-- menu (client)
local picked
check(registered.showMenu({ title = "Elevator", options = { { title = "Roof", onSelect = function() end } } }) == false,
    "menu: without a menu script false")
check(registered.showMenu({ options = {} }) == false, "menu: no option, nothing shown")
local menu = Menu_clean({ title = "Elevator", options = {
    { title = "Roof", description = "", icon = "elevator", onSelect = function() picked = "roof" end },
    { title = "" },
    { title = "Lobby", disabled = 1 },
} })
check(menu.id == "te_bridge_menu" and #menu.options == 2 and menu.options[1].description == nil
    and menu.options[2].disabled == false, "menu: cleaned up (empty titles out, id and flags)")
local qbMenu = Menu_toQbMenu(menu)
qbMenu[2].params.event()
check(qbMenu[1].isMenuHeader and qbMenu[2].header == "Roof" and picked == "roof", "menu: qb-menu rows with a header")
local shown
resources.ox_lib = { registerContext = function(_, data) shown = data end, showContext = function(_, id) log("show " .. id) end }
set({}, { ox_lib = true })
check(registered.showMenu({ id = "lift", title = "Elevator", options = { { title = "Roof" } } }) == true
    and shown.id == "lift" and has("show lift"), "menu: ox_lib registers and shows the context menu")

-- society (server): amounts
check(Society_amount("250") == 250 and Society_amount(0) == nil and Society_amount(1.5) == nil, "society: only positive whole amounts")

-- prices (server): service prices are whole numbers from 0
check(Prices_whole("250") == 250 and Prices_whole(0) == 0 and Prices_whole(-1) == nil and Prices_whole(2.5) == nil
    and Prices_whole("x") == nil, "prices: whole service prices from 0, nothing else")
do
    local own = function(n) return n == "pistol" and { label = "Pistol", degrade = 5 } or nil end
    local list = function() return { tyre = { label = "Tyre", weight = 8000 } } end
    check(Inventory_definition("pistol", own, list).degrade == 5, "item definition: the inventory's own first")
    check(Inventory_definition("tyre", nil, list).label == "Tyre"
        and Inventory_definition("tyre", function() return nil end, list).weight == 8000,
        "item definition: without one (qb-inventory) the item list counts")
    check(Inventory_definition("ghost", own, list) == nil and Inventory_definition(nil, own, list) == nil
        and Inventory_definition("tyre", nil, nil) == nil, "item definition: unknown or nothing to ask is nil")
end
do
    local seeds = Prices_seedEntries({ { key = "bread", price = 1.234, label = "Bread" }, { key = "", price = 1 },
        { key = "fee", price = 0 }, { key = "neg", price = -1 }, "junk", { key = "nolabel", price = 2 } })
    check(#seeds == 3 and seeds[1].price == 1.23 and seeds[2].price == 0 and seeds[3].label == "nolabel",
        "prices: seed entries need a key and a price from 0, label falls back to the key")
end

-- weather (server): answers of a provider cleaned up
check(Weather_clean(nil) == nil and Weather_clean({ temperature = 20 }) == nil, "weather: no weather type, nothing")
local wx = Weather_clean({ weather = "rain", temperature = "12.5", minute = 2000, forecast = { { at = 60, weather = "clear" }, { at = "x", weather = "fog" } } })
check(wx.weather == "RAIN" and wx.temperature == 12.5 and wx.minute == nil and #wx.forecast == 1 and wx.forecast[1].weather == "CLEAR",
    "weather: capitals, numbers, invalid minute and forecast steps dropped")

-- prices (server): answers of a provider cleaned up
check(Prices_clean(nil) == nil and Prices_clean(0) == nil and Prices_clean(-5) == nil and Prices_clean("x") == nil
    and Prices_clean(0 / 0) == nil and Prices_clean(math.huge) == nil, "prices: no positive finite number, no price")
check(Prices_clean("12.345") == 12.35 and Prices_clean(40) == 40, "prices: numbers rounded to cents")

-- input, skill check (client): cleaning up
-- progress, input, skill check (client): cleaning up
check(Progress_clean({ label = "Wax", duration = 0 }) == nil and Progress_clean("x") == nil, "progress: no duration, nothing")
local bar = Progress_clean({ label = "Wax", duration = 2500, canCancel = 1 })
check(bar.duration == 2500 and bar.canCancel == false and next(bar.disable) == nil, "progress: cleaned up (flags, disable)")
local fields = Input_cleanFields({ { label = "Price", type = "number", min = "1" }, { type = "input" }, { label = "Note", type = "x" } })
check(#fields == 2 and fields[1].min == 1 and fields[2].type == "input", "input: fields without label fall away, unknown type is input")
check(Input_cleanFields({}) == nil, "input: no field, nil")
local rounds = SkillCheck_clean({ "easy", "brutal" })
check(rounds[1] == "easy" and rounds[2] == "medium" and SkillCheck_clean("hard")[1] == "hard", "skillcheck: unknown level is medium")
check(SkillCheck_clean({}) == nil, "skillcheck: no round, nil")

-- stash (client)
check(registered.openStash("police_1") == false, "inventory: without stashes the client cannot open one")
resources.ox_inventory = { openInventory = function(_, kind, name) log("open " .. kind .. " " .. name) end }
set({}, { ox_inventory = true })
check(registered.openStash("police_1") == true and has("open stash police_1"), "inventory: ox_inventory opens the stash on the client")
set({}, { ["qb-inventory"] = true })
registered.openStash("police_1")
check(#events == 1 and events[1].server and events[1].name == "te_bridge:openStash", "inventory: qb-inventory asks the server")
resources.ox_inventory = nil

set({}, {})
check(registered.openClothing() == false and #events == 0, "clothing: auto without clothing script reports false")
set({}, { esx_skin = true })
registered.openClothing()
check(#events == 1 and events[1].name == "esx_skin:openSaveableMenu", "clothing: esx_skin opens its saveable menu")
set({}, { esx_skin = true })
check(registered.openOutfitMenu() == true and #events == 1 and events[1].name == "esx_skin:openSaveableRestrictedMenu",
    "clothing: esx_skin cloakroom opens the restricted saveable menu")
local parts = events[1].args[3] or {}
local partSet = {}
for _, name in ipairs(parts) do partSet[name] = true end
check(events[1].args[1] == nil and partSet.torso_1 and partSet.pants_1 and not partSet.sex and not partSet.face
    and not partSet.hair_1 and not partSet.skin, "clothing: esx_skin cloakroom allows clothes, not sex, face, hair or skin")
set({}, { ["qb-clothing"] = true })
registered.openOutfitMenu()
check(#events == 1 and events[1].name == "qb-clothing:client:openOutfitMenu", "clothing: qb-clothing cloakroom opens saved outfits")
set({ clothing = "event:my_clothes:open" }, {})
registered.openOutfitMenu()
check(#events == 1 and events[1].name == "my_clothes:open", "clothing: custom provider without outfit opens its menu")
set({ clothing = "auto" }, {})
check(registered.openOutfitMenu() == false and #events == 0, "clothing: cloakroom without clothing script reports false")
set({}, { esx_status = true })
registered.fillNeeds()
check(#events == 2 and events[1].name == "esx_status:set" and events[1].args[1] == "hunger"
    and events[2].args[1] == "thirst", "needs: esx_status gets hunger and thirst")
set({ invincible = "export:my_medical:setGodmode" }, { my_medical = true })
registered.setInvincible(true)
check(has("godmode true"), "invincible: custom export gets the flag")
set({ invincible = "auto" }, {})
check(registered.setInvincible(true) == false, "invincible: nothing set up, nothing called")

alive = true
set({}, { AdvancedParking = true })
check(registered.deleteVehicle(4) == true and calls[1] == "advancedparking 4" and calls[2] == "native delete",
    "persistence: AdvancedParking first, then the vehicle is deleted")
alive = true
set({}, {})
check(registered.deleteVehicle(4) == true and has("native delete"), "persistence: without a parking script only deleted")

-- ---- notify (client) ----
local msg = { title = "Report", text = "Sent", kind = "info", duration = 8000 }
set({ notify = "auto" }, { ox_lib = true, es_extended = true })
registered.notify(msg)
check(#events == 1 and events[1].name == "ox_lib:notify" and events[1].args[1].type == "inform"
    and events[1].args[1].description == "Sent", "notify: auto picks ox_lib, info becomes inform")
check(notified[1].text == "Sent" and notified[2] == true, "notify: te_bridge:notified after a shown message")
set({}, {})
registered.notify(msg)
check(notified[1].text == "Sent" and notified[2] == false, "notify: te_bridge:notified says when nothing could show it")
set({ notify = "auto" }, { ox_lib = true, es_extended = true })
registered.notify(msg)
check(events[1].args[1].position == "center-right", "notify: ox_lib gets the default position notifyPosition")
Config.notifyPosition = "top-left"
set({}, { ox_lib = true })
registered.notify(msg)
check(events[1].args[1].position == "top-left", "notify: ox_lib gets the configured position")
Config.notifyPosition = "middle"
set({}, { ox_lib = true })
registered.notify(msg)
check(events[1].args[1].position == nil, "notify: an unknown position leaves ox_lib's own default")
Config.notifyPosition = "center-right"
set({}, { es_extended = true })
registered.notify(msg)
check(events[1].name == "esx:showNotification" and events[1].args[1] == "Sent" and events[1].args[2] == "info"
    and events[1].args[4] == "Report", "notify: auto falls back to ESX")
set({}, { ["qb-core"] = true })
registered.notify({ text = "x", kind = "warning" })
check(events[1].name == "QBCore:Notify" and events[1].args[1] == "x" and events[1].args[2] == "primary",
    "notify: auto falls back to QBCore, warning becomes primary")
set({}, {})
check(registered.notify(msg) == false and #events == 0, "notify: nothing runs, nothing shown")
set({ notify = "event:my_hud:notify" })
registered.notify({ text = "hi", kind = "weird" })
check(events[1].name == "my_hud:notify" and events[1].args[1].text == "hi" and events[1].args[1].kind == "info",
    "notify: event:<name> gets the cleaned-up table")
check(registered.notify({ text = "" }) == false, "notify: no text, no message")
check(type(registered["event:te_bridge:notify"]) == "function", "notify: the client listens for messages of the server")

-- ---- announce (client) ----
set({ notify = "auto", announce = "auto" }, { ox_lib = true })
check(registered.announce({ title = "News", text = "Restart soon" }) == true and #events == 1
    and events[1].name == "ox_lib:notify" and events[1].args[1].description == "Restart soon"
    and events[1].args[1].title == "News" and events[1].args[1].duration == 20000,
    "announce: without an announce script it becomes a message (notify), 20 s by default")
set({ announce = "event:my_hud:announce" })
registered.announce({ text = "Hi", duration = 5000 })
check(#events == 1 and events[1].name == "my_hud:announce" and events[1].args[1].text == "Hi"
    and events[1].args[1].duration == 5000, "announce: event:<name> gets the cleaned-up table")
set({ announce = "auto" }, {})
check(registered.announce({ text = "Hi" }) == false and #events == 0, "announce: no notify script either, nothing shown")
check(registered.announce({ text = "" }) == false, "announce: no text, no announcement")
check(type(registered["event:te_bridge:announce"]) == "function", "announce: the client listens for the server")

-- ---- needs: read and set (client) ----
local esxValues = { hunger = 500000, thirst = 250000 }
local realTriggerEvent = TriggerEvent
TriggerEvent = function(name, need, value)
    if name == "esx_status:getStatus" then return value({ val = esxValues[need] }) end
    if name == "esx_status:set" then esxValues[need] = value end
    realTriggerEvent(name, need, value)
end
set({}, { esx_status = true })
check(registered.getNeed("hunger") == 50 and registered.getNeed("thirst") == 25, "needs: esx_status values as percent")
check(registered.setNeed("hunger", 80) == true and esxValues.hunger == 800000, "needs: setNeed writes esx_status units")
check(registered.getNeed("stress") == nil and registered.setNeed("stress", 10) == false, "needs: only hunger and thirst")
check(registered.setNeed("thirst", 150) == true and esxValues.thirst == 1000000, "needs: values are capped at 100 %")
TriggerEvent = realTriggerEvent
-- changes come as te_bridge:needsChanged from esx_status:onTick; getNeed then answers from the cache
local statusReads = 0
TriggerEvent = function(name, need, value)
    if name == "esx_status:getStatus" then statusReads = statusReads + 1; return value({ val = esxValues[need] }) end
    realTriggerEvent(name, need, value)
end
set({}, { esx_status = true })
fire("esx_status:onTick", { { name = "hunger", val = 400000, percent = 40 }, { name = "stress", percent = 10 } })
check(#events == 1 and events[1].name == "te_bridge:needsChanged" and events[1].args[1].hunger == 40
    and events[1].args[1].stress == nil, "needs: esx_status:onTick becomes te_bridge:needsChanged (hunger/thirst only)")
fire("esx_status:onTick", { { name = "hunger", val = 400000, percent = 40 } })
check(#events == 1, "needs: an unchanged value sends no event")
check(registered.getNeed("hunger") == 40 and statusReads == 0, "needs: getNeed answers from the cache")
TriggerEvent = realTriggerEvent

-- QBCore/Qbox: PlayerData from QBCore:Player:SetPlayerData, never the core object per call
local coreFetches, dataFetches = 0, 0
resources["qb-core"] = { GetCoreObject = function()
    coreFetches = coreFetches + 1
    return { Functions = { GetPlayerData = function()
        dataFetches = dataFetches + 1
        return { citizenid = "CIT1", metadata = { hunger = 90, thirst = 80 } }
    end } }
end }
set({}, { ["qb-smallresources"] = true, ["qb-core"] = true })
check(registered.getNeed("hunger") == 90 and registered.getNeed("thirst") == 80 and coreFetches == 1 and dataFetches == 1,
    "needs: qb reads PlayerData once when nothing is cached")
events = {}
registered["event:QBCore:Player:SetPlayerData"]({ citizenid = "CIT1", metadata = { hunger = 55, thirst = 80 } })
check(#events == 1 and events[1].name == "te_bridge:needsChanged" and events[1].args[1].hunger == 55
    and events[1].args[1].thirst == nil, "needs: SetPlayerData sends te_bridge:needsChanged for the changed need")
check(registered.getNeed("hunger") == 55 and coreFetches == 1 and dataFetches == 1,
    "needs: getNeed after SetPlayerData without any framework call")
GetGameTimer = GetGameTimer or function() return clock end
clock = clock + 250
check(Revive_selfDown() == false, "own down state: standing")
do
    local down = registered["event:QBCore:Player:SetPlayerData"]
    local kept = #events
    down({ citizenid = "CIT1", metadata = { hunger = 55, thirst = 80, inlaststand = true } })
    clock = clock + 250
    check(Revive_selfDown() == true, "own down state: QBCore's metadata counts, the ped is alive")
    check(registered.isPlayerDown() == true, "isPlayerDown: the same answer for other resources")
    down({ citizenid = "CIT1", metadata = { hunger = 55, thirst = 80, inlaststand = false } })
    clock = clock + 250
    check(Revive_selfDown() == false and #events == kept, "own down state: up again")
    local changed = registered["event:QBCore:Client:OnPlayerUpdated"]
    changed("metadata", { hunger = 55, isdead = true })
    clock = clock + 250
    check(Revive_selfDown() == true, "own down state: newer qb-core sends only the changed key")
    changed("metadata", { hunger = 54.9 })
    changed("money", { cash = 1 })
    clock = clock + 250
    check(Revive_selfDown() == true, "own down state: a part without the field says nothing")
    changed("all", { citizenid = "CIT1", metadata = { hunger = 40, thirst = 80, isdead = false } })
    clock = clock + 250
    check(Revive_selfDown() == false and registered.getNeed("hunger") == 40 and events[#events].args[1].hunger == 40,
        "own down state and needs: the key all carries everything")
    changed("metadata", { hunger = 30 })
    check(registered.getNeed("hunger") == 30 and registered.getNeed("thirst") == 80, "needs: a single change of newer qb-core")
end
registered["event:QBCore:Client:OnPlayerUnload"]()
clock = clock + 1000
check(registered.getNeed("hunger") == nil and dataFetches == 1, "needs: unloaded, no fetch more often than every 5 s")
resources["qb-core"] = nil

set({ needs = "export:my_needs:Fill" }, { my_needs = true })
check(registered.getNeed("hunger") == nil, "needs: a custom export only fills, reading is not possible")
set({ needs = "auto" }, {})
check(registered.getNeed("hunger") == nil and registered.setNeed("hunger", 50) == false, "needs: no script, nothing read or set")

-- ---- target timing and grid (client) ----
check(Target_nextWait(0, 5) == 0 and Target_nextWait(-1, 5) == 0, "target: at a threshold, the next round at once")
check(Target_nextWait(4, 0) == 250, "target: 4 m at walking pace, half of the 500 ms needed at 8 m/s")
check(Target_nextWait(100, 1) == Target.MAX_WAIT_MS, "target: far away, at most MAX_WAIT_MS")
check(Target_nextWait(20, 40) == 250, "target: in a vehicle the wait follows the speed")
check(Target.GRID_CELL > Target.SPAWN_DISTANCE, "target: a grid cell is larger than the spawn distance")
local tgrid, seen = {}, {}
local near, far = { coords = { x = 10, y = 10 } }, { coords = { x = 260, y = 10 } }
local edge = { coords = { x = -45, y = 60 } }
Target_gridAdd(tgrid, near); Target_gridAdd(tgrid, far); Target_gridAdd(tgrid, edge)
Target_gridEach(tgrid, 5, 5, function(e) seen[e] = true end)
check(seen[near] and seen[edge] and not seen[far], "target: the grid finds the points in the cells around the player")
Target_gridRemove(tgrid, near); seen = {}
Target_gridEach(tgrid, 5, 5, function(e) seen[e] = true end)
check(not seen[near] and seen[edge], "target: a removed point is gone from the grid")

-- ---- hud: minimap only on a real change ----
check(Hud_radarChange(true, false) == false, "hud: hiding hides the minimap once")
check(Hud_radarChange(true, true) == nil, "hud: hidden again, the minimap is left alone")
check(Hud_radarChange(false, true) == true, "hud: showing again restores the minimap the bridge hid")
check(Hud_radarChange(false, false) == nil, "hud: never shows a minimap the HUD script hid itself")

-- ---- voice (client) ----
local listening = false
resources["yaca-voice"] = {
    setSpectatingPlayer = function(_, id) listening = id; log("listen " .. tostring(id)) end,
    getSpectatingPlayer = function() return listening end,
    setPlayerAliveStatus = function(_, src, alive) log("alive " .. src .. " " .. tostring(alive)) end,
    getPlayerAliveStatus = function() return true end,
    isPlayerTalking = function(_, id) return id == 4 end,
}
set({}, { ["yaca-voice"] = true })
check(registered.isPlayerTalking(4) == true and registered.isPlayerTalking(5) == false,
    "voice: yaca-voice says who is talking")
check(registered.setVoiceListenTarget(7) == true and has("listen 7") and registered.getVoiceListenTarget() == 7,
    "voice: yaca-voice hears from the target")
check(registered.setVoiceListenTarget(false) == true and has("listen false") and registered.getVoiceListenTarget() == false,
    "voice: false resets the listening position")
set({}, {})
check(registered.setVoiceListenTarget(7) == false and registered.getVoiceListenTarget() == nil,
    "voice: without a voice script nothing happens")
check(registered.isPlayerTalking(4) == nil, "voice: without a voice script nobody is known to talk")

-- ---- screenshot (client) ----
local shot = Screenshot_options({ encoding = "gif", quality = 3 })
check(shot.encoding == "jpg" and shot.quality == 1.0, "screenshot: unknown encoding is jpg, quality is capped")
local uploaded
resources["screenshot-basic"] = {
    requestScreenshotUpload = function(_, url, field, options, cb)
        log("shot " .. url .. " " .. field .. " " .. options.encoding)
        cb("{}")
    end,
}
set({}, { ["screenshot-basic"] = true })
check(registered.uploadScreenshot("https://up.example/x", "file", { encoding = "webp" }, function(body) uploaded = body end) == true
    and has("shot https://up.example/x file webp") and uploaded == "{}", "screenshot: screenshot-basic uploads")
check(registered.uploadScreenshot("ftp://x", "file", {}, function() end) == false, "screenshot: only http(s) addresses")
set({}, {})
check(registered.uploadScreenshot("https://up.example/x", "file", {}, function() end) == false,
    "screenshot: without a script nothing is taken")

-- ---- hud (client) ----
set({}, {})
check(registered.registerHudModule("te_staff_coords", { label = "Coords", kind = "text", text = "" }) == true,
    "hud: without a HUD script the text fallback takes the display")
check(registered.setHudModule("te_staff_coords", { text = "X 1" }) == true, "hud: the fallback changes a known display")
check(registered.setHudModule("unknown", { text = "x" }) == false, "hud: an unknown display answers false (register again)")
check(registered.registerHudModule("", {}) == false and registered.registerHudModule("x", "text") == false,
    "hud: no id or no definition, nothing registered")
check(registered.removeHudModule("te_staff_coords") == true, "hud: the fallback removes the display")
local hudSeen = {}
Integrations.provide("hud", { id = "my_hud", resources = { "my_hud" }, priority = 1,
    register = function(id, def) hudSeen[#hudSeen + 1] = "register " .. id .. " " .. def.kind end,
    set = function() return true end,
    remove = function(id) hudSeen[#hudSeen + 1] = "remove " .. id end })
set({}, { my_hud = true })
registered.registerHudModule("godmode", { text = "GODMODE" })
fire("onClientResourceStop", "other_resource")
check(#hudSeen == 1 and hudSeen[1] == "register godmode chip", "hud: the HUD script gets the display, chip by default")
fire("onClientResourceStop", "te_jobs")   -- GetInvokingResource() is te_jobs in these tests
check(hudSeen[2] == "remove godmode", "hud: te_bridge removes the displays of a stopped resource")

-- ======================================================================
-- Server
-- ======================================================================

boot("server")
registered.notify(5, { text = "hello", kind = "success" })
check(#toClient == 1 and toClient[1].name == "te_bridge:notify" and toClient[1].target == 5
    and toClient[1].args[1].kind == "success", "notify: the server sends the message to the client")
check(type(registered["event:te_bridge:replicatedSecrets"]) == "function", "the server listens for replicated secrets")
registered["event:te_bridge:replicatedSecrets"]({ "te_bridge_key", "anything else" })
check(printedMatch("te_bridge_key is replicated") and not printedMatch("anything else"),
    "replicated secrets: only known names are printed")

-- revive, log, logout
set({}, {})
alive = true
pedHealth = 0
check(registered.getDownState(7) == "dead", "down state: without a medical script a ped without health is dead")
pedHealth = 200
check(registered.getDownState(7) == nil and registered.medicalHoldsVoice(7) == false,
    "down state: a healthy ped stands, nobody holds its voice")
check(registered.getDownState(99) == nil, "down state: offline player")
do
    local plain, state = Framework.call, {}
    Framework.call = function(fn, ...) if fn == "downState" then return state.framework end return plain(fn, ...) end
    Player = function() return { state = state } end -- luacheck: ignore 111 121
    state.framework = "downed"
    check(registered.getDownState(7) == "downed", "down state: QBCore keeps it in the metadata, the ped is healthy")
    state.framework, state.isDead = nil, true
    check(registered.getDownState(7) == "dead", "down state: the state bag of a medical script")
    Framework.call, Player = plain, nil -- luacheck: ignore 111 121
end
Integrations.provide("revive", { id = "my_med", resources = { "my_med" }, priority = 1, revive = function() end,
    downState = function() return "unconscious" end, holdsVoice = function() return true end })
set({}, { my_med = true })
check(registered.getDownState(7) == "unconscious" and registered.medicalHoldsVoice(7) == true,
    "down state: the medical script answers state and voice hold")
set({}, { esx_ambulancejob = true })
pedHealth = 0
check(registered.getDownState(7) == "dead", "down state: a medical script without it falls back to the ped's health")
pedHealth = 200

-- garage list
set({}, {})
check(#registered.listGarages() == 0, "garage: no script with a list, empty list")
Integrations.provide("garage", { id = "my_list", resources = { "my_list" }, priority = 1,
    removeWorldVehicle = function() return true end,
    listGarages = function()
        return { { name = "pier", type = "boat", label = "Pier" }, { name = "pier" }, { label = "no name" },
            { name = "square", type = "heli" } }
    end })
set({}, { my_list = true })
local garageList = registered.listGarages()
check(#garageList == 2 and garageList[1].name == "pier" and garageList[1].type == "boat" and garageList[1].label == "Pier"
    and garageList[2].name == "square" and garageList[2].type == "car" and garageList[2].label == "square",
    "garage: the list is cleaned up (no name dropped, once per name, unknown type = car)")

-- voice (server)
set({}, { ["yaca-voice"] = true })
check(registered.setVoiceMuted(7, true) == true and has("alive 7 false"), "voice: muting sets yaca's alive status to false")
check(registered.isVoiceMuted(7) == true, "voice: yaca's alive status getter reads the mute flag")
set({}, {})
check(registered.setVoiceMuted(7, true) == false and registered.isVoiceMuted(7) == nil, "voice: no voice script, unknown")

-- keys (server): secure and remove only through a provider that can
resources.te_garage = {
    SecureVehicle = function(_, netId, owner) log("secure " .. netId .. " " .. tostring(owner)) return true end,
    RemoveVehicleKey = function(_, netId, id) log("remove " .. netId .. " " .. id) return false end,
    HasVehicleKey = function(_, _, id) return id == "char1:abc" end,
}
set({ keys = "auto" }, {})
check(registered.secureVehicle(5) == false and registered.removeKeys(5, "char1:abc") == false and #calls == 0,
    "keys: without a key script the server functions do nothing")
set({}, { ["qb-vehiclekeys"] = true })
check(registered.secureVehicle(5) == false, "keys: a key script without server functions answers false")
set({}, { te_garage = true })
check(registered.secureVehicle("5", "") == true and has("secure 5 nil"), "keys: te_garage secures, empty owner = nobody")
check(registered.removeKeys(5, "char1:abc") == false and has("remove 5 char1:abc"),
    "keys: removeKeys passes the character and its answer")
check(registered.removeKeys(5, nil) == false and #calls == 2, "keys: removeKeys without character is refused")
check(registered.hasKey("5", "char1:abc") == true and registered.hasKey(5, "char1:xyz") == false,
    "keys: hasKey passes on the answer of the key script")
check(registered.hasKey(5, nil) == nil, "keys: hasKey without character cannot tell")
set({}, { ["qb-vehiclekeys"] = true })
check(registered.hasKey(5, "char1:abc") == nil, "keys: a key script without hasKey cannot tell, nil and not false")

-- announce (server)
registered.announce(-1, { text = "All" })
check(#toClient == 1 and toClient[1].name == "te_bridge:announce" and toClient[1].target == -1
    and toClient[1].args[1].duration == 20000, "announce: the server sends to all clients")
set({}, {})
registered.revivePlayer(7, { bySrc = 1 })
check(#toClient == 1 and toClient[1].name == "te_bridge:revive" and toClient[1].target == 7,
    "revive: fallback resurrects natively on the client")
set({}, { esx_ambulancejob = true })
registered.revivePlayer(7)
check(#toClient == 1 and toClient[1].name == "esx_ambulancejob:revive", "revive: auto finds esx_ambulancejob")
local seen
resources.my_ems = { Revive = function(_, id, opts) seen = { id = id, by = opts.bySrc, reason = opts.reason } end }
set({ revive = "export:my_ems:Revive" }, { my_ems = true })
registered.revivePlayer(7, { reason = "te_staff", bySrc = 3 })
check(seen and seen.id == 7 and seen.by == 3 and seen.reason == "te_staff" and #toClient == 0,
    "revive: custom export gets player and options")
check(registered.revivePlayer(99) == false, "revive: offline player is refused")
set({}, {})
check(registered.log("evt", "info", "actor", {}) == false, "log: nothing set up, nothing called, no error")
local logged
resources.my_logs = { Write = function(_, event, level, actor, data, options) logged = { event, level, actor, data, options } return true end }
set({ log = "export:my_logs:Write" }, { my_logs = true })
registered.log("Evt", "warn", 7, { a = 1 }, { test = true })
check(logged and logged[1] == "Evt" and logged[3] == 7 and logged[5].test == true and logged[5].resource == "te_jobs",
    "log: a custom export gets the entry and the calling resource")
registered.log("Evt", "info", nil, {}, { resource = "te_coinshop" })
check(logged[5].resource == "te_coinshop", "log: a resource set by the caller wins")
set({}, {})
registered.log("SchemaFailed", "error", nil, { message = "table te_x\nmissing" })
check(printedMatch("^%^1%[te_jobs%] error:%^7 table te_x missing$"), "log: area off, an error still reaches the console")
printed = {}
registered.log("Poaching", "warn", 7, { zone = "north", animal = "deer", nested = { 1 } })
check(printedMatch("%[te_jobs%] warn:%^7 Poaching animal=deer zone=north$"), "log: a warning without message lists the event and its keys")
printed = {}
registered.log("Evt", "info", nil, { message = "hello" })
registered.log("Evt", "debug", nil, { message = "hello" })
check(#printed == 0, "log: info and debug stay out of the console")
set({ log = "export:my_logs:Write" }, { my_logs = true })
printed, logged = {}, nil
registered.log("Evt", "error", nil, { message = "broken" })
check(logged and printedMatch("%[te_jobs%] error:%^7 broken"), "log: with a log script an error goes to both")
-- team actions and Discord: the facade hands them to TeamLog / DiscordLog (server/panel/teamlog.lua,
-- server/core/discordlog.lua, tested on their own)
local teamReports, discordWrites = {}, {}
TeamLog = {
    people = function(actor, opts) return { actor = { serverId = actor }, target = opts.team.target and { serverId = opts.team.target } } end,
    report = function(event, level, data, opts, people) teamReports[#teamReports + 1] = { event, level, data, opts, people } end,
}
local alongsideSetting = true
DiscordLog = {
    alongside = function(provider) return not (provider and provider.id == "discord") and alongsideSetting end,
    write = function(event, _, _, _, opts, people) discordWrites[#discordWrites + 1] = { event, opts, people } return true end,
}
set({}, {})
registered.log("ic_admin_menu_action", "info", 3, { menuAction = "heal" }, { team = { category = "menu", target = 9 } })
check(#teamReports == 1 and teamReports[1][4].category == "menu" and teamReports[1][5].target.serverId == 9,
    "log: a team action goes to the panel, its category routes the entry")
check(#discordWrites == 1 and discordWrites[1][3].actor.serverId == 3, "log: area off, a webhook still gets the entry")
registered.log("Evt", "info", 3, { a = 1 })
check(#teamReports == 1, "log: without options.team nothing goes to the panel")
registered.log("Evt", "info", 3, {}, { team = true })
check(#teamReports == 2 and teamReports[2][4].team.category == nil, "log: team = true is a team action without category")
set({ log = "export:my_logs:Write" }, { my_logs = true })
discordWrites, logged = {}, nil
registered.log("Evt", "info", 3, { a = 1 })
check(logged and #discordWrites == 1, "log: webhooks get the entry alongside a log script")
alongsideSetting = false
discordWrites = {}
registered.log("Evt", "info", 3, { a = 1 })
check(#discordWrites == 0, "log: discordLog.alongside = false keeps the webhooks for log = discord")
set({ log = "discord" }, {})
discordWrites = {}
check(registered.log("Evt", "info", 3, { a = 1 }) == true and #discordWrites == 1, "log: log = discord sends once, as the log script")
TeamLog, DiscordLog = nil, nil
set({}, {})
check(registered.banPlayer(7, "cheat", {}) == true and has("kick 7 cheat"), "ban: fallback kicks")
check(registered.banPlayer(99, "cheat") == false, "ban: offline player is refused")

-- banking
local function lastTransaction()
    for i = #events, 1, -1 do if events[i].name == "te_bridge:transaction" then return events[i].args[1] end end
end
set({}, {})
check(Banking.report("bridge", { source = 7, account = "money", amount = -5, resource = "te_shop" }) == true,
    "banking: without a script the bridge's own money changes count")
local tx = lastTransaction()
check(tx and tx.account == "cash" and tx.direction == "out" and tx.amount == 5 and tx.resource == "te_shop",
    "banking: the entry is cleaned up (ESX account name, signed amount)")
check(Banking.report("events", { source = 7, account = "bank", amount = 5 }) == false
    and registered.reportTransaction({ account = "bank", amount = 5 }) == false,
    "banking: reports of a script do not count while the fallback is chosen")
set({ banking = "events" }, {})
check(registered.reportTransaction({ source = 7, account = "bank", direction = "in", amount = 20, reason = "salary" }) == true
    and lastTransaction().resource == "te_jobs" and Banking.report("bridge", { account = "bank", amount = 1 }) == false,
    "banking: events takes only reported bookings, resource = caller")
set({ banking = "auto" }, { ["qb-core"] = true })
fire("QBCore:Server:OnMoneyChange", 7, "bank", 300, "remove", "fine")
tx = lastTransaction()
check(tx and tx.account == "bank" and tx.direction == "out" and tx.amount == 300 and tx.reason == "fine",
    "banking: auto takes the money events of qb-core")
set({ banking = "auto" }, { qbx_core = true })
check(Integrations.get("banking").id == "bridge", "banking: auto does not take qb-core for qbx_core alone")
set({ banking = "qb-core" }, { qbx_core = true })
check(Integrations.get("banking").id == "qb-core", "banking: qb-core named in the setting runs on qbx_core")
set({ banking = "auto" }, { es_extended = true })
check(Integrations.get("banking").id == "bridge", "banking: auto on ESX keeps the fallback bridge")
for _, script in ipairs({ "Renewed-Banking", "qb-banking", "okokBanking", "esx_banking" }) do
    set({ banking = "auto" }, { [script] = true, es_extended = true })
    check(Integrations.get("banking").id == "bridge", "banking: auto does not take " .. script .. " on ESX")
    set({ banking = "auto" }, { [script] = true, ["qb-core"] = true })
    check(Integrations.get("banking").id == "qb-core", "banking: auto does not take " .. script .. " on QBCore")
end
check(Banking_clean({ account = "crypto", amount = 5 }) == nil and Banking_clean({ account = "bank", amount = 0 }) == nil,
    "banking: unknown accounts and empty bookings are dropped")

-- banking: accounts, transfers, history, PIN; billing
local realGet, realCall = Framework.get, Framework.call
local chars = { [7] = { id = "ABC123", name = "Ann" }, [8] = { id = "XYZ789", name = "Bob" } }
local bank = { [7] = 500, [8] = 10 }
local frameworkName = "qbcore"
Framework.get = function() return { name = frameworkName } end
Framework.call = function(fn, a)
    if fn == "getCharacter" then return chars[a] end
    if fn == "getSourceByCharacterId" then
        for s, c in pairs(chars) do if c.id == a then return s end end
    end
    return nil
end
BridgeMoney = {
    get = function(s) return bank[s] and { bank = bank[s] } or nil end,
    add = function(s, _, n) bank[s] = bank[s] + n return true end,
    remove = function(s, _, n) if bank[s] < n then return false end bank[s] = bank[s] - n return true end,
}
set({ banking = "auto" }, {})
local features = registered.getBankingFeatures()
check(features.provider == "bridge" and features.transfer and features.accounts and not features.accountNumber
    and not features.transactions and not features.pin and not features.invoices.create,
    "banking: the fallback offers the framework account and transfers to online players")
local accounts = registered.getBankAccounts(7)
check(accounts and accounts[1].balance == 500 and accounts[1].type == "personal" and accounts[1].number == nil
    and accounts[1].label == "Ann" and registered.getBankAccounts(99) == nil, "banking: the account is the framework's bank money")
local done, why = registered.bankTransfer(7, 8, 600)
check(done == false and why == "funds" and bank[7] == 500, "banking: a transfer above the balance is refused")
done, why = registered.bankTransfer(7, 7, 5)
check(done == false and why == "self", "banking: no transfer to oneself")
done, why = registered.bankTransfer(7, "XYZ789", 5)
check(done == false and why == "offline" and registered.findBankAccount("XYZ789") == nil,
    "banking: without account numbers only server ids are found")
done, why = registered.bankTransfer(7, 8, 0)
check(done == false and why == "amount", "banking: an empty amount is refused")
check(registered.bankTransfer(7, 8, 100, "rent") == true and bank[7] == 400 and bank[8] == 110,
    "banking: a transfer moves the bank money")
check(registered.getBankTransactions(7) == nil and registered.checkBankPin(7, "1234") == nil
    and registered.setBankPin(7, "1234") == false, "banking: no history and no PIN without a script")

local recorded = {}
resources["Renewed-Banking"] = {
    handleTransaction = function(_, account, _, amount, message, _, _, kind)
        recorded[#recorded + 1] = { account = account, amount = amount, message = message, kind = kind }
    end,
    getAccountTransactions = function(_, id)
        if id ~= "ABC123" then return false end
        return { { trans_id = "u1", title = "Bank transfer", amount = 100, trans_type = "withdraw", receiver = "Bob",
            message = "rent", issuer = "Ann", time = 1700000000 } }
    end,
}
set({ banking = "Renewed-Banking" }, { ["Renewed-Banking"] = true, ["qb-core"] = true })
features = registered.getBankingFeatures()
check(features.provider == "Renewed-Banking" and features.accountNumber and features.transactions and not features.pin,
    "banking: Renewed-Banking named in the setting brings account number and history")
check(registered.getBankAccountNumber(7) == "ABC123" and registered.getBankAccounts(7)[1].number == "ABC123"
    and registered.findBankAccount("XYZ789") == 8 and registered.findBankAccount("NOPE") == nil,
    "banking: Renewed-Banking's account number is the citizen id")
check(registered.bankTransfer(7, "xyz789", 50, "gift") == true and bank[8] == 160 and #recorded == 2
    and recorded[1].account == "ABC123" and recorded[1].kind == "withdraw" and recorded[1].message == "gift"
    and recorded[2].account == "XYZ789" and recorded[2].kind == "deposit",
    "banking: Renewed-Banking transfers to a citizen id and writes both sides into its history")
local history = registered.getBankTransactions(7)
check(history and #history == 1 and history[1].direction == "out" and history[1].amount == 100 and history[1].reason == "rent"
    and history[1].counterpart == "Bob" and history[1].time == 1700000000 and history[1].id == "u1",
    "banking: the history of Renewed-Banking comes in one shape")
fire("QBCore:Server:OnMoneyChange", 7, "bank", 5, "add", "salary")
check(lastTransaction() ~= nil, "banking: Renewed-Banking on QBCore counts the money events of qb-core")

frameworkName = "esx"
set({ banking = "Renewed-Banking" }, { ["Renewed-Banking"] = true, es_extended = true })
fire("QBCore:Server:OnMoneyChange", 7, "bank", 5, "add", "salary")
check(lastTransaction() == nil, "banking: on ESX the events of qb-core do not count")
fire("esx:removeAccountMoney", 7, "black_money", 30, "fine")
tx = lastTransaction()
check(tx and tx.account == "black" and tx.direction == "out" and tx.amount == 30 and tx.resource == "es_extended",
    "banking: on ESX the money events of es_extended count")
local logged = {}
resources.esx_banking = { logTransaction = function(_, src, label, key, amount) logged[#logged + 1] = { src, label, key, amount } end }
set({ banking = "esx_banking" }, { esx_banking = true, es_extended = true })
check(registered.getBankingFeatures().provider == "esx_banking" and registered.bankTransfer(7, 8, 10) == true
    and #logged == 2 and logged[1][3] == "TRANSFER" and logged[2][1] == 8 and logged[2][3] == "TRANSFER_RECEIVE",
    "banking: esx_banking gets both sides of a transfer")
set({ banking = "auto" }, { es_extended = true })
fire("esx:addAccountMoney", 7, "money", 15, "shop")
check(registered.getBankingFeatures().provider == "bridge" and lastTransaction() == nil,
    "banking: auto on ESX does not count the events of es_extended")
set({ banking = "esx" }, { es_extended = true })
fire("esx:addAccountMoney", 7, "money", 15, "shop")
tx = lastTransaction()
check(registered.getBankingFeatures().provider == "esx" and tx and tx.account == "cash" and tx.direction == "in",
    "banking: esx named in the setting takes the events of es_extended")

Integrations.provide("banking", { id = "my_bank",
    checkPin = function(_, pin) return pin == "4711" and "ok" or "wrong" end,
    setPin = function(_, pin) return #pin == 4 end })
set({ banking = "my_bank" }, {})
check(registered.getBankingFeatures().pin and registered.checkBankPin(7, "4711") == "ok"
    and registered.checkBankPin(7, "0000") == "wrong" and registered.setBankPin(7, "1234") == true
    and registered.setBankPin(7, "") == false, "banking: a provider of one's own brings the PIN")
check(Banking_entry({ amount = -20, time = 1700000000000 }).direction == "out" and Banking_entry({ amount = -20, time = 1700000000000 }).time == 1700000000
    and Banking_entry({ reason = "x" }) == nil, "banking: history entries are cleaned (sign, milliseconds)")

set({ banking = "auto" }, {})
check(registered.createInvoice({ target = 8, amount = 10 }) == false and registered.getInvoices(7) == nil
    and registered.payInvoice(7, 1) == false, "billing: without a script nothing is sent")
local billed
resources.esx_billing = { BillPlayer = function(_, target, sender, account, label, amount)
    billed = { target, sender, account, label, amount } return 42 end }
set({}, { esx_billing = true })
check(registered.createInvoice({ target = 8, sender = 7, label = "Repair", amount = 250 }) == 42
    and billed[1] == 8 and billed[2] == "ABC123" and billed[3] == "" and billed[4] == "Repair",
    "billing: esx_billing gets a bill from a player")
check(registered.createInvoice({ target = 8, society = "society_mechanic", amount = 99 }) == 42
    and billed[2] == "server" and billed[3] == "society_mechanic" and billed[4] == "Invoice",
    "billing: a business bill goes to the society account")
check(registered.createInvoice({ target = 8, amount = 5 }) == false and registered.createInvoice({ target = 8, sender = 7, amount = -1 }) == false,
    "billing: a bill nobody could be paid and a wrong amount are refused")
features = registered.getBankingFeatures().invoices
check(features.provider == "esx_billing" and features.create and not features.list and not features.pay,
    "billing: the features tell that esx_billing only sends")
Framework.get, Framework.call, BridgeMoney = realGet, realCall, nil
local bannedWith
resources.WaveShield = { banPlayer = function(_, id, reason, data, duration) bannedWith = { id, reason, data.d, duration } end }
set({}, { WaveShield = true })
check(registered.banPlayer(8, "Kill Exploit", { d = 900 }) == true and bannedWith and bannedWith[1] == 8
    and bannedWith[3] == 900 and bannedWith[4] == -1 and not has("kick 8 Kill Exploit"), "ban: auto finds WaveShield")
check(registered.logoutPlayer(7) == false, "logout: without multicharacter script false")
set({}, { ZSX_Multicharacter = true })
registered.logoutPlayer(7)
check(#toClient == 1 and toClient[1].name == "ZSX_Multicharacter:LogoutPlayer", "logout: ZSX_Multicharacter event")

-- multijob
set({}, {})
local noJobs = registered.getMultijobs("char1:abc")
check(noJobs == nil and select(2, registered.addMultijob("c", "police", 0)) == "no multijob script runs" and registered.getMultijobLimit() == nil,
    "multijob: without a script nothing, with a reason")
local held = {}
Integrations.provide("multijob", { id = "my_multi", resources = { "my_multi" },
    getJobs = function(id) return held[id] or {} end,
    addJob = function(id, job, grade)
        held[id] = held[id] or {}
        if #held[id] >= 2 then return false end
        table.insert(held[id], { job = job, grade = grade })
        return true
    end,
    removeJob = function() return true end,
    setGrade = function() error("boom") end })
set({}, { my_multi = true })
check(registered.addMultijob("c", "police", "3") == true and held.c[1].grade == 3,
    "multijob: add goes to the script, the grade as a number")
registered.addMultijob("c", "ems", 0)
check(registered.addMultijob("c", "taxi", 0) == false and #registered.getMultijobs("c") == 2,
    "multijob: a refusal of the script stays false")
local failedGrade, failReason = registered.setMultijobGrade("c", "police", 1)
check(failedGrade == false and failReason:find("failed", 1, true) ~= nil, "multijob: a failing script gives false and a reason")
check(registered.getMultijobLimit() == nil, "multijob: a script without maxJobs leaves the limit unknown")
-- Qbox: qbx_core is the multijob script itself (jobs as name = grade, online or offline)
local qbxJobs = { CIT1 = { police = 2 } }
local function qbxPlayer(id) return qbxJobs[id] and { PlayerData = { jobs = qbxJobs[id] } } or nil end
resources.qbx_core = {
    GetPlayerByCitizenId = function(_, id) return nil end,
    GetOfflinePlayer = function(_, id) return qbxPlayer(id) end,
    AddPlayerToJob = function(_, id, job, grade) qbxJobs[id][job] = grade return true end,
    RemovePlayerFromJob = function(_, id, job) qbxJobs[id][job] = nil return true end,
}
set({}, { qbx_core = true })
local qbxList = registered.getMultijobs("CIT1")
check(#qbxList == 1 and qbxList[1].job == "police" and qbxList[1].grade == 2, "multijob: qbx_core lists PlayerData.jobs")
check(registered.addMultijob("CIT1", "police", 0) == false and qbxJobs.CIT1.police == 2,
    "multijob: qbx_core refuses a job already held instead of overwriting the grade")
check(registered.addMultijob("CIT1", "ambulance", 1) == true and qbxJobs.CIT1.ambulance == 1, "multijob: qbx_core adds a job")
check(registered.setMultijobGrade("CIT1", "taxi", 1) == false, "multijob: qbx_core refuses a grade for a job not held")
check(registered.setMultijobGrade("CIT1", "police", 4) == true and qbxJobs.CIT1.police == 4, "multijob: qbx_core sets the grade")
check(registered.removeMultijob("CIT1", "ambulance") == true and qbxJobs.CIT1.ambulance == nil, "multijob: qbx_core removes a job")
check(registered.getMultijobLimit() == 1, "multijob: qbx_core limit from qbx:max_jobs_per_player")

-- whitelist
set({}, {})
check(registered.whitelistChanged("123", true, "reason", "admin") == false, "whitelist: nothing set up, nothing called")
set({ whitelist = "event:my_queue:whitelistChanged" })
registered.whitelistChanged(123, "true", "reason", "admin")
check(#events == 1 and events[1].name == "my_queue:whitelistChanged" and events[1].args[1] == "123"
    and events[1].args[2] == true and events[1].args[4] == "admin", "whitelist: event:<name> gets discord id and flag")
set({ whitelist = "auto" })

-- framework
local function adapter(name, resource, extra)
    local a = { name = name, resource = resource, accounts = {}, vehicles = {} }
    for _, fn in ipairs({ "getCharacter", "getSourceByCharacterId", "getLoadedSources", "getJob", "setJob",
        "jobExists", "getJobs", "getMoney", "addMoney", "removeMoney", "setMoney", "vehicleOwnerValues" }) do
        a[fn] = function() return name end
    end
    for k, v in pairs(extra or {}) do a[k] = v end
    return a
end
Framework.register(adapter("esx", "es_extended", {
    inventory = {
        addItem = function() log("esx addItem") return true end, getItemCount = function() return 4 end,
        getItems = function() return { water = { label = "Water", weight = 500, stack = true } } end,
        getInventory = function() return { { name = "water", label = "Water", count = 2, weight = 500, metadata = {} } } end,
    },
}))
Framework.register(adapter("qbcore", "qb-core"))
Framework.register(adapter("qbox", "qbx_core"))
local incomplete = adapter("half", "half_core")
incomplete.getMoney = nil
Framework.register(incomplete)
check(printedMatch("half lacks getMoney"), "framework: an adapter without a required function is refused")

set({}, { ["qb-core"] = true, qbx_core = true })
check(Framework.get().name == "qbox", "framework: auto prefers Qbox, which also starts qb-core")
set({}, { es_extended = true })
check(Framework.get().name == "esx" and Framework.call("getJob", 1) == "esx", "framework: ESX alone")
set({ framework = "qbcore" }, { es_extended = true, ["qb-core"] = true })
check(Framework.get().name == "qbcore", "framework: a fixed value skips the detection")
set({ framework = "export:x:y" }, { es_extended = true })
check(Framework.get() == nil and reportOf("framework").problem:find("not possible"),
    "framework: export:/event: is refused (no fallback, so no framework)")

-- inventory
set({ framework = "auto", inventory = "auto" }, { es_extended = true })
check(registered.addItem(1, "water", 2) == true and has("esx addItem"), "inventory: without an inventory script the framework answers")
check(registered.getInventorySystem() == "esx" and registered.getItemCount(1, "water") == 4,
    "inventory: the system is named after the framework")
check(registered.getItemLabel("water") == nil, "inventory: a function the framework lacks answers the default")
check(registered.addItem(1, "water", 0) == false, "inventory: invalid amount refused")
check(registered.getItems().water.label == "Water", "inventory: the catalog comes from the framework")
check(registered.getInventory(1)[1].count == 2, "inventory: the player's items come from the framework")
resources.ox_inventory = {
    AddItem = function() log("ox addItem") return true end,
    RemoveItem = function() return true end,
    GetItemCount = function() return 9 end,
    Items = function()
        return {
            bread = { label = "Bread", weight = 200 },
            phone = { label = "Phone", stack = false, client = { image = "https://cdn.example.com/phone.webp" } },
        }
    end,
    GetInventory = function() return { items = { [3] = { slot = 3, name = "bread", label = "Bread", count = 5 } } } end,
}
set({}, { es_extended = true, ox_inventory = true })
check(registered.addItem(1, "water", 1) == true and has("ox addItem") and registered.getInventorySystem() == "ox_inventory",
    "inventory: auto picks ox_inventory")
local oxItems = registered.getItems()
check(oxItems.bread.weight == 200 and oxItems.bread.stack == true and oxItems.phone.stack == false,
    "inventory: ox_inventory catalog with weight and stack")
check(oxItems.bread.image == "nui://ox_inventory/web/images/bread.png", "inventory: ox_inventory image below web/images")
check(oxItems.phone.image == "https://cdn.example.com/phone.webp", "inventory: a full image address stays as it is")
local oxInventory = registered.getInventory(1)
check(#oxInventory == 1 and oxInventory[1].slot == 3 and oxInventory[1].count == 5, "inventory: ox_inventory player items")

-- stashes and hooks (server)
local f = registered.getInventoryFeatures()
check(f.stashes and f.hooks, "inventory: ox_inventory has stashes and hooks")
resources.ox_inventory.RegisterStash = function(_, name, label, slots, weight, personal, groups)
    log(("stash %s %s %d %d %s %s"):format(name, label, slots, weight, tostring(personal), tostring(groups and groups.police)))
end
check(registered.registerStash({ name = "police_1", label = "", slots = "40", maxWeight = 5000, groups = { police = 2 } }) == true
    and has("stash police_1 police_1 40 5000 false 2"), "inventory: registerStash hands the cleaned-up stash to ox_inventory")
check(registered.registerStash({ name = "bad name" }) == false, "inventory: a stash name with a space is refused")
check(Inventory_stashAllows({ groups = { police = 2 } }, { name = "police", grade = 3 })
    and not Inventory_stashAllows({ groups = { police = 2 } }, { name = "police", grade = 1 })
    and not Inventory_stashAllows({ groups = { police = 2 } }, nil)
    and Inventory_stashAllows({}, nil), "inventory: the job lock of a stash")
resources.ox_inventory.registerHook = function(_, event) log("hook " .. event) return 41 end
check(registered.registerInventoryHook("createItem", function() end) == 41 and has("hook createItem"),
    "inventory: hooks go to ox_inventory")
set({}, { es_extended = true })
f = registered.getInventoryFeatures()
check(not f.stashes and not f.hooks and registered.registerStash({ name = "x" }) == false
    and registered.registerInventoryHook("createItem", function() end) == nil,
    "inventory: the framework fallback has no stashes and no hooks")
set({}, { es_extended = true, ["qb-inventory"] = true })
f = registered.getInventoryFeatures()
check(f.stashes and not f.hooks, "inventory: qb-inventory has stashes, no hooks")

-- qs-inventory: answers the qb-inventory export names too, so auto picks it first
resources["qs-inventory"] = {
    AddItem = function(_, src, item, amount, slot, info)
        log(("qs addItem %s %s %d %s %s"):format(src, item, amount, tostring(slot), tostring(info and info.q)))
        return true
    end,
    GetItemTotalAmount = function() return 6 end,
    GetItemLabel = function(_, item) return item == "water" and "Water" or nil end,
    GetInventory = function()
        return { [2] = { slot = 2, name = "water", label = "Water", amount = 3, info = { quality = 80 } } }
    end,
    RegisterStash = function(_, src, id, slots, weight, label) log(("qs stash %s %s %d %d %s"):format(src, id, slots, weight, label)) end,
    ClearOtherInventory = function(_, kind, id) log("qs clear " .. kind .. " " .. id) end,
}
set({}, { es_extended = true, ["qb-inventory"] = true, ["qs-inventory"] = true })
check(registered.getInventorySystem() == "qs-inventory" and registered.addItem(1, "water", 2, { q = 5 }) == true
    and has("qs addItem 1 water 2 nil 5"), "inventory: auto picks qs-inventory before qb-inventory")
check(registered.getItemCount(1, "water") == 6 and registered.getItemLabel("water") == "Water",
    "inventory: qs-inventory counts with GetItemTotalAmount, labels with GetItemLabel")
local qsInventory = registered.getInventory(1)
check(#qsInventory == 1 and qsInventory[1].slot == 2 and qsInventory[1].count == 3 and qsInventory[1].metadata.quality == 80,
    "inventory: qs-inventory slots (amount/info) in the shape of getInventory")
check(registered.getItems().water.image == "nui://qs-inventory/web/dist/images/water.png",
    "inventory: qs-inventory images below web/dist/images")
f = registered.getInventoryFeatures()
check(f.stashes and not f.hooks and registered.registerInventoryHook("swapItems", function() end) == nil,
    "inventory: qs-inventory has stashes, no hooks")
local qs = Integrations.get("inventory")
qs.openStashFor(7, { name = "police_1", label = "Evidence", slots = 40, maxWeight = 5000, personal = true }, "char1:abc")
check(has("qs stash 7 police_1:char1:abc 40 5000 Evidence"), "inventory: qs-inventory opens a personal compartment on the server")
local queries = {}
Db = { await = function(query, params)
    queries[#queries + 1] = { query = query, params = params }
    if query:find("information_schema") then return { { n = 1 } } end
    return {}
end }
check(registered.clearStash("police_1") == true and has("qs clear stash Stash_police_1") and #queries == 2
    and queries[2].params[1] == "Stash_police_1" and queries[2].params[2] == "Stash\\_police\\_1:%",
    "inventory: qs-inventory clears the loaded stash and every stored compartment")
Db = nil
resources["qs-inventory"] = nil

-- garage
alive = true
set({}, {})
local handled, removed = Integrations.call("garage", "removeWorldVehicle", "AB 123")
check(handled and removed == true and has("delete entity 11"), "garage: fallback world deletes vehicles with the plate")
resources.my_garage = { Despawn = function(_, plate) log("my_garage " .. plate) return true end }
set({ garage = "export:my_garage:Despawn" }, { my_garage = true })
Integrations.call("garage", "removeWorldVehicle", "AB 123")
check(has("my_garage AB 123") and not has("delete entity 11"), "garage: a custom export takes over")
resources.te_garage = {
    DeleteWorldVehicle = function(_, plate) log("te_garage delete " .. plate) return true end,
    ListGarages = function() return { { name = "legion", label = "Legion Square", type = "car" } } end,
}
set({ garage = "auto" }, { te_garage = true })
handled, removed = Integrations.call("garage", "removeWorldVehicle", "AB 123")
check(handled and removed == true and has("te_garage delete AB 123") and not has("delete entity 11"),
    "garage: te_garage removes the vehicle itself")
local teList = registered.listGarages()
check(#teList == 1 and teList[1].name == "legion" and teList[1].label == "Legion Square",
    "garage: te_garage lists its public garages")
resources.te_garage = nil

-- immigration
boot("server")
check(Immigration.waiting().available == false, "immigration: without events or provider the panel reads the database")
local admitted, code = Immigration.admit(7, 7, "")
check(admitted == false and code == "not_supported", "immigration: the fallback cannot admit")
admitted, code = Immigration.admit(9, 7, "")
check(admitted == false and code == "officer_offline", "immigration: an officer who is not online is refused")
check(registered.isImmigrationDone(7) == nil, "immigration: without provider or waiting the state is unknown")
registered.immigrationStarted(7)
check(registered.isImmigrationDone(7) == false, "immigration: a waiting player is not let in yet")
local list = Immigration.waiting()
check(list.available and #list.players == 1 and list.players[1].id == 7 and list.players[1].discord == "123",
    "immigration: immigrationStarted puts the player on the waiting list")
resources.my_entry = { Admit = function(_, officer, target, note) log("admit " .. officer .. ">" .. target .. " " .. note) return true end }
set({ immigration = "export:my_entry:Admit" }, { my_entry = true })
admitted = Immigration.admit(8, 7, "ok")
check(admitted == true and has("admit 8>7 ok"), "immigration: export:<resource>:<function> admits")
registered.immigrationCompleted(7, { officer = 8, note = "ok" })
check(#reported == 1 and reported[1].officerDiscordId == "456" and reported[1].source == "panel"
    and reported[1].license == "license:abc" and #Immigration.waiting().players == 0,
    "immigration: immigrationCompleted after the panel's admit is reported as panel and leaves the list")
registered.immigrationCompleted(7, {})
check(#reported == 1 and printedMatch("without an officer"), "immigration: an admission without officer is not sent")
registered.immigrationOfficerDuty(8, true)
check(dutyLists[#dutyLists] == "456", "immigration: officer duty sends the full list")
registered.immigrationOfficerDuty(8, false)
check(dutyLists[#dutyLists] == "", "immigration: duty off sends the empty list")

-- prices: te_economy is chosen under auto as soon as it runs, and gets every call
boot("server")
check(registered.getPrice("te_banking:card") == nil and registered.seedPrices({ { key = "water", price = 5 } }) == 0,
    "prices: without a catalogue no price and nothing seeded")
local priceCalls = {}
resources.te_economy = {
    BridgePrice = function(_, key, context)
        priceCalls[#priceCalls + 1] = key .. "@" .. tostring(context and context.resource)
        return ({ ["te_banking:card"] = 150, water = 4.5 })[key]
    end,
    BridgeSeed = function(_, entries, resource) priceCalls[#priceCalls + 1] = "seed " .. #entries .. " " .. resource; return #entries end,
}
set({}, { te_economy = true })
check(Integrations.choice("prices").provider.id == "te_economy", "prices: auto picks te_economy while it runs")
check(registered.getPrice("te_banking:card") == 150 and priceCalls[1] == "te_banking:card@te_jobs",
    "prices: getPrice asks te_economy with the calling resource")
check(registered.getItemPrice("water", { merchant = "m1" }) == 4.5, "prices: getItemPrice answers from te_economy")
check(registered.seedPrices({ { key = "water", price = 5 } }) == 1 and priceCalls[#priceCalls] == "seed 1 te_jobs",
    "prices: seedPrices hands the entries to te_economy")
set({}, {})
check(registered.getPrice("te_banking:card") == nil, "prices: te_economy stopped, no price")
resources.te_economy = nil

-- console command and report
set({ garage = "auto", fuel = "LegacyFuel" }, { ox_fuel = true })
local lines = Integrations_lines()
local fuelLine
for _, line in ipairs(lines) do if line:match("^fuel ") then fuelLine = line end end
check(#lines == #AREA_FILES + 1 and fuelLine and fuelLine:find("LegacyFuel") and fuelLine:find("native")
    and fuelLine:find("fallback"), "console: one line per area with setting, provider and note")
printed = {}
registered["command:te_bridge"](0, { "integrations" })
check(#printed >= #AREA_FILES + 2, "console: te_bridge integrations prints the table")
printed = {}
registered["command:te_bridge"](3, { "integrations" })
check(#printed == 0, "console: players cannot run it")

print = realPrint
if failures > 0 then
    io.write(failures .. " failed\n")
    os.exit(1)
end
io.write("all passed\n")
