-- Write paths and exports (panel, other resources; server/admin.lua uses the same functions for the editor in the
-- game). The caller checks permissions.

local actorId = TeWorld.actorId

local function list(kind)
    local out = {}
    for _, v in pairs(TeWorld.Data[kind]) do out[#out + 1] = v end
    table.sort(out, function(a, b) return a.id < b.id end)
    return out
end

--- All records as lists plus the population.
function TeWorld.getAll()
    TeWorld.awaitLoaded()
    return { blips = list('blip'), npcs = list('npc'), elevators = list('elevator'), population = TeWorld.populationPayload() }
end

--- updated_by of the population row prefers the name of the actor, cut to the column.
local function populationActor(actor)
    if type(actor) == 'table' then return tostring(actor.name or actor.id or 'unknown'):sub(1, 100) end
    return actorId(actor)
end

---@return table|nil values, string|nil reason
function TeWorld.setPopulation(input, actor)
    if type(input) ~= 'table' then return nil, 'bad_data' end
    TeWorld.awaitLoaded()
    local v, reason = TeWorldClean.population(input)
    if not v then return nil, reason end
    TeWorld.savePopulation(v, populationActor(actor))
    TeWorld.Population = v
    TeWorld.sendPopulation(-1)
    print(('[te_world] population: pedestrians %d %%, traffic %d %%, parked %d %%, scenario %d %% (%s)')
        :format(v.peds, v.traffic, v.parked, v.scenario, actorId(actor)))
    v.id = 1
    return v
end

---@return table|nil value, string|nil reason
function TeWorld.upsert(kind, input, actor)
    if type(input) ~= 'table' then return nil, 'bad_data' end
    TeWorld.awaitLoaded()
    local records = TeWorld.Data[kind]
    local id = tonumber(input.id)
    if id and not records[id] then return nil, 'not_found' end
    local v, reason = TeWorldClean[kind](input)
    if not v then return nil, reason end
    v.id = TeWorld.writeRecord(kind, v, actorId(actor), id)
    records[v.id] = v
    TeWorld.broadcast(kind, v.id)
    return v
end

---@return boolean done, string|nil reason
function TeWorld.delete(kind, id, actor)
    id = tonumber(id)
    local records = TeWorld.Data[kind]
    if not id or not records[id] then return false, 'not_found' end
    TeWorld.deleteRecord(kind, id)
    print(('[te_world] %s %d deleted by %s'):format(kind, id, actorId(actor)))
    records[id] = nil
    TeWorld.broadcast(kind, id)
    return true
end

-- ⚠️ An export across resources returns only the FIRST value. A `nil, reason` would arrive as nil
-- without a reason, so a refusal is `{ error = reason }`.
local function exported(fn)
    return function(...)
        local v, reason = fn(...)
        if not v then return { error = reason or 'bad_data' } end
        return v
    end
end

local function upsertOf(kind)
    return exported(function(v, actor) return TeWorld.upsert(kind, v, actor) end)
end

local function deleteOf(kind)
    return exported(function(id, actor) return TeWorld.delete(kind, id, actor) end)
end

exports('GetAll', TeWorld.getAll)
exports('UpsertBlip', upsertOf('blip'))
exports('DeleteBlip', deleteOf('blip'))
exports('UpsertNpc', upsertOf('npc'))
exports('DeleteNpc', deleteOf('npc'))
exports('UpsertElevator', upsertOf('elevator'))
exports('DeleteElevator', deleteOf('elevator'))
exports('GetPopulation', function()
    TeWorld.awaitLoaded()
    return TeWorld.populationPayload()
end)
exports('SetPopulation', exported(TeWorld.setPopulation))
