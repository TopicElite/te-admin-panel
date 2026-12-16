-- Job groups of the te_staff Staff Center (te_staff/server/features/staffcenter.lua) outside of FiveM: with te_jobs
-- its grouping, without it the jobs of the framework. Start from the repository root:
-- lua5.3 src/test/lua/staffcenter_jobs_test.lua

local failures = 0
local function check(ok, what)
    if not ok then
        failures = failures + 1
        print("FAILED: " .. what)
    end
end

local resourceState = "missing"
local jobsScript = {}
local errors = {}
function GetResourceState(name) return name == "te_jobs" and resourceState or "missing" end
function errorPrint(fmt, ...) errors[#errors + 1] = fmt:format(...) end
exports = setmetatable({}, { __index = function(_, name)
    if name == "te_jobs" then
        return {
            GetJobList = function() return jobsScript.list end,
            GetDefaultJob = function() return jobsScript.defaultJob end,
            GetJobTypes = function() return jobsScript.types end,
        }
    end
end })

local playerJobs = { [1] = "police", [2] = "police", [3] = "unemployed" }
Bridge = {
    getCharacterSources = function() return { 1, 2, 3 } end,
    getJob = function(_, src) return { name = playerJobs[src] } end,
    getJobs = function()
        return {
            { name = "unemployed", label = "Civilian" },
            { name = "police", label = "Law Enforcement" },
            { name = "mechanic", label = "Mechanic" },
        }
    end,
}

dofile("te_staff/shared/locale.lua")
dofile("te_staff/locales/de.lua")
dofile("te_staff/locales/en.lua")
dofile("te_staff/server/features/staffcenter.lua")
-- the German group names below: te_staff runs in English unless set
Locale.set("de")

-- QBCore/Qbox/ESX without te_jobs: one group with the framework's jobs, unemployed in its own group at the end
local groups, err = BuildStaffCenterJobGroups()
check(err == nil, "without te_jobs: no error")
check(groups and #groups == 2, "without te_jobs: jobs and the default job")
check(groups[1].type == "jobs" and groups[1].label == "Jobs", "without te_jobs: group Jobs")
check(groups[1].total == 2, "without te_jobs: two players online in a job")
check(#groups[1].jobs == 2, "without te_jobs: unemployed is not among the jobs")
check(groups[2].type == "default" and groups[2].label == "Standard-Job" and #groups[2].jobs == 1
    and groups[2].jobs[1].name == "unemployed" and groups[2].jobs[1].label == "Civilian"
    and groups[2].jobs[1].count == 1, "without te_jobs: unemployed last, with label and count")
check(groups[1].jobs[1].name == "police" and groups[1].jobs[1].count == 2, "occupied job first")
check(groups[1].jobs[2].name == "mechanic" and groups[1].jobs[2].count == 0, "empty job listed")

-- te_jobs running: its types decide the groups (legal = company), its default job comes last
resourceState = "started"
jobsScript.defaultJob = "civ"
jobsScript.list = {
    { name = "civ", label = "Civilian", type = "legal" },
    { name = "police", label = "LSPD", type = "state" },
    { name = "mechanic", label = "Bennys", type = "legal" },
    { name = "gang", label = "Gang", type = "crime" },
}
groups, err = BuildStaffCenterJobGroups()
check(err == nil, "with te_jobs: no error")
check(groups and #groups == 4, "with te_jobs: state, company, crime and the default job")
check(groups[1].type == "state" and groups[1].total == 2, "with te_jobs: state counts police")
check(groups[2].type == "company" and groups[2].jobs[1].name == "mechanic", "with te_jobs: legal is company")
check(groups[3].type == "crime" and groups[3].total == 0, "with te_jobs: crime last")
check(#groups[2].jobs == 1, "with te_jobs: the default job is not among the companies")
check(groups[4].type == "default" and groups[4].jobs[1].name == "civ" and groups[4].jobs[1].label == "Civilian",
    "with te_jobs: the default job in its own group")
check(groups[1].label == "Staat", "older te_jobs without GetJobTypes: built-in group names")

-- Group names in the language of te_jobs
jobsScript.types = {
    { name = "legal", label = "Legal", groupLabel = "Companies" },
    { name = "state", label = "State", groupLabel = "Government" },
    { name = "crime", label = "Illegal", groupLabel = "Crime" },
}
groups = BuildStaffCenterJobGroups()
check(groups[1].label == "Government" and groups[2].label == "Companies", "group names from te_jobs")

-- a default job that te_jobs does not list (the framework's own): label from the framework
jobsScript.defaultJob = "unemployed"
groups = BuildStaffCenterJobGroups()
check(groups[#groups].type == "default" and groups[#groups].jobs[1].name == "unemployed"
    and groups[#groups].jobs[1].label == "Civilian" and groups[#groups].total == 1,
    "default job outside te_jobs: label from the framework")
check(#groups[2].jobs == 2, "the former default job civ is a company again")

-- te_jobs running but broken: the error for the panel
jobsScript.list = nil
groups, err = BuildStaffCenterJobGroups()
check(groups == nil and err ~= nil, "te_jobs broken: error message")
check(#errors == 1, "te_jobs broken: logged once")

if failures > 0 then
    print(("%d check(s) failed"):format(failures))
    os.exit(1)
end
print("staffcenter_jobs_test: all checks passed")
