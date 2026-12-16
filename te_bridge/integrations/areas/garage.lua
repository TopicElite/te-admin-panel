-- Garage scripts (server).
--   removeWorldVehicle (server/api/vehicles.lua): a garage script that tracks its vehicles takes one out of
--   the world itself, so its tracking stays right. A provider gets (plate), upper case and trimmed, and
--   returns true when a vehicle was removed.
--   listGarages() (optional): the garages a player's own vehicle may be parked in, as
--   { { name = key stored with the vehicle, label = display name, type = "car" | "boat" | "air" } }.
--   Export listGarages() returns that list cleaned up, an empty list when no script knows its garages.

Integrations.area("garage", {
    side = "server",
    required = { "removeWorldVehicle" },
    optional = { "listGarages" },
    custom = "removeWorldVehicle",
    fallback = "world",
})

Integrations.provide("garage", {
    id = "world",
    removeWorldVehicle = function(plate)
        local removed = false
        for _, vehicle in ipairs(GetAllVehicles()) do
            if (GetVehicleNumberPlateText(vehicle) or ""):match("^%s*(.-)%s*$"):upper() == plate then
                DeleteEntity(vehicle)
                removed = true
            end
        end
        return removed
    end,
})

-- te_garage tracks the vehicles it spawned and removes them itself (then every vehicle with the plate), and lists its
-- public garages.
Integrations.provide("garage", {
    id = "te_garage",
    resources = { "te_garage" },
    priority = 50,
    removeWorldVehicle = function(plate) return exports.te_garage:DeleteWorldVehicle(plate) ~= false end,
    listGarages = function() return exports.te_garage:ListGarages() end,
})

local VEHICLE_TYPES = { car = true, boat = true, air = true }

--- The garage list of a provider cleaned up: entries without a name are dropped, the label falls back to
--- the name, the type to "car", every name once. Global for the tests.
function Garage_cleanList(list)
    local garages, seen = {}, {}
    if type(list) ~= "table" then return garages end
    for _, entry in ipairs(list) do
        local name = type(entry) == "table" and entry.name
        if type(name) == "string" and name ~= "" and not seen[name] then
            seen[name] = true
            garages[#garages + 1] = {
                name = name,
                label = type(entry.label) == "string" and entry.label ~= "" and entry.label or name,
                type = VEHICLE_TYPES[entry.type] and entry.type or "car",
            }
        end
    end
    return garages
end

if Integrations.IS_SERVER then
    exports("listGarages", function()
        local ok, list = Integrations.call("garage", "listGarages")
        if not ok then return {} end
        return Garage_cleanList(list)
    end)
end
