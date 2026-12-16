-- Developer tools: coordinates, dev laser, copying vectors and heading.

-- Coordinates as a text display of the HUD script (te_bridge, area hud): sent only on a change and at most four
-- times a second (a HUD script must not be updated every frame).

showCoordsActive = false

local HUD_COORDS     = 'te_staff_coords'
local HUD_COORDS_DEF = { label = 'hud.coords_label', kind = 'text', icon = 'pin', text = '' }

local coordsGen = 0

RegisterNetEvent('te_staff:doShowCoords', function(active)
    local wasActive = showCoordsActive
    showCoordsActive = active == true
    -- One thread only: the generation also ends an old thread still in its wait after a quick off/on.
    if showCoordsActive and not wasActive then
        coordsGen = coordsGen + 1
        local gen = coordsGen
        Citizen.CreateThread(function()
            local function register(text)
                hudRegister(HUD_COORDS, {
                    label = T(HUD_COORDS_DEF.label), kind = HUD_COORDS_DEF.kind,
                    icon = HUD_COORDS_DEF.icon, text = text,
                })
            end
            register('')
            local last
            while showCoordsActive and gen == coordsGen do
                local ped    = PlayerPedId()
                local coords = GetEntityCoords(ped)
                local text   = string.format("X %.1f  Y %.1f  Z %.1f  H %.1f",
                    coords.x, coords.y, coords.z, GetEntityHeading(ped))
                if text ~= last then
                    last = text
                    -- false = display unknown (the HUD script restarted): register again
                    if hudSet(HUD_COORDS, { text = text }) == false then register(text) end
                end
                Citizen.Wait(250)
            end
            -- a newer thread took the display over: do not remove it
            if gen == coordsGen then hudRemove(HUD_COORDS) end
        end)
    end
    SendNUIMessage({ action = 'showCoordsState', active = showCoordsActive })
end)

-- Dev laser: raycast with a NUI panel

devLaserActive = false
local devLaserLastData = nil

local function drawBoundingBox(entity)
    if not DoesEntityExist(entity) then return end
    local model = GetEntityModel(entity)
    if model == 0 then return end
    local min, max = GetModelDimensions(model)
    if not min or not max then return end
    local fw, rg, up, pos = GetEntityMatrix(entity)

    local function tp(lx, ly, lz)
        return vector3(
            pos.x + rg.x*lx + fw.x*ly + up.x*lz,
            pos.y + rg.y*lx + fw.y*ly + up.y*lz,
            pos.z + rg.z*lx + fw.z*ly + up.z*lz
        )
    end

    local c = {
        tp(min.x, min.y, min.z), tp(max.x, min.y, min.z),
        tp(min.x, max.y, min.z), tp(max.x, max.y, min.z),
        tp(min.x, min.y, max.z), tp(max.x, min.y, max.z),
        tp(min.x, max.y, max.z), tp(max.x, max.y, max.z),
    }
    local edges = {
        {1,2},{3,4},{5,6},{7,8},
        {1,3},{2,4},{5,7},{6,8},
        {1,5},{2,6},{3,7},{4,8},
    }
    for _, e in ipairs(edges) do
        local a, b = c[e[1]], c[e[2]]
        DrawLine(a.x, a.y, a.z, b.x, b.y, b.z, 0, 255, 80, 200)
    end
end

local function getModelName(model, eType)
    if eType == 2 then
        local ok, name = pcall(function()
            return GetDisplayNameFromVehicleModel(model)
        end)
        if ok and name and name ~= 'CARNOTFOUND' and name ~= '' then return name end
    end
    return nil
end

RegisterNetEvent('te_staff:doDevLaser', function(active)
    devLaserActive = active
    if not active then
        devLaserLastData = nil
        SendNUIMessage({ action = 'devLaserState', active = false, data = nil })
        return
    end
    SendNUIMessage({ action = 'devLaserState', active = true })
    Citizen.CreateThread(function()
        while devLaserActive do
            local camPos = GetGameplayCamCoord()
            local camRot = GetGameplayCamRot(2)
            local rad    = math.pi / 180.0
            local dir    = vector3(
                -math.sin(camRot.z * rad) * math.cos(camRot.x * rad),
                 math.cos(camRot.z * rad) * math.cos(camRot.x * rad),
                 math.sin(camRot.x * rad)
            )
            local dest = camPos + dir * 500.0
            local _, hit, hitCoords, _, entityHit = GetShapeTestResult(
                StartShapeTestRay(camPos.x, camPos.y, camPos.z, dest.x, dest.y, dest.z, -1, PlayerPedId(), 0)
            )

            if hit == 1 and entityHit ~= 0 and DoesEntityExist(entityHit) then
                local eType    = GetEntityType(entityHit)
                local model    = 0
                pcall(function() model = GetEntityModel(entityHit) end)
                local isNet    = NetworkGetEntityIsNetworked(entityHit)
                local netId    = isNet and NetworkGetNetworkIdFromEntity(entityHit) or 0
                local owner    = isNet and NetworkGetEntityOwner(entityHit) or -1
                local health   = GetEntityHealth(entityHit)
                local rot      = GetEntityRotation(entityHit, 2)
                local heading  = GetEntityHeading(entityHit)
                local vel      = GetEntityVelocity(entityHit)
                local eCoords  = GetEntityCoords(entityHit)

                local typeNames = { [0] = 'Unbekannt', [1] = 'Ped', [2] = 'Fahrzeug', [3] = 'Objekt' }
                local typeName  = typeNames[eType] or 'Unbekannt'

                -- cross-hair at the hit point
                DrawMarker(28, hitCoords.x, hitCoords.y, hitCoords.z, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0,
                    0.04, 0.04, 0.04, 0, 255, 80, 220, false, false, 2, false, nil, nil, false)
                pcall(drawBoundingBox, entityHit)

                local data = {
                    type       = typeName,
                    modelHash  = tostring(model),
                    modelName  = getModelName(model, eType),
                    entityId   = tostring(entityHit),
                    netId      = tostring(netId),
                    owner      = tostring(owner),
                    health     = tostring(health),
                    rot        = string.format('%.2f, %.2f, %.2f', rot.x, rot.y, rot.z),
                    heading    = string.format('%.2f', heading),
                    coords     = string.format('%.4f, %.4f, %.4f', eCoords.x, eCoords.y, eCoords.z),
                    vector3    = string.format('vector3(%.4f, %.4f, %.4f)', eCoords.x, eCoords.y, eCoords.z),
                    vector4    = string.format('vector4(%.4f, %.4f, %.4f, %.4f)', eCoords.x, eCoords.y, eCoords.z, heading),
                    velocity   = string.format('%.2f, %.2f, %.2f', vel.x, vel.y, vel.z),
                    hitX       = hitCoords.x,
                    hitY       = hitCoords.y,
                    hitZ       = hitCoords.z,
                    entityHandle = entityHit,
                }
                devLaserLastData = data
                SendNUIMessage({ action = 'devLaserData', data = data })
            else
                if devLaserLastData ~= nil then
                    devLaserLastData = nil
                    SendNUIMessage({ action = 'devLaserData', data = nil })
                end
            end
            Citizen.Wait(0)
        end
        SendNUIMessage({ action = 'devLaserData', data = nil })
    end)
end)

-- delete the entity
RegisterNUICallback('devLaserDelete', function(data, cb)
    cb({})
    if devLaserLastData then
        local handle = devLaserLastData.entityHandle
        if handle and DoesEntityExist(handle) then
            SetEntityAsMissionEntity(handle, true, true)
            DeleteEntity(handle)
            devLaserLastData = nil
            SendNUIMessage({ action = 'devLaserData', data = nil })
        end
    end
end)

-- log the entity
RegisterNUICallback('devLaserDiscordLog', function(data, cb)
    cb({})
    if devLaserLastData then
        TriggerServerEvent('te_staff:devLaserLog', cachedToken, devLaserLastData)
    end
end)

-- keys of the dev laser (G / H / L)

TE.keybind('te_dl_copy', { description = T('keys.dl_copy'), key = 'G', press = function()
    if not devLaserActive or not devLaserLastData then return end
    SendNUIMessage({ action = 'copyToClipboard', text = devLaserLastData.vector4, label = T('devtools.vector4_copied') })
end })

TE.keybind('te_dl_delete', { description = T('keys.dl_delete'), key = 'H', press = function()
    if not devLaserActive or not devLaserLastData then return end
    local handle = devLaserLastData.entityHandle
    if handle and DoesEntityExist(handle) then
        SetEntityAsMissionEntity(handle, true, true)
        DeleteEntity(handle)
        devLaserLastData = nil
        SendNUIMessage({ action = 'devLaserData', data = nil })
        SendNUIMessage({ action = 'actionSuccess', message = T('devtools.entity_deleted') })
    end
end })

TE.keybind('te_dl_log', { description = T('keys.dl_log'), key = 'L', press = function()
    if not devLaserActive or not devLaserLastData then return end
    TriggerServerEvent('te_staff:devLaserLog', cachedToken, devLaserLastData)
    SendNUIMessage({ action = 'actionSuccess', message = T('devtools.log_sent') })
end })

-- copying coordinates (clipboard through the NUI)

RegisterNetEvent('te_staff:doCopyVector', function(with4d)
    local ped    = PlayerPedId()
    local coords = GetEntityCoords(ped)
    local hdg    = GetEntityHeading(ped)
    local text
    if with4d then
        text = string.format("vector4(%.4f, %.4f, %.4f, %.4f)", coords.x, coords.y, coords.z, hdg)
    else
        text = string.format("vector3(%.4f, %.4f, %.4f)", coords.x, coords.y, coords.z)
    end
    SendNUIMessage({ action = 'copyToClipboard', text = text })
end)

RegisterNetEvent('te_staff:doCopyHeading', function()
    local ped = PlayerPedId()
    local hdg = GetEntityHeading(ped)
    local text = string.format("%.4f", hdg)
    SendNUIMessage({ action = 'copyToClipboard', text = text })
end)
