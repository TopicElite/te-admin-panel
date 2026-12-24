-- Garage scripts (server).
--   removeWorldVehicle (server/api/vehicles.lua): a garage script that tracks its vehicles takes one out of
--   the world itself, so its tracking stays right. A provider gets (plate), upper case and trimmed, and
--   returns true when a vehicle was removed.
--   listGarages() (optional): the garages a player's own vehicle may be parked in, as
--   { { name = key stored with the vehicle, label = display name, type = "car" | "boat" | "air" } }.
--   Export listGarages() returns that list cleaned up, an empty list when no script knows its garages.
--   describeVehicle(vehicle) (optional): where an owned vehicle that is stored or impounded can be collected, for
--   getOwnedVehicles. vehicle = { plate, type, status = "stored" | "impound", garage, legacyGarage, legacyJob,
--   impoundGarage } with the raw columns; returns { garage = the garage it lives in or nil, place = text } or nil.
--   garageColumn (optional, a name): the column of the vehicle table the script reads the garage of a vehicle from.
--   A server can have several (left over from another script), so the writer of a new vehicle has to know.
--   Export pickGarage(vehicleType, wanted) picks the garage a script delivers a new vehicle to.

Integrations.area("garage", {
    side = "server",
    required = { "removeWorldVehicle" },
    optional = { "listGarages", "describeVehicle" },
    custom = "removeWorldVehicle",
    fallback = "world",
})

local function removeFromWorld(plate)
    local removed = false
    for _, vehicle in ipairs(GetAllVehicles()) do
        if (GetVehicleNumberPlateText(vehicle) or ""):match("^%s*(.-)%s*$"):upper() == plate then
            DeleteEntity(vehicle)
            removed = true
        end
    end
    return removed
end

Integrations.provide("garage", { id = "world", removeWorldVehicle = removeFromWorld })

-- te_garage tracks the vehicles it spawned and removes them itself (then every vehicle with the plate), and lists its
-- public garages.
Integrations.provide("garage", {
    id = "te_garage",
    resources = { "te_garage" },
    priority = 50,
    garageColumn = "garage_id",
    removeWorldVehicle = function(plate) return exports.te_garage:DeleteWorldVehicle(plate) ~= false end,
    listGarages = function() return exports.te_garage:ListGarages() end,
    describeVehicle = function(vehicle) return exports.te_garage:DescribeVehicle(vehicle) end,
})

local function byName(list)
    table.sort(list, function(a, b) return a.name < b.name end)
    return list
end

local QB_TYPES = { air = "air", sea = "boat" }

-- qb-garages: only `type = "public"` takes everybody's vehicles. Its export leaves the vehicle class of newer
-- versions out, so an unknown class counts as car.
Integrations.provide("garage", {
    id = "qb-garages",
    resources = { "qb-garages" },
    garageColumn = "garage",
    removeWorldVehicle = removeFromWorld,
    listGarages = function()
        local list = {}
        for _, garage in pairs(exports["qb-garages"]:getAllGarages() or {}) do
            if garage.type == "public" then
                list[#list + 1] = { name = garage.name, label = garage.label, type = QB_TYPES[garage.vehicle] or "car" }
            end
        end
        return byName(list)
    end,
})

-- qbx_garages: depots, job/gang garages, shared ones and garages with their own access check are left out.
Integrations.provide("garage", {
    id = "qbx_garages",
    resources = { "qbx_garages" },
    garageColumn = "garage",
    removeWorldVehicle = removeFromWorld,
    listGarages = function()
        local list = {}
        for name, garage in pairs(exports.qbx_garages:GetGarages() or {}) do
            if not garage.type and not garage.groups and not garage.shared and garage.canAccess == nil then
                list[#list + 1] = { name = name, label = garage.label, type = QB_TYPES[garage.vehicleType] or "car" }
            end
        end
        return byName(list)
    end,
})

-- esx_garage: only its version 2 has the export; older ones read the same column and list nothing.
Integrations.provide("garage", {
    id = "esx_garage",
    resources = { "esx_garage" },
    garageColumn = "parking",
    removeWorldVehicle = removeFromWorld,
    listGarages = function()
        local ok, garages = pcall(function() return exports.esx_garage:getGarages() end)
        local list = {}
        for _, garage in pairs(ok and type(garages) == "table" and garages or {}) do
            if garage.type == "public" then list[#list + 1] = { name = garage.id, label = garage.label } end
        end
        return byName(list)
    end,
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

-- Central garages of the example configs. Without them the first name of the alphabet decides, and a new vehicle
-- would wait at the other end of the map.
local CENTRAL = { "legion_square", "motelgarage", "vespucci_boulevard" }

--- The garage a new vehicle of `vehicleType` goes to. `wanted` (the setting of the calling script) wins, also when
--- the list does not know it: many garage scripts cannot list theirs. A wanted garage that only takes another type
--- would hide the vehicle, so it is passed over. Without a list and without `wanted`: nil. `listed` = the garage
--- script names it as a public garage. Global for the tests.
function Garage_pick(list, vehicleType, wanted)
    vehicleType = VEHICLE_TYPES[vehicleType] and vehicleType or "car"
    if type(wanted) ~= "string" or wanted == "" then wanted = nil end
    local first, fitting = nil, {}
    for _, garage in ipairs(list) do
        if garage.type == vehicleType then
            garage.listed = true
            first = first or garage
            fitting[garage.name] = garage
        elseif garage.name == wanted then
            wanted = nil
        end
    end
    if wanted then return fitting[wanted] or { name = wanted, label = wanted, type = vehicleType, listed = false } end
    for _, name in ipairs(CENTRAL) do
        if fitting[name] then return fitting[name] end
    end
    return first
end

if Integrations.IS_SERVER then
    local function listGarages()
        local ok, list = Integrations.call("garage", "listGarages")
        if not ok then return {} end
        return Garage_cleanList(list)
    end

    exports("listGarages", listGarages)
    exports("pickGarage", function(vehicleType, wanted) return Garage_pick(listGarages(), vehicleType, wanted) end)
end
