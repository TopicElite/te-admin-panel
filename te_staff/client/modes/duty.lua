-- Duty mode on the client: duty outfit (and watching it), frozen needs, the modes switched on with duty.

local dutyActive      = false
local savedComponents = nil  -- clothes before duty
local dutyFoodLoop    = false

-- expected duty outfit and ped model when it was put on: the reference of the watch below
local dutyExpected    = nil
local dutyExpectedPed = nil
local dutyWatchRun    = false
local dutyWatchPaused = false

-- grace after putting it on: clothing scripts partly write the skin again while loading, the watch would fire wrongly
local DUTY_WATCH_GRACE_MS = 3000
local DUTY_WATCH_TICK_MS  = 1000
-- settle time after a NUI menu closed, before comparing again
local DUTY_WATCH_SETTLE_MS = 2000

-- Hunger and thirst stay at the value they had when duty started (te_bridge, area needs). A rise (eating,
-- drinking) becomes the new value. Without a needs script that can read and set them nothing happens.
-- No polling: te_bridge sends te_bridge:needsChanged whenever a value changes. Refilled only when a need fell
-- DUTY_NEEDS_SLACK points below its value, at most every DUTY_NEEDS_REFILL_MS per need: the refill itself is a
-- change the framework reports back (esx_status:set, SetPlayerData), and refilling every small drop made a
-- set → report → set chain once a second.
local NEEDS = { 'hunger', 'thirst' }
local frozenNeeds = {}
local refilledAt = {}
local DUTY_NEEDS_SLACK = 2
local DUTY_NEEDS_REFILL_MS = 5000
local AUTO_START_DELAY_MS = 300
-- the rate limit of `action` is 200 ms
local AUTO_STEP_MS = 250

local function startDutyFoodLoop()
    frozenNeeds, refilledAt = {}, {}
    for _, name in ipairs(NEEDS) do frozenNeeds[name] = exports.te_bridge:getNeed(name) end
    if not frozenNeeds.hunger and not frozenNeeds.thirst then
        logger.debug("[Duty] hunger/thirst not readable (te_bridge, area needs), not frozen")
        return
    end
    dutyFoodLoop = true
end

--- What to do with a reported value while on duty: "raise" (eaten, new value to hold), "refill" (fallen far
--- enough and not refilled lately) or nil. Global for the tests.
function DutyNeeds_action(frozen, current, lastRefill, now)
    if not frozen or not current then return nil end
    if current >= frozen then return current > frozen and "raise" or nil end
    if current > frozen - DUTY_NEEDS_SLACK then return nil end
    if lastRefill and now - lastRefill < DUTY_NEEDS_REFILL_MS then return nil end
    return "refill"
end

-- changes = { hunger = 87.5, thirst = … }, only the needs that changed
AddEventHandler('te_bridge:needsChanged', function(changes)
    if not dutyFoodLoop or type(changes) ~= 'table' then return end
    local now = GetGameTimer()
    for name, current in pairs(changes) do
        current = tonumber(current)
        local action = DutyNeeds_action(frozenNeeds[name], current, refilledAt[name], now)
        if action == "raise" then
            frozenNeeds[name] = current
        elseif action == "refill" then
            refilledAt[name] = now
            exports.te_bridge:setNeed(name, frozenNeeds[name])
        end
    end
end)

function IsDutyActiveClient()
    return dutyActive
end

--- Every slot of Config.ClothesMap (config/client/clothes.lua) as the ped wears it now.
local function currentComponents()
    local ped = PlayerPedId()
    local list = {}
    for _, mapping in pairs(Config.ClothesMap) do
        if mapping.type == 'comp' then
            list[#list + 1] = {
                type = 'comp', id = mapping.id,
                drawable = GetPedDrawableVariation(ped, mapping.id),
                texture  = GetPedTextureVariation(ped, mapping.id),
            }
        elseif mapping.type == 'prop' then
            local drawable = GetPedPropIndex(ped, mapping.id)
            list[#list + 1] = {
                type = 'prop', id = mapping.id,
                drawable = drawable,
                texture  = drawable >= 0 and GetPedPropTextureIndex(ped, mapping.id) or 0,
            }
        end
    end
    return list
end

local function saveCurrentClothes()
    savedComponents = currentComponents()
    logger.debug("[Duty] clothes saved (%d pieces)", #savedComponents)
end

-- outfits = { male, female } from the setting dutyOutfits (sent by the server with te_staff:dutyToggle)
local function applyDutyClothes(outfits)
    local ped      = PlayerPedId()
    local isFemale = GetEntityModel(ped) == GetHashKey('mp_f_freemode_01')
    local clothes  = outfits and (isFemale and outfits.female or outfits.male)

    if not clothes or #clothes == 0 then
        logger.warn("[Duty] no duty outfit set (te_staff config.lua, dutyOutfits)")
        return
    end

    for _, item in ipairs(clothes) do
        for key, mapping in pairs(Config.ClothesMap) do
            if item[key] ~= nil then
                local drawable = item[key]
                local texture  = item.texture or 0
                if mapping.type == 'comp' then
                    if drawable >= 0 then
                        SetPedComponentVariation(ped, mapping.id, drawable, texture, 0)
                    end
                elseif mapping.type == 'prop' then
                    if drawable >= 0 then
                        SetPedPropIndex(ped, mapping.id, drawable, texture, true)
                    else
                        ClearPedProp(ped, mapping.id)
                    end
                end
                break
            end
        end
    end
    logger.debug("[Duty] duty clothes put on (%s)", isFemale and 'female' or 'male')
end

-- Watching the duty outfit: it is only set with SetPedComponentVariation and holds until some clothing script writes
-- the skin again; the admin then stayed on duty but looked civil. Checked on the ped's state instead of hooks of
-- single resources: every clothing script and ped change takes its own way, the ped does not lie.
-- Cost: one tick per second, only while on duty.

local snapshotDutyComponents = currentComponents

local function dutyOutfitIntact()
    if not dutyExpected then return true end
    local ped = PlayerPedId()
    if GetEntityModel(ped) ~= dutyExpectedPed then return false end
    for _, entry in ipairs(dutyExpected) do
        if entry.type == 'comp' then
            if GetPedDrawableVariation(ped, entry.id) ~= entry.drawable
                or GetPedTextureVariation(ped, entry.id) ~= entry.texture then
                return false
            end
        else
            local drawable = GetPedPropIndex(ped, entry.id)
            if drawable ~= entry.drawable then return false end
            if drawable >= 0 and GetPedPropTextureIndex(ped, entry.id) ~= entry.texture then
                return false
            end
        end
    end
    return true
end

local function startDutyOutfitWatch()
    dutyExpected    = snapshotDutyComponents()
    dutyExpectedPed = GetEntityModel(PlayerPedId())
    dutyWatchRun    = true

    Citizen.CreateThread(function()
        Citizen.Wait(DUTY_WATCH_GRACE_MS)
        -- after the grace time, what is worn now is the expected state
        if not dutyWatchRun then return end
        dutyExpected    = snapshotDutyComponents()
        dutyExpectedPed = GetEntityModel(PlayerPedId())

        local settleUntil = 0

        while dutyWatchRun and dutyActive do
            Citizen.Wait(DUTY_WATCH_TICK_MS)

            -- Clothing menus hold the NUI focus while open; no check meanwhile: their preview sets real components and
            -- cancelling restores them, browsing alone would end duty. By the focus instead of hooks, so it holds for
            -- EVERY menu without touching other resources. After closing a short settle time, so the menu can finish
            -- its own restore before comparing.
            if IsNuiFocused() then
                settleUntil = GetGameTimer() + DUTY_WATCH_SETTLE_MS
            end

            local blocked = dutyWatchPaused
                or IsNuiFocused()
                or GetGameTimer() < settleUntil
                -- not for dead or dying peds, components flicker on respawn
                or IsPedDeadOrDying(PlayerPedId(), true)

            if dutyWatchRun and dutyActive and not blocked
                and not dutyOutfitIntact() then
                logger.info("[Duty] duty clothes taken off, ending duty")
                dutyWatchRun = false
                if cachedToken then
                    TriggerServerEvent('te_staff:dutyClothingLost', cachedToken)
                end
                break
            end
        end
    end)
end

-- Last resort to pause the watch by hand. Normally IsNuiFocused() pauses it, which covers every menu with NUI focus.
-- Only for a menu that changes clothes without NUI focus:
--   exports['te_staff']:setDutyOutfitWatch(false)  -- menu open
--   exports['te_staff']:setDutyOutfitWatch(true)   -- menu closed
exports('setDutyOutfitWatch', function(enabled)
    dutyWatchPaused = not enabled
    logger.debug("[Duty] outfit watch %s", enabled and 'on' or 'paused')
end)

local function restoreClothes()
    if not savedComponents then
        logger.warn("[Duty] no saved clothes")
        return
    end
    local ped = PlayerPedId()
    for _, entry in ipairs(savedComponents) do
        if entry.type == 'comp' then
            SetPedComponentVariation(ped, entry.id, entry.drawable, entry.texture, 0)
        elseif entry.type == 'prop' then
            if entry.drawable >= 0 then
                SetPedPropIndex(ped, entry.id, entry.drawable, entry.texture, true)
            else
                ClearPedProp(ped, entry.id)
            end
        end
    end
    savedComponents = nil
    logger.debug("[Duty] clothes restored")
end

local function putOnOutfit(cfg)
    saveCurrentClothes()
    applyDutyClothes(cfg.dutyOutfits)
    -- setting dutyEndsWhenOutfitLost: watch the outfit only when losing it ends duty
    if cfg.dutyEndsWhenOutfitLost then
        startDutyOutfitWatch()
    else
        dutyExpected    = snapshotDutyComponents()
        dutyExpectedPed = GetEntityModel(PlayerPedId())
    end
end

-- what the menu settings switch on with duty, in this order; each through the server (right and log there)
local AUTO_MODES = {
    { setting = 'noclip',    action = 'noclip',    active = function() return noclipEnabled end },
    { setting = 'godmode',   action = 'godmode',   active = function() return godmodeActive end },
    { setting = 'superjump', action = 'superjump', active = function() return superJumpActive end },
    { setting = 'invisible', action = 'invisible', active = function() return invisibleActive end },
    { setting = 'playerids', action = 'playerids', active = function() return playerIdsActive end },
}

local function startAutoModes()
    if not (cachedToken and dutyAutoSettings) then return end
    local token, settings = cachedToken, dutyAutoSettings
    Citizen.CreateThread(function()
        Citizen.Wait(AUTO_START_DELAY_MS)
        for _, mode in ipairs(AUTO_MODES) do
            if settings[mode.setting] and not mode.active() then
                TriggerServerEvent('te_staff:action', token, mode.action, nil, { active = true })
                Citizen.Wait(AUTO_STEP_MS)
            end
        end
    end)
end

local function startDuty(cfg)
    if cfg and cfg.dutyOutfitEnabled then putOnOutfit(cfg) end
    startAutoModes()
    -- setting dutyFreezeNeeds
    if not cfg or cfg.dutyFreezeNeeds ~= false then startDutyFoodLoop() end
    SendNUIMessage({ action = 'dutyState', active = true })
    logger.info("[Duty] on duty")
end

--- The old clothes come back only while the duty outfit is still worn: who changed on purpose keeps the choice.
local function takeOffOutfit(cfg)
    if not savedComponents then return end
    if cfg and cfg.keepCurrentClothes then
        logger.debug("[Duty] clothes were changed, no restore")
        savedComponents = nil
    elseif dutyExpected and not dutyOutfitIntact() then
        logger.debug("[Duty] duty outfit no longer intact, no restore")
        savedComponents = nil
    else
        restoreClothes()
    end
end

--- With duty required the modes end with duty.
local function endModes()
    if noclipEnabled then noclipEnabled = false; stopNoclip(); SendNUIMessage({ action = 'noclipState', active = false }) end
    if godmodeActive then godmodeActive = false; SendNUIMessage({ action = 'godmodeState', active = false }); setModeHud('godmode', false) end
    if superJumpActive then superJumpActive = false; SendNUIMessage({ action = 'superJumpState', active = false }); setModeHud('superjump', false) end
    if invisibleActive then
        invisibleActive = false
        ResetEntityAlpha(PlayerPedId())
        SendNUIMessage({ action = 'invisibleState', active = false })
        TriggerServerEvent('te_staff:action', cachedToken, 'invisible', nil, { active = false })
    end
    if playerIdsActive then playerIdsActive = false end
end

local function endDuty(cfg)
    dutyFoodLoop = false
    dutyWatchRun = false
    takeOffOutfit(cfg)
    dutyExpected    = nil
    dutyExpectedPed = nil
    if cfg and cfg.dutyRequired then endModes() end
    SendNUIMessage({ action = 'dutyState', active = false })
    logger.info("[Duty] off duty")
end

RegisterNetEvent('te_staff:dutyToggle', function(active, cfg)
    dutyActive = active
    if active then startDuty(cfg) else endDuty(cfg) end
    if quickMenuOpen then sendQmUpdate() end
end)

-- from the server when te_staff stops
RegisterNetEvent('te_staff:dutyReset', function()
    if dutyActive and savedComponents then
        restoreClothes()
    end
    dutyActive      = false
    dutyFoodLoop    = false
    dutyWatchRun    = false
    dutyExpected    = nil
    dutyExpectedPed = nil
    savedComponents = nil
    SendNUIMessage({ action = 'dutyState', active = false })
    logger.info("[Duty] duty reset (resource stop)")
end)

-- clothes back on the client at once: a restart may clear the Lua state before te_staff:dutyReset arrives

AddEventHandler('onResourceStop', function(resourceName)
    if resourceName ~= GetCurrentResourceName() then return end
    if savedComponents then
        restoreClothes()
        logger.info("[Duty] clothes restored on resource stop")
    end
end)
