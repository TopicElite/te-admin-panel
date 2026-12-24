-- Server: records in memory and sending them to the clients. Map blips, standing NPCs, elevators and
-- the population (pedestrians, traffic) from the database, changed live. Writing happens ONLY through
-- the functions behind the exports (server/exports.lua): each one writes database and memory and sends the changed record
-- to all clients at once (`te_world:client:set`). A write past the resource would stay invisible until
-- the next start.

TeWorld = TeWorld or {}

---@type table<string, table<integer, table>>
TeWorld.Data = { blip = {}, npc = {}, elevator = {} }
-- Until the database answers the clients get 0 %.
TeWorld.Population = { peds = 0, traffic = 0, parked = 0, scenario = 0 }
-- population.enabled (te_world_settings): false = the clients leave density and services alone.
local populationEnabled = false
local loaded = false

function TeWorld.awaitLoaded()
    while not loaded do Wait(100) end
end

--- Name of the actor for logs and updated_by of the records: { name, id } or text.
function TeWorld.actorId(actor)
    return type(actor) == 'table' and tostring(actor.id or actor.name or 'unknown') or tostring(actor or 'unknown')
end

--- What the clients and GetPopulation get: the values plus `enabled`.
function TeWorld.populationPayload()
    local out = {}
    for k, v in pairs(TeWorld.Population) do out[k] = v end
    out.enabled = populationEnabled
    return out
end

--- The population to one player, or to all with -1.
function TeWorld.sendPopulation(target)
    TriggerClientEvent('te_world:client:population', target, TeWorld.populationPayload())
end

--- One changed record to all clients; a missing record means deleted.
function TeWorld.broadcast(kind, id)
    TriggerClientEvent('te_world:client:set', -1, kind, id, TeWorld.Data[kind][id])
end

-- The clients also read the switch from GlobalState: it is there before their first event arrives.
TeWorld.OnSettings(function(summary)
    local changed = populationEnabled ~= summary.population.enabled
    populationEnabled = summary.population.enabled
    GlobalState:set("teWorldPopulationEnabled", populationEnabled, true)
    if changed and loaded then TeWorld.sendPopulation(-1) end
end)

local function reportPopulationControl()
    if not populationEnabled then
        print('[te_world] population control is off: pedestrians, traffic and AI services are left alone.')
    elseif GetConvar('onesync_population', 'true') == 'false' then
        print('^3[te_world] onesync_population is false: no pedestrians and no traffic, whatever is set.^0')
    end
end

CreateThread(function()
    local seeds = TeWorld.createTables()
    if seeds == nil then return end
    TeWorld.InitSettings(seeds)
    TeWorld.Data = TeWorld.loadRecords()
    TeWorld.Population = TeWorld.loadPopulation() or TeWorld.Population
    loaded = true
    TriggerClientEvent('te_world:client:all', -1, TeWorld.Data)
    TeWorld.sendPopulation(-1)
    reportPopulationControl()
end)

-- Everything to one player. Two triggers: the server sends on its own once the character is loaded
-- (te_bridge, any framework), and the client asks when the resource starts (restart of te_world
-- while the server runs). Both are plain events, the same way as every change.
local function sendAll(src)
    CreateThread(function()
        TeWorld.awaitLoaded()
        TriggerClientEvent('te_world:client:all', src, TeWorld.Data)
        TeWorld.sendPopulation(src)
    end)
end

AddEventHandler('te_bridge:characterLoaded', function(src) sendAll(src) end)

-- The client asks once when the resource starts; the answer holds every record, so nobody asks for it in a loop.
local REQUEST_GAP_MS = 5000
local lastRequest = {}

RegisterNetEvent('te_world:server:requestAll', function()
    local src, now = source, GetGameTimer()
    if lastRequest[src] and now - lastRequest[src] < REQUEST_GAP_MS then return end
    lastRequest[src] = now
    sendAll(src)
end)
AddEventHandler('playerDropped', function() lastRequest[source] = nil end)

-- Job of the asking player for the job lock of the elevator floors (te_bridge, any framework).
lib.callback.register('te_world:job', function(src)
    local ok, job = pcall(function() return exports.te_bridge:getJob(src) end)
    if not ok or type(job) ~= 'table' then return nil end
    return { name = job.name, grade = tonumber(job.grade) or 0 }
end)
