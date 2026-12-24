-- Client: standing NPCs. Decoration: frozen, invincible, they react to nothing. Interactions with them belong to other
-- resources (a target script on model or position).
--
-- An NPC is spawned only nearby (lib.points, setting npcSpawnDistance), so not every client keeps all
-- NPCs of the map. The stored height is body height (what "set here" in the editor gives); the ped
-- stands 1 m lower on the ground.

local SPAWN_DIST = tonumber(Config.npcSpawnDistance) or 120.0
local entries = {}   -- [id] = { point, ped }

local function despawn(e)
    if e.ped and DoesEntityExist(e.ped) then DeleteEntity(e.ped) end
    e.ped = nil
end

local function spawn(e, n)
    if e.ped or e.spawning then return end
    e.spawning = true
    local model = joaat(n.model)
    local ok = pcall(lib.requestModel, model, 10000)
    e.spawning = nil
    if not ok or entries[n.id] ~= e or e.ped then return end
    local ped = CreatePed(4, model, n.x + 0.0, n.y + 0.0, n.z - 1.0, n.heading + 0.0, false, true)
    SetModelAsNoLongerNeeded(model)
    FreezeEntityPosition(ped, true)
    SetEntityInvincible(ped, true)
    SetBlockingOfNonTemporaryEvents(ped, true)
    if n.scenario and n.scenario ~= '' then TaskStartScenarioInPlace(ped, n.scenario, 0, true) end
    e.ped = ped
end

local function remove(id)
    local e = entries[id]
    if not e then return end
    entries[id] = nil
    if e.point then e.point:remove() end
    despawn(e)
end

World.on('npc', function(id, n)
    remove(id)
    if not n or not n.enabled then return end
    local e = {}
    entries[id] = e
    e.point = lib.points.new({
        coords = vec3(n.x, n.y, n.z),
        distance = SPAWN_DIST,
        -- Own thread: lib.requestModel waits; inside onEnter the loop of lib.points would pause.
        onEnter = function() CreateThread(function() spawn(e, n) end) end,
        onExit = function() despawn(e) end,
    })
end)

AddEventHandler('onResourceStop', function(resource)
    if resource ~= GetCurrentResourceName() then return end
    for _, e in pairs(entries) do despawn(e) end
end)
