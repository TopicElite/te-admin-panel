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
    { name = "te_fine", state = "started", version = "2.0.0", min = "1.0.0" },
    { name = "te_new", state = "started", version = "3.0.0", min = "1.2.0" },
}
local handlers = {}
function GetNumResources() return #resources end
function GetResourceByFindIndex(i) return resources[i + 1] and resources[i + 1].name end
function GetResourceState(name)
    for _, r in ipairs(resources) do if r.name == name then return r.state end end
    return "missing"
end
function GetResourceMetadata(name, key)
    for _, r in ipairs(resources) do
        if r.name == name then
            if key == "version" then return r.version end
            if key == "te_bridge_min" then return r.min end
        end
    end
end
function GetResourcePath(name)
    if name == "oxmysql" then return "/opt/other/oxmysql" end
    if name == "te_fine" then return "C:\\FXServer\\server-data\\resources\\[te]\\te_fine" end
    return "/srv/fivem/server-data/resources/[standalone]/" .. name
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

-- TE.compareVersions from the helpers te_bridge loads first, its own version from shared/version.lua
function GetCurrentResourceName() return "te_bridge" end
function IsDuplicityVersion() return true end
function RegisterNetEvent() end
exports = setmetatable({ te_bridge = {} }, { __call = function() end })
dofile("te_bridge/imports/lib.lua")
BridgeVersion = "1.1.0"
local printed = {}
local realPrint = print
print = function(text) printed[#printed + 1] = text end   -- luacheck: ignore 121
dofile("te_bridge/server/status/running.lua")
print = realPrint   -- luacheck: ignore 121

local function names(list)
    local out = {}
    for _, r in ipairs(list) do out[#out + 1] = r.name end
    return table.concat(out, ",")
end

local list = RunningResources.list()
check(names(list) == "no_version,oxmysql,qb-core,te_fine,te_new", "started resources only, sorted by name (got " .. names(list) .. ")")
check(list[3].version == "1.3.0", "version from the manifest")
check(list[1].version == nil, "no version when the manifest has none")

-- te_bridge_min: compatible true/false, nil without the entry; one error line for the resource that needs more
check(list[4].bridgeMin == "1.0.0" and list[4].compatible == true, "te_bridge_min met")
check(list[5].bridgeMin == "1.2.0" and list[5].compatible == false, "te_bridge_min not met")
check(list[3].bridgeMin == nil and list[3].compatible == nil, "no entry: nothing to say")
check(#printed == 1 and printed[1]:find("te_new 3.0.0 needs te_bridge >= 1.2.0, this is 1.1.0", 1, true),
    "one error line at the start (got " .. tostring(printed[1]) .. ")")
-- folder: below the resources folder, with / also on Windows; nil outside of one
check(list[3].folder == "[standalone]/qb-core", "folder below resources (got " .. tostring(list[3].folder) .. ")")
check(list[4].folder == "[te]/te_fine", "Windows path with / (got " .. tostring(list[4].folder) .. ")")
check(list[2].folder == nil, "no folder outside of a resources folder")
check(RunningResources.folderOf("/a/resources/b/resources/[x]/res") == "[x]/res", "the last resources folder counts")
check(RunningResources.folderOf("/a/resources/../etc") == nil, "no way out")
check(RunningResources.folderOf(nil) == nil, "no path, no folder")
local bad = RunningResources.incompatible()
check(#bad == 1 and bad[1].name == "te_new", "incompatible() lists it")
check(RunningResources.compatible("1.1.0", "1.1.0-SNAPSHOT") == true, "te_bridge 1.1.0-SNAPSHOT meets te_bridge_min 1.1.0")
check(RunningResources.compatible("1.1.0", "1.1.0-rc.1") == true, "so does a release candidate of 1.1.0")
check(RunningResources.compatible("1.1.0", "1.2.0-SNAPSHOT") == true, "a newer working tree meets it")
check(RunningResources.compatible("1.1.0", "1.0.5-SNAPSHOT") == false, "an older working tree does not")
check(RunningResources.compatible("1.1.0", "0.1.0") == false, "0.x is a real, older version")
check(RunningResources.compatible("1.1.0", "?") == nil, "an unreadable te_bridge version is no verdict")
check(RunningResources.compatible("soon", "1.1.0") == nil, "an unreadable entry is no verdict")
check(RunningResources.compatible(nil, "1.1.0") == nil, "no entry: nothing to say")
for _, r in ipairs(resources) do if r.name == "te_new" or r.name == "te_fine" then r.state = "stopped" end end
handlers.onResourceStop("te_new")
handlers.onResourceStop("te_fine")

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
