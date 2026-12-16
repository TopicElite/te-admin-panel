-- The QBCore adapter (te_bridge server/framework/qb.lua) and the cache of the core object
-- (shared/framework_object.lua) outside of FiveM: GetCoreObject() hands over a copy, expensive to make, so it
-- is fetched once; jobs and items added later must still reach getJobs/jobExists/item lists.
-- Start from the repository root: lua5.3 src/test/lua/qb_core_object_test.lua

local failures = 0
local function check(ok, what)
    if not ok then
        failures = failures + 1
        print("FAILED: " .. what)
    end
end

local function deepcopy(value)
    if type(value) ~= "table" then return value end
    local out = {}
    for k, v in pairs(value) do out[k] = deepcopy(v) end
    return out
end

-- qb-core itself: the real object lives here, every export call returns a copy (like msgpack does)
local core = { Shared = { Jobs = {}, Items = {} }, Functions = {} }
local fetches = 0
local handlers = {}

function core.Functions.AddJob(jobName, job)
    if core.Shared.Jobs[jobName] then return false, "job_exists" end
    core.Shared.Jobs[jobName] = deepcopy(job)
    for _, fn in ipairs(handlers["QBCore:Server:UpdateObject"] or {}) do fn() end
    return true
end

function core.Functions.UpdateJob(jobName, job)
    if not core.Shared.Jobs[jobName] then return false, "job_not_exists" end
    core.Shared.Jobs[jobName] = deepcopy(job)
    return true
end

function core.Functions.GetQBPlayers() return {} end

function core.Functions.AddItem(name, item)
    core.Shared.Items[name] = deepcopy(item)
    for _, fn in ipairs(handlers["QBCore:Server:UpdateObject"] or {}) do fn() end
    return true
end

core.Shared.Jobs.unemployed = { label = "Civilian", grades = { ["0"] = { name = "Freelancer", payment = 10 } } }

exports = {
    ["qb-core"] = setmetatable({}, { __index = function(_, fn)
        if fn ~= "GetCoreObject" then return nil end
        return function()
            fetches = fetches + 1
            local copy = deepcopy(core)
            copy.Functions = core.Functions -- function references keep calling into qb-core
            return copy
        end
    end }),
}

function AddEventHandler(event, fn)
    handlers[event] = handlers[event] or {}
    table.insert(handlers[event], fn)
end

local clock = 0
function GetGameTimer() return clock end
function IsDuplicityVersion() return true end
function RegisterNetEvent(event, fn) AddEventHandler(event, fn) end

local adapters = {}
Framework = {
    register    = function(adapter) adapters[adapter.name] = adapter end,
    isActive    = function() return true end,
}

dofile("te_bridge/shared/framework_object.lua")
dofile("te_bridge/server/framework/jobremap.lua")
dofile("te_bridge/server/framework/qb.lua")
local qb = adapters.qbcore
check(qb ~= nil, "qbcore adapter registered")

local function jobNames()
    local names = {}
    for _, job in ipairs(qb.getJobs()) do names[job.name] = job end
    return names
end

check(jobNames().unemployed ~= nil, "start job is listed")
check(qb.jobExists("unemployed", 0), "start job exists")
local afterFirst = fetches
qb.getJobs()
qb.jobExists("unemployed", 0)
qb.getLoadedSources()
check(fetches == afterFirst, "reads within the maximum age use the cached copy, no fetch per call")

-- a job added by te_jobs (saveJob → Functions.AddJob of the cached copy, qb-core fires UpdateObject)
local ok = qb.saveJob({ name = "taxi", label = "Taxi", grades = {
    { grade = 0, name = "driver", label = "Driver", salary = 50 },
    { grade = 1, name = "boss", label = "Boss", salary = 100, boss = true },
} })
check(ok, "taxi saved")
check(jobNames().taxi ~= nil, "job added after the first read is listed by getJobs")
check(qb.jobExists("taxi", 1), "jobExists sees the new job and its grade")
check(not qb.jobExists("taxi", 5), "jobExists refuses a grade the new job does not have")
check(qb.saveJob({ name = "taxi", label = "Taxi Co", grades = { { grade = 0, name = "driver", label = "Driver" } } }),
    "saving the job again updates it instead of a refused AddJob")
check(jobNames().taxi.label == "Taxi Co", "the update is visible")

-- a job added by another resource straight in qb-core, without UpdateObject (older qb-core)
core.Shared.Jobs.mechanic = { label = "Mechanic", grades = { ["0"] = { name = "Trainee" } } }
check(jobNames().mechanic == nil, "without UpdateObject the copy stays until it is too old")
clock = clock + 10001
check(jobNames().mechanic ~= nil, "after the maximum age the job is listed as well")
check(qb.jobExists("mechanic", 0), "jobExists without UpdateObject")

-- items added at run time show up in the item list
core.Functions.AddItem("te_test_item", { label = "Test item", weight = 1 })
check(qb.inventory.getItems().te_test_item ~= nil, "item added later is in the item list")

-- UpdateObject drops the cached object: the next Functions call fetches a fresh copy
local before = fetches
for _, fn in ipairs(handlers["QBCore:Server:UpdateObject"] or {}) do fn() end
qb.getLoadedSources()
check(fetches == before + 1, "after UpdateObject the core object is fetched again")
qb.getLoadedSources()
check(fetches == before + 1, "Functions.* use the cached object until the next UpdateObject")
clock = clock + 60000
qb.getLoadedSources()
check(fetches == before + 1, "Functions.* have no maximum age")
for _, fn in ipairs(handlers.onResourceStop or {}) do fn("qb-core") end
qb.getLoadedSources()
check(fetches == before + 2, "a stop of qb-core drops the cached object")

if failures > 0 then
    print(("%d check(s) failed"):format(failures))
    os.exit(1)
end
print("all checks passed")
