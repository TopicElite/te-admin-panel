-- Changing a player's job and the faction ban of te_jobs. Same right `changejob` for both: it is the same matter.

local register = MenuActions.register

local LATENT_BYTES_SEC = 200000

-- Jobs and grades from the framework's memory (te_bridge `getJobs`, grades already a sorted list); te_jobs writes
-- every change there. No database query, no HTTP.
local function jobPickerList()
    local jobs = Bridge:getJobs()
    if type(jobs) ~= 'table' then return nil end
    table.sort(jobs, function(a, b) return tostring(a.label):lower() < tostring(b.label):lower() end)
    return jobs
end

-- Always answered as te_staff:jobPickerData, also on errors (a text instead of the watchdog timeout).
RegisterNetEvent('te_staff:requestJobPicker', function(token, targetId)
    local src = source
    local session = MenuShared.session(src, token, 'requestJobPicker')
    if not session then return end
    local function reply(data) TriggerClientEvent('te_staff:jobPickerData', src, data) end
    if not HasPermission(session, 'changejob') then return reply({ error = T('menu.job_no_right') }) end
    targetId = math.tointeger(tonumber(targetId))
    if not (targetId and Bridge:getCharacterId(targetId)) then return reply({ error = T('menu.player_offline') }) end
    local jobs = jobPickerList()
    if not jobs then return reply({ error = T('menu.job_list_failed') }) end

    local current = Bridge:getJob(targetId) or {}
    -- a hundred jobs and more with their grades: latent like the item catalog
    TriggerLatentClientEvent('te_staff:jobPickerData', src, LATENT_BYTES_SEC, {
        targetId   = targetId,
        jobs       = jobs,
        -- no framework keeps employments (multijob) the same way; the picker only sets the job
        employed   = {},
        maxJobs    = nil,
        -- the "unemployed" job: defaultJob of te_jobs (without te_jobs the default of ESX/QBCore)
        defaultJob = TeJobsDefaultJob(),
        active     = { name = current.name, grade = tonumber(current.grade) or 0 },
    })
end)

-- Job and grade through te_bridge (every framework). te_jobs enforces a faction ban afterwards itself
-- (te_bridge:jobChanged).
register('changejob', { permission = 'changejob', target = true, run = function(ctx)
    local job   = type(ctx.payload.job) == 'string' and ctx.payload.job:match('^%s*(.-)%s*$') or ''
    local grade = math.tointeger(tonumber(ctx.payload.grade))
    if job == '' or not grade then return ctx:fail('menu.job_missing') end
    if not Bridge:jobExists(job, grade) then return ctx:fail('menu.job_unknown', { job = job, grade = grade }) end
    if not ctx:requireCharacter(ctx.targetId) then return end
    local ok, err = Bridge:setJob(ctx.targetId, job, grade)
    if not ok then return ctx:fail('menu.job_not_set', { reason = tostring(err or 'Framework') }) end
    ctx:ok('menu.job_set', { job = job, grade = grade })
    ctx:log(ctx.targetId, job .. ' grade ' .. grade, { job = job, grade = grade })
end })

local function teJobs()
    return exports['te_jobs']
end

-- Switched off or a duration outside 1..maxDays: te_jobs checks too, this gives the text.
local function setFactionBan(ctx, characterId, who)
    local banSettings = TeJobsFactionBanSettings()
    if not banSettings then return ctx:failText(FactionBanRefusalText('faction_ban_off')) end
    local days = math.tointeger(tonumber(ctx.payload.days) or 0)
    if not days or days < 1 or days > banSettings.maxDays then
        return ctx:failText(FactionBanRefusalText('bad_days', banSettings))
    end
    local ok, res = pcall(function() return teJobs():SetFactionBan(characterId, days, nil, who) end)
    if not ok or type(res) ~= 'table' or res.error then
        local reason = ok and type(res) == 'table' and res.error or nil
        return ctx:failText(reason and FactionBanRefusalText(reason, banSettings) or T('menu.faction_ban_failed'))
    end
    ctx:ok('menu.faction_ban_set', { ['until'] = tostring(res['until'] or T('menu.unknown')) })
    ctx:log(ctx.targetId, ('%d days'):format(days), { days = days })
end

local function removeFactionBan(ctx, characterId, who)
    local ok, res = pcall(function() return teJobs():RemoveFactionBan(characterId, who) end)
    if not ok then return ctx:fail('menu.te_jobs_not_running') end
    local removed = res == true
    ctx:ok(removed and 'menu.faction_ban_removed' or 'menu.faction_ban_none')
    if removed then ctx:log(ctx.targetId) end
end

local function factionBan(ctx)
    if GetResourceState('te_jobs') ~= 'started' then return ctx:fail('menu.te_jobs_not_running') end
    local characterId = Bridge:getCharacterId(ctx.targetId)
    if not characterId then return ctx:fail('menu.player_not_found') end
    local who = {
        name = ('te_staff: %s'):format(GetPlayerName(ctx.src) or tostring(ctx.src)),
        id   = ('discord:%s'):format(tostring(ctx.session.discordId)),
    }
    if ctx.action == 'fraksperre' then
        setFactionBan(ctx, characterId, who)
    else
        removeFactionBan(ctx, characterId, who)
    end
end

register('fraksperre',       { permission = 'changejob', target = true, run = factionBan })
register('fraksperreremove', { permission = 'changejob', target = true, run = factionBan })
