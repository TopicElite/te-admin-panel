-- Editor in the game (web/, client/admin.lua): commands world and worldpopulation, both also admin tools of te_bridge
-- (hub /teadmin, Staff Center of te_staff). Every callback checks the right again and writes through the same functions
-- as the exports (server/exports.lua), so checks, storing and sending exist once. Every change is a team action.
--
-- Rights: blips, NPCs, elevators = command.world (or a staff right te_bridge lets count); deleting = command.world
-- itself, never a staff right; population = command.worldpopulation.

local EDITOR = { tool = 'world', ace = 'command.world' }
local POPULATION = { tool = 'population', ace = 'command.worldpopulation' }
local GAP_MS = { read = 400, write = 400, teleport = 1000 }
local MAP_XY, Z_MIN, Z_MAX = 12000.0, -1000.0, 2000.0

-- TE.aceAllowed refuses an ACE every player holds (a command registered without restriction opens command.<name>)
local function hasAce(src, ace)
    return TE.aceAllowed ~= nil and TE.aceAllowed(src, ace)
end

local function allowed(src, right)
    if type(src) ~= 'number' or src <= 0 then return false end
    return TE.admin.allowed(src, right.tool, right.ace)
end

local function mayDelete(src)
    return type(src) == 'number' and src > 0 and hasAce(src, EDITOR.ace)
end

local lastCall = {}

--- One call per kind and gap; the clock does not move on a refused call.
local function tooFast(src, kind)
    local mine = lastCall[src] or {}
    lastCall[src] = mine
    local now = GetGameTimer()
    if mine[kind] and now - mine[kind] < GAP_MS[kind] then return true end
    mine[kind] = now
    return false
end

AddEventHandler('playerDropped', function() lastCall[source] = nil end)

local function refuse(code) return { ok = false, code = code or 'generic' } end

--- Wraps a callback: right first, then the gap. → the refusal or the answer of fn.
local function guarded(name, may, kind, fn)
    TE.callback.register(name, function(src, ...)
        if not may(src) then return refuse('not_allowed') end
        if tooFast(src, kind) then return refuse('too_fast') end
        return fn(src, ...)
    end)
end

local function mayEdit(src) return allowed(src, EDITOR) end
local function mayPopulation(src) return allowed(src, POPULATION) end
local function mayOpen(src) return mayEdit(src) or mayPopulation(src) end

--- Who lands in updated_by: the records keep the id, the population row the name.
local function actorOf(src)
    local name = GetPlayerName(src) or tostring(src)
    return { name = ('te_world: %s'):format(name):sub(1, 100), id = GetPlayerIdentifierByType(tostring(src), 'discord') or name }
end

--- Team action for the panel and the log script, the same entry the editors of te_staff write.
local function record(src, action, details)
    local data = { menuAction = action, adminName = GetPlayerName(src) }
    for k, v in pairs(details or {}) do data[k] = v end
    pcall(function()
        exports.te_bridge:log('ic_admin_editor', 'info', src, data, { category = 'world', team = { category = 'world' } })
    end)
end

local function populationState()
    TeWorld.awaitLoaded()
    local state = TeWorld.populationPayload()
    -- the value now; it only took effect if it was set like this at the server start
    state.oneSync = GetConvar('onesync_population', 'true') ~= 'false'
    return state
end

--- What the editor shows: only the parts the player may change.
local function stateFor(src)
    local rights = { edit = mayEdit(src), delete = mayDelete(src), population = mayPopulation(src) }
    local data = { rights = rights, deleteAce = EDITOR.ace }
    if rights.edit then
        local all = TeWorld.getAll()
        data.lists = { blip = all.blips, npc = all.npcs, elevator = all.elevators }
    end
    if rights.population then data.population = populationState() end
    return data
end

guarded('adminData', mayOpen, 'read', function(src)
    return { ok = true, data = stateFor(src) }
end)

local function labelOf(kind, v)
    local label = kind == 'blip' and v.title or kind == 'npc' and v.label or v.name
    return label ~= '' and label or v.model
end

guarded('adminSave', mayEdit, 'write', function(src, kind, input)
    if not TeWorld.TABLES[kind] then return refuse('bad_data') end
    local saved, reason = TeWorld.upsert(kind, input, actorOf(src))
    if not saved then return refuse(reason) end
    record(src, 'worldSave', { kind = kind, id = saved.id, label = labelOf(kind, saved), created = tonumber(input.id) == nil })
    return { ok = true, id = saved.id, data = stateFor(src) }
end)

guarded('adminDelete', mayDelete, 'write', function(src, kind, id)
    if not TeWorld.TABLES[kind] then return refuse('bad_data') end
    TeWorld.awaitLoaded()
    local before = TeWorld.Data[kind][tonumber(id)]
    local done, reason = TeWorld.delete(kind, id, actorOf(src))
    if not done then return refuse(reason) end
    record(src, 'worldDelete', { kind = kind, id = tonumber(id), label = labelOf(kind, before) })
    return { ok = true, data = stateFor(src) }
end)

local function onMap(v, min, max)
    v = tonumber(v)
    return v and v == v and v >= min and v <= max and v + 0.0 or nil
end

-- The client carries it out: the server neither fades nor waits for the collision.
guarded('adminTeleport', mayEdit, 'teleport', function(src, x, y, z)
    x, y, z = onMap(x, -MAP_XY, MAP_XY), onMap(y, -MAP_XY, MAP_XY), onMap(z, Z_MIN, Z_MAX)
    if not (x and y and z) then return refuse('bad_coords') end
    record(src, 'teleport', { mode = 'world', reason = ('%.1f, %.1f, %.1f'):format(x, y, z) })
    return { ok = true, x = x, y = y, z = z }
end)

--- One line for the log: values, then the switches that are on.
local function summary(v)
    local on = {}
    for name in pairs(TeWorldClean.SWITCHES) do
        if v[name] then on[#on + 1] = name end
    end
    table.sort(on)
    return ('pedestrians %d %%, traffic %d %%, parked %d %%, scenario %d %%%s'):format(v.peds, v.traffic, v.parked,
        v.scenario, #on > 0 and (', on: ' .. table.concat(on, ', ')) or '')
end

guarded('adminPopulation', mayPopulation, 'write', function(src, input)
    TeWorld.awaitLoaded()
    local before = summary(TeWorld.Population)
    local saved, reason = TeWorld.setPopulation(input, actorOf(src))
    if not saved then return refuse(reason) end
    record(src, 'worldPopulation', { before = before, after = summary(saved) })
    return { ok = true, data = stateFor(src) }
end)

guarded('adminPopulationControl', mayPopulation, 'write', function(src, enabled)
    if type(enabled) ~= 'boolean' then return refuse('bad_data') end
    local done, reason = TeWorld.setPanelValue('population.enabled', enabled, actorOf(src).name)
    if not done then return refuse(reason) end
    record(src, 'worldPopulationControl', { enabled = enabled })
    return { ok = true, data = stateFor(src) }
end)

local OPEN_EDITOR, OPEN_POPULATION = 'te_world:client:openEditor', 'te_world:client:openPopulation'

TE.command('world', { restricted = true }, function(src)
    if src == 0 then return print('[te_world] the editor opens in the game only') end
    if mayEdit(src) then TriggerClientEvent(OPEN_EDITOR, src) end
end)

TE.command('worldpopulation', { restricted = true }, function(src)
    if src == 0 then return print('[te_world] the editor opens in the game only') end
    if mayPopulation(src) then TriggerClientEvent(OPEN_POPULATION, src) end
end)

TE.admin.register({
    id = EDITOR.tool,
    label = { en = 'World', de = 'Welt' },
    description = { en = 'Map blips, NPCs and elevators', de = 'Karten-Blips, NPCs und Fahrstühle' },
    icon = 'pin',
    order = 10,
    ace = EDITOR.ace,
    staffRight = type(Config.staffRight) == 'string' and Config.staffRight ~= '' and Config.staffRight or nil,
    open = { event = OPEN_EDITOR },
    page = 'web/index.html',
})
TE.admin.register({
    id = POPULATION.tool,
    label = { en = 'Population', de = 'Bevölkerung' },
    description = { en = 'Pedestrians, traffic and AI services', de = 'Fußgänger, Verkehr und KI-Dienste' },
    icon = 'people',
    order = 20,
    ace = POPULATION.ace,
    open = { event = OPEN_POPULATION },
    page = 'web/index.html',
})
