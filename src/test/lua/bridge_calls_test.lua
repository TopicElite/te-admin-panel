-- Calls into te_bridge across its restart (te_bridge/imports/lib.lua, TE.bridge and the wrapped exports.te_bridge)
-- outside of FiveM: te_bridge stops and starts, calls are kept, waited for, given up or repeated by their class.
-- Start from the repository root: lua5.3 src/test/lua/bridge_calls_test.lua

local realPrint = print
local printed = {}
print = function(line) printed[#printed + 1] = line end   -- luacheck: ignore 121

local failures = 0
local function check(ok, what)
    if not ok then
        failures = failures + 1
        realPrint("FAILED: " .. what)
    end
end

local kvp = {}            -- KVP of the resource, survives a reload of the library (a restart of the resource)
local clock, wall = 0, 1000000
local state, received, handlers, notices, players

local fakeBridge = setmetatable({}, {
    __index = function(_, name)
        return function(_, ...)
            if state ~= "started" then error("No such export " .. name .. " in resource te_bridge", 0) end
            local args = table.pack(...)
            received[#received + 1] = { name = name, args = args }
            if name == "addTargetEntity" and args[1] == 99 then return false end   -- entity gone
            if name == "getMoney" then return { cash = 5 } end
            if name == "boom" then error("inside te_bridge", 0) end
            return true
        end
    end,
})

local registeredExports = {}
local rawExports = setmetatable({}, {
    __index = function(_, resource)
        if resource == "te_bridge" then return fakeBridge end
        return { other = function() return "other" end }
    end,
    __call = function(_, name, fn) registeredExports[name] = fn end,
})

local function start(server, bridgeState)
    TE, Config = nil, { Locale = "de" }
    state, received, handlers, notices = bridgeState, {}, {}, {}
    printed = {}
    players = { [1] = "one", [2] = "two" }
    exports = rawExports
    json = {
        encode = function(value)
            local function enc(v)
                if type(v) == "table" then
                    local parts = {}
                    for k, x in pairs(v) do parts[#parts + 1] = ("[%q]=%s"):format(tostring(k), enc(x)) end
                    return "{" .. table.concat(parts, ",") .. "}"
                elseif type(v) == "string" then return ("%q"):format(v)
                elseif type(v) == "function" then error("cannot encode a function")
                else return tostring(v) end
            end
            return enc(value)
        end,
        decode = function(raw) return assert(_G.load("return " .. raw))() end,
    }
    GetCurrentResourceName = function() return "te_test" end
    IsDuplicityVersion = function() return server end
    LoadResourceFile = function() return nil end
    local function on(name, fn)
        if not fn then return end
        local previous = handlers[name]
        handlers[name] = previous and function(...) previous(...) fn(...) end or fn
    end
    RegisterNetEvent, AddEventHandler = on, on
    RegisterCommand, RegisterKeyMapping = function() end, function() end
    TriggerEvent = function() end
    TriggerClientEvent = function(event, target, text) notices[#notices + 1] = { event = event, target = target, text = text } end
    GetResourceState = function() return state end
    GetResourceMetadata = function() return nil end
    GetGameTimer = function() return clock end
    GetPlayerName = function(src) return players[tonumber(src)] end
    DoesEntityExist = function(entity) return entity ~= 98 end
    Wait = function(ms) clock = clock + ms end
    CreateThread = function() end   -- the endless loops of the client part
    Citizen = { CreateThread = function(fn) fn() end }   -- the flush after the start of te_bridge
    PlayerId, PlayerPedId, GetPlayerServerId = function() return 1 end, function() return 1 end, function() return 1 end
    GetVehiclePedIsIn, GetEntityCoords = function() return 0 end, function() return nil end
    BeginTextCommandThefeedPost = function() end
    AddTextComponentSubstringPlayerName = function(text) notices[#notices + 1] = { text = text } end
    EndTextCommandThefeedPostTicker = function() end
    SetResourceKvp = function(k, v) kvp[k] = v end
    GetResourceKvpString = function(k) return kvp[k] end
    DeleteResourceKvp = function(k) kvp[k] = nil end
    local found
    StartFindKvp = function(prefix)
        found = {}
        for k in pairs(kvp) do if k:sub(1, #prefix) == prefix then found[#found + 1] = k end end
        return 1
    end
    FindKvp = function() return table.remove(found, 1) end
    EndFindKvp = function() end
    dofile("te_bridge/imports/lib.lua")
end

local function bridgeStarts(server)
    state = "started"
    handlers[server and "onResourceStart" or "onClientResourceStart"]("te_bridge")
end
local function bridgeStops(server)
    state = "stopped"
    handlers[server and "onResourceStop" or "onClientResourceStop"]("te_bridge")
end
local function inThread(fn) return coroutine.wrap(fn)() end
local function names()
    local list = {}
    for _, r in ipairs(received) do list[#list + 1] = r.name end
    return table.concat(list, ",")
end
local function kvpCount()
    local n = 0
    for _ in pairs(kvp) do n = n + 1 end
    return n
end

-- ---- every export has a class; the proxy stands in for exports.te_bridge ----
start(true, "started")
check(exports.te_bridge == TE.bridge, "exports.te_bridge is the proxy")
check(exports["te_bridge"] == TE.bridge, "exports['te_bridge'] as well")
check(exports.other_resource:other() == "other", "other resources go straight through")
exports("ownExport", function() end)
check(registeredExports.ownExport ~= nil, "exports(name, fn) still registers")
check(TE.BRIDGE_CALLS.addMoney.kind == "write", "addMoney is a write")
check(TE.BRIDGE_CALLS.log.kind == "queue", "log is kept")

-- ---- te_bridge runs: straight through, errors included ----
check(exports.te_bridge:getMoney(1).cash == 5, "a read while te_bridge runs returns its result")
check(not pcall(function() exports.te_bridge:boom() end), "an error inside te_bridge still raises")
local bridge = exports.te_bridge
check(bridge.notify(nil, 1, { text = "x" }) == true, "dot call with nil self like FXServer")

-- ---- server: te_bridge restarts ----
start(true, "started")
bridgeStops(true)
check(TE.bridgeReady() == false, "bridgeReady false after the stop")
wall = wall + 10
local realTime = os.time
os.time = function() return wall end   -- luacheck: ignore 122
local loggedAt = wall
exports.te_bridge:log("kick", "info", 1, { message = "m" }, { team = { category = "menu" } })
exports.te_bridge:log("plain", "info", 1, { message = "m" })
exports.te_bridge:notify(1, { text = "hi" })
exports.te_bridge:notify(2, { text = "bye" })
check(exports.te_bridge:sendPlayerList({}) == nil, "a snapshot is skipped")
check(kvpCount() == 1, "only the team action goes to the KVP, got " .. kvpCount())

-- write: waits, gives up, tells the player
local result, cbArgs
inThread(function()
    local before = clock
    result = exports.te_bridge:addMoney(1, "cash", 100)
    check(clock - before >= 5000, "a write waits about 5 s")
end)
check(result == false, "a write gives up with false")
check(#notices == 1 and notices[1].target == 1 and notices[1].text:find("kurz nicht verfügbar"),
    "the player gets the German notice")
inThread(function() exports.te_bridge:saveJob({ name = "x" }) end)
check(#notices == 1, "a write without a player tells nobody")
inThread(function()
    exports.te_bridge:addOwnedVehicle(1, { plate = "A" }, function(...) cbArgs = table.pack(...) end)
end)
check(cbArgs and cbArgs[1] == false and cbArgs[2] == "te_bridge unavailable", "the callback of a write gets its failure")
local read = "x"
inThread(function() read = exports.te_bridge:getMoney(1) end)
check(read == nil, "a read gives nil")
local fetched = "x"
inThread(function() exports.te_bridge:fetchCharConfig("c", function(a, b) fetched = { a, b } end) end)
check(type(fetched) == "table" and fetched[1] == nil and fetched[2] == 0, "a read callback gets its failure values")
check(exports.te_bridge:getMoney(1) == nil, "outside a thread a read fails at once")
check(#received == 0, "nothing reached te_bridge while it was down")

-- the resource goes down with te_bridge: only the KVP survives
start(true, "stopped")
players[2] = nil
os.time = function() return wall end   -- luacheck: ignore 122
check(kvpCount() == 1, "the stored team action survives the restart of the resource")
exports.te_bridge:notify(2, { text = "gone" })
exports.te_bridge:notify(1, { text = "here" })
wall = wall + 5
bridgeStarts(true)
check(names() == "replayAt,replayAt", "kept calls arrive in order through replayAt, got " .. names())
check(received[1].args[2] == "log" and received[1].args[1] == loggedAt * 1000, "replayAt carries the time of the call")
check(received[1].args[7].resource == "te_test", "log keeps the calling resource")
check(received[2].args[2] == "notify" and received[2].args[3] == 1, "the notice to the player who left is dropped")
check(kvpCount() == 0, "the KVP entry is gone after sending")
os.time = realTime   -- luacheck: ignore 122

-- a write that waits while te_bridge comes back in time
start(true, "stopped")
local late
inThread(function()
    Wait = function(ms)
        clock = clock + ms
        if state ~= "started" then bridgeStarts(true) end
    end
    late = exports.te_bridge:addItem(1, "water", 1)
end)
Wait = function(ms) clock = clock + ms end
check(late == true and received[#received].name == "addItem", "the write goes through once te_bridge runs")

-- limits: memory and age
start(true, "stopped")
-- A second ticking over between keeping and flushing would turn the calls into replayAt and shift their arguments.
local frozen = os.time()
os.time = function() return frozen end   -- luacheck: ignore 122
for i = 1, 250 do exports.te_bridge:dispatch({ n = i }) end
bridgeStarts(true)
os.time = realTime   -- luacheck: ignore 122
check(#received == 200, "at most 200 calls kept, got " .. #received)
local first = received[1]
check(first and first.name == "dispatch" and type(first.args[1]) == "table" and first.args[1].n == 51,
    "the oldest are dropped first, got " .. (first and first.name or "nothing"))
local said = false
for _, line in ipairs(printed) do if line:find("oldest are dropped") then said = true end end
check(said, "the overflow is said once in the console")

start(true, "stopped")
local t = os.time()
os.time = function() return t end   -- luacheck: ignore 122
exports.te_bridge:announce(-1, { text = "old" })
t = t + 31
exports.te_bridge:announce(-1, { text = "new" })
bridgeStarts(true)
check(#received == 1, "a message older than its maxAge is dropped")
os.time = realTime   -- luacheck: ignore 122

-- ---- client: registrations are repeated after the start of te_bridge ----
start(false, "started")
exports.te_bridge:addTargetPoint("door", { x = 1, y = 2, z = 3 }, { { label = "Open" } })
exports.te_bridge:addTargetPoint("gate", { x = 1, y = 2, z = 3 }, { { label = "Gate" } })
exports.te_bridge:addTargetPoint("shop:1", { x = 1, y = 2, z = 3 }, { { label = "Shop" } })
exports.te_bridge:addTargetPoint("shop:2", { x = 1, y = 2, z = 3 }, { { label = "Shop" } })
exports.te_bridge:removeTargetPoint("gate")
exports.te_bridge:removeTargetPoints("shop:")
exports.te_bridge:addTargetEntity(99, { { label = "Ped" } })
exports.te_bridge:registerHudModule("ammo", { label = "Ammo" })
exports.te_bridge:setHudModule("ammo", { value = 1 })
exports.te_bridge:setHudModule("ammo", { value = 7 })
bridgeStops(false)
check(exports.te_bridge:addTargetPoint("late", { x = 0, y = 0, z = 0 }, { { label = "Late" } }) == true,
    "a registration while te_bridge is down is kept")
exports.te_bridge:notify({ text = "client message" })
received = {}
bridgeStarts(false)
check(names() == "addTargetPoint,addTargetEntity,registerHudModule,setHudModule,addTargetPoint,notify",
    "registrations in order, removed ones left out, then the kept message; got " .. names())
check(received[1].args[1] == "door", "the remaining point")
check(received[4].args[2].value == 7, "the HUD module gets its last values")
check(received[5].args[1] == "late", "the point added while down")
received = {}
bridgeStops(false)
bridgeStarts(false)
check(names() == "addTargetPoint,registerHudModule,setHudModule,addTargetPoint",
    "an entity te_bridge refused is not repeated again; got " .. names())

-- client write: own notice, no server event
start(false, "stopped")
inThread(function() exports.te_bridge:progress({ duration = 1000 }) end)
check(#notices == 1 and notices[1].text:find("kurz nicht verfügbar") and notices[1].event == nil,
    "the client shows the notice itself")
handlers["__te_unavailable:te_test"]("from the server")
check(notices[2].text == "from the server", "the client shows a notice the server sent")

-- ---- server: admin tools are registered again after the start of te_bridge, in both start orders ----
-- the resource starts before te_bridge
start(true, "stopped")
local key = TE.admin.register({ id = "menu", label = "Menu", ace = "command.menu", open = { event = "x:open" } })
check(key == true and #received == 0, "an admin tool registered while te_bridge is down is kept")
bridgeStarts(true)
check(names() == "registerAdminTool" and received[1].args[1].id == "menu", "and sent once te_bridge runs; got " .. names())
-- te_bridge restarts while the resource runs: the same tool again, replaced not doubled
TE.admin.register({ id = "menu", label = "Menu 2", ace = "command.menu", open = { event = "x:open" } })
TE.admin.register({ id = "other", label = "Other", ace = "command.other", open = { event = "x:other" } })
TE.admin.unregister("other")
received = {}
bridgeStops(true)
bridgeStarts(true)
check(names() == "registerAdminTool" and received[1].args[1].label == "Menu 2",
    "after a restart of te_bridge only the last registration of each id, removed ones left out; got " .. names())
-- older te_bridge without the exports: TE.admin answers instead of raising
state = "started"
local savedIndex = getmetatable(fakeBridge).__index
getmetatable(fakeBridge).__index = function(_, name)
    return function() error("No such export " .. name .. " in resource te_bridge", 0) end
end
local refused, why = TE.admin.register({ id = "menu", label = "Menu", ace = "command.menu", open = { event = "x:open" } })
check(refused == false and why:find("older than 1.2.0"), "an older te_bridge: register answers false and the reason")
IsPlayerAceAllowed = function(_, ace) return ace == "command.menu" end
IsPrincipalAceAllowed = function() return false end
check(TE.admin.allowed(3, "menu", "command.menu") == true, "an older te_bridge: the ACE still counts")
check(TE.admin.allowed(3, "menu", "command.none") == false, "an older te_bridge: nothing else counts")
getmetatable(fakeBridge).__index = savedIndex

if failures > 0 then
    realPrint(failures .. " check(s) failed")
    os.exit(1)
end
realPrint("bridge calls: all checks passed")
