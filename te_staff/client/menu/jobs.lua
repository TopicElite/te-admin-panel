-- Tab "Jobs" (editor for te_jobs): passes NUI and server (server/features/jobs.lua) through and draws the markers.
-- For "set here" the SERVER reads the position itself; the client sends no coordinates for it.
-- While "show markers" is on, the client draws every location of the selected job (also with the menu closed), so
-- one sees what is already there while placing; after 10 minutes without the menu they switch off.

local markerPoints = {}   -- { { x, y, z, kind, label } }
local markersOn    = false

local KIND_COLORS = {
    stash     = { 70, 140, 255 },
    cloakroom = { 200, 120, 255 },
}

local function draw3DText(x, y, z, text)
    local onScreen, sx, sy = World3dToScreen2d(x, y, z)
    if not onScreen then return end
    SetTextScale(0.32, 0.32)
    SetTextFont(4)
    SetTextCentre(true)
    SetTextOutline()
    BeginTextCommandDisplayText('STRING')
    AddTextComponentSubstringPlayerName(text)
    EndTextCommandDisplayText(sx, sy)
end

local MARKER_DISTANCE = 40.0
local LABEL_DISTANCE = 12.0
local MAX_WAIT_MS = 1000
local MIN_SPEED = 8.0                    -- m/s assumed at least, so a sprint never skips a marker
-- Selecting a job turns the markers on (app.js), and they stay on with the menu closed while placing. Left on by
-- accident they drew every frame for good: they switch off after this long without the menu (opening it with the
-- job selected turns them on again).
local MARKERS_IDLE_OFF_MS = 10 * 60 * 1000
local lastMenuAt = 0

CreateThread(function()
    while true do
        if not markersOn or #markerPoints == 0 then
            Wait(MAX_WAIT_MS)
        else
            local now = GetGameTimer()
            if IsNuiFocused() then lastMenuAt = now end
            if now - lastMenuAt > MARKERS_IDLE_OFF_MS then
                markersOn, markerPoints = false, {}
            else
                local ped = PlayerPedId()
                local pos = GetEntityCoords(ped)
                local closest = math.huge
                for _, p in ipairs(markerPoints) do
                    local d = #(pos - p.coords)
                    if d < closest then closest = d end
                    if d < MARKER_DISTANCE then
                        DrawMarker(28, p.x, p.y, p.z, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0,
                            0.35, 0.35, 0.35, p.r, p.g, p.b, 120, false, false, 2, false, nil, nil, false)
                        if d < LABEL_DISTANCE then draw3DText(p.x, p.y, p.z + 0.45, p.label) end
                    end
                end
                if closest < MARKER_DISTANCE then
                    Wait(0)
                else
                    -- far away: half the time the player needs to get into drawing range
                    local speed = math.max(GetEntitySpeed(ped), MIN_SPEED)
                    Wait(math.min(math.floor((closest - MARKER_DISTANCE) / speed * 500), MAX_WAIT_MS))
                end
            end
        end
    end
end)

-- NUI → server

RegisterNUICallback('jobsList', function(_, cb)
    TriggerServerEvent('te_staff:jobsList', cachedToken)
    cb({})
end)

RegisterNUICallback('jobDetail', function(data, cb)
    TriggerServerEvent('te_staff:jobDetail', cachedToken, data.name)
    cb({})
end)

RegisterNUICallback('jobPointSave', function(data, cb)
    TriggerServerEvent('te_staff:jobPointSave', cachedToken, data.point, data.here == true)
    cb({})
end)

RegisterNUICallback('jobPointDelete', function(data, cb)
    TriggerServerEvent('te_staff:jobPointDelete', cachedToken, data.id, data.job)
    cb({})
end)

RegisterNUICallback('jobCreate', function(data, cb)
    TriggerServerEvent('te_staff:jobCreate', cachedToken, data.name, data.label, data.whitelisted == true)
    cb({})
end)

RegisterNUICallback('jobSaveGrades', function(data, cb)
    TriggerServerEvent('te_staff:jobSaveGrades', cachedToken, data.def)
    cb({})
end)

RegisterNUICallback('jobSaveSettings', function(data, cb)
    TriggerServerEvent('te_staff:jobSaveSettings', cachedToken, data.name, data.settings)
    cb({})
end)

--- Own position for form fields (blip coordinates). Only a suggestion; te_jobs checks and saves on the server.
RegisterNUICallback('jobMyPosition', function(_, cb)
    local c = GetEntityCoords(PlayerPedId())
    cb({ x = c.x, y = c.y, z = c.z })
end)

RegisterNUICallback('jobGoto', function(data, cb)
    TriggerServerEvent('te_staff:jobGoto', cachedToken, data.x, data.y, data.z)
    cb({})
end)

--- Markers on/off. `points` comes from the NUI (the detail data it has anyway).
RegisterNUICallback('jobMarkers', function(data, cb)
    markersOn = data.enabled == true
    markerPoints = {}
    lastMenuAt = GetGameTimer()
    if markersOn and type(data.points) == 'table' then
        for _, p in ipairs(data.points) do
            local x, y, z = tonumber(p.x), tonumber(p.y), tonumber(p.z)
            if x and y and z then
                local c = KIND_COLORS[p.kind] or { 255, 255, 255 }
                markerPoints[#markerPoints + 1] = { x = x, y = y, z = z, coords = vector3(x, y, z),
                    r = c[1], g = c[2], b = c[3], label = tostring(p.label or p.kind) }
            end
        end
    end
    cb({})
end)

-- server → NUI

RegisterNetEvent('te_staff:jobsListData', function(data)
    SendNUIMessage({ action = 'jobsListData', data = data })
end)

RegisterNetEvent('te_staff:jobDetailData', function(data)
    SendNUIMessage({ action = 'jobDetailData', data = data })
end)

RegisterNetEvent('te_staff:jobsResult', function(data)
    SendNUIMessage({ action = 'jobsResult', data = data })
end)
