-- Properties of a vehicle (colours, mods, extras, damage …) as the framework stores them, client:
--   getVehicleProperties(vehicle) → table or nil
--   setVehicleProperties(vehicle, props) → true when applied
-- The table has the common layout of ESX and QBCore (model, plate, color1, color2, modEngine …, extras,
-- neonEnabled, tyreSmokeColor, bodyHealth, engineHealth, fuelLevel, dirtLevel, windowTint, modLivery).
-- Without a framework function the fallback `native` reads and writes the same fields itself.

Integrations.area("vehicleprops", {
    side = "client",
    required = { "get", "set" },
    fallback = "native",
})

Integrations.provide("vehicleprops", {
    id = "esx",
    resources = { "es_extended" },
    get = function(vehicle) return FrameworkObject.get("esx").Game.GetVehicleProperties(vehicle) end,
    set = function(vehicle, props) FrameworkObject.get("esx").Game.SetVehicleProperties(vehicle, props) end,
})

Integrations.provide("vehicleprops", {
    id = "qbcore",
    resources = { "qb-core", "qbx_core" },
    get = function(vehicle) return FrameworkObject.get("qb").Functions.GetVehicleProperties(vehicle) end,
    set = function(vehicle, props) FrameworkObject.get("qb").Functions.SetVehicleProperties(vehicle, props) end,
})

-- ---- fallback: the fields read and written with natives ----

local MOD_NAMES = {
    [0] = "modSpoilers", "modFrontBumper", "modRearBumper", "modSideSkirt", "modExhaust", "modFrame", "modGrille",
    "modHood", "modFender", "modRightFender", "modRoof", "modEngine", "modBrakes", "modTransmission", "modHorns",
    "modSuspension", "modArmor", nil, "modTurbo", nil, "modSmokeEnabled", nil, "modXenon", "modFrontWheels",
    "modBackWheels", "modPlateHolder", "modVanityPlate", "modTrimA", "modOrnaments", "modDashboard", "modDial",
    "modDoorSpeaker", "modSeats", "modSteeringWheel", "modShifterLeavers", "modAPlate", "modSpeakers", "modTrunk",
    "modHydrolic", "modEngineBlock", "modAirFilter", "modStruts", "modArchCover", "modAerials", "modTrimB",
    "modTank", "modWindows", nil, "modLivery",
}
local TOGGLES = { [18] = "modTurbo", [20] = "modSmokeEnabled", [22] = "modXenon" }

--- The props of a vehicle read with natives. Global for the tests.
function VehicleProps_read(vehicle)
    if not DoesEntityExist(vehicle) then return nil end
    local color1, color2 = GetVehicleColours(vehicle)
    local pearl, wheelColor = GetVehicleExtraColours(vehicle)
    local props = {
        model = GetEntityModel(vehicle),
        plate = (GetVehicleNumberPlateText(vehicle) or ""):match("^%s*(.-)%s*$"),
        plateIndex = GetVehicleNumberPlateTextIndex(vehicle),
        bodyHealth = GetVehicleBodyHealth(vehicle), engineHealth = GetVehicleEngineHealth(vehicle),
        tankHealth = GetVehiclePetrolTankHealth(vehicle), fuelLevel = GetVehicleFuelLevel(vehicle),
        dirtLevel = GetVehicleDirtLevel(vehicle), color1 = color1, color2 = color2,
        pearlescentColor = pearl, wheelColor = wheelColor, wheels = GetVehicleWheelType(vehicle),
        windowTint = GetVehicleWindowTint(vehicle), xenonColor = GetVehicleXenonLightsColor(vehicle),
        neonEnabled = {}, neonColor = table.pack(GetVehicleNeonLightsColour(vehicle)),
        tyreSmokeColor = table.pack(GetVehicleTyreSmokeColor(vehicle)), extras = {},
        modLivery = GetVehicleLivery(vehicle),
    }
    props.neonColor.n, props.tyreSmokeColor.n = nil, nil
    for i = 0, 3 do props.neonEnabled[i + 1] = IsVehicleNeonLightEnabled(vehicle, i) end
    for id = 0, 20 do
        if DoesExtraExist(vehicle, id) then props.extras[tostring(id)] = IsVehicleExtraTurnedOn(vehicle, id) == 1 end
    end
    for index, name in pairs(MOD_NAMES) do
        if TOGGLES[index] then props[name] = IsToggleModOn(vehicle, index)
        elseif name ~= "modLivery" or props.modLivery == -1 then props[name] = GetVehicleMod(vehicle, index) end
    end
    return props
end

local function apply(vehicle, props)
    SetVehicleModKit(vehicle, 0)
    if props.plate then SetVehicleNumberPlateText(vehicle, props.plate) end
    if props.plateIndex then SetVehicleNumberPlateTextIndex(vehicle, props.plateIndex) end
    if props.bodyHealth then SetVehicleBodyHealth(vehicle, props.bodyHealth + 0.0) end
    if props.engineHealth then SetVehicleEngineHealth(vehicle, props.engineHealth + 0.0) end
    if props.tankHealth then SetVehiclePetrolTankHealth(vehicle, props.tankHealth + 0.0) end
    if props.fuelLevel then SetVehicleFuelLevel(vehicle, props.fuelLevel + 0.0) end
    if props.dirtLevel then SetVehicleDirtLevel(vehicle, props.dirtLevel + 0.0) end
    if props.color1 or props.color2 then
        local c1, c2 = GetVehicleColours(vehicle)
        if type(props.color1) == "number" then c1 = props.color1 end
        if type(props.color2) == "number" then c2 = props.color2 end
        SetVehicleColours(vehicle, c1, c2)
    end
    if props.pearlescentColor or props.wheelColor then
        local p, w = GetVehicleExtraColours(vehicle)
        SetVehicleExtraColours(vehicle, props.pearlescentColor or p, props.wheelColor or w)
    end
    if props.wheels then SetVehicleWheelType(vehicle, props.wheels) end
    if props.windowTint then SetVehicleWindowTint(vehicle, props.windowTint) end
    for i, on in ipairs(props.neonEnabled or {}) do SetVehicleNeonLightEnabled(vehicle, i - 1, on) end
    if props.neonColor then SetVehicleNeonLightsColour(vehicle, props.neonColor[1], props.neonColor[2], props.neonColor[3]) end
    if props.tyreSmokeColor then SetVehicleTyreSmokeColor(vehicle, props.tyreSmokeColor[1], props.tyreSmokeColor[2], props.tyreSmokeColor[3]) end
    for id, on in pairs(props.extras or {}) do SetVehicleExtra(vehicle, tonumber(id), on and 0 or 1) end
    for index, name in pairs(MOD_NAMES) do
        local value = props[name]
        if value ~= nil then
            if TOGGLES[index] then ToggleVehicleMod(vehicle, index, value == true)
            else SetVehicleMod(vehicle, index, tonumber(value) or -1, false) end
        end
    end
    if props.modLivery and props.modLivery >= 0 then SetVehicleLivery(vehicle, props.modLivery) end
    if props.xenonColor then SetVehicleXenonLightsColor(vehicle, props.xenonColor) end
end

Integrations.provide("vehicleprops", {
    id = "native",
    get = function(vehicle) return VehicleProps_read(vehicle) end,
    set = apply,
})

if not Integrations.IS_SERVER then
    exports("getVehicleProperties", function(vehicle)
        if not vehicle or vehicle == 0 or not DoesEntityExist(vehicle) then return nil end
        local ok, props = Integrations.call("vehicleprops", "get", vehicle)
        return ok and type(props) == "table" and props or nil
    end)
    exports("setVehicleProperties", function(vehicle, props)
        if not vehicle or vehicle == 0 or not DoesEntityExist(vehicle) or type(props) ~= "table" then return false end
        return (Integrations.call("vehicleprops", "set", vehicle, props)) == true
    end)
end
