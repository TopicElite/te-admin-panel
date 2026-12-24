-- Client: stashes and cloakrooms of the own job and the stashes open to every player. The server answers te_jobs:myPoints with the points of the
-- current job from the minimum grade on and the open stashes.
-- Asked again when the server says so (character loaded, job changed, a point of the job or an open stash changed) and,
-- as a net below, every 30 s if the job differs from the one the points were built for.

local ICONS = {
    stash     = 'fa-solid fa-box-open',
    cloakroom = 'fa-solid fa-shirt',
}
local LABELS = { stash = 'open_stash', cloakroom = 'open_cloakroom' }

local MARKER_DIST = tonumber(Config.markerDistance) or 15.0
local DEFAULT_COLOUR = { 0, 182, 0, 160 }
-- Smallest reach of a point, as in server/points.lua.
local MIN_REACH = 1.5
-- Net below the events: how often the client checks whether its job changed unnoticed.
local RECHECK_MS = 30000

--- markerColour from the settings as r, g, b, a; the default green for a broken value.
local function markerColour()
    local c, out = Config.markerColour, {}
    if type(c) ~= 'table' then return table.unpack(DEFAULT_COLOUR) end
    for i = 1, 4 do
        local n = math.tointeger(tonumber(c[i]))
        if not n or n < 0 or n > 255 then return table.unpack(DEFAULT_COLOUR) end
        out[i] = n
    end
    return table.unpack(out)
end
local MARKER_R, MARKER_G, MARKER_B, MARKER_A = markerColour()
local markers = {}      -- [id] = lib.points object
local built = {}        -- [id] = true while a target point exists
local myJob = nil      -- 'job:grade' the points were built for
local busy = false
local again = false    -- asked for while busy: the answer under way may be older than the change

local function jobKey(state)
    return state.job and (state.job .. ':' .. tostring(state.grade)) or nil
end

local function askServer()
    local ok, state = pcall(lib.callback.await, 'te_jobs:myPoints', false)
    if ok and type(state) == 'table' then return state end
    return nil
end

local function interact(p)
    if p.kind == 'stash' then
        TriggerServerEvent('te_jobs:openStash', p.id)
    elseif p.kind == 'cloakroom' then
        local ok, opened = pcall(function() return exports.te_bridge:openOutfitMenu() end)
        if not ok or opened == false then exports.te_bridge:notify({ text = L('no_clothing'), kind = 'error' }) end
    end
end

local function clear()
    if next(built) then exports.te_bridge:removeTargetPoints('point:') end
    for _, m in pairs(markers) do m:remove() end
    built, markers = {}, {}
end

local function build(p)
    local coords = vector3(p.x, p.y, p.z)
    -- te_bridge: target script of the server, or a help text with E without one.
    exports.te_bridge:addTargetPoint('point:' .. p.id, coords, {{
        name = 'te_jobs_' .. p.kind,
        icon = ICONS[p.kind],
        label = (p.label ~= '' and p.label) or L(LABELS[p.kind]),
        -- radius from the panel = how far away the player may be
        distance = math.max(tonumber(p.radius) or 0, MIN_REACH),
        onSelect = function() interact(p) end,
    }})
    built[p.id] = true
    if MARKER_DIST > 0 then
        markers[p.id] = lib.points.new({
            coords = coords,
            distance = MARKER_DIST,
            nearby = function()
                DrawMarker(2, coords.x, coords.y, coords.z, 0.0, 0.0, 0.0, 0.0, 180.0, 0.0,
                    0.2, 0.2, 0.2, MARKER_R, MARKER_G, MARKER_B, MARKER_A, false, true, 2, false, nil, nil, false)
            end,
        })
    end
end

local function refresh()
    if busy then again = true return end
    busy = true
    local state
    repeat
        again = false
        state = askServer()
    until not again
    busy = false
    if not state then return end
    clear()
    myJob = jobKey(state)
    for _, p in ipairs(state.points or {}) do
        -- Stashes need an inventory with stashes (te_bridge); without one the point is not shown.
        if p.kind ~= 'stash' or state.inventory then build(p) end
    end
end

RegisterNetEvent('te_jobs:client:pointsChanged', function(job)
    -- Without a job name it is meant for this client (own job changed, open stash); with one only when it is the own job.
    if job and myJob and myJob:match('^(.-):') ~= job then return end
    CreateThread(refresh)
end)

CreateThread(function()
    -- After `restart te_bridge` this client may start te_jobs before te_bridge (addTargetPoint & co.).
    TE.waitForBridge()
    refresh()
    while true do
        Wait(RECHECK_MS)
        local state = askServer()
        if state and jobKey(state) ~= myJob then refresh() end
    end
end)

AddEventHandler('onResourceStop', function(resource)
    if resource == GetCurrentResourceName() then clear() end
end)
