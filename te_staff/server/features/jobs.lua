-- Jobs bridge to te_jobs, without job logic of its own:
--   1. web panel: FiveMApiService → te_bridge (/v1/jobs/*) → jobsSave/jobsSettings/…; success = false is ALWAYS a
--      refusal, te_bridge makes it HTTP 409
--   2. tab "Jobs": opens the editor of te_jobs, right `editjobs`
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
