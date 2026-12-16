-- Scripts that respawn parked vehicles. Exports on both sides: releaseVehicle(vehicle) only tells the
-- script that the vehicle is about to go, deleteVehicle(vehicle) also deletes it (true = it is gone).
-- A provider gets (vehicle).

Integrations.area("persistence", {
    side = "shared",
    required = { "release" },
    custom = "release",
})

Integrations.provide("persistence", {
    id = "AdvancedParking",
    resources = { "AdvancedParking" },
    release = function(vehicle) exports.AdvancedParking:DeleteVehicle(vehicle) end,
})

local function releaseVehicle(vehicle)
    if not vehicle or vehicle == 0 or not DoesEntityExist(vehicle) then return false end
    return (Integrations.call("persistence", "release", vehicle))
end

local function deleteVehicle(vehicle)
    if not vehicle or vehicle == 0 or not DoesEntityExist(vehicle) then return true end
    if Integrations.IS_SERVER then
        releaseVehicle(vehicle)
        if DoesEntityExist(vehicle) then DeleteEntity(vehicle) end
    else
        SetEntityAsMissionEntity(vehicle, true, true)
        releaseVehicle(vehicle)
        if DoesEntityExist(vehicle) then DeleteVehicle(vehicle) end
    end
    return not DoesEntityExist(vehicle)
end

exports("releaseVehicle", releaseVehicle)
exports("deleteVehicle", deleteVehicle)
