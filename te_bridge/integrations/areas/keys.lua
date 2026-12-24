-- Vehicle keys.
--   Client export giveKeys(vehicle): the local player gets the keys; false without a key script (then none
--   are needed). A provider gets (vehicle, plate trimmed, model hash).
--   Server export secureVehicle(netId, owner?): puts a vehicle under the key system; owner = character id
--   ("job:<name>" = a whole job), nil = nobody has a key (only lock picking/hot-wiring gets in).
--   Server export removeKeys(netId, characterId): takes the key of one character away.
--   secureVehicle and removeKeys return false when the chosen key script cannot do it; the vehicle is then
--   only as safe as its door lock.
--   Server export hasKey(netId, characterId): true/false from the key script's own records; nil when it
--   cannot tell (then the caller decides without it).

Integrations.area("keys", {
    side = "shared",
    -- every provider gives keys on the client; the server functions are optional
    required = Integrations.IS_SERVER and {} or { "give" },
    optional = { "secure", "removeKeys", "hasKey" },
    custom = "give",
})

local KNOWN = {
    { "qb-vehiclekeys", function(_, plate) TriggerEvent("vehiclekeys:client:SetOwner", plate) end },
    { "wasabi_carlock", function(_, plate) exports.wasabi_carlock:GiveKey(plate) end },
    { "qs-vehiclekeys", function(_, plate, model)
        exports["qs-vehiclekeys"]:GiveKeys(plate, GetDisplayNameFromVehicleModel(model), true)
    end },
    { "MrNewbVehicleKeys", function(vehicle) exports.MrNewbVehicleKeys:GiveKeys(vehicle) end },
    { "Renewed-Vehiclekeys", function(_, plate) exports["Renewed-Vehiclekeys"]:addKey(plate) end },
    { "cd_garage", function(_, plate) TriggerEvent("cd_garage:AddKeys", plate) end },
}
for _, entry in ipairs(KNOWN) do
    Integrations.provide("keys", { id = entry[1], resources = { entry[1] }, give = entry[2] })
end

-- te_garage keeps the keys in the state bag "keys" of the vehicle and knows lock picking and hot-wiring.
Integrations.provide("keys", {
    id = "te_garage",
    resources = { "te_garage" },
    priority = 50,
    give = function(vehicle) return exports.te_garage:GiveKeys(vehicle) end,
    secure = function(netId, owner) return exports.te_garage:SecureVehicle(netId, owner) end,
    removeKeys = function(netId, characterId) return exports.te_garage:RemoveVehicleKey(netId, characterId) end,
    hasKey = function(netId, characterId) return exports.te_garage:HasVehicleKey(netId, characterId) end,
})

if Integrations.IS_SERVER then
    exports("secureVehicle", function(netId, owner)
        netId = tonumber(netId)
        if not netId then return false end
        if type(owner) ~= "string" or owner == "" then owner = nil end
        local handled, result = Integrations.call("keys", "secure", netId, owner)
        return handled and result ~= false
    end)

    exports("hasKey", function(netId, characterId)
        netId = tonumber(netId)
        if not netId or type(characterId) ~= "string" or characterId == "" then return nil end
        local handled, result = Integrations.call("keys", "hasKey", netId, characterId)
        if not handled or type(result) ~= "boolean" then return nil end
        return result
    end)

    exports("removeKeys", function(netId, characterId)
        netId = tonumber(netId)
        if not netId or type(characterId) ~= "string" or characterId == "" then return false end
        local handled, result = Integrations.call("keys", "removeKeys", netId, characterId)
        return handled and result ~= false
    end)
else
    exports("giveKeys", function(vehicle)
        if not vehicle or vehicle == 0 or not DoesEntityExist(vehicle) then return false end
        local plate = (GetVehicleNumberPlateText(vehicle) or ""):match("^%s*(.-)%s*$")
        return (Integrations.call("keys", "give", vehicle, plate, GetEntityModel(vehicle)))
    end)
end
