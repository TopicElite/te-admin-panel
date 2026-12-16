-- World bridge to te_world (blips, NPCs, elevators, population), built like server/features/jobs.lua:
--   1. web panel: FiveMApiService → te_bridge (/v1/world/*) → worldSave/worldDelete; success = false is ALWAYS a
--      refusal, te_bridge makes it HTTP 409
--   2. in the game (tab "World"): net events with the admin token, right `editworld`; deliberately no deleting there
-- Written only through the exports of te_world: it keeps everything in memory and sends every change to all clients
-- at once; a database write past it would stay invisible until a restart.

local KINDS = {
    blip       = { upsert = 'UpsertBlip',     delete = 'DeleteBlip' },
    npc        = { upsert = 'UpsertNpc',      delete = 'DeleteNpc' },
    elevator   = { upsert = 'UpsertElevator', delete = 'DeleteElevator' },
    population = { upsert = 'SetPopulation', panelOnly = true },
}

-- refusal codes of te_world with a text of their own (world.reason.<code>)
local REASONS = {
    bad_coords = true, bad_model = true, bad_scenario = true, bad_name = true, need_two_floors = true,
    too_many_floors = true, no_stop = true, direct_two_floors = true, bad_jobs = true, not_found = true,
    bad_percent = true, bad_data = true, not_running = true,
}

local NOT_RUNNING = 'not_running'

local function reasonText(reason)
    if REASONS[reason] then return T('world.reason.' .. reason) end
    return tostring(reason)
end

local function teworld(fn, ...)
    if GetResourceState('te_world') ~= 'started' then return nil, NOT_RUNNING end
    local ok, a = pcall(function(...)
        return exports['te_world'][fn](exports['te_world'], ...)
    end, ...)
    if not ok then
        errorPrint("[World] export '%s' failed: %s", fn, tostring(a))
        return nil, NOT_RUNNING
    end
    -- A refusal comes as { error = reason }: an export returns only its first value across resources, so
    -- `nil, reason` would lose the reason.
    if type(a) == 'table' and a.error then return nil, a.error end
    return a
end

local function fail(err)
    return json.encode({ success = false, error = reasonText(err) })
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

-- 1. Web panel (through te_bridge)

--- Creates or changes. p.kind = blip|npc|elevator|population, p.data = JSON of the entry (with id = change)
function worldSave(p)
    local k = KINDS[p and p.kind]
    if not k then return fail('kind must be blip, npc, elevator or population') end
    local data = decode(p.data)
    if not data then return fail('data missing or not JSON') end

    local saved, reason = teworld(k.upsert, data, panelActor(p))
    if not saved then return fail(reason or 'refused') end
    return json.encode({ success = true, id = saved.id })
end

--- Deletes. p.kind, p.id
function worldDelete(p)
    local k = KINDS[p and p.kind]
    local id = tonumber(p and p.id)
    if not k or not k.delete or not id then return fail('kind and id are required') end

    local ok, reason = teworld(k.delete, id, panelActor(p))
    if ok ~= true then return fail(reason or 'refused') end
    return json.encode({ success = true })
end

-- 2. In the game (tab "World"), token and right `editworld`

local function ingameActor(src, session)
    return {
        name = ('te_staff: %s'):format(GetPlayerName(src) or tostring(src)),
        id   = ('discord:%s'):format(tostring(session.discordId)),
    }
end

local function result(src, payload) TriggerClientEvent('te_staff:worldResult', src, payload) end

local function editorSession(src, token, event, dataEvent)
    local session = MenuShared.session(src, token, event)
    if not session then return nil end
    if not HasPermission(session, 'editworld') then
        local noDuty = IsDutyMissing(session, 'editworld')
        local text = noDuty and T('menu.not_on_duty') or T('world.no_right')
        -- a loading call gets the refusal as its data, so the tab shows it in place of "Loading"
        if dataEvent then
            TriggerClientEvent(dataEvent, src, { error = text, noDuty = noDuty or nil })
        else
            result(src, { ok = false, error = text })
        end
        return nil
    end
    return session
end

local function myPosition(src)
    local ped = GetPlayerPed(src)
    if not ped or ped == 0 then return nil end
    local c = GetEntityCoords(ped)
    -- body height (middle of the ped) like te_jobs: NPCs stand 1 m lower on the ground, elevator floors are the
    -- spot where one stands and arrives
    return { x = c.x, y = c.y, z = c.z, heading = GetEntityHeading(ped) }
end

local function sendData(src)
    local all, err = teworld('GetAll')
    TriggerClientEvent('te_staff:worldData', src, all or { error = err and reasonText(err) or T('world.nothing') })
end

RegisterNetEvent('te_staff:worldData', function(token)
    local src = source
    if not editorSession(src, token, 'worldData', 'te_staff:worldData') then return end
    sendData(src)
end)

--- Saves. here = true: position (for NPCs also heading) read by the server, not sent by the client. For elevators
--- hereFloor tells which floor (index, 1 = first; #floors+1 = new floor) gets the own position.
RegisterNetEvent('te_staff:worldSave', function(token, kind, data, here, hereFloor)
    local src = source
    local session = editorSession(src, token, 'worldSave')
    local k = KINDS[kind]
    if not session or not k or k.panelOnly or type(data) ~= 'table' then return end

    if here then
        local pos = myPosition(src)
        if not pos then return end
        if kind == 'elevator' then
            local i = tonumber(hereFloor)
            data.floors = type(data.floors) == 'table' and data.floors or {}
            if not i or i < 1 or i > #data.floors + 1 then return end
            data.floors[i] = data.floors[i] or { label = T('world.floor', { number = i }) }
            data.floors[i].x, data.floors[i].y, data.floors[i].z = pos.x, pos.y, pos.z
            data.floors[i].heading = pos.heading
        else
            data.x, data.y, data.z = pos.x, pos.y, pos.z
            if kind == 'npc' then data.heading = pos.heading end
        end
    end

    local saved, reason = teworld(k.upsert, data, ingameActor(src, session))
    if saved then
        MenuShared.logEditor(session, 'world', 'worldSave', {
            kind = kind, id = type(saved) == 'table' and saved.id or nil,
            label = type(data.label) == 'string' and MenuShared.clampText(data.label) or nil,
        })
    end
    result(src, saved and { ok = true, message = T('world.saved.' .. kind), kind = kind, id = saved.id }
        or { ok = false, error = T('jobs.refused_because', { reason = reasonText(reason) }) })
    sendData(src)
end)

-- Logged like the quick menu teleport (mode = world); carried out by the client so noclip and vehicle come along
-- (like jobGoto in jobs.lua).
RegisterNetEvent('te_staff:worldGoto', function(token, x, y, z)
    local src = source
    local session = editorSession(src, token, 'worldGoto')
    if not session then return end
    x, y, z = tonumber(x), tonumber(y), tonumber(z)
    if not (x and y and z) or x ~= x or y ~= y or z ~= z then return end   -- missing / NaN
    TriggerClientEvent('te_staff:doTeleport', src, x, y, z + 0.5, 'world')
    MenuShared.logAction(session, 'teleport', nil, ('%.1f, %.1f, %.1f'):format(x, y, z), { mode = 'world' })
end)
