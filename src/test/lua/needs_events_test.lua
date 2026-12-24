-- Needs on the client outside of FiveM: te_bridge reports hunger/thirst as ONE te_bridge:needsChanged(changes) per
-- framework report and only for changes of at least 0.5 points; the duty freeze of te_staff (and the arena hold of
-- te_arena) refill without a set → report → set chain; te_world sets densities per frame only when it has to.
-- Start from the repository root: lua5.3 src/test/lua/needs_events_test.lua

local fx = dofile("src/test/lua/fx_exports.lua")   -- calls between resources lose what FiveM loses
local failures = 0
local function check(ok, what)
    if ok then
        io.write("ok   " .. what .. "\n")
    else
        failures = failures + 1
        io.write("FAIL " .. what .. "\n")
    end
end

local function readDisk(path)
    local f = assert(io.open(path, "r"))
    local s = f:read("a")
    f:close()
    return s
end

-- ---- stubs: te_bridge on the client with esx_status running ----
local handlers, registered, sent = {}, {}, {}
local started = { esx_status = true }
local clock = 0
local depth, maxDepth = 0, 0
local esx = { hunger = 800000, thirst = 600000 }

GetCurrentResourceName = function() return "te_bridge" end
IsDuplicityVersion = function() return false end
LoadResourceFile = function(resource, path)
    if resource == "te_bridge" and path == "config/config.default.lua" then return readDisk("te_bridge/config/config.default.lua") end
    return nil
end
GetResourceState = function(name) return started[name] and "started" or "missing" end
GetResourceMetadata = function() return nil end
GetGameTimer = function() return clock end
GetConvar = function(_, default) return default end
GetConvarInt = function(_, default) return default end
CreateThread = function() end
Citizen = { SetTimeout = function() end, CreateThread = function() end }
print = function() end
RegisterNetEvent = function(name, fn) registered[name] = fn end
AddEventHandler = function(name, fn)
    handlers[name] = handlers[name] or {}
    table.insert(handlers[name], fn)
end
TriggerServerEvent = function() end
TriggerEvent = function(name, a, b)
    if name == "esx_status:getStatus" then return b({ val = esx[a] }) end
    if name == "esx_status:set" then esx[a] = b; return end   -- like esx_status: no onTick for a set
    if name == "te_bridge:needsChanged" then sent[#sent + 1] = a end
    depth = depth + 1
    maxDepth = math.max(maxDepth, depth)
    for _, fn in ipairs(handlers[name] or {}) do fn(a, b) end
    depth = depth - 1
end
exports = setmetatable({}, { __call = function(_, name, fn) registered[name] = fx.cross(fn) end })

dofile("te_bridge/shared/framework_object.lua")
dofile("te_bridge/shared/config.lua")
dofile("te_bridge/integrations/registry.lua")
dofile("te_bridge/integrations/areas/needs.lua")

local function tick()
    local list = {}
    for _, name in ipairs({ "hunger", "thirst", "stress" }) do
        local val = esx[name] or 0
        list[#list + 1] = { name = name, val = val, percent = val / 10000 }
    end
    TriggerEvent("esx_status:onTick", list)
end

-- ---- threshold ----
check(Needs_changed(nil, 50) and Needs_changed(50, 50.5) and Needs_changed(50, 49.5),
    "needs: a first value and a change of 0.5 points count")
check(not Needs_changed(50, 50.49) and not Needs_changed(50, 49.99) and not Needs_changed(50, 50),
    "needs: smaller changes do not count")
check(Needs_changed(99.8, 100) and Needs_changed(0.3, 0), "needs: full and empty always count")

-- ---- one event per tick, with every changed need ----
tick()
check(#sent == 1 and sent[1].hunger == 80 and sent[1].thirst == 60 and sent[1].stress == nil,
    "needs: one esx_status:onTick = one te_bridge:needsChanged with both needs (hunger/thirst only)")
esx.hunger, esx.thirst = esx.hunger - 100, esx.thirst - 100
tick()
check(#sent == 1, "needs: esx_status lowering by 0.01 % sends nothing")
check(registered.getNeed("hunger") == 80, "needs: getNeed keeps the last reported value")
esx.hunger = 794000
tick()
check(#sent == 2 and sent[2].hunger == 79.4 and sent[2].thirst == nil, "needs: only the need that changed enough")
check(registered.setNeed("thirst", 100) == true and esx.thirst == 1000000 and #sent == 3 and sent[3].thirst == 100,
    "needs: setNeed writes and reports at once")
tick()
check(#sent == 3, "needs: the tick after a set reports nothing new")

-- ---- te_staff duty freeze: no chain over esx_status:set ----
local dutySource = readDisk("te_staff/client/modes/duty.lua")
local constants = {}
for line in dutySource:gmatch("[^\n]+") do
    if line:match("^local DUTY_NEEDS_") then constants[#constants + 1] = line end
end
local fnSource = dutySource:match("\nfunction DutyNeeds_action%(.-\nend\n")
check(#constants == 2 and fnSource ~= nil, "duty: refill rule found in te_staff/client/modes/duty.lua")
assert(load(table.concat(constants, "\n") .. "\n" .. (fnSource or ""), "duty", "t", _ENV))()

check(DutyNeeds_action(80, 79.5, nil, 0) == nil, "duty: a small drop is not refilled")
check(DutyNeeds_action(80, 78, nil, 0) == "refill", "duty: two points below are refilled")
check(DutyNeeds_action(80, 70, 0, 4999) == nil and DutyNeeds_action(80, 70, 0, 5000) == "refill",
    "duty: at most one refill per need every 5 s")
check(DutyNeeds_action(80, 90, nil, 0) == "raise" and DutyNeeds_action(80, 80, nil, 0) == nil,
    "duty: eating raises the held value")
check(DutyNeeds_action(nil, 10, nil, 0) == nil and DutyNeeds_action(80, nil, nil, 0) == nil,
    "duty: nothing without a held or a reported value")

-- the handler as te_staff wires it, over 30 minutes of esx_status ticks (hunger -0.01 %/s, thirst -0.015 %/s)
local frozen = { hunger = registered.getNeed("hunger"), thirst = registered.getNeed("thirst") }
local refilledAt, refills, inRefill, nestedRefills = {}, 0, false, 0
AddEventHandler("te_bridge:needsChanged", function(changes)
    for name, current in pairs(changes) do
        local action = DutyNeeds_action(frozen[name], current, refilledAt[name], clock)
        if action == "raise" then
            frozen[name] = current
        elseif action == "refill" then
            refilledAt[name] = clock
            refills = refills + 1
            if inRefill then nestedRefills = nestedRefills + 1 end
            inRefill = true
            registered.setNeed(name, frozen[name])
            inRefill = false
        end
    end
end)
sent, maxDepth = {}, 0
for _ = 1, 1800 do
    clock = clock + 1000
    esx.hunger, esx.thirst = esx.hunger - 100, esx.thirst - 150
    tick()
end
-- per need one event every 0.5 points plus one per refill: about 110 instead of 2–4 per tick (3600–7200)
check(#sent <= 120, "duty: 1800 ticks send about one event per 0.5 points, sent " .. #sent)
check(refills >= 10 and refills <= 25, "duty: refilled every 2 points, not every tick (" .. refills .. ")")
check(nestedRefills == 0 and maxDepth <= 3,
    "duty: the report of a refill ends there, no refill out of a refill (depth " .. maxDepth .. ")")
check(esx.hunger / 10000 >= frozen.hunger - 2.5 and esx.thirst / 10000 >= frozen.thirst - 2.5,
    "duty: the needs stay near the held value")

-- ---- every listener takes the table ----
-- Every client file of a te_ resource in this checkout that listens to the event (found, not named: the
-- resources present differ from checkout to checkout).
local listeners = {}
-- find (not grep --include): the CI runs the tests in an Alpine image with BusyBox
local found = io.popen("find te_* -path '*/client/*' -name '*.lua' 2>/dev/null")
for path in found:lines() do
    if readDisk(path):find("AddEventHandler%('te_bridge:needsChanged'") then listeners[#listeners + 1] = path end
end
found:close()
check(#listeners >= 1, "at least one listener (te_staff duty) found")
for _, path in ipairs(listeners) do
    check(readDisk(path):find("AddEventHandler%('te_bridge:needsChanged', function%(changes%)") ~= nil,
        path .. ": listens to te_bridge:needsChanged(changes)")
end

-- ---- te_world population: per frame only when needed, no GlobalState read per frame ----
GlobalState = { teWorldPopulationEnabled = true }
AddStateBagChangeHandler = function() end
dofile("te_world/client/population.lua")
local active, m = Population_plan(nil, true)
check(active and m.peds == 0 and m.traffic == 0, "population: 0 % until the values arrive")
active = Population_plan({ peds = 100, scenario = 100, traffic = 100, parked = 100 }, true)
check(active == false, "population: everything at 100 % needs no call per frame")
active, m = Population_plan({ peds = 50, scenario = 100, traffic = 150, parked = 0 }, true)
check(active and m.peds == 0.5 and m.traffic == 1.5 and m.parked == 0, "population: multipliers from the percent values")
check(Population_plan({ peds = 0 }, false) == false, "population: switched off, nothing per frame")
local loop = readDisk("te_world/client/population.lua"):match("CreateThread%(function%(%)\n    while true do\n        if active.-\nend%)")
check(loop ~= nil and not loop:find("GlobalState") and not loop:find("controlling"),
    "population: the frame loop reads neither GlobalState nor the switch")

if failures > 0 then
    io.write(failures .. " failed\n")
    os.exit(1)
end
io.write("all passed\n")
