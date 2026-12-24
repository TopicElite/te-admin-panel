-- Points of a job: stashes and cloakrooms. One point = one place. Writing only through the functions behind the exports below
-- (panel, admin UI in server/admin/); every export writes database and cache and tells the clients.
--
-- Stashes go through te_bridge (area inventory): only an inventory with stashes (ox_inventory,
-- qb-inventory) has them; without one a stash point is kept but not available.
-- ⚠️ `data.stashName` is the key of the stash contents in the inventory. It is set once when the point
-- is created and NEVER changed afterwards, otherwise the stash is empty.
--
-- A client sees the points of its current job from the minimum grade on and the stashes open to every player: it
-- asks for them (te_jobs:myPoints) when its character loads, when its job changes (te_bridge:jobChanged) and when
-- a point of its job or an open stash changes.

local KINDS = { stash = true, cloakroom = true }

local STASH_NAME = '^[%w_%-]+$'
local MAP_XY = 12000.0
local Z_MIN, Z_MAX = -1000.0, 2000.0

---@type table<integer, table>
local Points = {}

--- The inventory in use has stashes (te_bridge getInventoryFeatures).
local function hasInventory()
    local features = TeJobs.bridge('getInventoryFeatures')
    return type(features) == 'table' and features.stashes == true
end

-- Validation

local function num(v, minV, maxV, default)
    v = tonumber(v)
    if not v or v ~= v then return default end
    if minV and v < minV then v = minV end
    if maxV and v > maxV then v = maxV end
    return v + 0.0
end

local str = TeJobs.trim

-- Fields of the kind from `data`; unknown keys fall away.
local function cleanData(kind, data, previous)
    data = type(data) == 'table' and data or {}
    local out = {}
    if kind == 'stash' then
        -- Without own values the stash gets the size from the settings (stash.slots / stash.maxWeight).
        local slots, maxWeight = TeJobsRules.stashDefaults(Config)
        out.slots     = math.floor(num(data.slots, TeJobsRules.STASH_SLOTS.min, TeJobsRules.STASH_SLOTS.max, slots))
        out.maxWeight = math.floor(num(data.maxWeight, TeJobsRules.STASH_WEIGHT.min, TeJobsRules.STASH_WEIGHT.max, maxWeight))
        out.shared    = data.shared ~= false
        out.global    = data.global == true
        if data.cooled == nil then out.cooled = previous and previous.cooled == true else out.cooled = data.cooled == true end
        -- The name only when the point is created, fixed afterwards.
        local wanted = data.stashName and str(data.stashName, 64) or ''
        out.stashName = previous and previous.stashName or (wanted:match(STASH_NAME) and wanted) or nil
    end
    return out
end

local function cleanPoint(p, previous)
    if type(p) ~= 'table' then return nil, 'bad_data' end

    local job = str(p.job, 50)
    if job == '' then return nil, 'bad_job' end

    local kind = str(p.kind, 16)
    if not KINDS[kind] then return nil, 'bad_kind' end
    if previous and previous.kind ~= kind then return nil, 'kind_immutable' end
    if previous and previous.job ~= job then return nil, 'job_immutable' end
    if kind == 'stash' and not hasInventory() then return nil, 'no_inventory' end

    local x = num(p.x, -MAP_XY, MAP_XY)
    local y = num(p.y, -MAP_XY, MAP_XY)
    local z = num(p.z, Z_MIN, Z_MAX)
    if not (x and y and z) then return nil, 'bad_coords' end

    return {
        id       = previous and previous.id or nil,
        job      = job,
        kind     = kind,
        label    = str(p.label, 100),
        x = x, y = y, z = z,
        heading  = num(p.heading, 0, 360, 0),
        radius   = num(p.radius, 0.5, 10.0, 1.5),
        minGrade = math.floor(num(p.minGrade, 0, 100, 0)),
        data     = cleanData(kind, p.data, previous and previous.data),
    }
end

local function registerStash(p)
    if p.kind ~= 'stash' or not p.data.stashName or not hasInventory() then return end
    -- personal = one compartment per character, groups = the job from the minimum grade (checked by
    -- the inventory or te_bridge, not here).
    TeJobs.bridge('registerStash', {
        name = p.data.stashName,
        label = p.label ~= '' and p.label or L('stash'),
        slots = p.data.slots,
        maxWeight = p.data.maxWeight,
        personal = not p.data.shared,
        groups = not p.data.global and { [p.job] = p.minGrade } or nil,
        -- opened by te_jobs:openStash below, which also checks the place
        serverOnly = true,
    })
    if TeJobs.SetCooled then TeJobs.SetCooled(p.data.stashName, p.data.cooled) end
end

-- Loading, telling the clients

local function rowToPoint(r)
    return {
        id = r.id, job = r.job, kind = r.kind, label = r.label or '',
        x = r.x, y = r.y, z = r.z, heading = r.heading or 0.0,
        radius = r.radius, minGrade = r.min_grade or 0,
        data = TeJobs.decodeTable(r.data),
    }
end

local loaded = false

CreateThread(function()
    TeJobs.AwaitSchema()
    for _, r in ipairs(MySQL.query.await('SELECT * FROM te_jobs_points') or {}) do
        local p = rowToPoint(r)
        Points[p.id] = p
    end
    loaded = true
    -- The inventory may start after te_jobs: the stashes are registered once it runs.
    while not hasInventory() do Wait(1000) end
    for _, p in pairs(Points) do registerStash(p) end
end)

-- The inventory restarted: it forgot the stashes.
AddEventHandler('onServerResourceStart', function(resource)
    if not loaded or resource ~= TeJobs.bridge('getInventorySystem') then return end
    for _, p in pairs(Points) do registerStash(p) end
end)

local function awaitLoaded()
    while not loaded do Wait(50) end
end

--- A stash every player may use, whatever the job.
local function isOpenToAll(p)
    return p.kind == 'stash' and p.data.global == true
end

--- Tell the clients that the points of a job changed; each one asks again when it is concerned. everyone = an open
--- stash is among them, which concerns players without the job too.
local function changed(job, everyone)
    TriggerClientEvent('te_jobs:client:pointsChanged', -1, not everyone and job or nil)
end

--- Does a player with `current` ({ name, grade }) work with the point?
local function worksWith(p, current)
    return p.job == current.name and (tonumber(current.grade) or 0) >= (p.minGrade or 0)
end

--- What a player without the job needs to find an open stash: no job, grade or stash name.
local function publicPoint(p)
    return { id = p.id, kind = p.kind, label = p.label, x = p.x, y = p.y, z = p.z, radius = p.radius }
end

lib.callback.register('te_jobs:myPoints', function(src)
    awaitLoaded()
    local ok, current = pcall(function() return exports.te_bridge:getJob(src) end)
    if not ok or type(current) ~= 'table' or not current.name then current = nil end
    local list = {}
    for _, p in pairs(Points) do
        if current and worksWith(p, current) then
            list[#list + 1] = p
        elseif isOpenToAll(p) then
            list[#list + 1] = publicPoint(p)
        end
    end
    return { job = current and current.name, grade = current and (tonumber(current.grade) or 0), points = list, inventory = hasInventory() }
end)

-- Opening a stash

-- Metres on top of the reach of the target: the player walks on while the event travels, and the target measures to the
-- object, not to the point.
local REACH_LAG = 3.0
-- From here on it is no lag any more, but an event sent without standing at the point.
local FAR_AWAY = 50.0
-- Smallest reach of a point, as in client/points.lua.
local MIN_REACH = 1.5

local reported = {}   -- [src] = { [point id] = true }

local function distanceTo(src, p)
    local ped = GetPlayerPed(src)
    if not ped or ped == 0 then return math.huge end
    return #(GetEntityCoords(ped) - vector3(p.x, p.y, p.z))
end

--- Down or cuffed: the inventory only checks that itself when the client opens it.
local function handsTied(src)
    if TeJobs.bridge('getDownState', src) ~= nil then return true end
    local state = Player(src).state
    return state.isDead == true or state.dead == true or state.isHandcuffed == true or state.isCuffed == true
end

--- nil = may open, else the text of the refusal
local function stashRefusal(src, p)
    local distance = distanceTo(src, p)
    if distance > math.max(p.radius or 0, MIN_REACH) + REACH_LAG then
        reported[src] = reported[src] or {}
        if distance > FAR_AWAY and not reported[src][p.id] then
            reported[src][p.id] = true
            print(('^3[te_jobs] player %s asked for the stash of point %d (%s) from far away; refused^0'):format(src, p.id, p.job))
        end
        return 'stash_too_far'
    end
    if not isOpenToAll(p) then
        local current = TeJobs.bridge('getJob', src)
        if type(current) ~= 'table' or not worksWith(p, current) then return 'stash_not_allowed' end
    end
    if handsTied(src) then return 'stash_not_now' end
    return nil
end

RegisterNetEvent('te_jobs:openStash', function(id)
    local src = source
    local p = math.type(id) == 'integer' and Points[id]
    if not p or p.kind ~= 'stash' or not p.data.stashName then return end
    local refusal = stashRefusal(src, p)
    if not refusal and TeJobs.bridge('openStashForPlayer', src, p.data.stashName) ~= true then
        refusal = 'stash_unavailable'
    end
    if refusal then TeJobs.bridge('notify', src, { text = L(refusal), kind = 'error' }) end
end)

AddEventHandler('playerDropped', function() reported[source] = nil end)

-- The job of a player changed or the character loaded: that client builds its points again.
AddEventHandler('te_bridge:jobChanged', function(src) TriggerClientEvent('te_jobs:client:pointsChanged', src) end)
AddEventHandler('te_bridge:characterLoaded', function(src) TriggerClientEvent('te_jobs:client:pointsChanged', src) end)

-- Exports (panel) and the functions the admin UI uses

local function GetPoints(job)
    awaitLoaded()
    local out = {}
    for _, p in pairs(Points) do
        if not job or p.job == job then out[#out + 1] = p end
    end
    table.sort(out, function(a, b) return a.id < b.id end)
    return out
end

local function updatePoint(p, who)
    MySQL.update.await([[
        UPDATE te_jobs_points SET label = ?, x = ?, y = ?, z = ?, heading = ?, radius = ?,
               min_grade = ?, data = ?, updated_by = ? WHERE id = ?
    ]], { p.label, p.x, p.y, p.z, p.heading, p.radius, p.minGrade, json.encode(p.data), who, p.id })
end

--- Inserts the point and sets `p.id`; a stash without a name gets `<job>_<id>`. → true when stored
local function insertPoint(p, who)
    p.id = MySQL.insert.await([[
        INSERT INTO te_jobs_points (job, kind, label, x, y, z, heading, radius, min_grade, data, updated_by)
        VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
    ]], { p.job, p.kind, p.label, p.x, p.y, p.z, p.heading, p.radius, p.minGrade, json.encode(p.data), who })
    if not p.id then return false end
    if p.kind == 'stash' and not p.data.stashName then
        p.data.stashName = ('%s_%d'):format(p.job, p.id)
        MySQL.update.await('UPDATE te_jobs_points SET data = ? WHERE id = ?', { json.encode(p.data), p.id })
    end
    return true
end

---@return table|nil point, string|nil reason
local function UpsertPoint(input, actor)
    awaitLoaded()
    local previous = type(input) == 'table' and input.id and Points[tonumber(input.id)] or nil
    if type(input) == 'table' and input.id and not previous then return nil, 'not_found' end

    local p, reason = cleanPoint(input, previous)
    if not p then return nil, reason end

    -- A new point only for a job that exists exactly like this (names are case sensitive in Lua).
    if not previous and not (TeJobs.GetJobData and TeJobs.GetJobData(p.job)) then return nil, 'unknown_job' end
    local who = TeJobs.actorId(actor)

    if previous then
        updatePoint(p, who)
    elseif not insertPoint(p, who) then
        return nil, 'db_error'
    end

    Points[p.id] = p
    registerStash(p)
    changed(p.job, isOpenToAll(p) or (previous ~= nil and isOpenToAll(previous)))
    return p
end

local function DeletePoint(id, actor)
    awaitLoaded()
    id = tonumber(id)
    local p = id and Points[id]
    if not p then return nil, 'not_found' end

    -- The contents stay in the inventory on purpose: a point deleted by mistake can be created again
    -- with the same stashName.
    MySQL.update.await('DELETE FROM te_jobs_points WHERE id = ?', { id })
    print(('[te_jobs] point %d (%s/%s) deleted by %s'):format(id, p.job, p.kind, TeJobs.actorId(actor)))
    Points[id] = nil
    if p.kind == 'stash' and TeJobs.SetCooled then TeJobs.SetCooled(p.data.stashName, false) end
    changed(p.job, isOpenToAll(p))
    return true
end

exports('GetPoints', GetPoints)
exports('UpsertPoint', TeJobs.exported(UpsertPoint))
exports('DeletePoint', TeJobs.exported(DeletePoint))

TeJobs.GetPoints = GetPoints
TeJobs.UpsertPoint = UpsertPoint
TeJobs.DeletePoint = DeletePoint
TeJobs.HasStashes = hasInventory

function TeJobs.PointCounts()
    local out = {}
    for _, p in pairs(Points) do out[p.job] = (out[p.job] or 0) + 1 end
    return out
end

--- Minimum grades of the points of a job after a move. fn(old) → new
function TeJobs.RemapPointMinGrades(job, fn, actor)
    local any = false
    for id, p in pairs(Points) do
        if p.job == job then
            local new = fn(p.minGrade or 0)
            if new ~= nil and new ~= p.minGrade then
                p.minGrade = new
                MySQL.update.await('UPDATE te_jobs_points SET min_grade = ?, updated_by = ? WHERE id = ?', { new, actor, id })
                registerStash(p)
                any = true
            end
        end
    end
    if any then changed(job) end
end

--- All points of a job and the contents of its stashes (the job is deleted).
function TeJobs.DeletePointsOfJob(job, actor)
    local stashes, n, everyone = {}, 0, false
    for id, p in pairs(Points) do
        if p.job == job then
            if p.kind == 'stash' and p.data.stashName then
                stashes[#stashes + 1] = p.data.stashName
                if TeJobs.SetCooled then TeJobs.SetCooled(p.data.stashName, false) end
            end
            Points[id] = nil
            n = n + 1
            everyone = everyone or isOpenToAll(p)
        end
    end
    MySQL.update.await('DELETE FROM te_jobs_points WHERE job = ?', { job })
    if #stashes > 0 and hasInventory() then
        for _, stash in ipairs(stashes) do TeJobs.bridge('clearStash', stash) end
    end
    if n > 0 then
        print(('[te_jobs] %d points of %s deleted (job removed) by %s'):format(n, job, tostring(actor)))
        changed(job, everyone)
    end
    return n
end
