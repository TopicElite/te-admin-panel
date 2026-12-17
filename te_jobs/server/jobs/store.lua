-- Jobs in memory, in te_jobs/te_jobs_grades and in the framework.
--
-- A job lives in two places: te_jobs/te_jobs_grades (source for managed jobs, mirror for the rest)
-- and the framework (ESX tables jobs/job_grades, QBCore/Qbox shared job list), written through
-- te_bridge (saveJob/deleteJob). QBCore and Qbox forget jobs added at run time when they restart,
-- so te_jobs writes every managed job into the framework again at its own start.

---@type table<string, table>
TeJobs.Jobs = {}

local Jobs = TeJobs.Jobs
local ready = false

local FRAMEWORK_WAIT_TRIES = 60
local FRAMEWORK_ACTOR = 'te_jobs:framework'

--- The JSON column `data` of te_jobs: type, boss grades and the entry of the app "Dienste" (nil = config default).
function TeJobs.settingsOf(job)
    return { type = job.type, bossGrades = job.bossGrades, services = job.services }
end

--- Writes job and grades in one transaction. → true when stored
function TeJobs.persist(job, actor)
    local queries = {
        { query = [[INSERT INTO te_jobs (name, label, whitelisted, managed, data, updated_by) VALUES (?, ?, ?, ?, ?, ?)
            ON DUPLICATE KEY UPDATE label = VALUES(label), whitelisted = VALUES(whitelisted), managed = VALUES(managed),
            data = VALUES(data), updated_by = VALUES(updated_by)]],
          values = { job.name, job.label, job.whitelisted and 1 or 0, job.managed and 1 or 0, json.encode(TeJobs.settingsOf(job)), TeJobs.actorId(actor) } },
        { query = 'DELETE FROM te_jobs_grades WHERE job_name = ?', values = { job.name } },
    }
    for _, g in ipairs(job.grades) do
        queries[#queries + 1] = {
            query = 'INSERT INTO te_jobs_grades (job_name, grade, name, label, salary) VALUES (?, ?, ?, ?, ?)',
            values = { job.name, g.grade, g.name, g.label, g.salary },
        }
    end
    return MySQL.transaction.await(queries) == true
end

--- Removes job and grades from the database and the cache.
function TeJobs.forget(name)
    MySQL.transaction.await({
        { query = 'DELETE FROM te_jobs_grades WHERE job_name = ?', values = { name } },
        { query = 'DELETE FROM te_jobs WHERE name = ?', values = { name } },
    })
    Jobs[name] = nil
end

--- Writes the job into the framework; `moved` = { [old grade] = new grade }. → true | nil, reason
function TeJobs.project(job, moved)
    local def = {
        name = job.name,
        label = job.label,
        whitelisted = job.whitelisted,
        type = job.type,
        grades = TeJobsGrades.toFramework(job.grades, job.bossGrades),
    }
    local result = TeJobs.bridge('saveJob', def, moved)
    if result == true then return true end
    return nil, type(result) == 'table' and result.error or 'framework_error'
end

local function loadGrades()
    local grades = {}
    for _, r in ipairs(MySQL.query.await('SELECT * FROM te_jobs_grades ORDER BY job_name, grade') or {}) do
        grades[r.job_name] = grades[r.job_name] or {}
        local list = grades[r.job_name]
        list[#list + 1] = { grade = tonumber(r.grade) or 0, name = r.name, label = r.label, salary = tonumber(r.salary) or 0 }
    end
    return grades
end

local function loadAll()
    local grades = loadGrades()
    for _, r in ipairs(MySQL.query.await('SELECT * FROM te_jobs') or {}) do
        local data = TeJobs.decodeTable(r.data)
        Jobs[r.name] = {
            name = r.name,
            label = r.label,
            whitelisted = r.whitelisted == 1 or r.whitelisted == true,
            managed = r.managed == 1 or r.managed == true,
            type = TeJobsRules.isKnownType(data.type) and data.type or 'legal',
            bossGrades = type(data.bossGrades) == 'table' and data.bossGrades or {},
            services = TeJobsDirectory.clean(data.services),
            grades = grades[r.name] or {},
        }
    end
end

--- Stores a job only the framework knows (or updates its mirror). Type and boss grades set in the
--- panel stay when the framework has none.
local function mirror(f, existing)
    local grades, bossGrades = TeJobsGrades.fromFramework(f.grades)
    local job = {
        name = f.name,
        label = TeJobs.trim(f.label ~= '' and f.label or f.name, 50),
        whitelisted = f.whitelisted == true,
        managed = false,
        type = (existing and existing.type) or (f.type == 'leo' and 'state') or 'legal',
        bossGrades = #bossGrades > 0 and bossGrades or (existing and existing.bossGrades) or {},
        -- the framework knows nothing of the app "Dienste": the panel's entry stays
        services = existing and existing.services or nil,
        grades = grades,
    }
    if existing and json.encode(existing) == json.encode(job) then return end
    if TeJobs.persist(job, FRAMEWORK_ACTOR) then Jobs[job.name] = job end
end

--- The framework may start after te_bridge has answered once: up to a minute for its jobs.
local function awaitFrameworkJobs()
    local list
    for _ = 1, FRAMEWORK_WAIT_TRIES do
        list = TeJobs.bridge('getJobs')
        if type(list) == 'table' and next(list) then return list end
        Wait(1000)
    end
    return nil
end

--- Mirrors the framework jobs, drops mirrors the framework no longer has. → { [name] = true } seen
local function mirrorFramework(list)
    local seen = {}
    for _, f in ipairs(list) do
        if type(f.name) == 'string' then
            seen[f.name] = true
            local existing = Jobs[f.name]
            if not existing or not existing.managed then mirror(f, existing) end
        end
    end
    for name, job in pairs(Jobs) do
        if not job.managed and not seen[name] then TeJobs.forget(name) end
    end
end

--- → number of managed jobs written into the framework
local function writeManagedJobs()
    local written = 0
    for _, job in pairs(Jobs) do
        if job.managed then
            local ok, reason = TeJobs.project(job)
            if ok then written = written + 1
            else print(('^1[te_jobs] job %s not written into the framework: %s^0'):format(job.name, reason)) end
        end
    end
    return written
end

CreateThread(function()
    TeJobs.AwaitSchema()
    loadAll()
    local list = awaitFrameworkJobs()
    if not list then
        print('^1[te_jobs] no jobs from te_bridge (framework not running?): managed jobs are not written into the framework.^0')
    else
        mirrorFramework(list)
        local written = writeManagedJobs()
        print(('[te_jobs] %d jobs, %d of them managed by te_jobs and written into the framework.'):format(#list, written))
    end
    ready = true
    TriggerEvent('te_jobs:ready')
end)

function TeJobs.AwaitReady()
    while not ready do Wait(100) end
end

function TeJobs.GetJobData(name) return Jobs[name] end
