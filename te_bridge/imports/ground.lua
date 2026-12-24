-- Puts a local ped or object on the floor, loaded into the calling resource after imports/lib.lua:
--   client_script '@te_bridge/imports/ground.lua'
--   TE.ground.find(x, y, z) → foot height, true when a floor was found
--   TE.ground.stand(entity, { x, y, z, h, foot, offset, onMoved })   keeps it on the floor until that is certain
--   TE.ground.release(entity)                                        before deleting the entity
-- The z of a configured place may be the floor or a player's standing height (floor + 1). Far from the player no
-- collision is loaded and every probe misses, and an interior may answer with the terrain below it until it has
-- streamed in: so an entity counts as settled only once its height was measured with the player next to it.

TE.ground = {}

-- a standing ped's centre is this far above its feet; natives that take a foot height add it
local STANDING = 1.0
-- floors further away than this from z belong to another storey
local BELOW, ABOVE = 3.0, 1.0
local LOAD_RANGE, SETTLE_RANGE, FEET_RANGE = 120.0, 15.0, 8.0
local TOLERANCE = 0.1
local MAX_TRIES = 5
local MAP, MAP_AND_OBJECTS = 1, 17

--- How far a height is from what z can mean: the floor itself or the standing height above it.
local function miss(z, height)
    return math.min(math.abs(height - z), math.abs(height - (z - STANDING)))
end

--- The floor among the measured heights, nil without a usable one. Two that fit equally well (a desk top at z, the
--- floor one metre below) → the lower one: nobody stands on the desk.
function TE.ground.pick(z, heights)
    local best
    for _, height in ipairs(heights) do
        if height <= z + ABOVE and height >= z - BELOW then
            local gain = best and miss(z, best) - miss(z, height) or math.huge
            if gain > TOLERANCE or (gain > -TOLERANCE and height < best) then best = height end
        end
    end
    return best, best and miss(z, best) or nil
end

--- The foot height without any floor: z only when somebody standing nearby (feet) proves that z is the floor,
--- otherwise one metre lower. Sunk in is less wrong than floating, and it is corrected as soon as a probe answers.
function TE.ground.fallback(z, feet)
    if feet and math.abs(feet - z) < 0.4 then return z end
    return z - STANDING
end

local function ray(x, y, z, flags, ignore)
    local handle = StartExpensiveSynchronousShapeTestLosProbe(x, y, z + ABOVE, x, y, z - BELOW, flags, ignore or 0, 7)
    local _, hit, at = GetShapeTestResult(handle)
    return (hit == true or hit == 1) and at.z or nil
end

--- The player's feet when they stand near the point, on foot and not in the air.
local function playerFeet(x, y)
    local ped = PlayerPedId()
    local pos = GetEntityCoords(ped)
    local dx, dy = pos.x - x, pos.y - y
    if dx * dx + dy * dy > FEET_RANGE * FEET_RANGE or not IsPedOnFoot(ped) or IsPedFalling(ped) then return nil end
    return pos.z - STANDING
end

--- One measurement, no waiting. ignore = an entity standing at the point. Third value without a floor: true when the
--- player's own height decided, false for the plain guess.
function TE.ground.find(x, y, z, ignore)
    RequestCollisionAtCoord(x, y, z)
    local heights = {}
    local found, ground = GetGroundZFor_3dCoord(x, y, z + ABOVE, false)
    if found == true or found == 1 then heights[1] = ground end
    heights[#heights + 1] = ray(x, y, z, MAP, ignore)
    local best, off = TE.ground.pick(z, heights)
    if not best or off > 0.4 then
        -- floors built from props answer only here; furniture does too, so the map is asked first
        heights[#heights + 1] = ray(x, y, z, MAP_AND_OBJECTS, ignore)
        best = TE.ground.pick(z, heights)
    end
    if best then return best, true end
    local feet = playerFeet(x, y)
    return TE.ground.fallback(z, feet), false, feet ~= nil
end

local standing = {}   -- [entity] = entry
local running = false

local function move(entry, foot)
    local entity, at = entry.entity, entry.at
    SetEntityCoordsNoOffset(entity, at.x, at.y, foot + entry.root, false, false, false)
    if at.h then SetEntityHeading(entity, at.h + 0.0) end
    -- moving ends the tasks of a ped
    if at.onMoved then at.onMoved(entity) end
end

--- One look at an entity; true when nothing is left to do for it.
local function settle(entry, pos)
    local entity, at = entry.entity, entry.at
    if not DoesEntityExist(entity) or GetEntityModel(entity) ~= entry.model then return true end
    local dx, dy, dz = pos.x - at.x, pos.y - at.y, pos.z - at.z
    local distance = math.sqrt(dx * dx + dy * dy + dz * dz)
    if distance > LOAD_RANGE then return false end
    local foot, found, shown = TE.ground.find(at.x, at.y, at.z, entity)
    -- the plain guess says nothing new; it would undo what the player's height showed a moment ago
    foot = (found or shown) and foot + (at.offset or 0.0) or entry.foot
    if math.abs(foot - entry.foot) > TOLERANCE then entry.tries, entry.foot = 0, foot end
    -- a scenario may hold its ped at another height: after a few tries that stays, instead of restarting it forever
    if math.abs(GetEntityCoords(entity).z - (foot + entry.root)) > TOLERANCE and entry.tries < MAX_TRIES then
        entry.tries = entry.tries + 1
        move(entry, foot)
        return false   -- measured again next time: the height is only believed once it was read back
    end
    return found and distance <= SETTLE_RANGE
end

local function run()
    if running then return end
    running = true
    CreateThread(function()
        while next(standing) do
            local pos = GetEntityCoords(PlayerPedId())
            local list = {}
            for _, entry in pairs(standing) do list[#list + 1] = entry end
            local near = false
            for _, entry in ipairs(list) do
                if settle(entry, pos) and standing[entry.entity] == entry then standing[entry.entity] = nil end
                near = near or math.abs(pos.x - entry.at.x) + math.abs(pos.y - entry.at.y) < LOAD_RANGE * 2
            end
            Wait(near and 1000 or 3000)
        end
        running = false
    end)
end

--- at = { x, y, z = the configured height, h?, foot = the foot height it was created at, offset? = metres on top of
--- the floor, root? = its origin above its foot (default: measured), onMoved? = fn(entity), e.g. start its scenario
--- again }.
function TE.ground.stand(entity, at)
    local z = GetEntityCoords(entity).z
    local root = at.root or z - at.foot
    if not at.root and (root < 0.05 or root > 2.0) then root = STANDING end
    standing[entity] = { entity = entity, model = GetEntityModel(entity), at = at, foot = at.foot, root = root, tries = 0 }
    run()
end

function TE.ground.release(entity) standing[entity] = nil end
