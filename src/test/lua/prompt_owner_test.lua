-- One owner of the interaction key (te_bridge areas/target.lua + TE.prompt of imports/lib.lua), outside of FiveM: a
-- player in his car at a garage, te_garage reads E itself, te_bridge has options for every vehicle.
-- Start from the repository root: lua5.3 src/test/lua/prompt_owner_test.lua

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

local registered, handlers, threads = {}, {}, {}
local clock, released, down, focus, sitting = 1000, false, false, false, 0
local invoker, resource = "te_mechanic", "te_bridge"
local shown, shows = nil, 0
local CAR, OTHER, NPC = 10, 11, 12
local at = { [CAR] = vector3(0, 0, 0), [OTHER] = vector3(3, 0, 0), [NPC] = vector3(0, 60, 0) }
local pool = { CAR, OTHER }

local bridge = setmetatable({}, { __index = function(_, name)
    return function(_, ...) return registered[name](...) end
end })
exports = setmetatable({}, { __call = function(_, name, fn) registered[name] = fn end,
    __index = function(_, name) return name == "te_bridge" and bridge or nil end })
Integrations = { IS_SERVER = false, area = function() end, provide = function() end, get = function() return nil end,
    call = function(_, fn, text)
        if fn == "show" then shown = text shows = shows + 1 elseif fn == "hide" then shown = nil end
    end }
Config, json = {}, { decode = function() return {} end }
GlobalState = {}
IsDuplicityVersion = function() return false end
GetGameTimer = function() return clock end
GetInvokingResource = function() return invoker end
GetCurrentResourceName = function() return resource end
GetResourceState = function() return "started" end
GetResourceMetadata, LoadResourceFile, GetEntityScript = function() end, function() end, function() end
RegisterNetEvent, AddStateBagChangeHandler, RegisterNUICallback = function() end, function() end, function() end
AddEventHandler = function(name, fn) handlers[name] = handlers[name] or {} table.insert(handlers[name], fn) end
TriggerEvent = function(name, ...) for _, fn in ipairs(handlers[name] or {}) do fn(...) end end
TriggerServerEvent, StartFindKvp = function() end, function() return -1 end
CreateThread = function(fn) threads[#threads + 1] = coroutine.create(fn) end
Wait = function(ms) coroutine.yield(ms) end
PlayerPedId, PlayerId, GetPlayerServerId = function() return 999 end, function() return 0 end, function() return 1 end
GetPedInVehicleSeat = function() return 0 end
GetVehicleMaxNumberOfPassengers = function() return 3 end
GetVehiclePedIsIn = function() return sitting end
GetEntitySpeed = function() return 0 end
local me = vector3(0, 0, 0)
GetEntityCoords = function(e) return e == 999 and me or at[e] end
DoesEntityExist = function(e) return at[e] ~= nil end
GetEntityModel = function(e) return e == NPC and 2 or 1 end
GetModelDimensions = function(m)
    if m == 2 then return vector3(-0.4, -0.3, -1.0), vector3(0.4, 0.3, 1.0) end
    return vector3(-1.0, -2.3, -0.8), vector3(1.0, 2.3, 0.9)
end
GetOffsetFromEntityGivenWorldCoords = function(e, x, y, z) return vector3(x - at[e].x, y - at[e].y, z - at[e].z) end
GetGamePool = function(name) return name == "CVehicle" and pool or {} end
HasEntityClearLosToEntity = function() return true end
IsEntityAVehicle = function(e) return e ~= NPC end
IsControlJustReleased = function() return released end
IsControlPressed = function() return down end
IsNuiFocused, IsPauseMenuActive = function() return focus end, function() return false end
joaat, RequestModel, SetModelAsNoLongerNeeded = function() return 0 end, function() end, function() end

dofile("te_bridge/integrations/areas/target.lua")
local loop = threads[1]
local function round(ms)
    clock = clock + (ms or 600)
    local ok, err = coroutine.resume(loop)
    assert(ok, err)
end

-- ---- the pure choice ----
local holder, passive = Target_claimPick({
    a = { priority = 10, seq = 2 }, b = { priority = 10, seq = 1 }, c = { priority = 90, seq = 3, passive = true },
})
check(holder == "b" and passive == "c", "claims: the older one on a tie, a passive hint holds nothing")
holder = Target_claimPick({ a = { priority = 10, seq = 1 }, b = { priority = 20, seq = 2 } })
check(holder == "b" and Target_claimPick({}) == nil, "claims: the higher priority wins; none, no holder")

-- ---- the car the player sits in ----
local ran = {}
local function option(label, extra)
    local o = { label = label, distance = 2.5, onSelect = function() ran[#ran + 1] = label end }
    for k, v in pairs(extra or {}) do o[k] = v end
    return o
end
registered.addTargetVehicles("work", { option("Open order"), option("Clean vehicle") })
round()
check(shown ~= nil, "on foot beside the car: its options")
sitting = CAR
round() round()
check(shown == nil, "in the car: neither the own car nor the next one offers anything")
registered.addTargetPoint("drive", vector3(1, 0, 0), { option("Drive-in") })
round()
check(shown == "[E] Drive-in", "a drive-up point still works from the seat")
registered.removeTargetPoint("drive")
at[NPC] = vector3(1.5, 0, 0)
registered.addTargetEntity(NPC, { option("Talk") })
round()
check(shown == "[E] Talk", "and so does a ped at the window")
registered.removeTargetEntity(NPC)
registered.addTargetVehicles("seat", { option("Flip plate", { inVehicle = true }), option("Not from here") })
round() round()
check(shown == "[E] Flip plate", "an option that asks for it is offered in the own car, the others of the list are not")
registered.removeTargetVehicles("seat")
round()

-- ---- te_garage reads the key itself ----
invoker, resource = "te_garage", "te_garage"
dofile("te_bridge/imports/lib.lua")
local prompt = TE.prompt
sitting = 0   -- the worst case: standing, the vehicle options would be offered
ran = {}
round() round()
check(shown ~= nil and shown ~= "[E] Store vehicle", "before: the options of the car")
local before = shows
check(prompt.show("hint", "[E] Store vehicle") == true and shown == "[E] Store vehicle", "claimed: this hint at once, and the key is te_garage's")
round() round()
check(shown == "[E] Store vehicle" and shows == before + 1, "and it stays, shown once")
released = true
round(16)
check(#ran == 0, "E runs nothing in te_bridge")
prompt.hide("hint")
check(shown == nil, "parked: the hint is gone")
round(16)
check(#ran == 0, "the press that parked the car opens nothing in the same frame")
released, down = false, true
round(300)
down, released = false, true
round(16)
check(#ran == 0, "nor does letting go of a key held longer")
released = false
round() round()
check(shown ~= nil, "then the normal prompt is back")

local parked = prompt.show("hint", "[E] Store vehicle")
focus = true
round()
check(parked == true and prompt.show("hint", "[E] Store vehicle") == false and shown == nil,
    "behind a window the claim has neither hint nor key")
focus = false
round() round()
check(prompt.show("hint", "[E] Store vehicle") == true and shown == "[E] Store vehicle", "after it both again")

-- a yard next to the garage
invoker = "te_carsteal"
check(registered.claimPrompt("yard", "[E] Hand over", { priority = 20 }) == true and shown == "[E] Hand over"
    and prompt.show("hint", "[E] Store vehicle") == false, "a stronger claim takes hint and key, the garage does not react")
invoker = "te_garage"
TriggerEvent("onClientResourceStop", "te_carsteal")
round() round()
check(prompt.show("hint", "[E] Store vehicle") == true and shown == "[E] Store vehicle", "its resource stopped: released by itself")
prompt.hide("hint")

-- a hint for another key
invoker = "te_mechanic"
at[CAR], at[OTHER], pool = nil, nil, {}
registered.claimPrompt("key", "[X] Park the cart", { passive = true })
round() round()
check(shown == "[X] Park the cart", "a passive hint is shown while there is nothing else")
registered.addTargetPoint("shelf", vector3(0, 0, 0), { option("Take part") })
round()
check(shown == "[E] Take part", "and gives way to something to press E for")
registered.removeTargetPoint("shelf")
round()
check(shown == "[X] Park the cart", "then it is back")
registered.releasePrompt("key")
check(shown == nil, "released: nothing left on screen")

if failures > 0 then
    io.write(failures .. " failed\n")
    os.exit(1)
end
io.write("all passed\n")
