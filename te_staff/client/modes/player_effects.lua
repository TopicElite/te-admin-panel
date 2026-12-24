-- Effects the server triggers on a player: heal, food, teleport, mark, clothing, armour, fuel, clear area, ped,
-- vehicle, repair. Hunger and thirst go through te_bridge (area needs).
function fillFoodAndWater()
    exports.te_bridge:fillNeeds()
end

RegisterNetEvent('te_staff:doRevive', function()
    local ped = PlayerPedId()
    NetworkResurrectLocalPlayer(GetEntityCoords(ped), true, true)
    SetEntityHealth(ped, 200)
    ClearPedBloodDamage(ped)
    fillFoodAndWater()
end)

RegisterNetEvent('te_staff:doHeal', function()
    local ped = PlayerPedId()
    SetEntityHealth(ped, 200)
    ClearPedBloodDamage(ped)
    fillFoodAndWater()
end)

-- after a revive (server/menu/actions/player.lua), so food and drink are full
RegisterNetEvent('te_staff:fillFoodAfterRevive', function()
    fillFoodAndWater()
end)

RegisterNetEvent('te_staff:doFreeze', function(freeze)
    FreezeEntityPosition(PlayerPedId(), freeze)
end)

RegisterNetEvent('te_staff:doKill', function()
    SetEntityHealth(PlayerPedId(), 0)
end)

local function teleportToCoords(coords)
    if noclipEnabled then
        noclipTeleport(coords.x, coords.y, coords.z)
        return
    end
    local ped = PlayerPedId()
    local veh = GetVehiclePedIsIn(ped, false)
    if veh ~= 0 then
        SetEntityCoords(veh, coords.x, coords.y, coords.z, false, false, false, false)
    else
        SetEntityCoords(ped, coords.x, coords.y, coords.z, false, false, false, false)
    end
end

RegisterNetEvent('te_staff:doGoto', function(coords)
    teleportToCoords(coords)
end)

RegisterNetEvent('te_staff:doBring', function(coords)
    teleportToCoords(coords)
end)

-- Teleport (quick menu: waypoint/coords/back, Staff Center: to a vehicle, tab Jobs: "go"). Only the server
-- triggers it after its right, duty and log check; the coordinates come from the client (waypoint, input, last
-- position before noclip), the server does not know them.

-- Waypoint: the ground under the marker is unknown until its collision is loaded, so the scene is loaded from the top
-- down in steps of 25 and the first ground z found is taken.
local function teleportToWaypointGround(x, y)
    Citizen.CreateThread(function()
        local ped     = PlayerPedId()
        local vehicle = GetVehiclePedIsIn(ped, false)
        local entity  = vehicle > 0 and vehicle or ped
        DoScreenFadeOut(500)
        while not IsScreenFadedOut() do Wait(0) end
        FreezeEntityPosition(entity, true)
        local found, groundZ
        for z = 950.0, 0.0, -25.0 do
            NewLoadSceneStart(x, y, z, x, y, z, 50.0, 0)
            local t = GetGameTimer()
            while IsNetworkLoadingScene() do
                if GetGameTimer() - t > 1000 then break end
                Wait(0)
            end
            NewLoadSceneStop()
            SetPedCoordsKeepVehicle(ped, x, y, z)
            t = GetGameTimer()
            while not HasCollisionLoadedAroundEntity(ped) do
                RequestCollisionAtCoord(x, y, z)
                if GetGameTimer() - t > 1000 then break end
                Wait(0)
            end
            found, groundZ = GetGroundZFor_3dCoord(x, y, z, false)
            if found then
                SetPedCoordsKeepVehicle(ped, x, y, groundZ)
                break
            end
            Wait(0)
        end
        if not found then
            SetPedCoordsKeepVehicle(ped, x, y, 300.0)
        end
        FreezeEntityPosition(entity, false)
        DoScreenFadeIn(500)
    end)
end

RegisterNetEvent('te_staff:doTeleport', function(x, y, z, mode)
    if mode == 'waypoint' then
        if noclipEnabled then
            noclipTeleport(x, y, 300.0)
        else
            teleportToWaypointGround(x, y)
        end
        return
    end
    -- a little above the vehicle, otherwise one stands inside it
    local targetZ = (mode == 'vehicle' and not noclipEnabled) and (z + 1.0) or z
    teleportToCoords(vector3(x, y, targetZ))
end)

-- The editor of te_world teleported the player: in noclip the loop would put him back, so the camera follows.
AddEventHandler('te_world:teleported', function(x, y, z)
    noclipTeleport(x, y, z)
end)

-- marking a player

local playerBlip = nil

RegisterNetEvent('te_staff:doMarkPlayer', function(targetServerId, mark)
    if playerBlip then RemoveBlip(playerBlip); playerBlip = nil end
    if not mark then return end
    local targetLocal = GetPlayerFromServerId(targetServerId)
    if targetLocal == -1 then return end
    local ped = GetPlayerPed(targetLocal)
    playerBlip = AddBlipForEntity(ped)
    SetBlipColour(playerBlip, 1)   -- rot
    SetBlipScale(playerBlip, 1.2)
    BeginTextCommandSetBlipName("STRING")
    AddTextComponentSubstringPlayerName(T("effects.marked_player"))
    EndTextCommandSetBlipName(playerBlip)
end)

-- clothing menu of the player

RegisterNetEvent('te_staff:doOpenClothing', function()
    -- through te_bridge (area clothing)
    if not exports.te_bridge:openClothing() then
        hudNotify(T('effects.clothing_title'), T('effects.clothing_missing'), 'error')
    end
end)

-- the target's inventory for the admin (ox_inventory)

RegisterNetEvent('te_staff:doOpenInventory', function(targetServerId)
    local targetLocal = GetPlayerFromServerId(targetServerId)
    if targetLocal == -1 then return end
    local ok, _ = pcall(function()
        exports.ox_inventory:openInventory('player', targetServerId)
    end)
    if not ok then
        logger.warn("[PlayerEffects] ox_inventory:openInventory not available")
    end
end)

-- armour

RegisterNetEvent('te_staff:doArmor', function()
    SetPedArmour(PlayerPedId(), 100)
end)

-- fuel

RegisterNetEvent('te_staff:doGastank', function()
    local veh = GetVehiclePedIsIn(PlayerPedId(), false)
    if veh ~= 0 then
        exports.te_bridge:setFuel(veh, 100.0)   -- fuel script of te_bridge (area fuel)
    end
end)

-- Clearing an area, shared with the server (server/menu/actions/server.lua): the server deletes the networked
-- entities (no ownership hurdle, server-spawned ones included). Here only what the server does not see: entities
-- local to the client and the ambient debris ClearAreaLeaveVehicleHealth clears (wrecks, bodies, projectiles, fire).
-- Without ownership DeleteEntity fails silently on the client, so control is requested first for networked ones;
-- that does not always work, which is why the server clears in parallel anyway.
local function deleteEntitySafe(entity)
    if not DoesEntityExist(entity) then return false end

    if NetworkGetEntityIsNetworked(entity) then
        local netId = NetworkGetNetworkIdFromEntity(entity)
        SetNetworkIdCanMigrate(netId, true)
        local tries = 0
        while not NetworkHasControlOfEntity(entity) and tries < 10 do
            NetworkRequestControlOfEntity(entity)
            Citizen.Wait(10)
            tries = tries + 1
        end
        if not NetworkHasControlOfEntity(entity) then return false end
    end

    SetEntityAsMissionEntity(entity, true, true)
    DeleteEntity(entity)
    return not DoesEntityExist(entity)
end

local function clearPool(poolName, radius, onDelete)
    local coords = GetEntityCoords(PlayerPedId())
    local count  = 0
    for _, entity in ipairs(GetGamePool(poolName)) do
        if DoesEntityExist(entity) and #(coords - GetEntityCoords(entity)) <= radius then
            if onDelete then onDelete(entity) end
            if deleteEntitySafe(entity) then count = count + 1 end
        end
    end
    return count
end

local function deleteVehicleHook(veh)
    local ped = GetPedInVehicleSeat(veh, -1)
    if ped ~= 0 and ped ~= PlayerPedId() then
        TaskLeaveVehicle(ped, veh, 4096)
        Citizen.Wait(400)
    end
    exports.te_bridge:releaseVehicle(veh)   -- parking system (te_bridge, area persistence); deleted here afterwards
end

RegisterNetEvent('te_staff:doClearArea', function(radius)
    Citizen.CreateThread(function()
        radius = tonumber(radius) or 50.0
        local vehicles = clearPool('CVehicle', radius, deleteVehicleHook)

        -- txAdmin uses this native for its "clear area": it also clears ambient debris no pool loop catches (wrecks,
        -- bodies, projectiles, fire); local only
        local coords = GetEntityCoords(PlayerPedId())
        ClearAreaLeaveVehicleHealth(coords.x, coords.y, coords.z, radius + 0.0,
            false, false, false, false, false)

        logger.info("[ClearArea] %d vehicles removed locally (radius %.1f)", vehicles, radius)
    end)
end)

RegisterNetEvent('te_staff:doClearProps', function(radius)
    Citizen.CreateThread(function()
        radius = tonumber(radius) or 10.0
        local count = clearPool('CObject', radius)
        logger.info("[ClearProps] %d props removed locally (radius %.1f)", count, radius)
    end)
end)

RegisterNetEvent('te_staff:doClearVehicles', function(radius)
    Citizen.CreateThread(function()
        radius = tonumber(radius) or 15.0
        local count = clearPool('CVehicle', radius, deleteVehicleHook)
        logger.info("[ClearVehicles] %d vehicles removed locally (radius %.1f)", count, radius)
    end)
end)

-- ped model; answers whether it worked, for the admin's message

TE.callback.register('te_staff:setPed', function(modelName)
    local model = GetHashKey(modelName)
    if not LoadModel(model) then
        logger.warn("[Ped] model not loaded: %s", modelName)
        return false
    end
    SetPlayerModel(PlayerId(), model)
    SetModelAsNoLongerNeeded(model)
    return true
end)

-- a temporary vehicle for a player; answers whether it worked, for the admin's message

TE.callback.register('te_staff:spawnTempVehicle', function(modelName)
    local model = GetHashKey(modelName)
    if not LoadModel(model) then
        logger.warn("[Vehicle] model not loaded: %s", modelName)
        return false
    end
    local ped     = PlayerPedId()
    local coords  = GetEntityCoords(ped)
    local heading = GetEntityHeading(ped)
    local veh     = CreateVehicle(model, coords.x, coords.y, coords.z, heading, true, false)
    SetPedIntoVehicle(ped, veh, -1)
    SetVehicleEngineOn(veh, true, true, false)
    -- keys through te_bridge (area keys), otherwise an engine lock holds
    exports.te_bridge:giveKeys(veh)
    SetEntityAsNoLongerNeeded(veh)
    SetModelAsNoLongerNeeded(model)
    return true
end)

-- repair

RegisterNetEvent('te_staff:repairVehicle', function()
    local ped = PlayerPedId()
    local veh = GetVehiclePedIsIn(ped, false)
    if not DoesEntityExist(veh) or veh == 0 then return end
    -- repair script of te_bridge (area repair), otherwise native; the fuel level stays
    exports.te_bridge:repairVehicle(veh)
    SetVehicleEngineOn(veh, true, true, false)
end)

