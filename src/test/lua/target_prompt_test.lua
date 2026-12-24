-- The key prompt of te_bridge (integrations/areas/target.lua) at a long vehicle, outside of FiveM: the loop runs with
-- stubbed natives, no target script. Start from the repository root: lua5.3 src/test/lua/target_prompt_test.lua

local fx = dofile("src/test/lua/fx_exports.lua")   -- calls between resources lose what FiveM loses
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

local registered, threads = {}, {}
exports = setmetatable({}, { __call = function(_, name, fn) registered[name] = fx.cross(fn) end })
Integrations = {
    IS_SERVER = false, area = function() end, provide = function() end, get = function() return nil end,
    call = function(_, fn, text) if fn == "show" then shown = text elseif fn == "hide" then shown = nil end end,
}
Config = {}
local clock, me, clear, pool, model = 0, vector3(0, 0, 0), true, {}, {}
local boneCalls = 0
local STOCKADE, VAN, PED = 1, 2, 3
local DIM = {
    [STOCKADE] = { vector3(-1.4, -4.2, -1.2), vector3(1.4, 3.4, 1.8), { door_dside_r = vector3(-0.7, -4.1, 0.2), door_pside_r = vector3(0.7, -4.1, 0.2) } },
    [VAN] = { vector3(-1.1, -2.6, -1.0), vector3(1.1, 2.6, 1.4), {} },
    [PED] = { vector3(-0.4, -0.3, -1.0), vector3(0.4, 0.3, 1.0), {} },
}
local at = {}
GetGameTimer = function() return clock end
GetInvokingResource = function() return "te_transport" end
GetCurrentResourceName = function() return "te_bridge" end
AddStateBagChangeHandler, AddEventHandler = function() end, function() end
CreateThread = function(fn) threads[#threads + 1] = coroutine.create(fn) end
Wait = function(ms) coroutine.yield(ms) end
PlayerPedId = function() return 999 end
GetEntityCoords = function(e) return e == 999 and me or at[e] end
GetVehiclePedIsIn, GetEntitySpeed = function() return 0 end, function() return 0 end
DoesEntityExist = function(e) return at[e] ~= nil end
GetEntityModel = function(e) return model[e] end
GetModelDimensions = function(m) return DIM[m][1], DIM[m][2] end
GetGamePool = function(name) return name == "CVehicle" and pool or {} end
-- every entity looks along +y, so world and own axes only differ by the position
GetOffsetFromEntityGivenWorldCoords = function(e, x, y, z) return vector3(x - at[e].x, y - at[e].y, z - at[e].z) end
GetEntityBoneIndexByName = function(e, name)
    boneCalls = boneCalls + 1
    return DIM[model[e]][3][name] and (name == "door_dside_r" and 1 or 2) or -1
end
GetWorldPositionOfEntityBone = function(e, index)
    local b = DIM[model[e]][3][index == 1 and "door_dside_r" or "door_pside_r"]
    return vector3(at[e].x + b.x, at[e].y + b.y, at[e].z + b.z)
end
HasEntityClearLosToEntity = function() return clear end
GetEntityScript = function() return nil end
local pressed, focus, paused = false, false, false
local focusAsked = 0
IsControlJustReleased = function() return pressed end
IsNuiFocused = function() focusAsked = focusAsked + 1 return focus end
IsPauseMenuActive = function() return paused end
IsControlPressed = function() return false end
IsEntityAVehicle = function(e) return model[e] ~= PED end
TriggerEvent = function() end
LoadResourceFile = function() return nil end
RequestModel, SetModelAsNoLongerNeeded = function() end, function() end
joaat = function() return 0 end

dofile("te_bridge/integrations/areas/target.lua")
local loop = threads[1]
local function round()
    clock = clock + 600
    local ok, wait = coroutine.resume(loop)
    assert(ok, wait)
    return wait
end
local function stand(x, y) me = vector3(x, y, 0) round() return shown end

local DOORS = { "door_dside_r", "door_pside_r" }
at[10], model[10] = vector3(0, 0, 0), STOCKADE
local anywhere = false
registered.addTargetEntity(10, {
    { name = "store", label = "Store in trunk", distance = 2.0, bones = DOORS, onSelect = function() end },
    { name = "return", label = "Return vehicle", distance = 3.0, canInteract = function() return anywhere end, onSelect = function() end },
})
check(stand(0, -5.2) == "[E] Store in trunk", "at the rear doors, 5.2 m from the middle: offered with a reach of 2 m")
check(stand(0, 4.4) == nil, "at the front: not the option of the rear doors")
check(stand(0, -9) == nil and boneCalls == 2, "far away: nothing, and each bone was looked up once per model")
anywhere = true
check(stand(0, 5.4) == "[E] Return vehicle", "an option without bones reaches from the hull, 2 m in front of the bumper")
clear = false clock = clock + 1000
check(stand(0, 5.4) == nil, "with a wall in between the hull does not count")
check(stand(0, 0.5) ~= nil, "within reach of the middle the view is not asked, as before")
clear = true clock = clock + 1000

local list = registered.listTargets(vector3(0, -5.2, 0), 10.0)
check(#list == 1 and list[1].options[1].measured < 1.6 and list[1].options[2].measured < 1.1
    and list[1].options[1].distance == 2.0, "listTargets: reach and measured distance per option")

registered.removeTargetEntity(10)
at[10] = nil
at[20], model[20], at[21], model[21] = vector3(0, 0, 0), STOCKADE, vector3(0, -8.5, 0), VAN
pool = { 20, 21 }
registered.addTargetVehicles("load", { { label = "Load crate", distance = 2.5, bones = DOORS, onSelect = function() end } })
check(stand(0, -4.9) == "[E] Load crate", "every vehicle: the truck whose doors are here, although the other middle is closer")
pool = { 21 }
at[20] = nil
check(stand(0, -4.4) == "[E] Load crate", "a model without these bones: offered from its hull, never nowhere")
check(stand(0, 0) == nil, "but only within the reach")

at[30], model[30] = vector3(0, -12.8, 0), PED
registered.addTargetEntity(30, { { label = "Talk", distance = 2.0, canInteract = function() return anywhere end, onSelect = function() end } })
check(stand(0, -12.0) == "[E] Talk", "a ped beside the van goes first, its middle is closer")
anywhere = false
check(stand(0, -12.0) == "[E] Load crate", "a ped that offers nothing does not hide the van")

-- a window over the prompt
local asked, used = 0, 0
registered.addTargetEntity(30, { { label = "Trade", distance = 2.0, canInteract = function() asked = asked + 1 return true end,
    onSelect = function() used = used + 1 focus = true end } })
pressed = true
stand(0, -12.0)
pressed = false
check(used == 1 and focus, "E opens the window")
asked = 0
local wait = round()
check(shown == nil and wait >= 100 and asked == 0, "while it is open: no prompt, no canInteract, not every frame")
pressed = true
round()
check(used == 1, "E does nothing behind the window")
pressed, focus = false, false
clock = clock - 550   -- 50 ms after the window was last seen
round()
check(shown == nil, "right after closing: still nothing, a following window would make it flicker")
round()
check(shown == "[E] Trade", "still standing there: the prompt is back")
paused = 1
round()
check(shown == nil, "the pause menu hides it as well")
paused = false
round() round()
check(shown == "[E] Trade", "and it returns")
focusAsked = 0
stand(0, 100)
check(focusAsked == 0 and shown == nil, "with nothing in reach the focus is not asked")

-- the loop itself: a bank teller of te_banking with an option te_transport added first
do
    local get, call, invoking, script = Integrations.get, Integrations.call, GetInvokingResource, GetEntityScript
    local menu, asResource, ran = nil, nil, nil
    Integrations.get = function(area) return area == "menu" and {} or nil end
    Integrations.call = function(area, fn, value)
        if area == "menu" then menu = value return true end
        return call(area, fn, value)
    end
    GetInvokingResource = function() return asResource end
    GetEntityScript = function() return "te_banking" end
    pool, paused, focus, pressed = {}, false, false, false
    at[40], model[40] = vector3(100, 0, 0), PED
    asResource = "te_transport"
    registered.addTargetEntity(40, { { label = "Hand in", distance = 2.0, canInteract = function() return true end, onSelect = function() ran = "money" end } })
    asResource = "te_banking"
    registered.addTargetEntity(40, { { label = "Bank", distance = 2.0, onSelect = function() ran = "bank" end } })
    round()
    check(stand(100, -1) == "[E] Bank (+1)", "the teller: the hint names the bank")
    pressed = true round() pressed = false
    check(menu and #menu.options == 2 and menu.options[1].title == "Bank" and menu.options[2].title == "Hand in",
        "E: the option of the hint is the first line of the menu")
    if menu then menu.options[1].onSelect(40) end
    check(ran == "bank", "and the first line runs it")
    Integrations.get, Integrations.call, GetInvokingResource, GetEntityScript = get, call, invoking, script
end

if failures > 0 then
    io.write(failures .. " failed\n")
    os.exit(1)
end
io.write("all passed\n")
