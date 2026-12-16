-- The player cache of every resource that loads imports/lib.lua (TE.cache, TE.onCache), read in ONE loop
-- here instead of one loop per resource. A change goes out as the local event
--   te_bridge:cache(key, value)    key = "ped" | "vehicle" (false on foot) | "seat" (false on foot)
-- A resource that starts later asks with te_bridge:cacheRequest and gets every value again.

local INTERVAL_MS = 100
local KEYS = { "ped", "vehicle", "seat" }
local last = {}

--- Ped, vehicle (false on foot) and seat (false on foot) of the own player.
local function read()
    local ped = PlayerPedId()
    local vehicle = GetVehiclePedIsIn(ped, false)
    if vehicle == 0 then return ped, false, false end
    for i = -1, GetVehicleMaxNumberOfPassengers(vehicle) - 1 do
        if GetPedInVehicleSeat(vehicle, i) == ped then return ped, vehicle, i end
    end
    return ped, vehicle, false
end

local function publish(key, value)
    if last[key] == value then return end
    last[key] = value
    TriggerEvent("te_bridge:cache", key, value)
end

CreateThread(function()
    while true do
        local ped, vehicle, seat = read()
        publish("ped", ped)
        publish("vehicle", vehicle)
        publish("seat", seat)
        Wait(INTERVAL_MS)
    end
end)

AddEventHandler("te_bridge:cacheRequest", function()
    for _, key in ipairs(KEYS) do
        if last[key] ~= nil then TriggerEvent("te_bridge:cache", key, last[key]) end
    end
end)
