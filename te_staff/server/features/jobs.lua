-- Jobs bridge to te_jobs. Two ways lead to exports.te_jobs, both without job logic of their own:
--   1. web panel: FiveMApiService → te_bridge (/v1/jobs/*) → jobsSave/jobsSettings/…; success = false is ALWAYS a
--      refusal, te_bridge makes it HTTP 409
--   2. editor in the game (tab "Jobs"): net events with the admin token, right `editjobs`
-- Through the exports and not the database: te_jobs keeps jobs and locations in memory, writes jobs into the
-- framework (te_bridge) and sends every change to the clients. te_jobs refuses with { error = reason } (an export
-- returns only its first value across resources). Without te_jobs every way answers "te_jobs is not running".
-- Who writes lands as actor = { name, id } in updated_by of te_jobs.

local NOT_RUNNING = 'te_jobs is not running'

--- Calls an export of te_jobs: value, or nil and the reason.
local function tejobs(fn, ...)
    if GetResourceState('te_jobs') ~= 'started' then return nil, NOT_RUNNING end
    local ok, result = pcall(function(...)
        return exports['te_jobs'][fn](exports['te_jobs'], ...)
    end, ...)
    if not ok then
        errorPrint("[Jobs] export '%s' failed: %s", fn, tostring(result))
        return nil, NOT_RUNNING
    end
    if type(result) == 'table' and result.error then return nil, tostring(result.error) end
    return result
end

local function fail(err)
    return json.encode({ success = false, error = err })
end

-- Settings before te_jobs could report them (te_jobs without GetSettings): the behaviour of that time.
local LEGACY_SETTINGS = {
    defaultJob = 'unemployed',
    factionBan = { enabled = true, types = { 'state', 'crime' }, maxDays = 365, defaultDays = 5, dismissOnSet = false },
}

--- Game rules of te_jobs (exports.te_jobs:GetSettings): { defaultJob, factionBan = { enabled, types,
--- maxDays, defaultDays, dismissOnSet, hint } }. nil while te_jobs does not run.
function TeJobsSettings()
    if GetResourceState('te_jobs') ~= 'started' then return nil end
    local ok, result = pcall(function() return exports['te_jobs']:GetSettings() end)
    if ok and type(result) == 'table' and type(result.factionBan) == 'table' then return result end
    return LEGACY_SETTINGS
end

--- Job a character falls back to: from te_jobs; without it the convention of ESX and QBCore.
function TeJobsDefaultJob()
    local settings = TeJobsSettings()
    return settings and settings.defaultJob or LEGACY_SETTINGS.defaultJob
end

--- Faction bans are on: te_jobs runs and its setting factionBan.enabled is true.
function TeJobsFactionBanSettings()
    local settings = TeJobsSettings()
    if not settings or settings.factionBan.enabled ~= true then return nil end
    return settings.factionBan
end

--- Refusal of SetFactionBan as text for the admin in the game.
function FactionBanRefusalText(reason, ban)
    if reason == 'bad_days' then return T('jobs.ban_days', { max = ban and ban.maxDays or 365 }) end
    if reason == 'faction_ban_off' then return T('jobs.ban_off') end
    return reason or T('jobs.refused')
end

local function decode(raw)
    if type(raw) ~= 'string' or raw == '' then return nil end
    local ok, v = pcall(json.decode, raw)
    return (ok and type(v) == 'table') and v or nil
end

local function panelActor(p)
    return {
        name = tostring(p.actorName or 'Panel'):sub(1, 80),
        id   = tostring(p.actorId or 'panel'):sub(1, 80),
    }
end

-- 1. Web panel (through te_bridge); answers in English, the panel shows them as they are

--- Creates or changes a job with its grades. p.def = JSON { name, label, whitelisted, type?, bossGrades?, grades = [...] }
function jobsSave(p)
    local def = decode(p and p.def)
    if not def then return fail('def missing or not JSON') end

    local ok, reason = tejobs('SaveJob', def, panelActor(p))
    if ok ~= true then return fail(reason or 'refused') end
    return json.encode({ success = true })
end

--- Settings. p.jobName, p.data = JSON { type, bossGrades, whitelisted? }
function jobsSettings(p)
    local data = decode(p and p.data)
    if not data or not p.jobName or p.jobName == '' then return fail('jobName and data are required') end

    local ok, reason = tejobs('SaveJobSettings', p.jobName, data, panelActor(p))
    if ok ~= true then return fail(reason or 'refused') end
    return json.encode({ success = true })
end

--- Creates or changes a location. p.point = JSON { id?, job, kind, label, x, y, z, heading, radius, minGrade, data }
function jobsPointUpsert(p)
    local point = decode(p and p.point)
    if not point then return fail('point missing or not JSON') end

    local saved, reason = tejobs('UpsertPoint', point, panelActor(p))
    if type(saved) ~= 'table' then return fail(reason or 'refused') end
    return json.encode({ success = true, id = saved.id })
end

function jobsPointDelete(p)
    local id = tonumber(p and p.id)
    if not id then return fail('id missing') end

    local ok, reason = tejobs('DeletePoint', id, panelActor(p))
    if ok ~= true then return fail(reason or 'refused') end
    return json.encode({ success = true })
end

--- Deletes a job. te_jobs refuses while anyone has the job (job_in_use).
function jobsDelete(p)
    local name = p and tostring(p.jobName or '') or ''
    if name == '' then return fail('jobName is required') end

    local ok, reason = tejobs('DeleteJob', name, panelActor(p))
    if ok ~= true then return fail(reason or 'refused') end
    return json.encode({ success = true })
end

--- Sets a faction ban. p.identifier = character id, p.days = 1..factionBan.maxDays (checked by te_jobs)
function factionBanSet(p)
    local identifier = p and tostring(p.identifier or '') or ''
    local days = tonumber(p and p.days)
    if identifier == '' or not days then return fail('identifier and days are required') end

    local res, reason = tejobs('SetFactionBan', identifier, days, p.reason, panelActor(p))
    if type(res) ~= 'table' then
        -- Pass the reason on as key: the panel translates bad_days/faction_ban_off itself.
        return fail(reason or 'refused')
    end
    return json.encode({ success = true, ['until'] = res['until'] })
end

--- Lifts a faction ban. No ban = a refusal (409).
function factionBanRemove(p)
    local identifier = p and tostring(p.identifier or '') or ''
    if identifier == '' then return fail('identifier is required') end

    local removed, reason = tejobs('RemoveFactionBan', identifier, panelActor(p))
    if removed ~= true then return fail(reason == 'no_ban' and 'the character has no faction ban' or (reason or 'refused')) end
    return json.encode({ success = true })
end

-- 2. Editor in the game (tab "Jobs"), token and right `editjobs`

local function ingameActor(src, session)
    return {
        name = ('te_staff: %s'):format(GetPlayerName(src) or tostring(src)),
        id   = ('discord:%s'):format(tostring(session.discordId)),
    }
end

--- The session when token and right hold; otherwise the client gets the error: as { error } on dataEvent when the
--- call loads data (the tab shows it in place of "Loading"), else as jobsResult.
local function editorSession(src, token, event, dataEvent)
    local session = MenuShared.session(src, token, event)
    if not session then return nil end
    if not HasPermission(session, 'editjobs') then
        local noDuty = IsDutyMissing(session, 'editjobs')
        local text = noDuty and T('menu.not_on_duty') or T('jobs.no_right')
        if dataEvent then
            TriggerClientEvent(dataEvent, src, { error = text, noDuty = noDuty or nil })
        else
            TriggerClientEvent('te_staff:jobsResult', src, { ok = false, error = text })
        end
        return nil
    end
    return session
end

local function myPosition(src)
    local ped = GetPlayerPed(src)
    if not ped or ped == 0 then return nil end
    local c = GetEntityCoords(ped)
    -- body height (middle of the ped), NOT the ground: that is where the target point of te_jobs lies
    return { x = c.x, y = c.y, z = c.z, heading = GetEntityHeading(ped) }
end

-- refusal codes of te_jobs → text
local REASONS = {
    grade_in_use = true, no_grades = true, bad_name = true, name_exists_ci = true, bad_label = true, bad_type = true,
    unknown_job = true, no_inventory = true, members_unknown = true, no_framework = true, job_exists = true,
}

-- codes with a value: code:<value>
local REASON_PATTERNS = {
    { pattern = '^grade_in_use:(%d+)$',    key = 'jobs.reason.grade_in_use_nr' },
    { pattern = '^bad_from:',              key = 'jobs.reason.grades_outdated' },
    { pattern = '^duplicate_from:',        key = 'jobs.reason.grades_outdated' },
    { pattern = '^bad_grade:(%d+)$',       key = 'jobs.reason.bad_grade' },
    { pattern = '^duplicate_grade:(.+)$',  key = 'jobs.reason.duplicate_grade' },
}

local function reasonText(r)
    if r == nil then return T('jobs.refused') end
    r = tostring(r)
    if r == NOT_RUNNING then return T('menu.te_jobs_not_running') end
    if REASONS[r] then return T('jobs.reason.' .. r) end
    for _, entry in ipairs(REASON_PATTERNS) do
        local value = r:match(entry.pattern)
        if value then return T(entry.key, { value = value }) end
    end
    return r
end

local function sendDetail(src, name)
    local job, err = tejobs('GetJob', name)
    TriggerClientEvent('te_staff:jobDetailData', src, job or { error = err and reasonText(err) or T('jobs.not_found') })
end

--- List for the tab "Jobs" with the job types (names in the language of te_jobs) and the faction ban
--- settings (hint below the type).
local function listData(list)
    local types = tejobs('GetJobTypes')
    local settings = TeJobsSettings()
    return {
        jobs = list,
        types = type(types) == 'table' and types or nil,
        factionBan = settings and settings.factionBan or nil,
        stash = settings and settings.stash or nil,
    }
end

RegisterNetEvent('te_staff:jobsList', function(token)
    local src = source
    if not editorSession(src, token, 'jobsList', 'te_staff:jobsListData') then return end
    local list, err = tejobs('GetJobList')
    TriggerClientEvent('te_staff:jobsListData', src, list and listData(list) or { error = err and reasonText(err) or T('jobs.no_jobs') })
end)

RegisterNetEvent('te_staff:jobDetail', function(token, name)
    local src = source
    if not editorSession(src, token, 'jobDetail', 'te_staff:jobDetailData') then return end
    if type(name) ~= 'string' then return end
    sendDetail(src, name)
end)

local function reply(src, ok, okMsg, reason)
    TriggerClientEvent('te_staff:jobsResult', src, ok and { ok = true, message = okMsg }
        or { ok = false, error = T('jobs.refused_because', { reason = reasonText(reason) }) })
end

--- Saves a location. With `here = true` the own position counts (read by the server, not sent by the client), for
--- "set here" and "move here".
RegisterNetEvent('te_staff:jobPointSave', function(token, point, here)
    local src = source
    local session = editorSession(src, token, 'jobPointSave')
    if not session or type(point) ~= 'table' then return end

    if here then
        local pos = myPosition(src)
        if not pos then return end
        point.x, point.y, point.z, point.heading = pos.x, pos.y, pos.z, pos.heading
    end

    local saved, reason = tejobs('UpsertPoint', point, ingameActor(src, session))
    reply(src, type(saved) == 'table', T('jobs.point_saved'), reason)
    if type(saved) == 'table' then
        MenuShared.logEditor(session, 'jobs', 'jobPointSave', { job = saved.job, pointId = saved.id, pointType = saved.type })
        sendDetail(src, saved.job)
    end
end)

RegisterNetEvent('te_staff:jobPointDelete', function(token, id, jobName)
    local src = source
    local session = editorSession(src, token, 'jobPointDelete')
    if not session then return end

    local ok, reason = tejobs('DeletePoint', tonumber(id), ingameActor(src, session))
    reply(src, ok == true, T('jobs.point_deleted'), reason)
    if ok == true then
        MenuShared.logEditor(session, 'jobs', 'jobPointDelete', { job = type(jobName) == 'string' and jobName or nil, pointId = tonumber(id) })
    end
    if type(jobName) == 'string' then sendDetail(src, jobName) end
end)

-- Creating a job, grades, settings: the same as in the web panel; te_jobs checks (occupied grades, protected jobs).
-- Deliberately NO deleting here: only the web panel can check whether a faction carries the job (factions live in
-- the panel's database, and te_staff makes no HTTP call).

local function sendList(src)
    local list = tejobs('GetJobList')
    if list then TriggerClientEvent('te_staff:jobsListData', src, listData(list)) end
end

--- New job with one starting grade (like in the panel).
RegisterNetEvent('te_staff:jobCreate', function(token, name, label, whitelisted)
    local src = source
    local session = editorSession(src, token, 'jobCreate')
    if not session or type(name) ~= 'string' or type(label) ~= 'string' then return end
    -- no silent lower-casing: SaveJob refuses capitals (bad_name), the menu converts while typing
    name = name:gsub('^%s+', ''):gsub('%s+$', '')

    if tejobs('GetJob', name) then return reply(src, false, nil, 'job_exists') end
    local ok, reason = tejobs('SaveJob', {
        name = name, label = label, whitelisted = whitelisted == true,
        grades = { { name = 'employee', label = T('jobs.first_grade'), salary = 0 } },
    }, ingameActor(src, session))
    reply(src, ok == true, T('jobs.created', { name = name }), reason)
    if ok == true then
        MenuShared.logEditor(session, 'jobs', 'jobCreate', { job = name, label = MenuShared.clampText(label) })
        sendList(src); sendDetail(src, name)
    end
end)

--- Master data and grades. def = { name, label, whitelisted, grades = { { from?, name, label, salary } } }
RegisterNetEvent('te_staff:jobSaveGrades', function(token, def)
    local src = source
    local session = editorSession(src, token, 'jobSaveGrades')
    if not session or type(def) ~= 'table' or type(def.name) ~= 'string' then return end

    local ok, reason = tejobs('SaveJob', def, ingameActor(src, session))
    reply(src, ok == true, T('jobs.grades_saved'), reason)
    sendDetail(src, def.name)
    if ok == true then
        MenuShared.logEditor(session, 'jobs', 'jobSaveGrades',
            { job = def.name, grades = type(def.grades) == 'table' and #def.grades or nil })
        sendList(src)
    end
end)

--- Settings: { type, bossGrades, whitelisted? }, checked by SaveJobSettings.
RegisterNetEvent('te_staff:jobSaveSettings', function(token, name, settings)
    local src = source
    local session = editorSession(src, token, 'jobSaveSettings')
    if not session or type(name) ~= 'string' or type(settings) ~= 'table' then return end

    local ok, reason = tejobs('SaveJobSettings', name, settings, ingameActor(src, session))
    reply(src, ok == true, T('jobs.settings_saved'), reason)
    sendDetail(src, name)
    if ok == true then
        MenuShared.logEditor(session, 'jobs', 'jobSaveSettings', { job = name, jobType = tostring(settings.type or '') })
        sendList(src)
    end
end)

--- Teleport to a location (coordinates from the client), logged like the quick menu teleport (mode = job).
--- Carried out by the client (te_staff:doTeleport): the noclip loop would overwrite a SetEntityCoords of the server
--- in the next frame, and in a vehicle it would only move the ped.
RegisterNetEvent('te_staff:jobGoto', function(token, x, y, z)
    local src = source
    local session = editorSession(src, token, 'jobGoto')
    if not session then return end
    x, y, z = tonumber(x), tonumber(y), tonumber(z)
    if not (x and y and z) or x ~= x or y ~= y or z ~= z then return end   -- missing / NaN
    TriggerClientEvent('te_staff:doTeleport', src, x, y, z + 0.5, 'job')
    MenuShared.logAction(session, 'teleport', nil, ('%.1f, %.1f, %.1f'):format(x, y, z), { mode = 'job' })
end)
