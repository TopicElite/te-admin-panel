-- Menu actions on vehicles of other players: repair, fuel, spawn, and owned vehicles in the database.

local register = MenuActions.register

local VEHICLE_TYPES        = { car = true, boat = true, air = true }
local MAX_NICKNAME         = 255
local MAX_GARAGE_NAME      = 60
local PLATE_TRIES_GENERATED = 10

local function trim(value)
    return (tostring(value or ''):match('^%s*(.-)%s*$'))
end

register('repairvehicle', { permission = 'repairvehicle', target = true, run = function(ctx)
    TriggerClientEvent('te_staff:repairVehicle', ctx.targetId)
    ctx:ok('menu.repair_sent')
    ctx:log(ctx.targetId, 'repairVehicle')
end })

register('gastank', { permission = 'gastank', target = true, run = function(ctx)
    TriggerClientEvent('te_staff:doGastank', ctx.targetId)
    ctx:log(ctx.targetId)
end })

register('givevehicle', { permission = 'givevehicle', target = true, run = function(ctx)
    local model = ctx.payload.model or ''
    if model == '' then return ctx:fail('menu.vehicle_model_missing') end
    if not ctx:modelLoaded(TE.callback.await('te_staff:spawnTempVehicle', ctx.targetId, model), model) then return end
    ctx:ok('vehicles.spawned', { name = model })
    ctx:log(ctx.targetId, model .. ' (temp)', { model = model, vehicleType = 'temp' })
end })

--- The fields of "add to database", trimmed; nil after an error message.
local function readNewVehicle(ctx)
    local p = ctx.payload
    local v = {
        model    = trim(p.model):lower(),
        vehType  = tostring(p.vehType or 'car'):lower(),
        plate    = (trim(tostring(p.plate or ''):upper()):gsub('%s+', ' ')),
        garageId = trim(p.garageId),
        nickname = trim(p.nickname),
        -- the server ID typed in the dialog wins over the player selected in the list
        ownerId  = math.tointeger(tonumber(p.ownerOrJob)) or ctx.targetId,
    }
    if v.model == '' then return ctx:fail('menu.vehicle_spawnname_missing') end
    if not VEHICLE_TYPES[v.vehType] then return ctx:fail('menu.vehicle_type_invalid') end
    if v.plate ~= '' and (#v.plate > Plates.maxLength() or not v.plate:match('^[A-Z0-9 ]+$')) then
        return ctx:fail('menu.plate_invalid', { max = Plates.maxLength() })
    end
    if #v.nickname > MAX_NICKNAME then return ctx:fail('menu.nickname_too_long', { max = MAX_NICKNAME }) end
    if v.nickname == '' then v.nickname = v.model end
    return v
end

local function knownGarage(garages, name, vehType)
    for _, g in ipairs(garages) do
        if g.name == name and g.type == vehType then return true end
    end
    return false
end

--- Garage of the new vehicle: only one of the garage script's list with a matching type, otherwise it would land in
--- a garage no garage reads. None chosen: setting defaultGarage, else the first garage of the type. Without a list a
--- free name like in the garage column (ESX `parking`, QB `garage`), empty = the column's default.
--- Returns true and the garage (may be nil), or false after an error message.
local function resolveGarage(ctx, v)
    local garages = MenuVehicles.garages()
    if #garages == 0 then
        if v.garageId == '' then return true, nil end
        if #v.garageId > MAX_GARAGE_NAME or not v.garageId:match('^[%w_%-%. ]+$') then
            ctx:fail('menu.garage_name_invalid', { max = MAX_GARAGE_NAME })
            return false
        end
        return true, v.garageId
    end
    if v.garageId == '' then return true, StaffRules.defaultGarage(Config.DefaultGarage, garages, v.vehType) end
    if not knownGarage(garages, v.garageId, v.vehType) then
        ctx:fail('menu.garage_unknown', { type = v.vehType, garage = v.garageId })
        return false
    end
    return true, v.garageId
end

local function addOwnedVehicle(ctx, v, garageId, plate)
    if not v.ownerId then return ctx:fail('menu.no_target_player') end
    if not ctx:requireCharacter(v.ownerId) then return end
    -- table, columns and owner are te_bridge's business (ESX owned_vehicles, QB player_vehicles); stored in the garage
    Bridge:addOwnedVehicle(v.ownerId, {
        plate = plate, props = MenuVehicles.props(v.model, plate), model = v.model,
        type = v.vehType, garage = garageId, nickname = v.nickname,
    }, function(added)
        if not added then return ctx:fail('menu.vehicle_add_failed') end
        ctx:ok('menu.vehicle_added', { model = v.model, plate = plate, garage = garageId or '–' })
        ctx:log(ctx.targetId, v.model .. ' (DB, plate: ' .. plate .. ')',
            { model = v.model, plate = plate, vehicleType = 'db', garageId = garageId })
    end)
end

register('givevehicledb', { permission = 'givevehicledb', run = function(ctx)
    local v = readNewVehicle(ctx)
    if not v then return end
    local okGarage, garageId = resolveGarage(ctx, v)
    if not okGarage then return end

    -- a typed plate is checked exactly once, a generated one rolled until one is free
    local typed = v.plate ~= ''
    local generator = typed and function() return v.plate end or Plates.generate
    MenuVehicles.findFreePlate(generator, typed and 1 or PLATE_TRIES_GENERATED, function(freePlate)
        if not freePlate then
            return typed and ctx:fail('menu.plate_taken', { plate = v.plate }) or ctx:fail('menu.plate_none_free')
        end
        addOwnedVehicle(ctx, v, garageId, freePlate)
    end)
end })

register('deletevehicledb', { permission = 'deletevehicledb', run = function(ctx)
    if not ctx.targetId then return end
    local plate = ctx.payload.plate or ''
    if plate == '' then return ctx:fail('menu.plate_missing') end
    local characterId = Bridge:getCharacterId(ctx.targetId)
    if not characterId then return ctx:fail('menu.player_not_found') end
    -- te_bridge deletes the character's record and takes the vehicle out of the world (otherwise it stayed drivable
    -- without a record)
    Bridge:deleteOwnedVehicle(characterId, plate, function(deleted)
        if not deleted then return ctx:fail('menu.vehicle_delete_failed') end
        ctx:ok('menu.vehicle_deleted', { plate = plate })
        ctx:log(ctx.targetId, 'delete vehicle ' .. plate, { plate = plate })
    end)
end })

register('storevehicledb', { permission = 'storevehicle', run = function(ctx)
    local plate = ctx.payload.plate or ''
    if plate == '' then return ctx:fail('menu.plate_missing') end
    MenuVehicles.store(plate, function(success)
        if not success then return ctx:fail('menu.vehicle_store_failed') end
        ctx:ok('menu.vehicle_stored', { plate = plate })
        ctx:log(ctx.targetId, 'store vehicle ' .. plate, { plate = plate })
    end)
end })
