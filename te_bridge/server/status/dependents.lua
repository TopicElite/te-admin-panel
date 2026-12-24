-- Starts the resources that went down with te_bridge again (`restart te_bridge`, `stop` + `start`).
--
-- FXServer stops every resource that names te_bridge in `dependencies` when te_bridge stops, but it never
-- starts them again: `restart` is `stop` + `start` of this one resource, and the dependency loader only
-- remembers dependants to stop them (citizenfx/fivem, citizen-resources-core ResourceDependencyLoader.cpp,
-- OnStop "stop all resources depending on `resource`"). Without this file te_staff, te_jobs, te_world and the
-- other te_ resources stay stopped until an `ensure`.
--
-- te_bridge keeps the list of its running dependants (direct or through another dependant) from the resource
-- events. When te_bridge itself stops, the list goes into GlobalState, not replicated: it lives as long as the
-- server process, so it survives the restart of te_bridge but never a server start, and a resource taken out
-- of server.cfg is not started by a leftover list. On the next start of te_bridge every listed resource that is
-- still stopped is started again, in the order it ran before. Setting restartDependents = false turns it off.
--
-- The clients: a resource that loads `@te_bridge/imports/lib.lua` or calls exports of te_bridge on the client fails
-- there when it starts before te_bridge runs on that client ("Failed to load script @te_bridge/imports/lib.lua",
-- "No such export … in resource te_bridge"). The clients get the starts at once, so restore first waits until
-- every connected player reports that te_bridge runs there (client/started.lua, te_bridge:server:clientStarted),
-- at least MIN_WAIT_MS and at most restartDependentsWait seconds; without players it starts at once.

DependentResources = {}

local SELF = GetCurrentResourceName()
local STATE_KEY = "te_bridge:stoppedDependents"
-- FXServer reads both spellings of the manifest key (`dependencies { }` becomes "dependency").
local DEPENDENCY_KEYS = { "dependency", "dependencie" }

local MIN_WAIT_MS = 2000
local CHECK_MS = 250

local running = {}   -- [name] = start number, for the order of the next start
local counter = 0
-- [source] = true once te_bridge runs on that client (or the player left): nothing to wait for
local clientsReady = {}

local function enabled()
    return Config.restartDependents ~= false
end

local function dependenciesOf(name)
    local list = {}
    for _, key in ipairs(DEPENDENCY_KEYS) do
        local count = GetNumResourceMetadata(name, key) or 0
        for i = 0, count - 1 do
            local dependency = GetResourceMetadata(name, key, i)
            if type(dependency) == "string" and dependency ~= "" then list[#list + 1] = dependency end
        end
    end
    return list
end

--- Whether `name` names `target` in its dependencies, directly or through another resource (te_x needs te_staff,
--- te_staff needs te_bridge: FXServer stops both).
local function dependsOn(name, target, seen)
    seen = seen or { [name] = true }
    for _, dependency in ipairs(dependenciesOf(name)) do
        if dependency == target then return true end
        if not seen[dependency] then
            seen[dependency] = true
            if dependsOn(dependency, target, seen) then return true end
        end
    end
    return false
end

local function dependsOnBridge(name) return dependsOn(name, SELF) end
DependentResources.dependsOnBridge = dependsOnBridge

local function remember(name)
    if name == SELF or running[name] or not dependsOnBridge(name) then return end
    counter = counter + 1
    running[name] = counter
end

--- The running dependants in the order they started.
function DependentResources.list()
    local list = {}
    for name in pairs(running) do list[#list + 1] = name end
    table.sort(list, function(a, b) return running[a] < running[b] end)
    return list
end

--- Reads every started dependant (at start; the events keep the list afterwards).
function DependentResources.scan()
    running, counter = {}, 0
    for i = 0, GetNumResources() - 1 do
        local name = GetResourceByFindIndex(i)
        if name and GetResourceState(name) == "started" then remember(name) end
    end
end

--- Waits until te_bridge runs on every client that was connected at the start (see the head of this file).
local function waitForClients()
    local maxMs = (tonumber(Config.restartDependentsWait) or 15) * 1000
    local players = GetPlayers() or {}
    if maxMs <= 0 or #players == 0 then return end
    if maxMs < MIN_WAIT_MS then maxMs = MIN_WAIT_MS end
    consolePrint("waiting until te_bridge runs on the clients of %d player(s) (at most %d s) before starting the "
        .. "resources that went down with it", #players, math.floor(maxMs / 1000))
    local begin = GetGameTimer()
    local missing, waited
    repeat
        -- Only during a restart of te_bridge, at most restartDependentsWait seconds.
        Wait(CHECK_MS)
        waited = GetGameTimer() - begin
        missing = {}
        for _, id in ipairs(players) do
            if not clientsReady[tonumber(id)] then missing[#missing + 1] = tostring(id) end
        end
    until (#missing == 0 and waited >= MIN_WAIT_MS) or waited >= maxMs
    if #missing == 0 then
        consolePrint("te_bridge runs on every client (%d player(s)) after %.1f s", #players, waited / 1000)
    else
        consolePrint("WARNING: te_bridge did not report from %d of %d client(s) within %d s (player ids %s), starting anyway",
            #missing, #players, math.floor(maxMs / 1000), table.concat(missing, ", "))
    end
end

--- Starts the dependants that were stopped together with te_bridge; called once after the own start.
function DependentResources.restore()
    local list = GlobalState[STATE_KEY]
    if type(list) ~= "table" then return end
    GlobalState:set(STATE_KEY, nil, false)
    if not enabled() then return end
    local stopped = {}
    for _, name in ipairs(list) do
        if type(name) == "string" and GetResourceState(name) == "stopped" then stopped[#stopped + 1] = name end
    end
    if #stopped == 0 then return end
    waitForClients()
    local started, failed = {}, {}
    for _, name in ipairs(stopped) do
        -- an operator may have started one meanwhile
        if GetResourceState(name) == "stopped" then
            if StartResource(name) then started[#started + 1] = name else failed[#failed + 1] = name end
        end
    end
    if #started > 0 then
        consolePrint("started again after the restart of te_bridge: %s", table.concat(started, ", "))
    end
    if #failed > 0 then
        errorPrint("could not start again after the restart of te_bridge: %s (see the console above, then `ensure` them)",
            table.concat(failed, ", "))
    end
end

-- The same for a restart of another resource, while te_bridge keeps running: `restart te_garage` takes te_mechanic down.
-- [stopped resource] = names of the te_bridge dependants that went down with it
local stoppedWith = {}
-- the clients start the resource first, then those that need it
local AFTER_START_MS = 2000

local function rememberStoppedWith(name)
    if not enabled() then return end
    local list = {}
    for _, other in ipairs(DependentResources.list()) do
        if other ~= name and dependsOn(other, name) then list[#list + 1] = other end
    end
    stoppedWith[name] = #list > 0 and list or nil
end

local function restoreStoppedWith(name)
    local list = stoppedWith[name]
    if not list then return end
    stoppedWith[name] = nil
    Citizen.CreateThread(function()
        Wait(AFTER_START_MS)
        if GetResourceState(name) ~= "started" then return end
        local started, failed = {}, {}
        for _, other in ipairs(list) do
            if GetResourceState(other) == "stopped" then
                if StartResource(other) then started[#started + 1] = other else failed[#failed + 1] = other end
            end
        end
        if #started > 0 then consolePrint("started again after the restart of %s: %s", name, table.concat(started, ", ")) end
        if #failed > 0 then
            errorPrint("could not start again after the restart of %s: %s (see the console above, then `ensure` them)",
                name, table.concat(failed, ", "))
        end
    end)
end

-- Sent by every client once te_bridge runs there (client/started.lua), also on a normal connect.
RegisterNetEvent("te_bridge:server:clientStarted", function()
    clientsReady[tonumber(source)] = true
end)

AddEventHandler("playerDropped", function()
    clientsReady[tonumber(source)] = true
end)

AddEventHandler("onResourceStart", function(name)
    if name == SELF then return end
    remember(name)
    restoreStoppedWith(name)
end)

AddEventHandler("onResourceStop", function(name)
    if name == SELF then
        -- The dependants FXServer stopped with te_bridge are still in the list: their removal below waits a
        -- tick, and te_bridge runs no further tick. Whether they already stopped or stop right after does not matter.
        GlobalState:set(STATE_KEY, enabled() and DependentResources.list() or nil, false)
        return
    end
    rememberStoppedWith(name)
    if not running[name] then return end
    -- An operator's `stop` leaves the list on the next tick; a stop by the restart of te_bridge never gets there.
    Citizen.SetTimeout(0, function()
        if GetResourceState(name) ~= "started" then running[name] = nil end
    end)
end)

DependentResources.scan()
-- After the own start: every script of te_bridge is loaded and its exports exist, as on a server start.
Citizen.CreateThread(DependentResources.restore)
