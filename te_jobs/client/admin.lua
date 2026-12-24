-- Admin UI (web/): opens it, passes its calls to the server (server/admin/api.lua) and draws the markers of the
-- selected job. The server decides every right; this file only shows what it answered.

local open = false
-- shown inside te_staff's menu: the page there asks by itself (embedOpen) and the focus belongs to te_staff
local embedded = false

-- markers of the selected job

local KIND_COLOURS = { stash = { 70, 140, 255 }, cloakroom = { 200, 120, 255 } }
local MARKER_DISTANCE = 40.0
local LABEL_DISTANCE = 12.0
local MAX_WAIT_MS = 1000
local MIN_SPEED = 8.0   -- m/s assumed at least, so a sprint never skips a marker
-- They stay while the editor is closed, because placing means walking there. Forgotten, they would draw every frame
-- for good, so they end after this long without the editor.
local IDLE_OFF_MS = 10 * 60 * 1000

local markers, drawing, lastOpenAt = {}, false, 0

local function drawText(p)
    local onScreen, sx, sy = World3dToScreen2d(p.coords.x, p.coords.y, p.coords.z + 0.45)
    if not onScreen then return end
    SetTextScale(0.32, 0.32)
    SetTextFont(4)
    SetTextCentre(true)
    SetTextOutline()
    BeginTextCommandDisplayText('STRING')
    AddTextComponentSubstringPlayerName(p.label)
    EndTextCommandDisplayText(sx, sy)
end

--- → distance to the closest marker
local function drawMarkers(pos)
    local closest = math.huge
    for _, p in ipairs(markers) do
        local d = #(pos - p.coords)
        if d < closest then closest = d end
        if d < MARKER_DISTANCE then
            DrawMarker(28, p.coords.x, p.coords.y, p.coords.z, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.35, 0.35, 0.35,
                p.colour[1], p.colour[2], p.colour[3], 120, false, false, 2, false, nil, nil, false)
            if d < LABEL_DISTANCE then drawText(p) end
        end
    end
    return closest
end

--- Runs only while there are markers.
local function startDrawing()
    if drawing then return end
    drawing = true
    CreateThread(function()
        while #markers > 0 do
            if open then lastOpenAt = GetGameTimer() end
            if GetGameTimer() - lastOpenAt > IDLE_OFF_MS then
                markers = {}
            else
                local ped = PlayerPedId()
                local closest = drawMarkers(GetEntityCoords(ped))
                if closest < MARKER_DISTANCE then
                    Wait(0)
                else
                    -- far away: half the time the player needs to get into drawing range
                    local speed = math.max(GetEntitySpeed(ped), MIN_SPEED)
                    Wait(math.min(math.floor((closest - MARKER_DISTANCE) / speed * 500), MAX_WAIT_MS))
                end
            end
        end
        drawing = false
    end)
end

local function setMarkers(points)
    markers = {}
    for _, p in ipairs(type(points) == 'table' and points or {}) do
        local x, y, z = tonumber(p.x), tonumber(p.y), tonumber(p.z)
        if x and y and z then
            markers[#markers + 1] = {
                coords = vector3(x, y, z),
                colour = KIND_COLOURS[p.kind] or { 255, 255, 255 },
                label = tostring(p.label or p.kind),
            }
        end
    end
    lastOpenAt = GetGameTimer()
    if #markers > 0 then startDrawing() end
end

-- the window

local function close()
    if not open then return end
    open = false
    TE.nui.close({ action = 'close' })
end

local function call(name, ...)
    local answer = TE.callback.await('admin:' .. name, ...)
    return type(answer) == 'table' and answer or { ok = false, reason = 'no_answer' }
end

RegisterNetEvent('te_jobs:client:openAdmin', function()
    if open and not embedded then return end
    -- a page in te_staff's menu that was closed with the menu never says so; the own window takes over
    if embedded then open, embedded = false, false end
    local answer = call('menu')
    if not answer.ok then
        local text = answer.reason == 'not_allowed' and L('admin_denied') or L('admin_failed')
        exports.te_bridge:notify({ title = L('admin_title'), text = text, kind = 'error' })
        return
    end
    open = true
    TE.nui.open({ action = 'open', data = answer, texts = TeJobsAdminTexts.of(Config.locale), locale = Config.locale }, {
        onTimeout = function() open = false end,
    })
end)

RegisterNUICallback('close', function(_, cb)
    close()
    cb({ ok = true })
end)

--- The page inside te_staff's menu: the same data as the own window, without taking the focus.
RegisterNUICallback('embedOpen', function(data, cb)
    local answer = call('menu')
    if not answer.ok then return cb(answer) end
    -- the menu's language when te_jobs has texts in it
    local lang = type(data) == 'table' and TeJobsAdminTexts.all[data.lang] and data.lang or Config.locale
    open, embedded = true, true
    cb({ ok = true, data = answer, texts = TeJobsAdminTexts.of(lang), locale = lang })
end)

RegisterNUICallback('embedClose', function(_, cb)
    if embedded then open, embedded = false, false end
    cb({ ok = true })
end)

RegisterNUICallback('call', function(data, cb)
    if not open or type(data) ~= 'table' or type(data.name) ~= 'string' then return cb({ ok = false, reason = 'bad_data' }) end
    local args = type(data.args) == 'table' and data.args or {}
    cb(call(data.name, args[1], args[2], args[3]))
end)

--- Fills coordinate fields; "where I stand" when saving is read by the server instead.
RegisterNUICallback('position', function(_, cb)
    local ped = PlayerPedId()
    local c = GetEntityCoords(ped)
    cb({ ok = true, x = c.x, y = c.y, z = c.z, heading = GetEntityHeading(ped) })
end)

RegisterNUICallback('markers', function(data, cb)
    setMarkers(type(data) == 'table' and data.points)
    cb({ ok = true })
end)

local COLLISION_TIMEOUT_MS = 5000

local function teleport(place)
    local ped = PlayerPedId()
    local vehicle = GetVehiclePedIsIn(ped, false)
    local entity = vehicle ~= 0 and vehicle or ped
    FreezeEntityPosition(entity, true)
    SetPedCoordsKeepVehicle(ped, place.x, place.y, place.z)
    -- the ground arrives later than the player: frozen until then, or one falls through the map
    local deadline = GetGameTimer() + COLLISION_TIMEOUT_MS
    while not HasCollisionLoadedAroundEntity(ped) and GetGameTimer() < deadline do
        RequestCollisionAtCoord(place.x, place.y, place.z)
        Wait(50)
    end
    FreezeEntityPosition(entity, false)
end

RegisterNUICallback('gotoPoint', function(data, cb)
    if not open or type(data) ~= 'table' then return cb({ ok = false, reason = 'bad_data' }) end
    local answer = call('gotoPoint', data.id)
    cb(answer)
    if answer.ok then
        -- embedded, the page tells te_staff to close; the focus is not this resource's to give back
        if embedded then open, embedded = false, false else close() end
        teleport(answer)
    end
end)

AddEventHandler('onResourceStop', function(resource)
    if resource == GetCurrentResourceName() and open then SetNuiFocus(false, false) end
end)
