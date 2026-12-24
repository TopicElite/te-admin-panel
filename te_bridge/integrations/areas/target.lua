-- Interaction points of other resources (stashes and cloakrooms of te_jobs, elevator stops of
-- te_world …). Client exports:
--   addTargetPoint(key, coords, options)   options = { { name, icon, label, distance?, canInteract?, onSelect } }
--   removeTargetPoint(key), removeTargetPoints(prefix)
--   addTargetEntity(entity, options), removeTargetEntity(entity)        an entity (a ped, a prop); several resources
--                                                                        may each add options to the same entity
--   addTargetModels(key, models, options), removeTargetModels(key)     every ped/object/vehicle of these models
--   addTargetVehicles(key, options), removeTargetVehicles(key)         every vehicle
-- An option with `bones` = { names } on an entity, a model or vehicles is only offered at the nearest of these bones
-- (ox_target and the prompt; qb-target has no such field here and offers it all around).
-- For entities, models and vehicles canInteract(entity) and onSelect(entity) get the entity.
-- Keys belong to the calling resource; its points go when it stops. A point with the same key is
-- replaced, so nothing stays twice after a rebuild. On an entity each resource owns its own options: adding
-- again replaces only that resource's options, removing (or the resource stopping) leaves the others, so two
-- scripts can share one ped (te_transport at te_banking's tellers). The target script gets the merged list.
--
-- A target script only checks the spot where the view hits a SURFACE. The points sit at body height in
-- free space; a zone there is never hit (the ray goes through and lands on the wall), and a zone on the
-- floor makes players aim at the floor. So a provider gets an invisible object exactly at the point (the
-- player aims at the marker drawn there and the script reports the object). It is created only nearby
-- and does not block the player. Without a target script the fallback `prompt` shows a key prompt ("[E] …",
-- area textui) within reach of the point; with several options E opens a small menu (area menu).
--
-- Setting `interaction` (panel tab Game UI > Config.interaction > "auto"): "auto" = a target script when one runs,
-- else the prompt, which is the normal way without one; "target" = the same; "prompt" = always the prompt, even
-- while ox_target or qb-target runs. A change applies live: the next
-- round hands every point and entity to the chosen backend and takes them from the other one.

Integrations.area("target", {
    side = "client",
    required = { "addEntity", "removeEntity" },
    optional = { "addModels", "removeModels", "addVehicles", "removeVehicles" },
    fallback = "prompt",
})

Target = {}

Target.DEFAULT_DISTANCE = 2.0
Target.SPAWN_DISTANCE = 25.0

Target.MODES = { auto = true, target = true, prompt = true }

--- The interaction mode from the panel's value and Config.interaction (each nil when not set), panel first.
--- → mode, warnings (one line per invalid value). Global: server/panel/uitheme.lua publishes it, the tests call it.
function Target_mode(panel, config)
    local warnings = {}
    for _, level in ipairs({ { "panel", panel }, { "Config", config } }) do
        local value = level[2]
        if value ~= nil and value ~= "" then
            if Target.MODES[value] then return value, warnings end
            warnings[#warnings + 1] = ("interaction: %s.interaction has an invalid value %s, ignored")
                :format(level[1], tostring(value))
        end
    end
    return "auto", warnings
end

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
                inVehicle = o.inVehicle == true or nil,
                first = o.first == true or nil,
                whenDown = o.whenDown == true or nil,
            }
        end
    end
    return #out > 0 and out or nil
end

--- Whether an option is offered right now. canInteract hides it with false and with nil, like ox_target itself: a check
--- that finds nothing ("no workshop here") must not show the option to everybody. Who is down gets nothing, unless the
--- option says `whenDown`. Global for the tests.
function Target_allows(o, entity)
    if not o.whenDown and Revive_selfDown and Revive_selfDown() then return false end
    if o.canInteract == nil then return true end
    local answer = o.canInteract(entity)
    return answer ~= nil and answer ~= false
end

--- The options in the form of qb-target: { options = { … }, distance = largest distance }.
function Target_toQbTarget(options)
    local list, distance = {}, 0
    for _, o in ipairs(options) do
        list[#list + 1] = { icon = o.icon, label = o.label,
            canInteract = function(entity) return Target_allows(o, entity) end,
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
            canInteract = function(entity) return Target_allows(o, entity) end,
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
--- canInteract allows it; nil when none. The prompt shows only one option, so a conditional one (with a
--- canInteract that allows it) goes before the unconditional ones: on a shared entity the always-there option
--- of one resource would otherwise hide the situational option of the other for good.
function Target_promptOption(options, distance, entity)
    return Target_promptOptions(options, distance, entity)[1]
end

--- Every option the prompt offers at `distance` (a number, or inReach(option) where each option has a distance of its
--- own): in reach and allowed by canInteract, in the order of Target_promptOrder. Global for the tests.
function Target_promptOptions(options, distance, entity)
    local list = {}
    for _, o in ipairs(options) do
        local reached
        if type(distance) == "function" then reached = distance(o) else reached = distance <= o.distance end
        if reached and Target_allows(o, entity) then list[#list + 1] = o end
    end
    return Target_promptOrder(list)
end

--- Options that say `first` (the way out of a house), then the conditional ones, then those always there, each group in
--- its own order. Global for the tests.
function Target_promptOrder(list)
    local ordered = {}
    local function rank(o) return o.first and 1 or o.canInteract ~= nil and 2 or 3 end
    for r = 1, 3 do
        for _, o in ipairs(list) do if rank(o) == r then ordered[#ordered + 1] = o end end
    end
    return ordered
end

Target.SAME_PLACE = 0.75     -- metres sideways: two things this close cannot be told apart by walking
Target.SAME_HEIGHT = 1.6     -- and up or down (a point at body height, an object on the floor)
Target.STAY = 0.25           -- another place must be this much closer to take over, so standing between two never flickers

--- Whether two candidates are at one place: the same entity, less than SAME_PLACE apart, or one lies on (in the box of)
--- the other, which is a large entity (`gap(place)` = metres from a place to its box). Global for the tests.
function Target_samePlace(a, b)
    if a.entity and a.entity == b.entity then return true end
    if a.gap then return not b.gap and b.place ~= nil and a.gap(b.place) <= 0 end
    if b.gap then return a.place ~= nil and b.gap(a.place) <= 0 end
    local p, q = a.place, b.place
    if not p or not q then return false end
    local x, y = p.x - q.x, p.y - q.y
    return x * x + y * y <= Target.SAME_PLACE * Target.SAME_PLACE and math.abs(p.z - q.z) <= Target.SAME_HEIGHT
end

--- What the prompt offers out of the candidates of a round, { id, seq, sub?, options, entity?, key = distance for the
--- order, distance = see Target_promptOptions, place = { x, y, z }, gap? }. The closest place that offers anything comes
--- first, with EVERYTHING at that place, whoever registered it and however (point, entity, model, vehicles). Then follow
--- the other places in reach: a ped behind a counter cannot be walked up to, without them it would never get its turn.
--- Only the sides of a large entity are left out, one can walk around it; that keeps a ped beside a car a single press.
--- `last` = id of the previous round. → list of options, { [option] = entity }, lead entity, id; nil when nothing is
--- offered. Global for the tests.
function Target_promptPick(candidates, last)
    local function key(c) return c.id ~= nil and c.id == last and c.key - Target.STAY or c.key end
    local function bySeq(a, b)
        if (a.seq or 0) ~= (b.seq or 0) then return (a.seq or 0) < (b.seq or 0) end
        return tostring(a.sub or "") < tostring(b.sub or "")   -- one entity: its bones, then the rest
    end
    table.sort(candidates, function(a, b)
        local x, y = key(a), key(b)
        if x ~= y then return x < y end
        return bySeq(a, b)
    end)
    local entityOf = {}
    local function offers(list, onePlace)
        local offered, lead = {}, nil
        -- by registration, not by distance: the order stays while the player moves
        table.sort(list, bySeq)
        for _, c in ipairs(list) do
            for _, o in ipairs(Target_promptOptions(c.options, c.distance, c.entity)) do
                offered[#offered + 1] = o
                entityOf[o] = c.entity
                lead = lead or c.entity
            end
        end
        return onePlace and Target_promptOrder(offered) or offered, lead
    end
    for _, best in ipairs(candidates) do
        local here, others = {}, {}
        for _, c in ipairs(candidates) do
            if c == best or Target_samePlace(best, c) then here[#here + 1] = c
            elseif not c.gap then others[#others + 1] = c end
        end
        local list, lead = offers(here, true)
        if #list > 0 then
            for _, o in ipairs((offers(others))) do list[#list + 1] = o end
            return list, entityOf, lead, best.id
        end
    end
    return nil
end

-- ---- who owns the key (pure Lua, global for the tests) ----
-- A resource with a key loop of its own (te_garage: park the car it sits in) claims the prompt while its hint applies.
-- Then only that hint is shown and only that resource reacts; a claim always goes before the options of this file.

--- The claim that holds the prompt out of { [id] = { priority, seq, passive? } }: the highest priority, on a tie the
--- older one, so two hints next to each other do not alternate. A passive claim (a hint for another key) holds nothing,
--- it is only shown while nobody else has something to say. → id of the holder, id of the passive hint; nil for none
function Target_claimPick(claims)
    local holder, passive = nil, nil
    local function better(id, than)
        local a, b = claims[id], claims[than]
        if a.priority ~= b.priority then return a.priority > b.priority end
        return a.seq < b.seq
    end
    for id, c in pairs(claims) do
        if c.passive then
            if not passive or better(id, passive) then passive = id end
        elseif not holder or better(id, holder) then
            holder = id
        end
    end
    return holder, passive
end

--- The options of a vehicle a player who sits in one may use: only those that say so (`inVehicle`). Everything else is
--- made for somebody on foot, and the own car would offer it wherever he drives. Peds, objects and points stay, for
--- drive-up counters. → whether any option is left
function Target_anyInVehicle(options)
    for _, o in ipairs(options) do if o.inVehicle then return true end end
    return false
end

-- ---- distance to an entity (pure Lua, global for the tests) ----
-- A target script measures to the spot the view hits, so at a long vehicle it works at either end. The prompt has no
-- such spot: an option with bones is measured to its nearest bone, everything else on a large entity to the box of the
-- model. The middle of a truck is over four metres away from somebody who stands right at its tailgate.

Target.LARGE_FROM = 1.5   -- metres from the middle to a side; below (peds, small props) the middle is close enough

--- The box of a model: { min, max, large, radius = middle to the farthest corner }.
function Target_shape(min, max)
    local x, y, z = math.max(max.x, -min.x), math.max(max.y, -min.y), math.max(max.z, -min.z)
    return { min = min, max = max, large = math.max(x, y) > Target.LARGE_FROM, radius = math.sqrt(x * x + y * y + z * z),
        bones = {} }
end

--- Distance from `p` (in the axes of the entity) to the box, 0 inside.
function Target_boxDistance(p, shape)
    local function outside(value, low, high) return math.max(low - value, 0, value - high) end
    local x = outside(p.x, shape.min.x, shape.max.x)
    local y = outside(p.y, shape.min.y, shape.max.y)
    local z = outside(p.z, shape.min.z, shape.max.z)
    return math.sqrt(x * x + y * y + z * z)
end

-- Texts of the prompt; locales/<Config.locale>.json replaces them on the client.
Target.TEXTS = { prompt = "[E] %s", more = "[E] %s (+%d)", several = "[E] Interact (+%d)", menu = "Interact" }

--- The option that names the prompt when E opens a menu: with options of several resources the one of the resource
--- that created the entity (a bank teller stays the bank although another script added a delivery), nil when the
--- creator is unknown or offers nothing. entities, place = { [option] = entity } and the entity of the place: only what
--- hangs on it can name it, not the next place in the list. Global for the tests.
function Target_promptLead(list, creator, entities, place)
    if list[1].first then return list[1] end   -- the main thing at this place, whoever else stands there
    local mixed = false
    for _, o in ipairs(list) do
        if creator ~= nil and o.owner == creator and (not entities or entities[o] == place) then return o end
        if o.owner ~= list[1].owner then mixed = true end
    end
    return not mixed and list[1] or nil
end

--- The text of the prompt for the offered options (at least one), named after `lead` (nil: neutral). Global for the
--- tests.
function Target_promptText(list, texts, lead)
    texts = texts or Target.TEXTS
    if #list == 1 then return texts.prompt:format(list[1].label) end
    if not lead then return texts.several:format(#list - 1) end
    return texts.more:format(lead.label, #list - 1)
end

--- The one order of the prompt: what the hint names is the first line of the menu (menu scripts preselect it) and what
--- E runs. Without a menu E runs the first option at once, so nothing moves and the hint names that one. → list, text.
--- Global for the tests.
function Target_promptLine(list, creator, hasMenu, texts, entities, place)
    local lead = list[1]
    if #list > 1 and hasMenu then
        lead = Target_promptLead(list, creator, entities, place)
        if lead and lead ~= list[1] then
            local ordered = { lead }
            for _, o in ipairs(list) do if o ~= lead then ordered[#ordered + 1] = o end end
            list = ordered
        end
    end
    return list, Target_promptText(list, texts, lead)
end

--- E was pressed: one option runs at once; several open a menu through showMenu(menu) → true when shown. Without a
--- menu script the first option runs, so the point never becomes unusable. entities = the entity of all options or
--- { [option] = entity }. Global for the tests.
function Target_promptSelect(list, entities, showMenu, texts)
    local function entityOf(o) if type(entities) == "table" then return entities[o] end return entities end
    if #list == 1 or not showMenu then return list[1].onSelect(entityOf(list[1])) end
    local menu = { id = "te_bridge_target", title = (texts or Target.TEXTS).menu, options = {} }
    for i, o in ipairs(list) do
        menu.options[i] = { title = o.label, icon = o.icon, onSelect = function()
            -- the menu stays open a moment: ask canInteract again, the situation may have changed
            if not Target_allows(o, entityOf(o)) then return end
            o.onSelect(entityOf(o))
        end }
    end
    if showMenu(menu) then return end
    return list[1].onSelect(entityOf(list[1]))
end

-- ---- options of several resources on one entity (pure Lua, global for the tests) ----
-- record = { owners = { [owner] = { options, seq } }, options = merged list, reach }

local ownerSeq = 0

--- Sets the options of `owner` on the record (a new record when nil), keeping the other owners. → record
function Target_entitySet(record, owner, options)
    record = record or { owners = {} }
    local old = record.owners[owner]
    if not old then ownerSeq = ownerSeq + 1 end
    for _, o in ipairs(options) do o.owner = owner end
    -- an owner keeps its place when it adds again (a rebuild must not reorder the menu)
    record.owners[owner] = { options = options, seq = old and old.seq or ownerSeq }
    Target_entityMerge(record)
    return record
end

--- Drops the options of `owner`. → the record, or nil when no owner is left
function Target_entityDrop(record, owner)
    if not record or not record.owners[owner] then return record end
    record.owners[owner] = nil
    if next(record.owners) == nil then return nil end
    Target_entityMerge(record)
    return record
end

--- record.options = the options of all owners, first owner first; record.reach = largest distance.
function Target_entityMerge(record)
    local list = {}
    for owner, entry in pairs(record.owners) do list[#list + 1] = { owner = owner, seq = entry.seq, options = entry.options } end
    table.sort(list, function(a, b) return a.seq < b.seq end)
    local merged, reach = {}, 0
    for _, entry in ipairs(list) do
        for _, o in ipairs(entry.options) do
            merged[#merged + 1] = o
            if o.distance > reach then reach = o.distance end
        end
    end
    record.options, record.reach = merged, reach
    return merged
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

-- No object: the client part below shows the prompt itself. Kept as Target.PROMPT for the mode "prompt"; the table
-- stays inline like every other provider, so tools that list the providers find its id.
local function keepPrompt(provider)
    Target.PROMPT = provider
    return provider
end
Integrations.provide("target", keepPrompt({
    id = "prompt",
    prompt = true,
    addEntity = function() end,
    removeEntity = function() end,
}))

--- The backend for `mode` when the area chose `provider` (nil = none): "prompt" always takes the prompt.
--- Global for the tests.
function Target_backend(mode, provider)
    if mode == "prompt" then return Target.PROMPT end
    return provider or Target.PROMPT
end

if Integrations.IS_SERVER then return end

-- Client: the points, their objects and the prompt.

local MODEL_NAME = "prop_cs_cardbox_01"
local MODEL_TIMEOUT_MS = 5000
local IDLE_CHECK_MS = 500   -- groups: entity pools are searched at most this often
local KEY_INTERACT = 38   -- E (INPUT_PICKUP)

local registrations = 0   -- order in which points, entities and groups came: the order of the lines in a menu
local function nextSeq()
    registrations = registrations + 1
    return registrations
end

local points = {}   -- [owner .. "|" .. key] = { owner, key, coords, options, reach, entity?, provider? }
local grid = {}     -- the points by grid cell (Target_gridAdd)
local spawned = {}  -- [point] = true while it has an object (also outside the cells around the player)
local dirty = true  -- entities or groups changed: hand them to the target script again
local SYNC_EVERY_MS = 2000   -- entities that no longer exist are dropped this often
local IN_REACH_IDLE_MS = 100   -- in reach of a prompt whose canInteract refuses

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

-- ---- mode and prompt ----

local mode = Target_mode(nil, Config and Config.interaction)

--- → true when the mode changed
local function setMode(value)
    local chosen = Target_mode(value, Config and Config.interaction)
    if chosen == mode then return false end
    mode = chosen
    dirty = true
    return true
end
if GlobalState and GlobalState.teInteraction then setMode(GlobalState.teInteraction) end

--- The backend of this round.
local function currentProvider()
    return Target_backend(mode, Integrations.get("target"))
end

local texts = nil   -- Target.TEXTS with the texts of the language, read on first use
local function promptTexts()
    if texts then return texts end
    texts = {}
    for k, v in pairs(Target.TEXTS) do texts[k] = v end
    local lang = type(Config and Config.locale) == "string" and Config.locale or "en"
    local raw = LoadResourceFile(GetCurrentResourceName(), ("locales/%s.json"):format(lang))
    local ok, decoded = pcall(function() return raw and json.decode(raw) end)
    local target = ok and type(decoded) == "table" and decoded.target
    if type(target) == "table" then
        for k in pairs(Target.TEXTS) do
            if type(target[k]) == "string" then texts[k] = target[k] end
        end
    end
    return texts
end

local shownText = nil   -- text of the prompt on screen (area textui), nil = none shown by this file

--- nil hides it. The only place of this file that shows or hides a hint, so there is never more than one.
local function setHint(text)
    if text == shownText then return end
    shownText = text
    if text then Integrations.call("textui", "show", text) else Integrations.call("textui", "hide") end
end

local function showMenu(menu)
    if not Integrations.get("menu") then return false end
    menu = Menu_clean and Menu_clean(menu) or menu
    return Integrations.call("menu", "show", menu) == true
end

--- The resource that created the entity, nil when the game does not say.
local function creatorOf(entity)
    if not entity then return nil end
    local ok, script = pcall(GetEntityScript, entity)
    return ok and type(script) == "string" and script ~= "" and script or nil
end

local function showPrompt(list, entities, leadEntity)
    local text
    list, text = Target_promptLine(list, #list > 1 and creatorOf(leadEntity) or nil, Integrations.get("menu") ~= nil,
        promptTexts(), entities, leadEntity)
    setHint(text)
    if IsControlJustReleased(0, KEY_INTERACT) then
        Target_promptSelect(list, entities, showMenu, promptTexts())
    end
end

local AFTER_WINDOW_MS = 250
local windowSeenAt = nil   -- game time at which a window, the pause menu or a claim was last seen

--- A window has the focus or the pause menu is open: the prompt would lie over it, and E belongs to it. Windows that
--- keep the game input (a phone in the hand) count as well; they hold the focus the whole time, so nothing flickers.
--- It ends a moment after the window: one window that follows another, or the key that closed it, shows nothing.
local function windowOpen(now)
    local focused, paused = IsNuiFocused(), IsPauseMenuActive()
    if (focused and focused ~= 0) or (paused and paused ~= 0) then
        windowSeenAt = now
        return true
    end
    if windowSeenAt then
        -- the key that ended it may still be down; its release belongs to it
        local down = IsControlPressed(0, KEY_INTERACT)
        if down and down ~= 0 then windowSeenAt = now end
        if now - windowSeenAt < AFTER_WINDOW_MS then return true end
    end
    windowSeenAt = nil
    return false
end

-- ---- claims (Target_claimPick) ----

local CLAIM_PRIORITY = 10
local claims, claimSeq = {}, 0   -- [owner .. "|" .. key] = { owner, text?, priority, seq, passive? }
local holderId, passiveId = nil, nil
local announced = nil            -- the holder the resources know; nil while a window is open as well

--- Tells the resources who may react to the key (TE.prompt in imports/lib.lua keeps it, nobody asks per frame).
local function announceHolder(id)
    if id == announced then return end
    announced = id
    TriggerEvent("te_bridge:promptHolder", id)
end

--- The hint of the holder; nothing and nobody while a window is open.
local function showHolder(now)
    local open = windowOpen(now)
    announceHolder(not open and holderId or nil)
    setHint(not open and claims[holderId].text or nil)
end

local function claimsChanged()
    local before = holderId
    holderId, passiveId = Target_claimPick(claims)
    if holderId then
        showHolder(GetGameTimer())
    else
        announceHolder(nil)
        if before then
            setHint(nil)
            -- the press that ended the claim must not run a second thing in the same frame
            windowSeenAt = GetGameTimer()
        end
    end
end

--- For the providers of te_bridge itself that ask for a key (skillcheck, confirm). Global: areas/*.lua share one state.
function Prompt_claim(owner, key, text, priority, passive)
    local id = owner .. "|" .. key
    local old = claims[id]
    if not old then claimSeq = claimSeq + 1 end
    claims[id] = { owner = owner, text = type(text) == "string" and text ~= "" and text or nil,
        priority = tonumber(priority) or CLAIM_PRIORITY, passive = passive == true or nil, seq = old and old.seq or claimSeq }
    claimsChanged()
    return announced == id
end

function Prompt_release(owner, key)
    local id = owner .. "|" .. key
    if not claims[id] then return end
    claims[id] = nil
    if id == passiveId and not holderId then setHint(nil) end
    claimsChanged()
end

--- Walking through: no collision with the own ped or vehicle; the ray of the target script still hits.
local function passThrough(obj, ped, vehicle)
    SetEntityNoCollisionEntity(obj, ped, true)
    SetEntityNoCollisionEntity(ped, obj, true)
    if vehicle ~= 0 then SetEntityNoCollisionEntity(vehicle, obj, true) end
end

-- ---- entities, models and vehicles of other resources ----

local entities = {}   -- [entity] = { owners = { [owner] = { options, seq } }, options (merged), reach, provider? }
Target.entities = entities   -- read by the tests
local groups = {}     -- [owner .. "|" .. key] = { owner, prefix, kind = "models"|"vehicles", models?, modelSet?, options, provider?, near?, nearAt? }

local sights = {}   -- [entity] = { at, clear }, dropped with every sync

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

--- Hands the merged options of an entity to `usable` (nil = the prompt takes it).
local function attachEntity(entity, e, usable)
    if not usable then return end
    local ok, err = pcall(usable.addEntity, entity, e.options)
    if ok then e.provider = usable else print(("^3[te_bridge] target %s: %s^0"):format(usable.id, tostring(err))) end
end

local function usableProvider(provider)
    return provider and not provider.prompt and provider or nil
end

--- After the owners of an entity changed, the target script gets the new merged list at once: it keeps one
--- list per entity, so the old one goes and the merged one comes. Without a target script the next round does it.
local function entityChanged(entity, e)
    local provider = e.provider or usableProvider(currentProvider())
    detachEntity(entity, e)
    attachEntity(entity, e, provider)
    dirty = true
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
    local usable = usableProvider(provider)
    sights = {}
    for entity, e in pairs(entities) do
        if not DoesEntityExist(entity) then
            detachEntity(entity, e)
            entities[entity] = nil
        elseif e.provider ~= usable then
            detachEntity(entity, e)
            attachEntity(entity, e, usable)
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

local shapes = {}   -- [model] = Target_shape, with the bone indexes asked for so far in .bones[name]

local function shapeOf(model)
    local shape = shapes[model]
    if not shape then
        shape = Target_shape(GetModelDimensions(model))
        if shape.radius > 0 then shapes[model] = shape end   -- no size yet: the model is still loading
    end
    return shape
end

--- The nearest bone of the list the model has: distance, index, place; nil when it has none of them.
local function boneDistance(entity, shape, bones, here)
    local nearest, nearestIndex, place
    for _, name in ipairs(bones) do
        local index = shape.bones[name]
        if index == nil then
            index = GetEntityBoneIndexByName(entity, name) or -1
            shape.bones[name] = index
        end
        if index ~= -1 then
            local at = GetWorldPositionOfEntityBone(entity, index)
            local d = #(here - at)
            if not nearest or d < nearest then nearest, nearestIndex, place = d, index, at end
        end
    end
    return nearest, nearestIndex, place
end

--- How far the options of an entity are: { centre, gap = metres to the closest reach, nearest, of = { [option] =
--- distance }, bones = { [option] = { index, place } } }. Farther than `reach` from the box only the gap is estimated (`of` is nil) and no bone is asked.
local function measure(entity, options, reach, here)
    local shape = shapeOf(GetEntityModel(entity))
    local centre = #(here - GetEntityCoords(entity))
    local m = { centre = centre, gap = centre - shape.radius - reach, nearest = math.max(centre - shape.radius, 0) }
    if m.gap > 0 then return m end
    local body = centre   -- without bones, or when the model has none of them
    if shape.large then body = Target_boxDistance(GetOffsetFromEntityGivenWorldCoords(entity, here.x, here.y, here.z), shape) end
    m.of, m.bones, m.gap, m.nearest = {}, {}, math.huge, math.huge
    for _, o in ipairs(options) do
        local d, index, place
        if o.bones then d, index, place = boneDistance(entity, shape, o.bones, here) end
        if d then m.bones[o] = { index = index, place = place } else d = body end
        m.of[o] = d
        if d < m.nearest then m.nearest = d end
        if d - o.distance < m.gap then m.gap = d - o.distance end
    end
    return m
end

local SIGHT_MS = 250
local LOS_WORLD = 1

--- No wall between the own ped and the entity.
local function inSight(entity, ped, now)
    local s = sights[entity]
    if not s or now - s.at > SIGHT_MS then
        local clear = HasEntityClearLosToEntity(ped, entity, LOS_WORLD)
        s = { at = now, clear = clear == true or clear == 1 }
        sights[entity] = s
    end
    return s.clear
end

local ON_BODY = 0.3   -- metres from the box of a large entity that still count as "on it"

--- Adds a measured entity to the candidates of the prompt: its options without bones as one, those of each bone as a
--- place of their own. Reach beyond the one of the middle needs a clear view: a truck behind the wall of a garage would
--- otherwise be offered in the room next door. A large entity is ordered by its middle, so a ped beside it goes first.
local function addEntityCandidates(candidates, id, seq, entity, options, m, ped, now, fromVehicle)
    local function reached(o)
        if fromVehicle and not o.inVehicle then return false end
        local d = m.of[o]
        return d ~= nil and d <= o.distance and (m.centre <= o.distance or inSight(entity, ped, now))
    end
    local body, atBone = {}, {}
    for _, o in ipairs(options) do
        local bone = m.bones[o]
        if not bone then
            body[#body + 1] = o
        elseif atBone[bone.index] then
            table.insert(atBone[bone.index].options, o)
        else
            atBone[bone.index] = { id = id .. "|bone" .. bone.index, seq = seq, sub = "bone" .. bone.index, options = { o }, entity = entity,
                key = m.of[o], distance = reached, place = bone.place }
        end
    end
    for _, c in pairs(atBone) do candidates[#candidates + 1] = c end
    if #body == 0 then return end
    local shape = shapeOf(GetEntityModel(entity))
    candidates[#candidates + 1] = { id = id, seq = seq, sub = "rest", options = body, entity = entity, key = m.centre, distance = reached,
        place = not shape.large and GetEntityCoords(entity) or nil,
        gap = shape.large and function(p)
            return Target_boxDistance(GetOffsetFromEntityGivenWorldCoords(entity, p.x, p.y, p.z), shape) - ON_BODY
        end or nil }
end

--- The closest entity of a group within `reach` of its options (measured, so a truck beside the player wins over a car
--- whose middle is nearer), with its measurement.
local function searchPools(g, reach, here)
    local best, bestMeasure = nil, nil
    local pools = g.kind == "vehicles" and { "CVehicle" } or { "CPed", "CObject", "CVehicle" }
    for _, pool in ipairs(pools) do
        for _, entity in ipairs(GetGamePool(pool)) do
            local model = GetEntityModel(entity)
            -- the cheap test first: most of the pool is far away
            if (g.kind == "vehicles" or g.modelSet[model])
                and #(here - GetEntityCoords(entity)) - shapeOf(model).radius <= reach then
                local m = measure(entity, g.options, reach, here)
                if m.of and m.nearest <= reach and (not bestMeasure or m.nearest < bestMeasure.nearest) then
                    best, bestMeasure = entity, m
                end
            end
        end
    end
    return best, bestMeasure
end

--- The closest entity of a group within its reach; pools are searched at most every IDLE_CHECK_MS.
local function nearestOfGroup(g, here, now)
    if g.nearAt and now - g.nearAt < IDLE_CHECK_MS then return g.near end
    g.nearAt = now
    g.near = searchPools(g, g.reach + 1.0, here)
    return g.near
end

local syncedProvider, syncedAt = false, 0
local lastPlace = nil   -- id of the candidate the prompt stood at in the last round (Target_promptPick)

-- A switch in the panel moves entities and groups at once; the objects of the points follow in the next round.
AddStateBagChangeHandler("teInteraction", "global", function(_, _, value)
    if not setMode(value) then return end
    local provider = currentProvider()
    sync(provider)
    dirty, syncedProvider, syncedAt = false, provider, GetGameTimer()
end)

--- One round: objects in and out of range, prompt for the closest point or entity that offers something. → ms until the next round
local function tick()
    local provider = currentProvider()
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
    local candidates = {}   -- only what is in reach
    local seated = vehicle ~= 0
    local function entityNearby(id, seq, entity, options, reach)
        local onVehicle = seated and IsEntityAVehicle(entity)
        if onVehicle and onVehicle ~= 0 then
            if not Target_anyInVehicle(options) then return end
        else
            onVehicle = false
        end
        local m = measure(entity, options, reach, here)
        if m.gap < gap then gap = m.gap end
        if m.gap <= 0 then addEntityCandidates(candidates, id, seq, entity, options, m, ped, now, onVehicle) end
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
            if distance - p.reach < gap then gap = distance - p.reach end
            if distance <= p.reach then
                candidates[#candidates + 1] = { id = p.id, seq = p.seq, options = p.options, key = distance,
                    distance = distance, place = p.coords }
            end
        end
    end)
    if not nearModel then releaseModel() end   -- only once no object stands any more
    for entity, e in pairs(entities) do
        if not e.provider and DoesEntityExist(entity) then entityNearby("entity|" .. entity, e.seq, entity, e.options, e.reach) end
    end
    for _, g in pairs(groups) do
        if not g.provider and not (seated and g.kind == "vehicles" and not Target_anyInVehicle(g.options)) then
            local entity = nearestOfGroup(g, here, now)
            if entity and DoesEntityExist(entity) then
                entityNearby(g.prefix .. "|" .. entity, g.seq, entity, g.options, g.reach)
            end
        end
    end
    if holderId then
        showHolder(now)
        return everyFrame and 0 or IN_REACH_IDLE_MS   -- soon again: a window may open or close
    end
    -- asked only with something in reach; behind a window nobody's canInteract runs either
    local offered, entitiesOf, leadEntity
    if #candidates > 0 and not windowOpen(now) then
        offered, entitiesOf, leadEntity, lastPlace = Target_promptPick(candidates, lastPlace)
    end
    if offered then
        showPrompt(offered, entitiesOf, leadEntity)
    elseif passiveId then
        setHint(not windowOpen(now) and claims[passiveId].text or nil)
        if not everyFrame then return IN_REACH_IDLE_MS end
    else
        setHint(nil)
    end
    if offered or everyFrame then return 0 end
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
    for _, o in ipairs(options) do o.owner = owner end
    local id = owner .. "|" .. key
    local seq = points[id] and points[id].seq or nextSeq()   -- added again: the same place in the menu
    remove(id)
    local p = { id = id, seq = seq, owner = owner, key = key, coords = vector3(coords.x, coords.y, coords.z), options = options,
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
    local e = Target_entitySet(entities[entity], ownerOf(), options)
    e.seq = e.seq or nextSeq()
    entities[entity] = e
    entityChanged(entity, e)
    return true
end)

--- Drops the options of `owner` on `entity`; the entity goes when nobody else has options on it.
local function dropEntityOwner(entity, owner)
    local e = entities[entity]
    if not e then return end
    local rest = Target_entityDrop(e, owner)
    if rest then
        entityChanged(entity, rest)
    else
        entities[entity] = nil
        detachEntity(entity, e)
    end
end

exports("removeTargetEntity", function(entity)
    dropEntityOwner(tonumber(entity) or 0, ownerOf())
end)

--- Claims the prompt for a key loop of the caller; TE.prompt.show/hide (imports/lib.lua) call it, only on a change.
--- opts = { priority = 10, passive = false }. → true when the caller may react to its key now
exports("claimPrompt", function(key, text, opts)
    if type(key) ~= "string" or key == "" then return false end
    opts = type(opts) == "table" and opts or {}
    return Prompt_claim(ownerOf(), key, text, opts.priority, opts.passive)
end)

exports("releasePrompt", function(key) Prompt_release(ownerOf(), tostring(key)) end)

local function addGroup(key, kind, models, options)
    options = Target_cleanOptions(options)
    if type(key) ~= "string" or not options then return false end
    local owner = ownerOf()
    for _, o in ipairs(options) do o.owner = owner end
    local id = owner .. "|" .. key
    local seq = groups[id] and groups[id].seq or nextSeq()
    if groups[id] then detachGroup(groups[id]) end
    local g = { seq = seq, owner = owner, prefix = owner .. ":" .. key, kind = kind, options = options,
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
    if all then setHint(nil) end
    for id, c in pairs(claims) do if c.owner == resource then claims[id] = nil end end
    if not all then claimsChanged() end
    for id, p in pairs(points) do
        if p.owner == resource or all then remove(id) end
    end
    for entity, e in pairs(entities) do
        if all then
            entities[entity] = nil
            detachEntity(entity, e)
        elseif e.owners[resource] then
            dropEntityOwner(entity, resource)
        end
    end
    for id, g in pairs(groups) do
        if g.owner == resource or all then
            groups[id] = nil
            detachGroup(g)
        end
    end
end)

-- ---- read-only view for tools (remote tests, debugging) ----

--- Everything registered through this area within `radius` metres (default 10) of `coords` (default the own ped),
--- closest first: { { kind = point|entity|models|vehicles, owner, key?, entity?, coords, distance = to the closest
--- option, options = { { index, name, label, icon, distance = reach, measured = distance the prompt measures to it (its
--- bone, the box of a large model or the middle), canInteract, onSelect } } } }. For models and vehicles only the
--- closest matching entity counts. canInteract and onSelect are the callers' own functions, called with the entity
--- like a target script does; nothing here changes the registrations.
exports("listTargets", function(coords, radius)
    local here = coords and vector3(coords.x, coords.y, coords.z) or GetEntityCoords(PlayerPedId())
    radius = tonumber(radius) or 10.0
    local out = {}
    local function add(kind, owner, key, entity, at, options, m)
        local distance = m and m.nearest or #(here - at)
        if distance > radius then return end
        local list = {}
        for i, o in ipairs(options) do
            list[i] = { index = i, name = o.name, label = o.label, icon = o.icon, distance = o.distance, inVehicle = o.inVehicle,
                measured = m and m.of and m.of[o] or distance, canInteract = o.canInteract, onSelect = o.onSelect }
        end
        out[#out + 1] = { kind = kind, owner = owner, key = key, entity = entity, coords = at, distance = distance,
            options = list }
    end
    for _, p in pairs(points) do add("point", p.owner, p.key, p.entity, p.coords, p.options) end
    for entity, e in pairs(entities) do
        if DoesEntityExist(entity) then
            local owners = {}
            for owner in pairs(e.owners) do owners[#owners + 1] = owner end
            table.sort(owners)
            add("entity", table.concat(owners, ","), nil, entity, GetEntityCoords(entity), e.options,
                measure(entity, e.options, radius, here))
        end
    end
    for _, g in pairs(groups) do
        local best, m = searchPools(g, radius, here)
        if best then add(g.kind, g.owner, g.prefix:sub(#g.owner + 2), best, GetEntityCoords(best), g.options, m) end
    end
    table.sort(out, function(a, b) return a.distance < b.distance end)
    return out
end)
