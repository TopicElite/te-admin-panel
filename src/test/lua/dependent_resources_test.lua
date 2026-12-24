-- Restart of the dependants of te_bridge (te_bridge/server/status/dependents.lua) outside of FiveM: FXServer stops every
-- resource that needs te_bridge with it and never starts them again; te_bridge does that after its own start.
-- Start from the repository root: lua5.3 src/test/lua/dependent_resources_test.lua

local failures = 0
local function check(ok, what)
    if not ok then
        failures = failures + 1
        print("FAILED: " .. what)
    end
end

-- The server: name, state, dependencies (manifest key "dependency")
local resources
local function reset()
    resources = {
        { name = "oxmysql", state = "started", deps = {} },
        { name = "ox_lib", state = "started", deps = {} },
        { name = "te_bridge", state = "started", deps = { "oxmysql" } },
        { name = "te_staff", state = "started", deps = { "te_bridge", "ox_lib" } },
        { name = "te_hud", state = "started", deps = { "te_bridge" } },
        { name = "te_addon", state = "started", deps = { "te_staff" } },   -- only through te_staff
        { name = "other", state = "started", deps = { "ox_lib" } },
        { name = "te_world", state = "stopped", deps = { "te_bridge", "ox_lib", "oxmysql" } },
        { name = "cycle_a", state = "started", deps = { "cycle_b" } },
        { name = "cycle_b", state = "started", deps = { "cycle_a" } },
    }
end
local function find(name)
    for _, r in ipairs(resources) do if r.name == name then return r end end
end

local handlers, timers, threads, started, printed
local globalState = {}
-- Connected players and when (ms after the start of te_bridge) their client reports te_bridge (nil = never)
local players, reports, clock, startClock

local function report(src, event)
    source = src   -- luacheck: ignore 111
    handlers[event]()
    source = nil   -- luacheck: ignore 111
end

local function load(config)
    reset()
    handlers, timers, threads, started, printed = {}, {}, {}, {}, {}
    players, reports, clock, startClock = {}, {}, 0, nil
    function GetCurrentResourceName() return "te_bridge" end
    function GetNumResources() return #resources end
    function GetResourceByFindIndex(i) return resources[i + 1] and resources[i + 1].name end
    function GetResourceState(name) local r = find(name); return r and r.state or "missing" end
    function GetNumResourceMetadata(name, key)
        local r = find(name)
        if not r or key ~= "dependency" then return 0 end
        return #r.deps
    end
    function GetResourceMetadata(name, key, i)
        local r = find(name)
        return r and key == "dependency" and r.deps[i + 1] or nil
    end
    function StartResource(name)
        local r = find(name)
        if not r or r.fail then return false end
        r.state = "started"
        started[#started + 1] = name
        startClock = startClock or clock
        handlers.onResourceStart(name)
        return true
    end
    function AddEventHandler(name, fn) handlers[name] = fn end
    function RegisterNetEvent(name, fn) handlers[name] = fn end
    function GetPlayers()
        local list = {}
        for _, id in ipairs(players) do list[#list + 1] = tostring(id) end
        return list
    end
    function GetGameTimer() return clock end
    function Wait(ms)
        clock = clock + ms
        for id, at in pairs(reports) do
            if at <= clock then
                reports[id] = nil
                if at < 0 then report(id, "playerDropped") else report(id, "te_bridge:server:clientStarted") end
            end
        end
    end
    function consolePrint(fmt, ...) printed[#printed + 1] = fmt:format(...) end
    function errorPrint(fmt, ...) printed[#printed + 1] = "ERROR " .. fmt:format(...) end
    Citizen = {
        SetTimeout = function(_, fn) timers[#timers + 1] = fn end,
        CreateThread = function(fn) threads[#threads + 1] = fn end,
    }
    GlobalState = setmetatable({}, {
        __index = function(_, key) return globalState[key] end,
    })
    function GlobalState.set(_, key, value, replicated)
        check(replicated == false, "the list is never sent to the clients")
        globalState[key] = value
    end
    Config = config or {}
    dofile("te_bridge/server/status/dependents.lua")
end
local function run(list)
    local due = {}
    for i, fn in ipairs(list) do due[i] = fn end
    for i = #list, 1, -1 do list[i] = nil end
    for _, fn in ipairs(due) do fn() end
end
local function joined(list) return table.concat(list, ",") end

--- `stop te_bridge`: FXServer stops the dependants (te_bridge still runs its handlers), then te_bridge.
local function stopBridge(dependants)
    for _, name in ipairs(dependants) do
        find(name).state = "stopped"
        handlers.onResourceStop(name)
    end
    find("te_bridge").state = "stopped"
    handlers.onResourceStop("te_bridge")
    -- te_bridge runs no further tick: its pending timers are gone
end

-- 1. The list: direct and indirect dependants that run, not the others, no endless loop on a cycle
load()
check(joined(DependentResources.list()) == "te_staff,te_hud,te_addon",
    "direct and indirect dependants in start order (got " .. joined(DependentResources.list()) .. ")")
check(DependentResources.dependsOnBridge("cycle_a") == false, "a dependency cycle without te_bridge ends")
check(DependentResources.dependsOnBridge("te_world") == true, "te_world names te_bridge")

-- 2. restart te_bridge: everything that went down with it starts again, nothing else
stopBridge({ "te_staff", "te_addon", "te_hud" })
check(type(globalState["te_bridge:stoppedDependents"]) == "table", "the list is kept in GlobalState")
load()   -- the start of te_bridge: a fresh Lua state, the server process keeps GlobalState
for _, r in ipairs(resources) do
    if r.name == "te_staff" or r.name == "te_hud" or r.name == "te_addon" then r.state = "stopped" end
end
check(#started == 0, "nothing starts before te_bridge has loaded every script")
run(threads)
check(joined(started) == "te_staff,te_hud,te_addon", "the stopped dependants start again in the old order (got "
    .. joined(started) .. ")")
check(find("te_world").state == "stopped", "a dependant that did not run before stays stopped")
check(globalState["te_bridge:stoppedDependents"] == nil, "the list is used once")
check(printed[1] and printed[1]:find("te_staff, te_hud, te_addon", 1, true), "the console names them")

-- 3. The operator stopped te_hud before: it stays stopped after a restart of te_bridge
load()
find("te_hud").state = "stopped"
handlers.onResourceStop("te_hud")
run(timers)
stopBridge({ "te_staff", "te_addon" })
check(joined(globalState["te_bridge:stoppedDependents"]) == "te_staff,te_addon", "a stop of the operator leaves the list")

-- 4. A resource the operator started in between (ensure te_staff starts te_bridge first) is not started twice
load()
for _, name in ipairs({ "te_staff", "te_addon" }) do find(name).state = "stopped" end
find("te_staff").state = "started"
run(threads)
check(joined(started) == "te_addon", "only the still stopped one is started (got " .. joined(started) .. ")")

-- 5. A start that fails is reported, the others still start
globalState["te_bridge:stoppedDependents"] = { "te_staff", "te_hud" }
load()
find("te_staff").state, find("te_hud").state = "stopped", "stopped"
find("te_staff").fail = true
run(threads)
check(joined(started) == "te_hud", "the others start")
check(printed[2] and printed[2]:find("ERROR", 1, true) and printed[2]:find("te_staff", 1, true), "the failed one is named")

-- 6. restartDependents = false: nothing is kept, nothing starts, an old list is dropped
load({ restartDependents = false })
stopBridge({ "te_staff", "te_addon", "te_hud" })
check(globalState["te_bridge:stoppedDependents"] == nil, "switched off: no list")
globalState["te_bridge:stoppedDependents"] = { "te_staff" }
load({ restartDependents = false })
find("te_staff").state = "stopped"
run(threads)
check(#started == 0 and globalState["te_bridge:stoppedDependents"] == nil, "switched off: nothing starts, the list is gone")

-- 7. A server start: GlobalState is empty, te_bridge starts nothing (a resource taken out of server.cfg stays out)
globalState = {}
load()
find("te_staff").state = "stopped"
run(threads)
check(#started == 0, "no list, nothing starts")

-- 8. Players in the game: the starts wait until every client runs te_bridge (at least 2 s)
local function restartWithPlayers(config, ids, at)
    globalState["te_bridge:stoppedDependents"] = { "te_staff", "te_hud" }
    load(config)
    find("te_staff").state, find("te_hud").state = "stopped", "stopped"
    players = ids
    for id, ms in pairs(at) do reports[id] = ms end
    run(threads)
end

restartWithPlayers(nil, { 1, 2 }, { [1] = 500, [2] = 3500 })
check(joined(started) == "te_staff,te_hud", "they start after the wait (got " .. joined(started) .. ")")
check(startClock >= 3500 and startClock < 4000, "they start right after the last client (at " .. tostring(startClock) .. " ms)")
check(printed[1]:find("2 player", 1, true) and printed[2]:find("every client", 1, true), "the console says what it waited for")

restartWithPlayers(nil, { 1 }, { [1] = 100 })
check(startClock >= 2000 and startClock < 2500, "at least 2 s even when every client is quick (at " .. tostring(startClock) .. " ms)")

-- 9. A client that never reports: started anyway after restartDependentsWait, named in the console
restartWithPlayers({ restartDependentsWait = 5 }, { 1, 7 }, { [1] = 300 })
check(joined(started) == "te_staff,te_hud", "started after the time-out")
check(startClock >= 5000 and startClock < 5500, "at most restartDependentsWait seconds (at " .. tostring(startClock) .. " ms)")
check(printed[2] and printed[2]:find("WARNING", 1, true) and printed[2]:find("player ids 7", 1, true),
    "the time-out names the missing player (got " .. tostring(printed[2]) .. ")")

-- 10. A player who leaves during the wait is not waited for
restartWithPlayers(nil, { 1, 2 }, { [1] = 400, [2] = -800 })
check(startClock >= 2000 and startClock < 2500, "a player who left counts as done (at " .. tostring(startClock) .. " ms)")

-- 11. A client that reported before restore looked (te_bridge starts there quickly) counts
globalState["te_bridge:stoppedDependents"] = { "te_staff" }
load()
find("te_staff").state = "stopped"
players = { 3 }
report(3, "te_bridge:server:clientStarted")
run(threads)
check(startClock == 2000, "the early report counts, only the 2 s remain (at " .. tostring(startClock) .. " ms)")

-- 12. No players: at once; restartDependentsWait = 0: no wait even with players
restartWithPlayers(nil, {}, {})
check(startClock == 0, "no players, no wait")
restartWithPlayers({ restartDependentsWait = 0 }, { 1 }, {})
check(startClock == 0, "restartDependentsWait = 0: no wait")

-- 13. Nothing left to start: no wait either
globalState["te_bridge:stoppedDependents"] = { "te_staff" }
load()
players = { 1 }
run(threads)
check(clock == 0 and #printed == 0, "nothing stopped, nothing to wait for")

-- 14. Another resource restarts while te_bridge runs (restart te_garage takes te_mechanic down)
load()
find("te_addon").state = "stopped"
handlers.onResourceStop("te_addon")
find("te_staff").state = "stopped"
handlers.onResourceStop("te_staff")
run(timers)
check(#started == 0, "nothing starts while it is stopped")
find("te_staff").state = "started"
handlers.onResourceStart("te_staff")
run(threads)
check(joined(started) == "te_addon" and clock >= 2000, "what went down with it starts again (got " .. joined(started) .. ")")
check(printed[1] and printed[1]:find("restart of te_staff: te_addon", 1, true), "the console names both")

-- 15. Stopped by the operator before, or switched off: stays stopped
load()
find("te_addon").state = "stopped"
handlers.onResourceStop("te_addon")
run(timers)
handlers.onResourceStop("te_staff")
handlers.onResourceStart("te_staff")
run(threads)
check(#started == 0, "a dependant stopped earlier stays stopped")
load({ restartDependents = false })
find("te_addon").state = "stopped"
handlers.onResourceStop("te_staff")
handlers.onResourceStart("te_staff")
run(threads)
check(#started == 0, "switched off: nothing starts")

if failures > 0 then
    print(failures .. " check(s) failed")
    os.exit(1)
end
print("dependent_resources_test: all checks passed")
