-- Running resources of te_bridge (te_bridge/server/status/running.lua) outside of FiveM: the list the health answer sends
-- for the schema profiles of the panel. Start from the repository root: lua5.3 src/test/lua/running_resources_test.lua

local failures = 0
local function check(ok, what)
    if not ok then
        failures = failures + 1
        print("FAILED: " .. what)
    end
end

local resources = {
    { name = "qb-core", state = "started", version = "1.3.0" },
    { name = "oxmysql", state = "started", version = "2.14.1" },
    { name = "old_script", state = "stopped", version = "1.0.0" },
    { name = "no_version", state = "started" },
}
local handlers = {}
function GetNumResources() return #resources end
function GetResourceByFindIndex(i) return resources[i + 1] and resources[i + 1].name end
function GetResourceState(name)
    for _, r in ipairs(resources) do if r.name == name then return r.state end end
    return "missing"
end
function GetResourceMetadata(name, key)
    if key ~= "version" then return nil end
    for _, r in ipairs(resources) do if r.name == name then return r.version end end
end
function AddEventHandler(name, fn) handlers[name] = fn end
local timers, pushes = {}, {}
Citizen = { SetTimeout = function(_, fn) timers[#timers + 1] = fn end }
EventQueue = { push = function(path, _, payload) pushes[#pushes + 1] = { path = path, payload = payload } end }
local function runTimers()
    local due = timers
    timers = {}
    for _, fn in ipairs(due) do fn() end
end

dofile("te_bridge/server/status/running.lua")

local function names(list)
    local out = {}
    for _, r in ipairs(list) do out[#out + 1] = r.name end
    return table.concat(out, ",")
end

local list = RunningResources.list()
check(names(list) == "no_version,oxmysql,qb-core", "started resources only, sorted by name (got " .. names(list) .. ")")
check(list[3].version == "1.3.0", "version from the manifest")
check(list[1].version == nil, "no version when the manifest has none")

resources[#resources + 1] = { name = "my_garage", state = "started", version = "2.0.0" }
handlers.onResourceStart("my_garage")
check(names(RunningResources.list()) == "my_garage,no_version,oxmysql,qb-core", "a started resource is added")

handlers.onResourceStop("oxmysql")
check(names(RunningResources.list()) == "my_garage,no_version,qb-core", "a stopped resource is removed")

-- the start and both changes are bundled into one message to the panel
check(#timers == 1, "one pending message for the start and two changes (got " .. #timers .. ")")
runTimers()
check(#pushes == 1 and pushes[1].path == "/api/fivem/server/resources", "one message to the panel")
check(names(pushes[1].payload.resources) == "my_garage,no_version,qb-core", "the message carries the current list")
handlers.onResourceStart("my_garage")
check(#timers == 1, "a later change schedules the next message")

if failures > 0 then
    print(("%d check(s) failed"):format(failures))
    os.exit(1)
end
print("running_resources_test: all checks passed")
