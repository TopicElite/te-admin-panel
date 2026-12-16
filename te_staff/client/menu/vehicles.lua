-- Vehicle spawner and the actions on the admin's own vehicle. The callbacks only start the round trip to the server
-- (right and log there, action `selfvehicle`); carried out after te_staff:doSelfVehicle. The quick menu takes the
-- same way.

local function action(name, targetId, payload)
    TriggerServerEvent('te_staff:action', cachedToken, name, targetId, payload or {})
end

local function nuiOk(key, vars)
    SendNUIMessage({ action = 'actionSuccess', message = T(key, vars) })
end

local function nuiError(key, vars)
    SendNUIMessage({ action = 'actionError', message = T(key, vars) })
end

-- Addon vehicles need no list of their own: GetAllVehicleModels() knows every streamed model, and
-- _buildVehicleList() (config/client/vehicles.lua) marks them with import = true.
RegisterNUICallback('requestVehicleList', function(_, cb)
    local vehicles = {}
    for _, v in ipairs(Config and Config.Vehicles or {}) do vehicles[#vehicles + 1] = v end
    local categories = {}
    for i, c in ipairs(Config and Config.VehicleCategories or {}) do
        categories[i] = { id = c.id, label = T('vehicles.category.' .. c.id) }
    end
    cb({ vehicles = vehicles, categories = categories })
end)

RegisterNUICallback('spawnAdminVehicle', function(data, cb)
    cb({})
    action('selfvehicle', nil, { mode = 'spawn', model = data.model, label = data.label })
end)

RegisterNUICallback('adminVehicleAction', function(data, cb)
    cb({})
    if GetVehiclePedIsIn(PlayerPedId(), false) == 0 then return nuiError('vehicles.not_in_vehicle') end
    data.mode = data.action or ''
    action('selfvehicle', nil, data)
end)

RegisterNUICallback('deleteVehicle', function(data, cb)
    action('deletevehicledb', data.targetId, { plate = data.plate })
    cb({})
end)

RegisterNUICallback('storeVehicle', function(data, cb)
    action('storevehicledb', data.targetId, { plate = data.plate })
    cb({})
end)

-- "Add to database": only garages, it creates player vehicles only.
-- source: list = garages of the garage script (te_bridge, area garage), free = free field with suggestions (names),
-- none = no garage column
RegisterNUICallback('requestAddCarOptions', function(_, cb)
    local result = lib.callback.await('te_staff:getAddCarOptions', false, cachedToken) or {}
    cb({ source = result.source or 'list', garages = result.garages or {}, names = result.names or {} })
end)

RegisterNUICallback('teleportToVehicle', function(data, cb)
    cb({})
    local x, y, z = tonumber(data.x), tonumber(data.y), tonumber(data.z)
    if not x or not y or not z then return end
    action('vehicleteleport', nil, { x = x, y = y, z = z, plate = data.plate })
end)

local TUNE_MODS = { 11, 12, 13, 15 }   -- engine, brakes, transmission, suspension
local MOD_TURBO = 18

local function spawn(data)
    Citizen.CreateThread(function()
        local modelName = (data.model or ''):lower():gsub('%s+', '')
        local model     = GetHashKey(modelName)
        if not lib.requestModel(model, 5000) then return nuiError('vehicles.model_not_found', { model = modelName }) end

        local ped = PlayerPedId()
        -- Only the vehicle the admin SITS in goes, or the new one would stand inside it. `false` matters: with
        -- `true` the native gives the last vehicle used, and a spawn on foot would delete one parked somewhere.
        local oldVeh = GetVehiclePedIsIn(ped, false)
        if oldVeh ~= 0 then exports.te_bridge:deleteVehicle(oldVeh) end   -- with the parking system (area persistence)

        local coords = GetEntityCoords(ped)
        local veh    = CreateVehicle(model, coords.x, coords.y, coords.z, GetEntityHeading(ped), true, false)
        SetPedIntoVehicle(ped, veh, -1)
        SetVehicleEngineOn(veh, true, true, false)
        SetEntityAsNoLongerNeeded(veh)
        SetModelAsNoLongerNeeded(model)
        -- Keys through te_bridge (area keys); with an engine lock one could get in but not drive off.
        exports.te_bridge:giveKeys(veh)
        nuiOk('vehicles.spawned', { name = data.label or modelName })
    end)
end

local OWN_VEHICLE_ACTIONS = {
    -- te_bridge (area repair) keeps the fuel level
    repair = function(veh)
        exports.te_bridge:repairVehicle(veh)
        nuiOk('vehicles.repaired')
    end,
    fuel = function(veh)
        exports.te_bridge:setFuel(veh, 100.0)
        nuiOk('vehicles.fueled')
    end,
    fulltune = function(veh)
        SetVehicleModKit(veh, 0)
        for _, modType in ipairs(TUNE_MODS) do
            local maxMod = GetNumVehicleMods(veh, modType) - 1
            if maxMod > 0 then SetVehicleMod(veh, modType, maxMod, false) end
        end
        ToggleVehicleMod(veh, MOD_TURBO, true)
        nuiOk('vehicles.tuned')
    end,
    color = function(veh, data)
        local p, s = data.primary, data.secondary
        if p then SetVehicleCustomPrimaryColour(veh, p.r, p.g, p.b) end
        if s then SetVehicleCustomSecondaryColour(veh, s.r, s.g, s.b) end
        nuiOk('vehicles.recolored')
    end,
    delete = function(veh)
        Citizen.CreateThread(function()
            TaskLeaveVehicle(PlayerPedId(), veh, 4096)
            Citizen.Wait(400)
            if DoesEntityExist(veh) then exports.te_bridge:deleteVehicle(veh) end
        end)
        nuiOk('vehicles.deleted')
    end,
}

-- the only way these actions are carried out; only the server triggers it
RegisterNetEvent('te_staff:doSelfVehicle', function(mode, data)
    data = type(data) == 'table' and data or {}
    if mode == 'spawn' then return spawn(data) end
    local veh = GetVehiclePedIsIn(PlayerPedId(), false)
    if veh == 0 then return nuiError('vehicles.not_in_vehicle') end
    local run = OWN_VEHICLE_ACTIONS[mode]
    if run then run(veh, data) end
end)
