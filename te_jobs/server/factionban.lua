-- Faction bans. A character may not join a faction (job of a type in the setting factionBanTypes) for a number of
-- days. Set and lifted from the panel (character page), the admin UI (server/admin/) and te_staff
-- (player actions). Stored in UTC;
-- `until` goes out as "YYYY-MM-DD HH:MM:SS" (UTC).
--
-- Enforced here: a banned character who gets such a job (by anybody, te_bridge:jobChanged) is set back
-- to defaultJob. With factionBan.dismissOnSet a faction job the character already has is taken away as
-- well: at once when online, otherwise at the next login. Other scripts ask GetFactionBan before they hire.
--
-- factionBan.enabled = false switches all of it off: nothing is enforced, SetFactionBan refuses
-- (faction_ban_off), /factionban only says so. Stored bans stay and count again once it is back on.

local bridge = TeJobs.bridge

--- { active = true, until = "…" } | { active = false }
local function GetFactionBan(characterId)
    if type(characterId) ~= 'string' or characterId == '' then return { active = false } end
    TeJobs.AwaitSchema()
    local row = MySQL.single.await(
        "SELECT DATE_FORMAT(banned_until, '%Y-%m-%d %H:%i:%s') AS banned_until, reason FROM te_jobs_faction_bans WHERE character_id = ? AND banned_until > UTC_TIMESTAMP()",
        { characterId })
    if not row then return { active = false } end
    return { active = true, ['until'] = row.banned_until, reason = row.reason }
end

local function notify(src, text, kind)
    bridge('notify', src, { title = L('faction_ban'), text = text, kind = kind or 'inform' })
end

--- The job a banned character is set back to when it holds `jobName`; nil when that job is no
--- faction job (or already the default job).
local function fallbackFor(jobName)
    local data = jobName and TeJobs.GetJobData and TeJobs.GetJobData(jobName)
    if not data or not TeJobsRules.isFactionType(Config, data.type) then return nil end
    local fallback = TeJobsRules.defaultJob(Config)
    if fallback == jobName then return nil end
    return fallback
end

--- Character id and active ban of the player `src`; ban is nil without character.
local function banOfPlayer(src)
    local characterId = bridge('getCharacterId', src)
    return characterId, characterId and GetFactionBan(characterId)
end

--- The character of `src` holds a job of a faction type: back to defaultJob. → true when moved
local function dismissIfFaction(src, characterId, ban)
    local job = bridge('getJob', src)
    local fallback = fallbackFor(job and job.name)
    if not fallback then return false end
    bridge('setJob', src, fallback, 0)
    notify(src, L('faction_ban_dismissed', fallback), 'error')
    print(('[te_jobs] %s has a faction ban until %s: job %s taken away, set to %s'):format(
        characterId, tostring(ban and ban['until']), job.name, fallback))
    return true
end

--- days 1–factionBan.maxDays. → { until = "…" } | nil, reason
local function SetFactionBan(characterId, days, reason, actor)
    if type(characterId) ~= 'string' or characterId == '' then return nil, 'bad_character' end
    TeJobs.AwaitSettings()
    local checked, refusal = TeJobsRules.checkDays(Config, days)
    if not checked then return nil, refusal end
    TeJobs.AwaitSchema()
    local ok = MySQL.update.await([[
        INSERT INTO te_jobs_faction_bans (character_id, banned_until, reason, created_by)
        VALUES (?, DATE_ADD(UTC_TIMESTAMP(), INTERVAL ? DAY), ?, ?)
        ON DUPLICATE KEY UPDATE banned_until = VALUES(banned_until), reason = VALUES(reason), created_by = VALUES(created_by)
    ]], { characterId, checked, reason and tostring(reason):sub(1, 255) or nil, TeJobs.actorId(actor) })
    if not ok then return nil, 'db_error' end
    local ban = GetFactionBan(characterId)
    print(('[te_jobs] faction ban for %s until %s by %s'):format(characterId, tostring(ban['until']), TeJobs.actorId(actor)))
    local src = bridge('getSourceByCharacterId', characterId)
    if src then
        notify(src, L('faction_ban_set', tostring(ban['until'])))
        if Config.factionBan.dismissOnSet then dismissIfFaction(src, characterId, ban) end
    end
    TriggerEvent('te_jobs:factionBanChanged', characterId, ban)
    return { ['until'] = ban['until'] }
end

--- → true (lifted) | nil, 'no_ban'. Works while faction bans are switched off as well.
local function RemoveFactionBan(characterId, actor)
    if type(characterId) ~= 'string' or characterId == '' then return nil, 'bad_character' end
    TeJobs.AwaitSchema()
    local active = GetFactionBan(characterId).active
    MySQL.update.await('DELETE FROM te_jobs_faction_bans WHERE character_id = ?', { characterId })
    if not active then return nil, 'no_ban' end
    print(('[te_jobs] faction ban for %s lifted by %s'):format(characterId, TeJobs.actorId(actor)))
    local src = bridge('getSourceByCharacterId', characterId)
    if src then notify(src, L('faction_ban_off')) end
    TriggerEvent('te_jobs:factionBanChanged', characterId, { active = false })
    return true
end

--- Active bans, the ones that end first on top: { { characterId, until, reason, createdBy } }.
function TeJobs.ListFactionBans(limit)
    TeJobs.AwaitSchema()
    local rows = MySQL.query.await([[
        SELECT character_id, DATE_FORMAT(banned_until, '%Y-%m-%d %H:%i:%s') AS banned_until, reason, created_by
        FROM te_jobs_faction_bans WHERE banned_until > UTC_TIMESTAMP() ORDER BY banned_until LIMIT ?
    ]], { limit or 200 })
    local out = {}
    for i, r in ipairs(rows or {}) do
        out[i] = { characterId = r.character_id, ['until'] = r.banned_until, reason = r.reason, createdBy = r.created_by }
    end
    return out
end

TeJobs.SetFactionBan = SetFactionBan
TeJobs.RemoveFactionBan = RemoveFactionBan

exports('GetFactionBan', GetFactionBan)
exports('SetFactionBan', TeJobs.exported(SetFactionBan))
exports('RemoveFactionBan', TeJobs.exported(RemoveFactionBan))

-- Enforcement

AddEventHandler('te_bridge:jobChanged', function(src, job)
    if type(job) ~= 'table' or not job.name then return end
    local fallback = fallbackFor(job.name)
    if not fallback then return end
    CreateThread(function()
        local characterId, ban = banOfPlayer(src)
        if not ban or not ban.active then return end
        bridge('setJob', src, fallback, 0)
        notify(src, L('faction_ban_until', tostring(ban['until'])), 'error')
        print(('[te_jobs] %s has a faction ban: job %s refused, set to %s'):format(characterId, job.name, fallback))
    end)
end)

-- dismissOnSet: a ban set while the character was offline takes the faction job at the next login.
AddEventHandler('te_bridge:characterLoaded', function(src)
    if not (TeJobsRules.banEnabled(Config) and Config.factionBan and Config.factionBan.dismissOnSet) then return end
    CreateThread(function()
        local characterId, ban = banOfPlayer(src)
        if ban and ban.active then dismissIfFaction(src, characterId, ban) end
    end)
end)

-- /factionban (German /fraktionssperre, TE.command) shows a player the own ban. Registered only while faction bans
-- are on; switched off later, the command stays until the restart and only says that there are none.
local commandAdded = false

local function addCommand()
    if commandAdded or not TeJobsRules.banEnabled(Config) then return end
    commandAdded = true
    TE.command('factionban', { key = 'command.factionban', text = L, localized = L('command.factionban') }, function(src)
        if not TeJobsRules.banEnabled(Config) then
            notify(src, L('faction_ban_disabled'))
            return
        end
        local _, ban = banOfPlayer(src)
        notify(src, (ban and ban.active) and L('faction_ban_until', tostring(ban['until'])) or L('faction_ban_none'))
    end)
end

CreateThread(function()
    TeJobs.AwaitSettings()
    addCommand()
end)
AddEventHandler('te_jobs:settingsChanged', addCommand)
