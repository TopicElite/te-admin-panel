-- Admin UI of te_jobs (web/, client/admin.lua): command jobadmin, admin tools of te_bridge, callbacks. Everything is
-- written through the same functions as the exports (SaveJob, UpsertPoint …), so there is one set of checks. The
-- client decides nothing: every call goes through `handle`, which checks right and rate again.

local limiter = TeJobsAdmin.limiter()
local FIRST_GRADE = 'employee'
-- width of te_jobs_faction_bans.character_id
local MAX_CHARACTER_ID = 64

local function allowed(src, tool)
    if tool == TeJobsAdmin.TOOL_EDIT and not TeJobsAdmin.rightName(Config.admin and Config.admin.staffEditRight) then
        return false
    end
    return TE.admin.allowed(src, tool, TeJobsAdmin.ACE)
end

local function levelOf(src)
    src = tonumber(src)
    if not src or src <= 0 then return nil end
    return TeJobsAdmin.level(function(tool) return allowed(src, tool) end)
end

--- Who writes, for updated_by: the Discord id when there is one, like the panel stores it.
local function actorOf(src)
    return {
        name = GetPlayerName(src) or tostring(src),
        id = GetPlayerIdentifierByType(tostring(src), 'discord') or GetPlayerIdentifierByType(tostring(src), 'license')
            or ('game:' .. tostring(GetPlayerName(src))),
    }
end

--- A write as a team action: log script, Discord webhook and the panel, whatever of it the server uses.
local function record(src, action, details)
    local data = { menuAction = action }
    for k, v in pairs(details or {}) do data[k] = v end
    pcall(function()
        exports.te_bridge:log('JobsAdmin', 'info', src, data, { category = 'jobs', team = { category = 'jobs' } })
    end)
end

--- Registers a call of the UI. fn(src, ...) → table with the answer | nil, reason
local function handle(call, fn)
    TE.callback.register('admin:' .. call, function(src, ...)
        local level = levelOf(src)
        if not TeJobsAdmin.permits(level, call) then return { ok = false, reason = 'not_allowed' } end
        if not limiter.allow(src, call, GetGameTimer()) then return { ok = false, reason = 'too_fast' } end
        local answer, reason = fn(src, ...)
        if not answer then return { ok = false, reason = reason or 'bad_data' } end
        answer.ok = true
        answer.level = level
        return answer
    end)
end

-- Reading

local function overview()
    return {
        jobs = TeJobs.GetJobList(),
        types = TeJobs.GetJobTypes(),
        settings = TeJobs.GetSettings(),
        stashes = TeJobs.HasStashes(),
    }
end

--- The list again after a write, with the job it was about (nil once deleted).
local function withJob(name)
    local answer = overview()
    answer.job = name and TeJobs.GetJob(name) or nil
    return answer
end

handle('menu', function() return overview() end)

handle('job', function(_, name)
    local job = TeJobs.GetJob(name)
    if not job then return nil, 'unknown_job' end
    return { job = job }
end)

-- Jobs

handle('createJob', function(src, def)
    if type(def) ~= 'table' or type(def.name) ~= 'string' then return nil, 'bad_data' end
    local name = TeJobs.trim(def.name, 50)
    -- SaveJob would turn an existing job into one with a single grade
    if TeJobs.GetJob(name) then return nil, 'job_exists' end
    local ok, reason = TeJobs.SaveJob({
        name = name,
        label = def.label,
        whitelisted = def.whitelisted == true,
        grades = { { name = FIRST_GRADE, label = L('first_grade'), salary = 0 } },
    }, actorOf(src))
    if not ok then return nil, reason end
    record(src, 'jobCreate', { job = name, label = TeJobs.trim(def.label, 50) })
    return withJob(name)
end)

handle('saveJob', function(src, def)
    if type(def) ~= 'table' or type(def.name) ~= 'string' then return nil, 'bad_data' end
    -- editing only: a job deleted by somebody else in the meantime must not come back
    if not TeJobs.GetJob(def.name) then return nil, 'unknown_job' end
    local ok, reason = TeJobs.SaveJob(def, actorOf(src))
    if not ok then return nil, reason end
    record(src, 'jobSaveGrades', { job = def.name, grades = type(def.grades) == 'table' and #def.grades or nil })
    return withJob(def.name)
end)

handle('saveSettings', function(src, name, data)
    if type(data) ~= 'table' then return nil, 'bad_data' end
    local ok, reason = TeJobs.SaveJobSettings(name, { type = data.type, services = data.services }, actorOf(src))
    if not ok then return nil, reason end
    record(src, 'jobSaveSettings', { job = name, jobType = tostring(data.type or '') })
    return withJob(name)
end)

handle('deleteJob', function(src, name, confirmation)
    if type(name) ~= 'string' or confirmation ~= name then return nil, 'confirm_name' end
    local ok, reason = TeJobs.DeleteJob(name, actorOf(src))
    if not ok then return nil, reason end
    record(src, 'jobDelete', { job = name })
    return overview()
end)

-- Locations

--- Body height (middle of the ped), not the ground: that is where the target point lies.
local function positionOf(src)
    local ped = GetPlayerPed(src)
    if not ped or ped == 0 then return nil end
    local c = GetEntityCoords(ped)
    return { x = c.x, y = c.y, z = c.z, heading = GetEntityHeading(ped) }
end

--- `here` = where the admin stands, read by the server; otherwise the coordinates in the form.
handle('savePoint', function(src, input, here)
    if type(input) ~= 'table' then return nil, 'bad_data' end
    if here == true then
        local pos = positionOf(src)
        if not pos then return nil, 'no_position' end
        input.x, input.y, input.z, input.heading = pos.x, pos.y, pos.z, pos.heading
    end
    local point, reason = TeJobs.UpsertPoint(input, actorOf(src))
    if not point then return nil, reason end
    record(src, 'jobPointSave', { job = point.job, pointId = point.id, pointType = point.kind })
    local answer = withJob(point.job)
    answer.pointId = point.id
    return answer
end)

local function pointById(id)
    id = tonumber(id)
    for _, p in ipairs(TeJobs.GetPoints()) do
        if p.id == id then return p end
    end
    return nil
end

handle('deletePoint', function(src, id)
    local point = pointById(id)
    if not point then return nil, 'not_found' end
    local ok, reason = TeJobs.DeletePoint(point.id, actorOf(src))
    if not ok then return nil, reason end
    record(src, 'jobPointDelete', { job = point.job, pointId = point.id })
    return withJob(point.job)
end)

--- The client carries out the teleport; the place comes from here, so this right never opens the whole map.
handle('gotoPoint', function(src, id)
    local point = pointById(id)
    if not point then return nil, 'not_found' end
    record(src, 'teleport', { mode = 'job', job = point.job, pointId = point.id })
    return { x = point.x, y = point.y, z = point.z, heading = point.heading }
end)

-- Game rules

local function rulesAnswer()
    local answer = overview()
    answer.rules = { values = TeJobsRules.fileValues(Config), changed = TeJobs.ChangedRules() }
    return answer
end

handle('rules', function() return rulesAnswer() end)

handle('saveRules', function(src, values)
    local ok, reason = TeJobs.SaveRules(values, actorOf(src))
    if not ok then return nil, reason end
    record(src, 'jobRulesSave', values)
    return rulesAnswer()
end)

handle('resetRules', function(src)
    TeJobs.ResetRules(actorOf(src))
    record(src, 'jobRulesReset')
    return rulesAnswer()
end)

-- Faction bans

--- Characters online, with the id bans are stored under, and the active bans with the names of everybody, offline too.
local function bansAnswer()
    local players, names = {}, {}
    for _, src in ipairs(TeJobs.bridge('getCharacterSources') or {}) do
        local id = TeJobs.bridge('getCharacterId', src)
        if id then
            local name = TeJobs.bridge('getCharacterName', src) or GetPlayerName(src)
            players[#players + 1] = { src = src, characterId = id, name = name }
            names[id] = name
        end
    end
    table.sort(players, function(a, b) return a.src < b.src end)
    local bans = TeJobs.ListFactionBans()
    local offline = {}
    for _, ban in ipairs(bans) do
        if not names[ban.characterId] then offline[#offline + 1] = ban.characterId end
    end
    local stored = #offline > 0 and TeJobs.bridge('getCharacterNames', offline) or {}
    for _, ban in ipairs(bans) do ban.name = names[ban.characterId] or stored[ban.characterId] end
    return { players = players, bans = bans }
end

handle('bans', function() return bansAnswer() end)

handle('setBan', function(src, characterId, days, reason)
    characterId = TeJobs.trim(characterId)
    if characterId == '' or #characterId > MAX_CHARACTER_ID then return nil, 'bad_character' end
    reason = TeJobs.trim(reason, 255)
    local ban, refusal = TeJobs.SetFactionBan(characterId, days, reason ~= '' and reason or nil, actorOf(src))
    if not ban then return nil, refusal end
    record(src, 'factionBanSet', { characterId = characterId, days = days, ['until'] = ban['until'] })
    return bansAnswer()
end)

handle('removeBan', function(src, characterId)
    local ok, refusal = TeJobs.RemoveFactionBan(characterId, actorOf(src))
    if not ok then return nil, refusal end
    record(src, 'factionBanRemove', { characterId = characterId })
    return bansAnswer()
end)

-- Ways in

-- Restricted: FXServer grants command.<name> to every player for a command registered without restriction, and this
-- ACE is the right of the editor. A staff right alone opens the editor through te_staff's bar or /teadmin.
TE.command('jobadmin', { key = 'command.jobadmin', text = L, localized = L('command.jobadmin'), restricted = true }, function(src)
    if src == 0 then return print('[te_jobs] /jobadmin opens the job editor in the game (ACE command.jobadmin)') end
    if levelOf(src) then
        TriggerClientEvent('te_jobs:client:openAdmin', src)
    else
        TeJobs.bridge('notify', src, { title = L('admin_title'), text = L('admin_denied'), kind = 'error' })
    end
end)

local function registerTool(tool)
    tool.icon, tool.ace, tool.open = 'brief', TeJobsAdmin.ACE, { event = 'te_jobs:client:openAdmin' }
    local key, problem = TE.admin.register(tool)
    if not key then print(('^3[te_jobs] admin tool %s not registered: %s^0'):format(tool.id, tostring(problem))) end
end

local rights = type(Config.admin) == 'table' and Config.admin or {}
registerTool({
    id = TeJobsAdmin.TOOL_FULL,
    label = { en = 'Jobs', de = 'Jobs' },
    description = { en = 'Jobs, grades, stashes, cloakrooms, game rules', de = 'Jobs, Ränge, Lager, Umkleiden, Spielregeln' },
    staffRight = TeJobsAdmin.rightName(rights.staffRight),
    page = 'web/index.html',
})
if TeJobsAdmin.rightName(rights.staffEditRight) then
    registerTool({
        id = TeJobsAdmin.TOOL_EDIT,
        hidden = true,
        -- whoever has only this right still gets the one entry of the full tool; the UI asks for the level itself
        of = TeJobsAdmin.TOOL_FULL,
        label = { en = 'Jobs (editing)', de = 'Jobs (bearbeiten)' },
        staffRight = TeJobsAdmin.rightName(rights.staffEditRight),
    })
end

AddEventHandler('playerDropped', function() limiter.forget(source) end)
