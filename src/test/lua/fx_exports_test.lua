-- The stub of the border between resources itself (fx_exports.lua) and what te_bridge does for it: callbacks whose
-- values have holes (TE.callback), and a callback function that arrives from another resource (uploadScreenshot).
-- Start from the repository root: lua5.3 src/test/lua/fx_exports_test.lua

local fx = dofile("src/test/lua/fx_exports.lua")
local failures = 0
local function check(ok, what)
    io.write((ok and "ok   " or "FAIL ") .. what .. "\n")
    if not ok then failures = failures + 1 end
end

-- ---- the stub ----
check(select("#", fx.cross(function() return nil, "why" end)()) == 0, "a leading nil drops the reason")
check(select("#", fx.cross(function() return true, nil, "x" end)()) == 1, "so does a hole further back")
check(select(2, fx.cross(function() return false, "why" end)()) == "why", "false keeps it")
check(fx.cross(function(a, b, c) return a == 1 and b == nil and c == 3 end)(1, nil, 3), "arguments keep their places")
local own = { list = { 1 } }
local seen = fx.cross(function(t) t.list[1] = 2 return type(t) end)(own)
check(seen == "table" and own.list[1] == 1, "tables are copies")
check(fx.cross(function(fn) return type(fn) == "table" and fn(4) == 8 end)(function(n) return n * 2 end),
    "a function arrives as a callable table")

-- ---- TE.callback: events carry their arguments like a call ----
local handlers, side, threads = {}, "server", {}
local function deliver(name, ...)
    local list = { table.unpack({ ... }, 1, select("#", ...)) }
    for _, fn in ipairs(handlers[name] or {}) do fn(table.unpack(list)) end
end
GetCurrentResourceName = function() return "te_sample" end
IsDuplicityVersion = function() return side == "server" end
GetResourceState = function() return "started" end
RegisterNetEvent = function(name, fn) handlers[name] = handlers[name] or {} if fn then table.insert(handlers[name], fn) end end
AddEventHandler = RegisterNetEvent
TriggerServerEvent = function(name, ...) source = 7 deliver(name, ...) end
TriggerClientEvent = function(name, _, ...) deliver(name, ...) end
SetTimeout = function() end
CreateThread = function(fn) threads[#threads + 1] = fn end
promise = { new = function() return { resolve = function(self, value) self.value = value end } end }
Citizen = { Await = function(p) return p.value end, CreateThread = CreateThread }
GetGameTimer = function() return 0 end
TriggerEvent, Wait = function() end, function() end
GetConvar = function(_, default) return default end
LoadResourceFile, GetResourceMetadata, RegisterCommand, AddStateBagChangeHandler = function() end, function() end, function() end, function() end
RegisterNUICallback, StartFindKvp, FindKvp, EndFindKvp = function() end, function() end, function() end, function() end
GetVehiclePedIsIn, GetPedInVehicleSeat = function() return 0 end, function() return 0 end
PlayerPedId, PlayerId, GetPlayerServerId = function() return 1 end, function() return 1 end, function() return 1 end
exports = fx.exports({ te_bridge = setmetatable({}, { __index = function() return function() end end }) })

TE = nil
dofile("te_bridge/imports/lib.lua")
local server = TE
TE, side = nil, "client"
dofile("te_bridge/imports/lib.lua")
local client = TE

local got
server.callback.register("refuse", function(_, a, b, c)
    got = { a, b, c }
    return nil, "why", nil, nil
end)
local answer, reason = client.callback.await("refuse", 1, nil, 3, nil, nil)
check(got[1] == 1 and got[2] == nil and got[3] == 3, "callback: a hole in the arguments, nils at the end")
check(answer == nil and reason == "why", "callback: nil and a reason arrive, nils at the end do no harm")
server.callback.registerCb("cb", function(_, cb) cb(nil, "why", nil, nil) end)
check(select(2, client.callback.await("cb")) == "why", "callback style: the same")

-- ---- uploadScreenshot called by another resource ----
local registered = {}
exports = fx.exports(setmetatable({}, {
    __call = function(_, name, fn) registered[name] = fx.cross(fn) end,
    __index = function(_, name)
        return name == "screenshot-basic" and {
            requestScreenshotUpload = function(_, _, _, _, cb) cb("{\"url\":\"x\"}") end } or nil
    end,
}))
GetResourceState = function(name) return name == "screenshot-basic" and "started" or "missing" end
Config = { integrations = {} }
dofile("te_bridge/integrations/registry.lua")
dofile("te_bridge/integrations/areas/screenshot.lua")
local body
check(registered.uploadScreenshot("https://example.org", "file", {}, function(text) body = text end) == true and body ~= nil,
    "uploadScreenshot: the callback of another resource is accepted")
check(registered.uploadScreenshot("https://example.org", "file", {}, "no function") == false, "uploadScreenshot: anything else is not")

if failures > 0 then io.write(failures .. " failed\n") os.exit(1) end
io.write("all passed\n")
