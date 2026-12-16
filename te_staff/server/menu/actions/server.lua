-- Menu actions for everyone or for an area: announcements, revive/heal/fuel all, kick all, clear an area.

local register = MenuActions.register

-- Server-side deletion: DeleteEntity on the client only works for entities that client owns, and under OneSync a
-- prop or vehicle mostly belongs to another player or the server, so the attempt fizzles silently. On the server
-- ownership does not matter and server-spawned entities are covered too. Afterwards a client native clears the local
-- ambient debris (wrecks, bodies, projectiles), as txAdmin's own menu does (citizenfx/txAdmin#425).
local function protectedEntities()
    local protected = {}
    for _, pid in ipairs(GetPlayers()) do
        local ped = GetPlayerPed(pid)
        if ped and ped ~= 0 then
            protected[ped] = true
            local veh = GetVehiclePedIsIn(ped, false)
            if veh and veh ~= 0 then protected[veh] = true end
        end
    end
    return protected
end

local function clearEntitiesAround(adminSrc, radius, kinds)
    local adminPed = GetPlayerPed(adminSrc)
    if not adminPed or adminPed == 0 then return 0 end
    local origin = GetEntityCoords(adminPed)
    -- player peds and occupied vehicles are never touched
    local protected = protectedEntities()

    local deleted = 0
    for _, kind in ipairs(kinds) do
        local ok, entities = pcall(kind == 'vehicle' and GetAllVehicles or GetAllObjects)
        for _, entity in ipairs(ok and entities or {}) do
            if not protected[entity] and DoesEntityExist(entity) and #(origin - GetEntityCoords(entity)) <= radius then
                -- parking system through te_bridge (area persistence)
                if kind == 'vehicle' then Bridge:releaseVehicle(entity) end
                DeleteEntity(entity)
                if not DoesEntityExist(entity) then deleted = deleted + 1 end
            end
        end
    end
    return deleted
end

-- the same event as the announcement of the quick menu; the client shows it through te_bridge (area announce)
register('announcement', { permission = 'announcement', run = function(ctx)
    local text = MenuShared.clampText(ctx.payload.reason or ctx.payload.message)
    TriggerClientEvent('te_staff:announcement', -1, GetPlayerName(ctx.src), text,
        MenuShared.durationMs(ctx.payload.duration), T('menu.announcement'))
    ctx:log(nil, text)
end })

register('qmAnnounce', { permission = 'announcement', run = function(ctx)
    local message = MenuShared.clampText(ctx.payload.message)
    TriggerClientEvent('te_staff:announcement', -1, GetPlayerName(ctx.src), message, MenuShared.durationMs(ctx.payload.duration))
    ctx:ok('menu.announcement_sent')
    ctx:log(nil, message)
end })

register('qmAnnounceJob', { permission = 'announcement', run = function(ctx)
    local job = tostring(ctx.payload.job or ''):sub(1, 60)
    local message = MenuShared.clampText(ctx.payload.message)
    local durationMs = MenuShared.durationMs(ctx.payload.duration)
    if job == '' then return end
    local adminName, count = GetPlayerName(ctx.src), 0
    for _, pid in ipairs(Bridge:getCharacterSources()) do
        local playerJob = Bridge:getJob(pid)
        if playerJob and playerJob.name == job then
            TriggerClientEvent('te_staff:announcement', pid, adminName, message, durationMs, T('menu.job_announcement'))
            count = count + 1
        end
    end
    ctx:ok('menu.job_announcement_sent', { count = count })
    ctx:log(nil, message, { job = job })
end })

register('reviveAll', { permission = 'reviveall', run = function(ctx)
    for _, pid in ipairs(GetPlayers()) do MenuActions.revive(pid, ctx.src) end
    ctx:ok('menu.revive_all')
    ctx:log(nil)
end })

register('healAll', { permission = 'healall', run = function(ctx)
    TriggerClientEvent('te_staff:doHeal', -1)
    ctx:ok('menu.heal_all')
    ctx:log(nil)
end })

register('gastankall', { permission = 'gastankall', run = function(ctx)
    for _, pid in ipairs(GetPlayers()) do TriggerClientEvent('te_staff:doGastank', tonumber(pid)) end
    ctx:ok('menu.fuel_all')
    ctx:log(nil)
end })

register('kickall', { permission = 'kickall', run = function(ctx)
    local reason = MenuShared.clampText(ctx.payload.reason, T('menu.kick_all_reason'))
    local kickText = GameTexts.text('KICK_STAFF', { reason = reason, ['staff.name'] = GetPlayerName(ctx.src) })
    local kicked = 0
    for _, pid in ipairs(GetPlayers()) do
        local p = tonumber(pid)
        if p ~= ctx.src then
            DropPlayer(p, kickText)
            kicked = kicked + 1
        end
    end
    ctx:ok('menu.kicked_count', { count = kicked })
    ctx:log(nil, 'kickall: ' .. kicked .. ' players')
end })

--- Clears an area around the admin: server-side the listed kinds, then the client event for the local debris.
local function clearArea(def)
    return function(ctx)
        local radius = MenuShared.clampRadius(ctx.payload.radius, def.radius)
        local deleted = clearEntitiesAround(ctx.src, radius, def.kinds)
        TriggerClientEvent(def.clientEvent, ctx.src, radius)
        ctx:ok(def.message, { count = deleted })
        ctx:log(nil, def.reason, { radius = radius, deleted = deleted })
    end
end

-- only vehicles: props have clearprops, a 50 m object wipe would be a very destructive side effect
register('cleararea', { permission = 'cleararea', run = clearArea({
    radius = 50.0, kinds = { 'vehicle' }, clientEvent = 'te_staff:doClearArea', message = 'menu.area_cleared',
}) })
register('clearvehicles', { permission = 'clearvehicles', run = clearArea({
    radius = 15.0, kinds = { 'vehicle' }, clientEvent = 'te_staff:doClearVehicles', message = 'menu.vehicles_cleared',
    reason = 'clearvehicles',
}) })
register('clearprops', { permission = 'cleararea', run = clearArea({
    radius = 10.0, kinds = { 'object' }, clientEvent = 'te_staff:doClearProps', message = 'menu.props_cleared',
}) })
