-- Staff Center: admins online with rank and duty, the job count, and the admin tools of other resources the player
-- may use (te_bridge area admin, server/features/admintools.lua).

function GetStaffCenterData(src)
    local onlineAdmins = {}
    local seen = {}

    for _, session in pairs(activeSessions) do
        local discordId = tostring(session.discordId)
        if not seen[discordId] then
            seen[discordId] = true
            onlineAdmins[#onlineAdmins + 1] = {
                name       = GetPlayerName(session.playerId) or T('menu.unknown'),
                rank       = session.groupName or session.rank,
                discord    = discordId,
                onDuty     = IsDutyActive(discordId),
                groupColor = session.groupColor,
            }
        end
    end

    local dutyCount = 0
    for _ in pairs(dutyPlayers) do dutyCount = dutyCount + 1 end

    local jobGroups, jobsError = BuildStaffCenterJobGroups()

    return {
        onlineAdmins = onlineAdmins,
        totalOnline  = #GetPlayers(),
        dutyCount    = dutyCount,
        jobGroups    = jobGroups,
        jobsError    = jobsError,
    }
end

-- Job count: all jobs, grouped by the type from te_jobs -- no fixed list. Without te_jobs all jobs of the
-- framework (te_bridge) in one group "Jobs"; the framework knows no types. The default job (defaultJob of
-- te_jobs, without te_jobs `unemployed`) gets a group of its own at the end. Labels come live, so a new or renamed job
-- shows up without a change here. Counted are all online players with the job as their ACTIVE job, on duty or
-- not. Group names come from te_jobs (GetJobTypes, in its language); `type` stays state/company/crime, the
-- symbol and colour in the NUI depend on it.
local JOB_GROUPS = {
    { type = 'state',   jobType = 'state', label = 'staffcenter.group_state' },
    { type = 'company', jobType = 'legal', label = 'staffcenter.group_company' },
    { type = 'crime',   jobType = 'crime', label = 'staffcenter.group_crime' },
    { type = 'jobs',    label = 'staffcenter.group_jobs' },
    { type = 'default', label = 'staffcenter.group_default' },
}

local FRAMEWORK_DEFAULT_JOB = 'unemployed'

--- Export of te_jobs, quietly (older te_jobs do not have it yet). → value | nil
local function teJobs(fn)
    local ok, result = pcall(function() return exports['te_jobs'][fn](exports['te_jobs']) end)
    if ok then return result end
    return nil
end

--- The default job as its own entry, also when the job list does not hold it (label then from the framework).
local function withDefaultJob(list, defaultJob, defaultLabel)
    for _, j in ipairs(list) do
        if j.name == defaultJob then
            j.type = 'default'
            return list
        end
    end
    if not defaultLabel then
        for _, j in ipairs(Bridge:getJobs() or {}) do
            if j.name == defaultJob then defaultLabel = j.label break end
        end
    end
    list[#list + 1] = { name = defaultJob, label = defaultLabel or defaultJob, type = 'default' }
    return list
end

-- without te_jobs: the framework's jobs (te_bridge getJobs) in one group, the unemployed job in its own
local function frameworkJobList()
    local list = {}
    for _, j in ipairs(Bridge:getJobs() or {}) do
        if j.name then list[#list + 1] = { name = j.name, label = j.label, type = 'jobs' } end
    end
    return withDefaultJob(list, FRAMEWORK_DEFAULT_JOB)
end

-- te_jobs knows the types legal/state/crime; legal goes under "company".
local function teJobsList()
    local ok, result = pcall(function() return exports['te_jobs']:GetJobList() end)
    if not ok or type(result) ~= 'table' then
        errorPrint('[StaffCenter] te_jobs:GetJobList failed: %s', tostring(result))
        return nil
    end
    local defaultJob = teJobs('GetDefaultJob') or FRAMEWORK_DEFAULT_JOB
    local list = {}
    for _, j in ipairs(result) do
        local t = (j.type == 'state' or j.type == 'crime') and j.type or 'company'
        list[#list + 1] = { name = j.name, label = j.label, type = t }
    end
    return withDefaultJob(list, defaultJob)
end

--- Group names from te_jobs: jobType → groupLabel.
local function groupLabels()
    local labels = {}
    for _, t in ipairs(teJobs('GetJobTypes') or {}) do
        if type(t) == 'table' and t.name and t.groupLabel then labels[t.name] = t.groupLabel end
    end
    return labels
end

function BuildStaffCenterJobGroups()
    local list
    if GetResourceState('te_jobs') == 'started' then
        list = teJobsList()
        if not list then return nil, T('staffcenter.jobs_failed') end
    else
        list = frameworkJobList()
    end

    local online = {}
    for _, src in ipairs(Bridge:getCharacterSources()) do
        local job = Bridge:getJob(src)
        if job and job.name then online[job.name] = (online[job.name] or 0) + 1 end
    end

    local byType = {}
    for _, j in ipairs(list) do
        byType[j.type] = byType[j.type] or {}
        byType[j.type][#byType[j.type] + 1] = { name = j.name, label = j.label or j.name, count = online[j.name] or 0 }
    end

    local labels = GetResourceState('te_jobs') == 'started' and groupLabels() or {}
    local groups = {}
    for _, g in ipairs(JOB_GROUPS) do
        local jobs = byType[g.type]
        if jobs and #jobs > 0 then
            -- occupied jobs first, then alphabetical
            table.sort(jobs, function(a, b)
                if a.count ~= b.count then return a.count > b.count end
                return a.label:lower() < b.label:lower()
            end)
            local total = 0
            for _, j in ipairs(jobs) do total = total + j.count end
            groups[#groups + 1] = { type = g.type, label = labels[g.jobType] or T(g.label), total = total, jobs = jobs }
        end
    end
    return groups, nil
end
