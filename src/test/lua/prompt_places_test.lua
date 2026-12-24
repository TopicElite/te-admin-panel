-- Several things at one spot in the key prompt (te_bridge areas/target.lua), outside of FiveM: the exit of a house and
-- the camera on the same door, and the promise that no allowed option in reach is unreachable, with random
-- constellations of points, peds and trucks. Start from the repository root: lua5.3 src/test/lua/prompt_places_test.lua

local failures = 0
local function check(ok, what)
    io.write((ok and "ok   " or "FAIL ") .. what .. "\n")
    if not ok then failures = failures + 1 end
end

local V = {}
V.__index = V
V.__sub = function(a, b) return setmetatable({ x = a.x - b.x, y = a.y - b.y, z = a.z - b.z }, V) end
V.__len = function(a) return math.sqrt(a.x * a.x + a.y * a.y + a.z * a.z) end
function vector3(x, y, z) return setmetatable({ x = x, y = y, z = z }, V) end

local registered, threads, handlers = {}, {}, {}
exports = setmetatable({}, { __call = function(_, name, fn) registered[name] = fn end })
local shown, menu
local withMenu = true
Integrations = { IS_SERVER = false, area = function() end, provide = function() end,
    get = function(area) return area == "menu" and withMenu and {} or nil end,
    call = function(_, fn, value)
        if fn == "show" and type(value) == "table" then menu = value return true end
        if fn == "show" then shown = value elseif fn == "hide" then shown = nil end
    end }
Config = {}
local clock, me, owner, released = 1000, vector3(0, 0, 0), "te_housing", false
local TRUCK, SMALL = 1, 2
local at, model = {}, {}
local BONES = { boot = vector3(0, -4.1, 0), bonnet = vector3(0, 3.4, 0) }
GetGameTimer = function() return clock end
GetInvokingResource, GetCurrentResourceName = function() return owner end, function() return "te_bridge" end
AddStateBagChangeHandler = function() end
AddEventHandler = function(name, fn) handlers[name] = fn end
CreateThread = function(fn) threads[#threads + 1] = coroutine.create(fn) end
Wait = function(ms) coroutine.yield(ms) end
PlayerPedId, GetVehiclePedIsIn, GetEntitySpeed = function() return 999 end, function() return 0 end, function() return 0 end
GetEntityCoords = function(e) return e == 999 and me or at[e] end
DoesEntityExist = function(e) return at[e] ~= nil end
GetEntityModel = function(e) return model[e] end
GetModelDimensions = function(m)
    if m == TRUCK then return vector3(-1.3, -4.0, -1.2), vector3(1.3, 3.5, 1.8) end
    return vector3(-0.3, -0.3, -0.3), vector3(0.3, 0.3, 0.3)
end
GetGamePool = function() return {} end
GetOffsetFromEntityGivenWorldCoords = function(e, x, y, z) return vector3(x - at[e].x, y - at[e].y, z - at[e].z) end
GetEntityBoneIndexByName = function(_, name) return name == "boot" and 1 or name == "bonnet" and 2 or -1 end
GetWorldPositionOfEntityBone = function(e, i)
    local b = i == 1 and BONES.boot or BONES.bonnet
    return vector3(at[e].x + b.x, at[e].y + b.y, at[e].z + b.z)
end
HasEntityClearLosToEntity = function() return true end
IsEntityAVehicle = function(e) return model[e] == TRUCK end
IsNuiFocused, IsPauseMenuActive, IsControlPressed = function() return false end, function() return false end, function() return false end
IsControlJustReleased = function() return released end
GetEntityScript, LoadResourceFile, TriggerEvent = function() end, function() end, function() end
RequestModel, SetModelAsNoLongerNeeded = function() end, function() end
joaat = function() return 0 end

dofile("te_bridge/integrations/areas/target.lua")
-- what a round offers, whatever the hint says about it
local offered = {}
local pick = Target_promptPick
function Target_promptPick(...)
    local list, entities, lead, id = pick(...)
    offered = list or {}
    return list, entities, lead, id
end
local function stand(x, y)
    me = vector3(x, y, 0)
    clock = clock + 16
    offered = {}
    local ok, err = coroutine.resume(threads[1])
    assert(ok, err)
    local labels = {}
    for _, o in ipairs(offered) do labels[#labels + 1] = o.label end
    return table.concat(labels, ", ")
end

-- ---- house 901, "Executive Rich3": the exit hangs on an entity, the camera is a point on the same door ----
local used = {}
local function option(label, reach, extra)
    local o = { label = label, distance = reach or 2.5, onSelect = function() used[#used + 1] = label end }
    for k, v in pairs(extra or {}) do o[k] = v end
    return o
end
registered.addTargetPoint("camera", vector3(0, 0, 0.4), { option("View camera", 2.5, { canInteract = function() return true end }) })
at[10], model[10] = vector3(0, 0, 0), SMALL
registered.addTargetEntity(10, { option("Leave the house", 2.5, { first = true }) })
local same = true
for _, spot in ipairs({ { 1.1, 0 }, { 0, 1.3 }, { -0.9, -0.8 }, { 0.8, 0.85 }, { 1.1, 0.02 } }) do
    if stand(spot[1], spot[2]) ~= "Leave the house, View camera" then same = false end
end
check(same, "the door offers both from every side, the exit first although the camera came first and is conditional")
check(shown == "[E] Leave the house (+1)", "the hint names the exit")
released = true
stand(1.1, 0)
released = false
check(menu ~= nil and #menu.options == 2 and #used == 0, "E asks which one")
menu.options[1].onSelect()
check(used[1] == "Leave the house", "and the exit runs")
withMenu = false
used, released = {}, true
stand(1.1, 0)
released = false
check(#used == 1 and used[1] == "Leave the house", "without a menu script E leaves the house")
withMenu = true

-- ---- two places next to each other ----
registered.removeTargetPoints("")
registered.removeTargetEntity(10)
registered.addTargetPoint("a", vector3(0, 0, 0), { option("A") })
registered.addTargetPoint("b", vector3(1.6, 0, 0), { option("B") })
local first, flips, before = stand(0.7, 0), 0, nil
before = first
for i = 1, 40 do
    local now = stand(0.8 + (i % 2 == 0 and 0.06 or -0.06), 0)
    if now ~= before then flips = flips + 1 end
    before = now
end
check(first == "A, B" and flips == 0, "standing between two places: both, and the order does not alternate")
check(stand(1.3, 0) == "B, A" and stand(-1.5, 0) == "A", "walking to the other one puts it first; out of reach it is gone")
registered.removeTargetPoints("")

-- ---- no allowed option in reach is unreachable ----
math.randomseed(20261222)
local function inTruck(x, y)
    for e, m in pairs(model) do
        if m == TRUCK and at[e] and math.abs(x - at[e].x) < 1.3 and y - at[e].y > -4.0 and y - at[e].y < 3.5 then return true end
    end
    return false
end
local lost, rounds, checked = nil, 0, 0
for n = 1, 250 do
    for _, name in ipairs({ "te_housing", "res1", "res2", "res3" }) do handlers.onClientResourceStop(name) end
    at, model = {}, {}
    local allowed = {}
    local centre = { x = 0, y = 0 }
    local function anywhere()
        -- half of the things stand on or right beside an earlier one
        if math.random() < 0.5 then return centre.x + (math.random() - 0.5) * 1.6, centre.y + (math.random() - 0.5) * 1.6 end
        centre = { x = (math.random() - 0.5) * 12, y = (math.random() - 0.5) * 12 }
        return centre.x, centre.y
    end
    local function options(where)
        local list = {}
        for i = 1, math.random(1, 3) do
            local yes = math.random() < 0.7
            local label = ("%d/%s/%d"):format(n, where, i)
            local extra = {}
            if math.random() < 0.6 or not yes then extra.canInteract = function() return yes end end
            if where:find("truck") and math.random() < 0.5 then extra.bones = { math.random() < 0.5 and "boot" or "bonnet" } end
            list[i] = option(label, 1.0 + math.random() * 2.0, extra)
            if yes then allowed[label] = true end
        end
        return list
    end
    for i = 1, math.random(1, 5) do
        owner = "res" .. math.random(1, 3)
        local x, y = anywhere()
        registered.addTargetPoint("p" .. i, vector3(x, y, 0.3), options("point" .. i))
    end
    for i = 1, math.random(0, 3) do
        local x, y = anywhere()
        at[20 + i], model[20 + i] = vector3(x, y, 0), SMALL
        registered.addTargetEntity(20 + i, options("ped" .. i))
    end
    if math.random() < 0.5 then
        at[30], model[30] = vector3(math.random(-4, 4), math.random(-4, 4), 0), TRUCK
        registered.addTargetEntity(30, options("truck"))
    end
    for _, o in pairs(allowed) do checked = checked + (o and 1 or 0) end
    local inReach = {}   -- of what nobody was offered yet: a point deep inside a truck cannot be reached at all
    for x = -14, 14, 0.35 do
        for y = -14, 14, 0.35 do
            if not inTruck(x, y) then
                clock = clock + 600
                stand(x, y)
                rounds = rounds + 1
                for _, o in ipairs(offered) do allowed[o.label] = nil end
                for _, t in ipairs(registered.listTargets(me, 3.2)) do
                    for _, o in ipairs(t.options) do
                        if o.measured <= o.distance then inReach[o.label] = inReach[o.label] or ("%.2f %.2f"):format(x, y) end
                    end
                end
            end
        end
        if next(allowed) == nil then break end
    end
    for label in pairs(allowed) do if inReach[label] then lost = label .. " in reach at " .. inReach[label] end end
    if lost then break end
end
check(lost == nil, ("%d allowed options in 250 random constellations: each is offered somewhere (%s)"):format(checked, tostring(lost)))

if failures > 0 then
    io.write(failures .. " failed\n")
    os.exit(1)
end
io.write("all passed\n")
