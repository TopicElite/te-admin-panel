-- Multijob scripts (server): a character holds several jobs, the framework's job is the active one of them.
-- Such scripts keep the employments in memory, so changes from the panel go through the script and never
-- into its tables. A provider gets the character key (identifier) and the job name:
--   getJobs(identifier)               the employments, as the script lists them
--   addJob(identifier, job, grade)    true, false when refused (job already held, limit reached)
--   removeJob(identifier, job)        true, false when the character does not hold the job
--   setGrade(identifier, job, grade)  true, false when the character does not hold the job
--   maxJobs() (optional)              how many jobs a character may hold
-- The exports return the provider's answer, or nil and a reason when no multijob script runs or the call
-- failed. There is no fallback: without such a script a character holds only the framework's job.

Integrations.area("multijob", {
    side = "server",
    required = { "getJobs", "addJob", "removeJob", "setGrade" },
    optional = { "maxJobs" },
})

-- Qbox: qbx_core holds every job of a character itself (player_groups, PlayerData.jobs as name = grade) and
-- changes them online and offline through its exports. AddPlayerToJob also overwrites the grade of a job held,
-- so addJob refuses a job already held (the contract) and setGrade refuses one not held.
local function qbxJobs(identifier)
    local player = exports.qbx_core:GetPlayerByCitizenId(identifier) or exports.qbx_core:GetOfflinePlayer(identifier)
    return player and player.PlayerData and player.PlayerData.jobs or nil
end

local function qbxHolds(identifier, job)
    local jobs = qbxJobs(identifier)
    return jobs ~= nil and jobs[job] ~= nil
end

Integrations.provide("multijob", {
    id = "qbx_core",
    resources = { "qbx_core" },
    getJobs = function(identifier)
        local list = {}
        for job, grade in pairs(qbxJobs(identifier) or {}) do
            list[#list + 1] = { job = job, grade = tonumber(grade) or 0 }
        end
        table.sort(list, function(a, b) return a.job < b.job end)
        return list
    end,
    addJob = function(identifier, job, grade)
        if qbxHolds(identifier, job) then return false end
        return exports.qbx_core:AddPlayerToJob(identifier, job, grade) == true
    end,
    removeJob = function(identifier, job)
        if not qbxHolds(identifier, job) then return false end
        return exports.qbx_core:RemovePlayerFromJob(identifier, job) == true
    end,
    setGrade = function(identifier, job, grade)
        if not qbxHolds(identifier, job) then return false end
        return exports.qbx_core:AddPlayerToJob(identifier, job, grade) == true
    end,
    maxJobs = function() return GetConvarInt("qbx:max_jobs_per_player", 1) end,
})

if Integrations.IS_SERVER then
    --- Also used by the routes /v1/multijob/* (server/routes/bridge.lua), which the panel calls.
    Multijob = {}

    --- → the script's answer, or false and why nobody answered
    local function multijob(fn, ...)
        if not Integrations.get("multijob") then return false, "no multijob script runs" end
        local ok, answer = Integrations.call("multijob", fn, ...)
        if not ok then return false, ("the multijob script failed (%s)"):format(fn) end
        return answer or false
    end

    function Multijob.available() return Integrations.get("multijob") ~= nil end
    function Multijob.jobs(identifier) return multijob("getJobs", identifier) end
    function Multijob.add(identifier, job, grade) return multijob("addJob", identifier, job, tonumber(grade) or 0) end
    function Multijob.remove(identifier, job) return multijob("removeJob", identifier, job) end
    function Multijob.setGrade(identifier, job, grade) return multijob("setGrade", identifier, job, tonumber(grade) or 0) end

    --- nil when no script runs or it does not say
    function Multijob.limit()
        local provider = Integrations.get("multijob")
        if not provider or type(provider.maxJobs) ~= "function" then return nil end
        local ok, limit = Integrations.call("multijob", "maxJobs")
        return ok and tonumber(limit) or nil
    end

    -- nil without a reason: callers tell "no multijob script" by `~= nil` since the first release
    exports("getMultijobs", function(identifier) return (Multijob.jobs(identifier)) or nil end)
    exports("addMultijob", Multijob.add)
    exports("removeMultijob", Multijob.remove)
    exports("setMultijobGrade", Multijob.setGrade)
    exports("getMultijobLimit", Multijob.limit)
end
