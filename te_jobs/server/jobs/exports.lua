-- Exports for jobs and grades. Writing happens ONLY through them (panel through te_bridge, admin UI in
-- server/admin/). Who may write is checked by the caller; here only the content is checked.
-- `actor` is { name, id } or text and lands in updated_by.

local Jobs = TeJobs.Jobs
local NAME_PATTERN = TeJobsGrades.NAME_PATTERN

local function deepCopy(t) return json.decode(json.encode(t)) end

local function hasValidName(job) return job.name:match(NAME_PATTERN) ~= nil end

-- Reading

local function GetJobList()
    TeJobs.AwaitReady()
    local points = TeJobs.PointCounts and TeJobs.PointCounts() or {}
    local out = {}
    for _, job in pairs(Jobs) do
        out[#out + 1] = {
            name        = job.name,
            label       = job.label,
            whitelisted = job.whitelisted,
            grades      = #job.grades,
            points      = points[job.name] or 0,
            managed     = job.managed,
            -- `configured` for older callers: the job has settings of te_jobs
            configured  = job.managed,
            type        = job.type,
            validName   = hasValidName(job),
        }
    end
    table.sort(out, function(a, b) return a.name < b.name end)
    return out
end

--- Members per grade as a list (index = position of the grade), so the keys stay numbers over JSON.
local function membersByGrade(job)
    local counts = TeJobs.bridge('getJobMembers', job.name) or {}
    local list = {}
    for i, g in ipairs(job.grades) do list[i] = TeJobsGrades.memberCount(counts, g.grade) end
    return list
end

local function GetJob(name)
    TeJobs.AwaitReady()
    local job = type(name) == 'string' and Jobs[name]
    if not job then return nil end
    local out = deepCopy(job)
    out.validName = hasValidName(job)
    out.settings = TeJobs.settingsOf(job)
    out.points = TeJobs.GetPoints and TeJobs.GetPoints(name) or {}
    out.membersByGrade = membersByGrade(job)
    return out
end

local function GetJobType(name)
    local job = Jobs[name]
    return job and job.type or nil
end

--- Is the player boss in the current job (grade in bossGrades)?
local function IsBoss(src)
    local current = TeJobs.bridge('getJob', src)
    local job = current and Jobs[current.name]
    if not job then return false end
    return TeJobsGrades.isBossGrade(job.grades, job.bossGrades, current.grade)
end

-- Writing: job + grades

local function nameTakenOtherCase(name)
    local lower = name:lower()
    for other in pairs(Jobs) do
        if other ~= name and other:lower() == lower then return true end
    end
    return false
end

--- Name and label of `def`. → name, label | nil, reason
local function checkNameAndLabel(def)
    local name = TeJobs.trim(def.name, 50)
    if not name:match(NAME_PATTERN) then return nil, 'bad_name' end
    if nameTakenOtherCase(name) then return nil, 'name_exists_ci' end
    local label = TeJobs.trim(def.label, 50)
    if label == '' then return nil, 'bad_label' end
    return name, label
end

--- A grade that falls away must be empty. → true | nil, reason
local function checkDroppedGrades(name, previous, map)
    if not previous then return true end
    local counts = TeJobs.bridge('getJobMembers', name)
    if counts == nil then return nil, 'members_unknown' end
    local inUse = TeJobsGrades.droppedInUse(previous.grades, map, counts)
    if inUse then return nil, ('grade_in_use:%d'):format(inUse) end
    return true
end

--- The job as SaveJob will store it. → job | nil, reason
local function buildJob(def, previous)
    local name, label = checkNameAndLabel(def)
    if not name then return nil, label end
    local grades, map = TeJobsGrades.clean(def.grades, previous and previous.grades)
    if not grades then return nil, map end
    local ok, reason = checkDroppedGrades(name, previous, map)
    if not ok then return nil, reason end

    local jobType = def.type ~= nil and tostring(def.type) or (previous and previous.type) or 'legal'
    if not TeJobsRules.isKnownType(jobType) then return nil, 'bad_type' end

    -- Boss grades: the list sent along, otherwise the old one with renamed grades followed.
    local bossGrades = def.bossGrades
    if type(bossGrades) ~= 'table' then
        bossGrades = TeJobsGrades.followRenames(previous and previous.bossGrades, previous and previous.grades, map, grades)
    end

    return {
        name = name,
        label = label,
        whitelisted = def.whitelisted == true,
        managed = true,
        type = jobType,
        bossGrades = TeJobsGrades.cleanBossGrades(bossGrades, grades),
        -- the entry of the app "Dienste" is saved with the settings (SaveJobSettings) and stays here
        services = previous and previous.services or nil,
        grades = grades,
    }, map
end

--- Thresholds "from grade X" of the points follow the move.
local function remapPointThresholds(job, map, actor)
    if not TeJobs.RemapPointMinGrades then return end
    TeJobs.RemapPointMinGrades(job.name, function(x)
        return TeJobsGrades.remapMinGrade(map, #job.grades, x)
    end, TeJobs.actorId(actor))
end

--- Writes framework, database and cache. → true | nil, reason
local function store(job, actor, moved)
    local ok, reason = TeJobs.project(job, moved)
    if not ok then return nil, reason end
    if not TeJobs.persist(job, actor) then return nil, 'db_error' end
    Jobs[job.name] = job
    return true
end

--- def = { name, label, whitelisted, type?, bossGrades?, grades = { { from?, name, label, salary } } }.
--- Grade number = position in the list (from 0). Every grade may carry `from` (its number so far): the
--- members move with it in the same step (database and online), minimum grades of the points too. A grade
--- that nobody names in `from` falls away; that works only while it is empty.
---@return true|nil ok, string|nil reason
local function SaveJob(def, actor)
    TeJobs.AwaitReady()
    if type(def) ~= 'table' then return nil, 'bad_data' end
    local previous = Jobs[TeJobs.trim(def.name, 50)]
    local job, map = buildJob(def, previous)
    if not job then return nil, map end

    local moved, movedCount = TeJobsGrades.moved(map)
    local ok, reason = store(job, actor, moved)
    if not ok then return nil, reason end
    if previous then remapPointThresholds(job, map, actor) end

    print(('[te_jobs] job %s saved (%d grades, %d moved) by %s'):format(job.name, #job.grades, movedCount, TeJobs.actorId(actor)))
    TriggerEvent('te_jobs:jobChanged', job.name)
    return true
end

--- Settings of a job: { type, bossGrades, whitelisted?, services? }. The job becomes managed by te_jobs.
--- services: table = own entry of the app "Dienste" (TeJobsDirectory.clean), false = drop it (back to
--- Config.services.directory), missing = unchanged.
local function SaveJobSettings(name, data, actor)
    TeJobs.AwaitReady()
    local previous = type(name) == 'string' and Jobs[name]
    if not previous then return nil, 'unknown_job' end
    if type(data) ~= 'table' then return nil, 'bad_data' end
    local jobType = data.type ~= nil and tostring(data.type) or previous.type
    if not TeJobsRules.isKnownType(jobType) then return nil, 'bad_type' end

    local job = deepCopy(previous)
    job.type = jobType
    job.managed = true
    if data.whitelisted ~= nil then job.whitelisted = data.whitelisted == true end
    if type(data.bossGrades) == 'table' then job.bossGrades = TeJobsGrades.cleanBossGrades(data.bossGrades, job.grades) end
    if data.services == false then job.services = nil
    elseif type(data.services) == 'table' then job.services = TeJobsDirectory.clean(data.services) end

    local ok, reason = store(job, actor)
    if not ok then return nil, reason end
    TriggerEvent('te_jobs:jobChanged', name)
    return true
end

-- Deleting

--- Nobody may have the job any more. → true | nil, reason
local function checkUnused(name)
    local counts = TeJobs.bridge('getJobMembers', name)
    if counts == nil then return nil, 'members_unknown' end
    for _, c in pairs(counts) do
        if (tonumber(c) or 0) > 0 then return nil, 'job_in_use' end
    end
    return true
end

--- Deletes job, grades, settings, points and the contents of its stashes. Refused while anybody has
--- the job (job_in_use) and for the protected jobs (defaultJob and protectedJobs).
local function DeleteJob(name, actor)
    TeJobs.AwaitReady()
    local job = type(name) == 'string' and Jobs[name]
    if not job then return nil, 'unknown_job' end
    TeJobs.AwaitSettings()
    if TeJobsRules.isProtected(Config, name) then return nil, 'protected_job' end
    local unused, reason = checkUnused(name)
    if not unused then return nil, reason end

    local result = TeJobs.bridge('deleteJob', name)
    if result ~= true then return nil, type(result) == 'table' and result.error or 'framework_error' end

    if TeJobs.DeletePointsOfJob then TeJobs.DeletePointsOfJob(name, TeJobs.actorId(actor)) end
    TeJobs.forget(name)
    print(('[te_jobs] job %s deleted by %s'):format(name, TeJobs.actorId(actor)))
    TriggerEvent('te_jobs:jobChanged', name)
    return true
end

TeJobs.GetJobList = GetJobList
TeJobs.GetJob = GetJob
TeJobs.SaveJob = SaveJob
TeJobs.SaveJobSettings = SaveJobSettings
TeJobs.DeleteJob = DeleteJob

exports('GetJobList', GetJobList)
exports('GetJob', GetJob)
exports('GetJobType', GetJobType)
exports('IsBoss', IsBoss)
exports('SaveJob', TeJobs.exported(SaveJob))
exports('SaveJobSettings', TeJobs.exported(SaveJobSettings))
exports('DeleteJob', TeJobs.exported(DeleteJob))
