-- Client export setFuel(vehicle, level), level 0-100. A provider gets (vehicle, level).

Integrations.area("fuel", {
    side = "client",
    required = { "set" },
    custom = "set",
    fallback = "native",
})

Integrations.provide("fuel", {
    id = "native",
    set = function(vehicle, level) SetVehicleFuelLevel(vehicle, level) end,
})

-- ox_fuel and its forks keep the level in the state bag `fuel`
local function setFuelStateBag(vehicle, level)
    Entity(vehicle).state:set("fuel", level, true)
    SetVehicleFuelLevel(vehicle, level)
end

Integrations.provide("fuel", { id = "ox_fuel", resources = { "ox_fuel" }, set = setFuelStateBag })

for _, name in ipairs({ "LegacyFuel", "cdn-fuel", "ps-fuel", "lc_fuel", "okokGasStation" }) do
    Integrations.provide("fuel", {
        id = name,
        resources = { name },
        set = function(vehicle, level) exports[name]:SetFuel(vehicle, level) end,
    })
end

Integrations.provide("fuel", { id = "Renewed-Fuel", resources = { "Renewed-Fuel" }, set = setFuelStateBag })

if not Integrations.IS_SERVER then
    exports("setFuel", function(vehicle, level)
        if not vehicle or vehicle == 0 or not DoesEntityExist(vehicle) then return false end
        level = math.max(0.0, math.min(100.0, (tonumber(level) or 100.0) + 0.0))
        return (Integrations.call("fuel", "set", vehicle, level))
    end)
end
