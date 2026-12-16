-- Client: elevators. Every floor is a stop and a destination: te_bridge puts an interaction point there
-- (target script, or a help text with E without one); the option "Elevator" opens a menu with the other
-- floors (te_bridge area menu) → fade out, ride, fade in. Without a menu script the option rides to the
-- next floor the player may use. A small marker (markerColour) shows where to look; the ride time comes
-- from elevatorRide.
--
-- Per floor, optional: description (line in the menu), jobs ({ jobname = minimum grade }, otherwise
-- everybody), arrivalOnly (arrival only: no target object, no marker). Per elevator, optional:
-- direct = passage with exactly two points, the option jumps to the other one without a menu.
-- The job of the player comes from the server (te_bridge, any framework).

local MARKER_DIST = tonumber(Config.markerDistance) or 12.0
local MARKER_R, MARKER_G, MARKER_B, MARKER_A = TeWorldRules.markerColour(Config)
local INTERACT_DISTANCE = 2.0
local FADE_MS = 450
-- Collision may need longer than the ride; after this much extra time the player is let go anyway.
local COLLISION_GRACE_MS = 5000
local MENU_ID = 'te_world_elevator'
local markers = {}   -- [key] = lib.points object

local function key(id, i) return ('elevator:%d:%d'):format(id, i) end

--- Job of the player, asked fresh when the menu opens (a job change needs no event).
local function playerJob()
    local ok, job = pcall(lib.callback.await, 'te_world:job', false)
    return ok and job or nil
end

local function allowed(floor, job)
    if not floor.jobs or next(floor.jobs) == nil then return true end
    local minGrade = job and floor.jobs[job.name]
    return minGrade ~= nil and (job.grade or 0) >= minGrade
end

-- No elevator in a vehicle or while dead (also the common state bag `isDead` of death scripts).
local function canUse()
    return not cache.vehicle and not IsPedDeadOrDying(cache.ped, true) and LocalPlayer.state.isDead ~= true
end

local busy = false

--- Waits the ride time and for the collision at the destination: on far jumps (passage) the player
--- would fall through the floor otherwise.
local function awaitArrival(ped, x, y, z, rideMs)
    local arrive = GetGameTimer() + rideMs
    local giveUp = arrive + COLLISION_GRACE_MS
    while GetGameTimer() < giveUp and (GetGameTimer() < arrive or not HasCollisionLoadedAroundEntity(ped)) do
        RequestCollisionAtCoord(x, y, z)
        Wait(0)
    end
end

local function travel(e, from, to)
    if busy or not canUse() then return end
    busy = true
    local floor = e.floors[to]
    local ped = cache.ped
    local x, y, z = floor.x + 0.0, floor.y + 0.0, floor.z + 0.0

    DoScreenFadeOut(FADE_MS)
    Wait(FADE_MS + 25)
    FreezeEntityPosition(ped, true)
    RequestCollisionAtCoord(x, y, z)
    SetEntityCoordsNoOffset(ped, x, y, z, false, false, false)
    if floor.heading and floor.heading ~= 0 then SetEntityHeading(ped, floor.heading + 0.0) end

    awaitArrival(ped, x, y, z, TeWorldRules.rideMs(Config, to - from, e.direct))

    FreezeEntityPosition(ped, false)
    DoScreenFadeIn(FADE_MS)
    busy = false
end

local function openMenu(e, here)
    local job = playerJob()
    if e.direct then
        local target = here == 1 and 2 or 1
        if allowed(e.floors[target], job) then
            travel(e, here, target)
        else
            exports.te_bridge:notify({ title = e.name, text = L('no_access'), kind = 'error' })
        end
        return
    end

    local options = {}
    for i, f in ipairs(e.floors) do
        local isHere, ok = i == here, allowed(f, job)
        options[#options + 1] = {
            title = f.label,
            icon = isHere and 'location-dot' or (ok and 'elevator' or 'lock'),
            description = isHere and L('you_are_here') or (not ok and L('no_access')) or f.description,
            disabled = isHere or not ok,
            onSelect = function() travel(e, here, i) end,
        }
    end
    local shown = exports.te_bridge:showMenu({ id = MENU_ID, title = e.name ~= '' and e.name or L('elevator'), options = options })
    if shown then return end
    local nextStop = TeWorldRules.nextStop(#e.floors, here, function(i) return allowed(e.floors[i], job) end)
    if nextStop then travel(e, here, nextStop) end
end

local function clear(id)
    local prefix = ('elevator:%d:'):format(id)
    exports.te_bridge:removeTargetPoints(prefix)
    for k, p in pairs(markers) do
        if k:sub(1, #prefix) == prefix then p:remove() markers[k] = nil end
    end
end

--- Target object and marker of one stop.
local function addStop(id, e, i, f)
    local c = vec3(f.x, f.y, f.z)
    exports.te_bridge:addTargetPoint(key(id, i), c, {{
        name = 'te_world_elevator',
        icon = e.direct and 'fa-solid fa-door-open' or 'fa-solid fa-elevator',
        label = e.direct and (e.name ~= '' and e.name or L('passage')) or L('elevator'),
        distance = INTERACT_DISTANCE,
        canInteract = function() return not busy and canUse() end,
        onSelect = function() openMenu(e, i) end,
    }})
    markers[key(id, i)] = lib.points.new({
        coords = c,
        distance = MARKER_DIST,
        nearby = function()
            DrawMarker(20, c.x, c.y, c.z, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0,
                0.25, 0.25, 0.25, MARKER_R, MARKER_G, MARKER_B, MARKER_A, false, true, 2, false, nil, nil, false)
        end,
    })
end

World.on('elevator', function(id, e)
    clear(id)
    if not e or not e.enabled or #(e.floors or {}) < 2 then return end
    for i, f in ipairs(e.floors) do
        if not f.arrivalOnly then addStop(id, e, i, f) end
    end
end)
