-- Client: population. Density multipliers every frame (percent of the single-player game; not while everything is at
-- 100 %, that is the game's own density), boats, garbage trucks,
-- random cops and the dispatch services every 5 s: frameworks switch the dispatch services off at
-- their start, so they are set again and again. Until the values arrive, 0 % applies.
--
-- population.enabled = false (te_world_settings, `enabled` in the values): nothing of this is set,
-- GTA, the framework or another script decide. Before the first values arrive the switch comes from
-- GlobalState.teWorldPopulationEnabled (set by the server, there before the first event). Switched off
-- while running: the densities fall back to GTA at once; boats, garbage trucks, cops and dispatch keep
-- what was set last until the player reconnects or another script sets them.

-- Dispatch service ids of GTA (EnableDispatchService).
local DISPATCH_POLICE = { 1, 2, 4, 6, 7, 8, 9, 10, 12, 13 }
local DISPATCH_FIRE = 3
local DISPATCH_AMBULANCE = 5
local DISPATCH_ALWAYS_OFF = { 11, 14, 15 }
local SWITCHES_EVERY_MS = 5000
local IDLE_CHECK_MS = 500

local P = nil   -- values from the server (te_world:client:population)

-- What the frame loop needs, worked out when the values or the switch change and never per frame: reading
-- GlobalState is a state bag lookup with decoding, and every frame of it showed in the profiler.
local globalEnabled = GlobalState.teWorldPopulationEnabled ~= false
local active = false     -- the loop sets densities every frame
local M = { peds = 0.0, scenario = 0.0, traffic = 0.0, parked = 0.0 }

--- te_world controls the population on this client right now.
local function controlling()
    if P then return P.enabled ~= false end
    return globalEnabled
end

--- Multipliers from the values (100 % = 1.0); per frame only while controlling and not everything is at 100 % (the game's own
--- density needs no call). Global for the tests: Population_plan(values, enabled) → active, multipliers.
function Population_plan(values, enabled)
    if not enabled then return false, nil end
    local m = { peds = 0.0, scenario = 0.0, traffic = 0.0, parked = 0.0 }
    local allGta = values ~= nil
    for k in pairs(m) do
        m[k] = values and (tonumber(values[k]) or 0) / 100.0 or 0.0
        if m[k] ~= 1.0 then allGta = false end
    end
    return not allGta, m
end

local function replan()
    local multipliers
    active, multipliers = Population_plan(P, controlling())
    if multipliers then M = multipliers end
end

local function applySwitches()
    if not controlling() then return end
    local on = P or {}
    SetRandomBoats(on.boats == true)
    SetGarbageTrucks(on.garbage == true)
    SetCreateRandomCops(on.randomCops == true)
    SetCreateRandomCopsNotOnScenarios(on.randomCops == true)
    SetCreateRandomCopsOnScenarios(on.randomCops == true)
    for _, i in ipairs(DISPATCH_POLICE) do EnableDispatchService(i, on.dispatchPolice == true) end
    EnableDispatchService(DISPATCH_AMBULANCE, on.dispatchAmbulance == true)
    EnableDispatchService(DISPATCH_FIRE, on.dispatchFire == true)
    for _, i in ipairs(DISPATCH_ALWAYS_OFF) do EnableDispatchService(i, false) end
end

RegisterNetEvent('te_world:client:population', function(value)
    if type(value) ~= 'table' then return end
    P = value
    replan()
    applySwitches()
end)

-- the switch before the first values arrive (server sets it at start and on every change)
AddStateBagChangeHandler('teWorldPopulationEnabled', 'global', function(_, _, value)
    globalEnabled = value ~= false
    replan()
end)

replan()

CreateThread(function()
    while true do
        if active then
            local m = M
            SetPedDensityMultiplierThisFrame(m.peds)
            SetScenarioPedDensityMultiplierThisFrame(m.scenario, m.scenario)
            SetVehicleDensityMultiplierThisFrame(m.traffic)
            SetRandomVehicleDensityMultiplierThisFrame(m.traffic)
            SetParkedVehicleDensityMultiplierThisFrame(m.parked)
            Wait(0)
        else
            -- Nothing to set (off, or everything at 100 % = the game's own density): look again now and then.
            Wait(IDLE_CHECK_MS)
        end
    end
end)

CreateThread(function()
    while true do
        applySwitches()
        Wait(SWITCHES_EVERY_MS)
    end
end)
