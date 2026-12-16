-- Interaction points of other resources (stashes and cloakrooms of te_jobs, elevator stops of
-- te_world …). Client exports:
--   addTargetPoint(key, coords, options)   options = { { name, icon, label, distance?, canInteract?, onSelect } }
--   removeTargetPoint(key), removeTargetPoints(prefix)
--   addTargetEntity(entity, options), removeTargetEntity(entity)        an entity of the caller (a ped, a prop)
--   addTargetModels(key, models, options), removeTargetModels(key)     every ped/object/vehicle of these models
--   addTargetVehicles(key, options), removeTargetVehicles(key)         every vehicle; option `bones` limits ox_target
-- For entities, models and vehicles canInteract(entity) and onSelect(entity) get the entity.
-- Keys belong to the calling resource; its points go when it stops. A point with the same key is
-- replaced, so nothing stays twice after a rebuild.
--
-- A target script only checks the spot where the view hits a SURFACE. The points sit at body height in
-- free space; a zone there is never hit (the ray goes through and lands on the wall), and a zone on the
-- floor makes players aim at the floor. So a provider gets an invisible object exactly at the point (the
-- player aims at the marker drawn there and the script reports the object). It is created only nearby
-- and does not block the player. Without a target script the fallback `prompt` shows a help text with
-- the key E within reach of the point.

Integrations.area("target", {
    side = "client",
    required = { "addEntity", "removeEntity" },
    optional = { "addModels", "removeModels", "addVehicles", "removeVehicles" },
    fallback = "prompt",
})

Target = {}

Target.DEFAULT_DISTANCE = 2.0
Target.SPAWN_DISTANCE = 25.0

--- Options as every provider gets them; nil when none is usable. Global for the tests.
function Target_cleanOptions(options)
    if type(options) ~= "table" then return nil end
    local out = {}
    for _, o in ipairs(options) do
        if type(o) == "table" and o.onSelect ~= nil and type(o.label) == "string" and o.label ~= "" then
            out[#out + 1] = {
                name = type(o.name) == "string" and o.name or nil,
                icon = type(o.icon) == "string" and o.icon or nil,
                label = o.label,
                distance = tonumber(o.distance) or Target.DEFAULT_DISTANCE,
                canInteract = o.canInteract,
                onSelect = o.onSelect,
                bones = type(o.bones) == "table" and o.bones or nil,
            }
        end
    end
    return #out > 0 and out or nil
end

--- The options in the form of qb-target: { options = { … }, distance = largest distance }.
function Target_toQbTarget(options)
    local list, distance = {}, 0
    for _, o in ipairs(options) do
        list[#list + 1] = { icon = o.icon, label = o.label,
            canInteract = o.canInteract and function(entity) return o.canInteract(entity) ~= false end or nil,
            action = function(entity) o.onSelect(entity) end }
        if o.distance > distance then distance = o.distance end
    end
    return { options = list, distance = distance }
end

--- The options in the form of ox_target: onSelect gets the entity, not ox_target's data table. `prefix`
--- makes the names unique per caller (removing by name). Global for the tests.
function Target_toOx(options, prefix)
    local list = {}
    for i, o in ipairs(options) do
        list[#list + 1] = {
            name = prefix and (prefix .. ":" .. i) or o.name, icon = o.icon, label = o.label, distance = o.distance,
            bones = o.bones,
            canInteract = o.canInteract and function(entity) return o.canInteract(entity) ~= false end or nil,
            onSelect = function(data) o.onSelect(type(data) == "table" and data.entity or data) end,
        }
    end
    return list
end

local function optionNames(options, prefix)
    local names = {}
    for i = 1, #options do names[i] = prefix .. ":" .. i end
    return names
end

local function qbLabels(options)
    local labels = {}
    for i, o in ipairs(options) do labels[i] = o.label end
    return labels
end

--- The option the prompt offers at `distance` from the point: the first one in reach whose
--- canInteract allows it; nil when none.
function Target_promptOption(options, distance, entity)
    for _, o in ipairs(options) do
        if distance <= o.distance and (o.canInteract == nil or o.canInteract(entity) ~= false) then return o end
    end
    return nil
end

-- ---- timing and the grid (pure Lua, global for the tests) ----
-- The client loop must not run every frame while idle: it waits as long as the player needs at least to
-- reach the next threshold (spawn distance of an object, reach of a prompt, pass-through distance), and it
-- only looks at points in the grid cells around the player.

Target.GRID_CELL = 50.0       -- metres; must be larger than SPAWN_DISTANCE
Target.PASS_DISTANCE = 3.0    -- within this the own ped and vehicle are kept from colliding with the object
Target.MAX_WAIT_MS = 500
Target.MIN_SPEED = 8.0        -- m/s assumed at least (a sprint is about 7)

--- Milliseconds to wait when the closest threshold is `gap` metres away and the player moves at `speed` m/s:
--- half the time needed to get there (safety), 0 when already there, at most MAX_WAIT_MS.
function Target_nextWait(gap, speed)
    if not gap or gap <= 0 then return 0 end
    speed = math.max(tonumber(speed) or 0, Target.MIN_SPEED)
    return math.min(math.floor(gap / speed * 500), Target.MAX_WAIT_MS)
end

function Target_cell(x, y)
    return math.floor(x / Target.GRID_CELL), math.floor(y / Target.GRID_CELL)
end

--- Adds an entry with .coords to grid ([cx][cy] = { [entry] = true }).
function Target_gridAdd(grid, entry)
    local cx, cy = Target_cell(entry.coords.x, entry.coords.y)
    grid[cx] = grid[cx] or {}
    grid[cx][cy] = grid[cx][cy] or {}
    grid[cx][cy][entry] = true
end

function Target_gridRemove(grid, entry)
    local cx, cy = Target_cell(entry.coords.x, entry.coords.y)
    local column = grid[cx]
    local cell = column and column[cy]
    if not cell then return end
    cell[entry] = nil
    if next(cell) == nil then column[cy] = nil end
    if next(column) == nil then grid[cx] = nil end
end

--- Calls fn(entry) for every entry in the 3 x 3 cells around x, y. Everything outside is at least
--- GRID_CELL metres away.
function Target_gridEach(grid, x, y, fn)
    local cx, cy = Target_cell(x, y)
    for i = cx - 1, cx + 1 do
        local column = grid[i]
        if column then
            for j = cy - 1, cy + 1 do
                local cell = column[j]
                if cell then for entry in pairs(cell) do fn(entry) end end
            end
        end
    end
end

Integrations.provide("target", {
    id = "ox_target",
    resources = { "ox_target" },
    addEntity = function(entity, options) exports.ox_target:addLocalEntity(entity, Target_toOx(options)) end,
    removeEntity = function(entity) exports.ox_target:removeLocalEntity(entity) end,
    addModels = function(models, options, prefix) exports.ox_target:addModel(models, Target_toOx(options, prefix)) end,
    removeModels = function(models, options, prefix) exports.ox_target:removeModel(models, optionNames(options, prefix)) end,
    addVehicles = function(options, prefix) exports.ox_target:addGlobalVehicle(Target_toOx(options, prefix)) end,
    removeVehicles = function(options, prefix) exports.ox_target:removeGlobalVehicle(optionNames(options, prefix)) end,
})

Integrations.provide("target", {
    id = "qb-target",
    resources = { "qb-target" },
    addEntity = function(entity, options) exports["qb-target"]:AddTargetEntity(entity, Target_toQbTarget(options)) end,
    removeEntity = function(entity) exports["qb-target"]:RemoveTargetEntity(entity) end,
    addModels = function(models, options) exports["qb-target"]:AddTargetModel(models, Target_toQbTarget(options)) end,
    removeModels = function(models, options) exports["qb-target"]:RemoveTargetModel(models, qbLabels(options)) end,
    addVehicles = function(options) exports["qb-target"]:AddGlobalVehicle(Target_toQbTarget(options)) end,
    removeVehicles = function(options) exports["qb-target"]:RemoveGlobalVehicle(qbLabels(options)) end,
})

-- No object: the client part below draws the help text itself.
Integrations.provide("target", {
    id = "prompt",
    prompt = true,
    addEntity = function() end,
    removeEntity = function() end,
})

if Integrations.IS_SERVER then return end

-- Client: the points, their objects and the prompt.

local MODEL_NAME = "prop_cs_cardbox_01"
local MODEL_TIMEOUT_MS = 5000
local IDLE_CHECK_MS = 500   -- groups: entity pools are searched at most this often
local KEY_INTERACT = 38   -- E (INPUT_PICKUP)

local points = {}   -- [owner .. "|" .. key] = { owner, key, coords, options, reach, entity?, provider? }
local grid = {}     -- the points by grid cell (Target_gridAdd)
local spawned = {}  -- [point] = true while it has an object (also outside the cells around the player)
local dirty = true  -- entities or groups changed: hand them to the target script again
local SYNC_EVERY_MS = 2000
local IN_REACH_IDLE_MS = 100   -- in reach of a prompt whose canInteract refuses   -- entities that no longer exist are dropped this often

local function ownerOf()
    return GetInvokingResource() or GetCurrentResourceName()
end

-- The model stays loaded while an object stands (and is requested ahead, see preloadModel): loading and
-- releasing it for every point made the first frame at a point the most expensive one.
local MODEL   -- joaat(MODEL_NAME), read on first use
local function boxModel()
    MODEL = MODEL or joaat(MODEL_NAME)
    return MODEL
end
local PRELOAD_DISTANCE = 50.0   -- metres; ahead of Target.SPAWN_DISTANCE, so spawn() finds the model ready
local modelHeld = false

--- Asks for the model without waiting (RequestModel only queues it); once per approach.
local function preloadModel()
    if modelHeld then return end
    modelHeld = true
    RequestModel(boxModel())
end

local function releaseModel()
    if not modelHeld or next(spawned) then return end
    modelHeld = false
    SetModelAsNoLongerNeeded(boxModel())
end

local function loadModel(model)
    if HasModelLoaded(model) then return true end
    RequestModel(model)
    local deadline = GetGameTimer() + MODEL_TIMEOUT_MS
    while not HasModelLoaded(model) do
        if GetGameTimer() > deadline then return false end
        Wait(0)
    end
    return true
end

--- The invisible object at the point, handed to the target script.
local function spawn(p, provider)
    if p.entity or p.spawning then return end
    p.spawning = true
    local hash = boxModel()
    modelHeld = true
    local loaded = loadModel(hash)
    p.spawning = nil
    if not loaded or points[p.id] ~= p or p.entity then return end   -- removed meanwhile or already there

    -- The middle of the object on the point (the origin of the model is at the bottom).
    local min, max = GetModelDimensions(hash)
    local c = p.coords
    local obj = CreateObjectNoOffset(hash, c.x, c.y, c.z - (min.z + max.z) / 2, false, false, false)
    SetEntityAlpha(obj, 0, false)
    FreezeEntityPosition(obj, true)
    SetEntityInvincible(obj, true)
    SetEntityCollision(obj, true, true)   -- without collision the view never hits the object

    p.entity, p.provider = obj, provider
    spawned[p] = true
    local ok, err = pcall(provider.addEntity, obj, p.options)
    if not ok then print(("^3[te_bridge] target %s: %s^0"):format(provider.id, tostring(err))) end
end

local function despawn(p)
    local obj, provider = p.entity, p.provider
    p.entity, p.provider = nil, nil
    spawned[p] = nil
    if not obj then return end
    if provider then pcall(provider.removeEntity, obj) end
    if DoesEntityExist(obj) then DeleteEntity(obj) end
    releaseModel()
end

local function remove(id)
    local p = points[id]
    if not p then return end
    points[id] = nil
    Target_gridRemove(grid, p)
    despawn(p)
end

local function showPrompt(option, entity)
    BeginTextCommandDisplayHelp("STRING")
    AddTextComponentSubstringPlayerName("~INPUT_PICKUP~ " .. option.label)
    EndTextCommandDisplayHelp(0, false, true, -1)
    if IsControlJustReleased(0, KEY_INTERACT) then option.onSelect(entity) end
end

--- Walking through: no collision with the own ped or vehicle; the ray of the target script still hits.
local function passThrough(obj, ped, vehicle)
    SetEntityNoCollisionEntity(obj, ped, true)
    SetEntityNoCollisionEntity(ped, obj, true)
    if vehicle ~= 0 then SetEntityNoCollisionEntity(vehicle, obj, true) end
end

-- ---- entities, models and vehicles of other resources ----

local entities = {}   -- [entity] = { owner, options, provider? }
local groups = {}     -- [owner .. "|" .. key] = { owner, prefix, kind = "models"|"vehicles", models?, modelSet?, options, provider?, near?, nearAt? }

local ADD = { models = "addModels", vehicles = "addVehicles" }

local function largestDistance(options)
    local d = 0
    for _, o in ipairs(options) do if o.distance > d then d = o.distance end end
    return d
end

local function detachEntity(entity, e)
    if e.provider then pcall(e.provider.removeEntity, entity) end
    e.provider = nil
end

local function detachGroup(g)
    local provider = g.provider
    g.provider = nil
    if not provider then return end
    if g.kind == "models" then pcall(provider.removeModels, g.models, g.options, g.prefix)
    else pcall(provider.removeVehicles, g.options, g.prefix) end
end

--- Hands entities and groups to the target script in use (again after it changed). A group whose script
--- cannot take it stays with the prompt.
local function sync(provider)
    local usable = provider and not provider.prompt and provider or nil
    for entity, e in pairs(entities) do
        if not DoesEntityExist(entity) then
            detachEntity(entity, e)
            entities[entity] = nil
        elseif e.provider ~= usable then
            detachEntity(entity, e)
            if usable then
                local ok, err = pcall(usable.addEntity, entity, e.options)
                if ok then e.provider = usable else print(("^3[te_bridge] target %s: %s^0"):format(usable.id, tostring(err))) end
            end
        end
    end
    for _, g in pairs(groups) do
        local wanted = usable and usable[ADD[g.kind]] and usable or nil
        if g.provider ~= wanted then
            detachGroup(g)
            if wanted then
                local ok, err
                if g.kind == "models" then ok, err = pcall(wanted.addModels, g.models, g.options, g.prefix)
                else ok, err = pcall(wanted.addVehicles, g.options, g.prefix) end
                if ok then g.provider = wanted else print(("^3[te_bridge] target %s: %s^0"):format(wanted.id, tostring(err))) end
            end
        end
    end
end

--- The closest entity of a group within its reach; pools are searched at most every IDLE_CHECK_MS.
local function nearestOfGroup(g, here, now)
    if g.nearAt and now - g.nearAt < IDLE_CHECK_MS then return g.near end
    g.nearAt = now
    local reach = largestDistance(g.options) + 1.0
    local best, bestDistance = nil, nil
    local pools = g.kind == "vehicles" and { "CVehicle" } or { "CPed", "CObject", "CVehicle" }
    for _, pool in ipairs(pools) do
        for _, entity in ipairs(GetGamePool(pool)) do
            if g.kind == "vehicles" or g.modelSet[GetEntityModel(entity)] then
                local d = #(here - GetEntityCoords(entity))
                if d <= reach and (not bestDistance or d < bestDistance) then best, bestDistance = entity, d end
            end
        end
    end
    g.near = best
    return best
end

local syncedProvider, syncedAt = false, 0

--- One round: objects in and out of range, prompt for the closest point or entity. → ms until the next round
local function tick()
    local provider = Integrations.get("target")
    local now = GetGameTimer()
    if dirty or provider ~= syncedProvider or now - syncedAt >= SYNC_EVERY_MS then
        sync(provider)
        dirty, syncedProvider, syncedAt = false, provider, now
    end
    local realTarget = provider and not provider.prompt
    local ped = PlayerPedId()
    local here = GetEntityCoords(ped)
    local vehicle = GetVehiclePedIsIn(ped, false)
    -- nothing in the cells around the player: the next point is at least this far from any threshold
    local gap = Target.GRID_CELL - Target.SPAWN_DISTANCE
    local everyFrame = false   -- an object close enough to keep the collision off
    local closest, closestDistance, closestEntity = nil, nil, nil
    local function candidate(options, reach, distance, entity)
        if distance - reach < gap then gap = distance - reach end
        if not closestDistance or distance < closestDistance then
            closest, closestDistance, closestEntity = options, distance, entity
        end
    end

    -- objects of a changed target script, or of points the player left
    for p in pairs(spawned) do
        if p.provider ~= provider or #(here - p.coords) > Target.SPAWN_DISTANCE then despawn(p) end
    end
    local nearModel = false   -- a point within PRELOAD_DISTANCE keeps the model requested
    Target_gridEach(grid, here.x, here.y, function(p)
        local distance = #(here - p.coords)
        if realTarget then
            if distance <= PRELOAD_DISTANCE then nearModel = true end
            if p.entity then
                if distance <= Target.PASS_DISTANCE then
                    passThrough(p.entity, ped, vehicle)
                    everyFrame = true
                elseif distance - Target.PASS_DISTANCE < gap then
                    gap = distance - Target.PASS_DISTANCE
                end
            elseif distance <= Target.SPAWN_DISTANCE then
                if not p.spawning then CreateThread(function() spawn(p, provider) end) end
            else
                if distance <= PRELOAD_DISTANCE then preloadModel() end
                if distance - Target.SPAWN_DISTANCE < gap then gap = distance - Target.SPAWN_DISTANCE end
            end
        else
            candidate(p.options, p.reach, distance, nil)
        end
    end)
    if not nearModel then releaseModel() end   -- only once no object stands any more
    for entity, e in pairs(entities) do
        if not e.provider then candidate(e.options, e.reach, #(here - GetEntityCoords(entity)), entity) end
    end
    for _, g in pairs(groups) do
        if not g.provider then
            local entity = nearestOfGroup(g, here, now)
            if entity and DoesEntityExist(entity) then
                candidate(g.options, g.reach, #(here - GetEntityCoords(entity)), entity)
            end
        end
    end
    local option = closest and Target_promptOption(closest, closestDistance, closestEntity)
    if option then showPrompt(option, closestEntity) end
    if option or everyFrame then return 0 end
    -- in reach, but canInteract says no: ask again soon, not every frame
    if gap <= 0 then return IN_REACH_IDLE_MS end
    return Target_nextWait(gap, GetEntitySpeed(vehicle ~= 0 and vehicle or ped))
end

CreateThread(function()
    while true do
        Wait(tick())
    end
end)

exports("addTargetPoint", function(key, coords, options)
    options = Target_cleanOptions(options)
    if type(key) ~= "string" or not coords or not options then return false end
    local owner = ownerOf()
    local id = owner .. "|" .. key
    remove(id)
    local p = { id = id, owner = owner, key = key, coords = vector3(coords.x, coords.y, coords.z), options = options,
        reach = largestDistance(options) }
    points[id] = p
    Target_gridAdd(grid, p)
    return true
end)

exports("removeTargetPoint", function(key)
    remove(ownerOf() .. "|" .. tostring(key))
end)

exports("removeTargetPoints", function(prefix)
    local owner = ownerOf()
    for id, p in pairs(points) do
        if p.owner == owner and p.key:sub(1, #prefix) == prefix then remove(id) end
    end
end)

exports("addTargetEntity", function(entity, options)
    options = Target_cleanOptions(options)
    entity = tonumber(entity)
    if not entity or not options or not DoesEntityExist(entity) then return false end
    local old = entities[entity]
    if old then detachEntity(entity, old) end
    entities[entity] = { owner = ownerOf(), options = options, reach = largestDistance(options) }
    dirty = true
    return true
end)

exports("removeTargetEntity", function(entity)
    entity = tonumber(entity) or 0
    local e = entities[entity]
    if not e then return end
    entities[entity] = nil
    detachEntity(entity, e)
end)

local function addGroup(key, kind, models, options)
    options = Target_cleanOptions(options)
    if type(key) ~= "string" or not options then return false end
    local owner = ownerOf()
    local id = owner .. "|" .. key
    if groups[id] then detachGroup(groups[id]) end
    local g = { owner = owner, prefix = owner .. ":" .. key, kind = kind, options = options,
        reach = largestDistance(options) }
    if kind == "models" then
        g.models, g.modelSet = {}, {}
        for _, model in ipairs(type(models) == "table" and models or { models }) do
            local hash = type(model) == "string" and joaat(model) or tonumber(model)
            if hash then
                g.models[#g.models + 1] = hash
                g.modelSet[hash] = true
            end
        end
        if #g.models == 0 then return false end
    end
    groups[id] = g
    dirty = true
    return true
end

local function removeGroup(key)
    local id = ownerOf() .. "|" .. tostring(key)
    local g = groups[id]
    if not g then return end
    groups[id] = nil
    detachGroup(g)
end

exports("addTargetModels", function(key, models, options) return addGroup(key, "models", models, options) end)
exports("removeTargetModels", removeGroup)
exports("addTargetVehicles", function(key, options) return addGroup(key, "vehicles", nil, options) end)
exports("removeTargetVehicles", removeGroup)

AddEventHandler("onClientResourceStop", function(resource)
    local all = resource == GetCurrentResourceName()
    for id, p in pairs(points) do
        if p.owner == resource or all then remove(id) end
    end
    for entity, e in pairs(entities) do
        if e.owner == resource or all then
            entities[entity] = nil
            detachEntity(entity, e)
        end
    end
    for id, g in pairs(groups) do
        if g.owner == resource or all then
            groups[id] = nil
            detachGroup(g)
        end
    end
end)
