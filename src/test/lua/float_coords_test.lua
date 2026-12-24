-- Whole numbers as coordinates: a native reads the bits of a Lua integer as a float (-930 becomes NaN), and a ped put
-- there crashes every client around it. imports/lib.lua guards the natives, shared/config.lua the settings.
-- Start from the repository root: lua5.3 src/test/lua/float_coords_test.lua

local failures = 0
local function check(ok, what)
    io.write((ok and "ok   " or "FAIL ") .. what .. "\n")
    if not ok then failures = failures + 1 end
end

local function noop() end
local calls = {}
local function record(name) _G[name] = function(...) calls[name] = table.pack(...) return name end end
for _, name in ipairs({ "SetEntityCoords", "SetEntityHeading", "CreatePed", "AddBlipForRadius", "DrawMarker" }) do record(name) end

-- a type() that knows the vectors of FiveM's Lua
local plainType = type
function type(value)
    local meta = plainType(value) == "table" and getmetatable(value)
    return meta and meta.vector or plainType(value)
end
local function vector3(x, y, z) return setmetatable({ x = x, y = y, z = z }, { vector = "vector3" }) end

local files = {
    ["config/config.default.lua"] = "return { debug = false }",
    ["shop/config.default.lua"] = "return { spots = {}, door = { x = 1.5, y = 2, z = 3, heading = 90 }, hud = { x = 4, y = 5 }, slots = 6 }",
    ["shop/config.lua"] = "return { spots = { { coords = { x = 190, y = -930, z = 30, w = 180 } } }, slots = 7 }",
}
function LoadResourceFile(_, path) return files[path] end
function GetCurrentResourceName() return "te_test" end
function IsDuplicityVersion() return false end
function GetGameTimer() return 0 end
function GetResourceState() return "started" end
function GetConvar(_, default) return default end
RegisterNetEvent, AddEventHandler, CreateThread, SetTimeout, TriggerEvent, RegisterNUICallback = noop, noop, noop, noop, noop, noop
AddStateBagChangeHandler, RegisterCommand, TriggerServerEvent = noop, noop, noop
GlobalState = {}
function PlayerId() return 1 end
GetPlayerServerId, PlayerPedId = PlayerId, PlayerId
function GetVehiclePedIsIn() return 0 end
GetResourceMetadata = noop
json = { decode = function() return {} end, encode = function() return "{}" end }
local exported = {}
exports = setmetatable({ te_bridge = setmetatable({}, { __index = function() return noop end }) },
    { __call = function(_, name, fn) exported[name] = fn end })

dofile("te_bridge/imports/lib.lua")
local function float(value) return math.type(value) == "float" end

check(SetEntityCoords(7, 190, -930, 30, false, false, false, true) == "SetEntityCoords", "the native still answers")
local c = calls.SetEntityCoords
check(float(c[2]) and float(c[3]) and float(c[4]) and c[3] == -930.0, "whole coordinates arrive as floats")
check(math.type(c[1]) == "integer" and c[8] == true and c.n == 8, "entity and switches stay as they are")
SetEntityCoords(7, 1.25, 2.5, nil)
check(calls.SetEntityCoords[2] == 1.25 and calls.SetEntityCoords.n == 4, "floats and missing values pass")
CreatePed(4, 123, vector3(1.0, 2.0, 3.0), 90, true, 5)
c = calls.CreatePed
check(math.type(c[2]) == "integer" and float(c[4]) and math.type(c[6]) == "integer", "a vector counts as three parameters")
AddBlipForRadius(vector3(1.0, 2.0, 3.0), 100)
check(float(calls.AddBlipForRadius[2]), "radius after a vector")

dofile("te_bridge/shared/config.lua")
local config = exported.loadConfig("te_shop", "shop/")
local spot = config.spots[1].coords
check(float(spot.x) and float(spot.y) and float(spot.z) and float(spot.w), "config.lua: whole coordinates become floats")
check(float(config.door.heading) and float(config.door.y), "defaults too")
check(math.type(config.hud.x) == "integer" and math.type(config.slots) == "integer", "other numbers stay whole")

if failures > 0 then os.exit(1) end
io.write("all passed\n")
