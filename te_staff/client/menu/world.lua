-- Tab "World" (editor for te_world: blips, NPCs, elevators): passes NUI and server (server/features/world.lua)
-- through. "Set here" puts the own position into the form (worldMyPosition); te_world checks and saves on the server.
-- No deleting in the game, only in the web panel.

RegisterNUICallback('worldData', function(_, cb)
    TriggerServerEvent('te_staff:worldData', cachedToken)
    cb({})
end)

RegisterNUICallback('worldSave', function(data, cb)
    TriggerServerEvent('te_staff:worldSave', cachedToken, data.kind, data.data, data.here == true, data.hereFloor)
    cb({})
end)

RegisterNUICallback('worldGoto', function(data, cb)
    TriggerServerEvent('te_staff:worldGoto', cachedToken, data.x, data.y, data.z)
    cb({})
end)

--- Own position and heading for the form (body height, like the jobs).
RegisterNUICallback('worldMyPosition', function(_, cb)
    local ped = PlayerPedId()
    local c = GetEntityCoords(ped)
    cb({ x = c.x, y = c.y, z = c.z, heading = GetEntityHeading(ped) })
end)

RegisterNetEvent('te_staff:worldData', function(data)
    SendNUIMessage({ action = 'worldData', data = data })
end)

RegisterNetEvent('te_staff:worldResult', function(data)
    SendNUIMessage({ action = 'worldResult', data = data })
end)
