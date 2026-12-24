-- Owned vehicles of a player for the menu: list, store, add to the database (props, free plate, garages).

MenuVehicles = {}

--- Where a vehicle stands, as text for the list (the data comes from te_bridge: owned_vehicles / player_vehicles).
local function location(vehicle)
    if vehicle.status == 'impound' then
        if vehicle.impoundReason then return T('vehicles.impound_reason', { reason = vehicle.impoundReason }) end
        return vehicle.place or T('vehicles.impound')
    elseif vehicle.status == 'stored' then
        -- the garage script's own words: a vehicle without its garage may be offered in all of them
        if vehicle.place then return vehicle.place end
        local gid = tostring(vehicle.garage or '')
        return gid ~= '' and gid:gsub('_', ' '):gsub('%f[%a]%u', string.upper) or T('vehicles.garage')
    elseif vehicle.position then
        return ('X: %.1f / Y: %.1f / Z: %.1f'):format(vehicle.position.x or 0, vehicle.position.y or 0, vehicle.position.z or 0)
    end
    return nil
end

function MenuVehicles.ownedBy(targetId, callback)
    local characterId = Bridge:getCharacterId(targetId)
    if not characterId then return callback({}) end
    Bridge:getOwnedVehicles(characterId, function(list)
        local vehicles = {}
        for _, v in ipairs(list or {}) do
            local position = v.status == 'out' and v.position or nil
            vehicles[#vehicles + 1] = {
                plate    = v.plate,
                model    = v.model,
                type     = v.type or 'car',
                status   = v.status,
                location = location(v),
                posX     = position and position.x or nil,
                posY     = position and position.y or nil,
                posZ     = position and position.z or nil,
            }
        end
        callback(vehicles)
    end)
end

--- te_bridge sets the status and takes the vehicle out of the world. callback(ok)
function MenuVehicles.store(plate, callback)
    Bridge:storeVehicle(plate, callback)
end

-- Every mod slot explicitly "not fitted" (-1): ESX only walks the keys present when it applies props.
local MOD_SLOTS = {
    'modEngine', 'modBrakes', 'modTransmission', 'modSuspension', 'modArmor',
    'modSpoilers', 'modFrontBumper', 'modRearBumper', 'modSideSkirt', 'modExhaust',
    'modFrame', 'modGrille', 'modHood', 'modFender', 'modRightFender', 'modRoof',
    'modAirFilter', 'modStruts', 'modArchCover', 'modAerials', 'modTrimB', 'modTank',
    'modWindows', 'modLivery', 'modHorns', 'modDial', 'modDoorSpeaker', 'modSeats',
    'modSteeringWheel', 'modShifterLeavers', 'modAPlate', 'modSpeakers', 'modTrunk',
    'modHydrolic', 'modEngineBlock', 'modVanityPlate', 'modTrimA', 'modOrnaments',
    'modDashboard', 'modPlateHolder', 'modFrontWheels', 'modBackWheels',
    'modKit17', 'modKit19', 'modKit21', 'modKit47', 'modKit49',
    'liveryRoof',
}

--- Full vehicle props in the ESX format with neutral factory values. There is no entity to read them from (only a
--- spawn name), and a record with only model and plate comes out of the garage without colour, mods or fuel.
function MenuVehicles.props(model, plate)
    local props = {
        model      = joaat(model),
        plate      = plate,
        plateIndex = 0,

        bodyHealth   = 1000.0,
        engineHealth = 1000.0,
        tankHealth   = 1000.0,
        fuelLevel    = 100.0,
        oilLevel     = 5.0,
        dirtLevel    = 0.0,

        color1           = 0,
        color2           = 0,
        pearlescentColor = 0,
        wheelColor       = 0,
        dashboardColor   = 0,
        interiorColor    = 0,
        paintType1       = 0,
        paintType2       = 0,

        wheels     = 0,
        wheelSize  = 0.0,
        wheelWidth = 0.0,
        windowTint = -1,

        xenonColor              = 255,
        headlightColor          = 255,
        xenonCustomColorEnabled = false,
        xenonCustomColor        = {},

        neonEnabled    = { false, false, false, false },
        neonColor      = { 255, 255, 255 },
        tyreSmokeColor = { 255, 255, 255 },
        extras         = {},

        modSmokeEnabled     = false,
        modTurbo            = false,
        modXenon            = false,
        modBulletProofTires = false,
        modCustomTiresF     = false,
        modCustomTiresR     = false,

        doorStatus          = { [0] = false, false, false, false, false, false },
        windowStatus        = { [0] = true, true, true, true, true, true, true, true },
        tireBurstState      = { [0] = false, false, false, false, false, false },
        tireBurstCompletely = { [0] = false, false, false, false, false, false },
        tireHealth          = { [0] = 1000.0, 1000.0, 1000.0, 1000.0 },
    }
    for _, slot in ipairs(MOD_SLOTS) do props[slot] = -1 end
    return props
end

--- The plate is the primary key of the vehicle table. A clash with a generated plate is bad luck, so it is rolled
--- again; a plate typed by the admin must not be replaced silently (the caller passes a generator that always gives
--- it and attemptsLeft = 1). cb(plate) or cb(nil).
function MenuVehicles.findFreePlate(generator, attemptsLeft, cb)
    local candidate = generator()
    Bridge:isPlateTaken(candidate, function(taken, err)
        if err then return cb(nil) end
        if not taken then return cb(candidate) end
        if attemptsLeft <= 1 then return cb(nil) end
        MenuVehicles.findFreePlate(generator, attemptsLeft - 1, cb)
    end)
end

--- Garages of the garage script (te_bridge, area garage): { name (stored with the vehicle), label, type = car | boat
--- | air }. Only garages for a player's own vehicles; faction garages and impound lots the provider leaves out.
--- Without a script that lists them: empty, and "add to database" offers a free field.
function MenuVehicles.garages()
    local ok, garages = pcall(function() return Bridge:listGarages() end)
    if not ok or type(garages) ~= 'table' then return {} end
    return garages
end

-- Options of "add to database": the garages; without a list the names already in the garage column as suggestions
-- (column nil = no such column).
lib.callback.register('te_staff:getAddCarOptions', function(src, token)
    local session = MenuShared.session(src, token)
    if not session or not HasPermission(session, 'givevehicledb') then return { garages = {} } end
    local garages = MenuVehicles.garages()
    if #garages > 0 then return { source = 'list', garages = garages } end
    local p = promise.new()
    Bridge:getGarageNames(function(result) p:resolve(result) end)
    local result = Citizen.Await(p) or {}
    return { source = result.column and 'free' or 'none', garages = {}, names = result.names or {} }
end)
