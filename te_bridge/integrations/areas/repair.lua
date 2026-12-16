-- Client export repairVehicle(vehicle), keeps the fuel level (SetVehicleFixed resets the tank). A
-- provider gets (vehicle). No known script: mechanic scripts differ too much, point the area at an export.

Integrations.area("repair", {
    side = "client",
    required = { "repair" },
    custom = "repair",
    fallback = "native",
})

Integrations.provide("repair", {
    id = "native",
    repair = function(vehicle)
        SetVehicleFixed(vehicle)
        SetVehicleDeformationFixed(vehicle)
        SetVehicleEngineHealth(vehicle, 1000.0)
        SetVehicleBodyHealth(vehicle, 1000.0)
        SetVehiclePetrolTankHealth(vehicle, 1000.0)
        SetVehicleUndriveable(vehicle, false)
    end,
})

if not Integrations.IS_SERVER then
    exports("repairVehicle", function(vehicle)
        if not vehicle or vehicle == 0 or not DoesEntityExist(vehicle) then return false end
        local level = GetVehicleFuelLevel(vehicle)
        local ok = Integrations.call("repair", "repair", vehicle)
        Integrations.call("fuel", "set", vehicle, level)
        return ok
    end)
end
