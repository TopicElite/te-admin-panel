-- World bridge to te_world (blips, NPCs, elevators, population) for the web panel: FiveMApiService → te_bridge
-- (/v1/world/*) → worldSave/worldDelete; success = false is ALWAYS a refusal, te_bridge makes it HTTP 409. The editor
-- in the game is te_world's own (admin tool te_world:world, right `editworld`: server/features/admintools.lua).
-- Written only through the exports of te_world: it keeps everything in memory and sends every change to all clients
-- at once; a database write past it would stay invisible until a restart.

local KINDS = {
    blip       = { upsert = 'UpsertBlip',     delete = 'DeleteBlip' },
    npc        = { upsert = 'UpsertNpc',      delete = 'DeleteNpc' },
    elevator   = { upsert = 'UpsertElevator', delete = 'DeleteElevator' },
    population = { upsert = 'SetPopulation' },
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
