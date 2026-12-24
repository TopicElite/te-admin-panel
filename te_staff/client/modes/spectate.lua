-- Spectate: the admin's ped hides 15 m below the target and follows it; the server moved the admin into the target's
-- routing bucket and mutes them (server/menu/spectate.lua).

local spectateTarget       = nil
local spectateReturnCoords = nil

-- Listening position (te_bridge, area voice): the voice script computes proximity (distance, room,
-- vehicle, speaker phone) from the target's ped instead of the own one; false resets it. Without a voice
-- script everything stays as before (hearing from the own, invisible position).
-- The server mutes the admin, not the client.

-- Not every voice script can do both (getVoiceFeatures): the admin gets a hint instead of silence. An older te_bridge
-- without getVoiceFeatures counts as "can do both", as before.
local voiceListens = true

local function checkVoiceFeatures()
    local ok, features = pcall(function() return exports.te_bridge:getVoiceFeatures() end)
    if not ok or type(features) ~= 'table' then
        voiceListens = true
        return
    end
    voiceListens = features.listen == 'target'
    if not features.provider then return end
    if not voiceListens then
        hudNotify('Spectate', T('spectate.voice_no_listen', { provider = features.provider }), 'info')
    end
    if not features.mute then
        hudNotify('Spectate', T('spectate.voice_no_mute', { provider = features.provider }), 'warning')
    end
end

-- serverId = target, false = reset.
-- `onlyIfDifferent`: in the follow-up tick only when the voice script holds something else
-- (restarted, txAdmin spectate overwrote it).
local function setVoiceSpectating(serverId, onlyIfDifferent)
    if not voiceListens then return end
    if onlyIfDifferent and exports.te_bridge:getVoiceListenTarget() == serverId then return end
    exports.te_bridge:setVoiceListenTarget(serverId)
end

local function stopSpectate()
    spectateTarget = nil
    setVoiceSpectating(false)
    local ped = PlayerPedId()

    DoScreenFadeOut(500)
    while not IsScreenFadedOut() do Citizen.Wait(5) end

    NetworkSetInSpectatorMode(false, ped)
    SetMinimapInSpectatorMode(false, ped)
    if spectateReturnCoords then
        local c = spectateReturnCoords
        RequestCollisionAtCoord(c.x, c.y, c.z)
        SetEntityCoords(ped, c.x, c.y, c.z, false, false, false, false)
        local attempts = 0
        while not HasCollisionLoadedAroundEntity(ped) and attempts < 200 do
            Citizen.Wait(5)
            attempts = attempts + 1
        end
        spectateReturnCoords = nil
    end

    FreezeEntityPosition(ped, false)
    SetEntityVisible(ped, true, 0)
    DoScreenFadeIn(500)
    TriggerServerEvent('te_staff:action', cachedToken, 'stopSpectate', nil, {})
end

RegisterNetEvent('te_staff:doSpectate', function(targetServerId, targetCoords)
    if spectateTarget == targetServerId then
        stopSpectate()
        return
    end

    local firstTarget = spectateTarget == nil
    spectateTarget = targetServerId
    local adminPed = PlayerPedId()
    if firstTarget then checkVoiceFeatures() end

    if not spectateReturnCoords then
        spectateReturnCoords = GetEntityCoords(adminPed)
    end

    DoScreenFadeOut(500)
    while not IsScreenFadedOut() do Citizen.Wait(5) end

    FreezeEntityPosition(adminPed, true)
    SetEntityVisible(adminPed, false, 0)
    if targetCoords then
        SetEntityCoords(adminPed, targetCoords.x, targetCoords.y, targetCoords.z - 15.0, false, false, false, false)
    end

    Citizen.CreateThread(function()
        local attempts      = 0
        local resolvedLocal = -1
        local resolvedPed   = 0
        while (resolvedLocal <= 0 or resolvedPed <= 0) and attempts < 300 do
            attempts      = attempts + 1
            resolvedLocal = GetPlayerFromServerId(targetServerId)
            resolvedPed   = resolvedLocal > 0 and GetPlayerPed(resolvedLocal) or 0
            Citizen.Wait(50)
        end

        if resolvedLocal <= 0 or resolvedPed <= 0 then
            stopSpectate()
            return
        end

        -- target changed or spectate ended meanwhile: do not switch to this target any more
        if spectateTarget ~= targetServerId then return end

        NetworkSetInSpectatorMode(true, resolvedPed)
        SetMinimapInSpectatorMode(true, resolvedPed)
        setVoiceSpectating(targetServerId)
        DoScreenFadeIn(500)

        local initialTarget = targetServerId
        Citizen.CreateThread(function()
            while spectateTarget == initialTarget do
                local curLocal = GetPlayerFromServerId(initialTarget)
                local curPed   = curLocal > 0 and GetPlayerPed(curLocal) or 0
                if curPed > 0 and DoesEntityExist(curPed) then
                    local c = GetEntityCoords(curPed)
                    SetEntityCoords(adminPed, c.x, c.y, c.z - 15.0, false, false, false, false)
                end
                setVoiceSpectating(initialTarget, true)
                Citizen.Wait(500)
            end
        end)
    end)
end)

RegisterNetEvent('te_staff:stopSpectate', function()
    if spectateTarget then stopSpectate() end
end)

-- The target leaves: end spectating, or the admin hangs below an empty spot (the server sends the event to every
-- admin session).
RegisterNetEvent('te_staff:playerLeft', function(playerId)
    if spectateTarget and spectateTarget == tonumber(playerId) then
        hudNotify('Spectate', T('spectate.target_left'), 'info')
        stopSpectate()
    end
end)

-- te_staff stops while spectating: the voice script would keep hearing from the target (state.lua only ends the
-- spectator mode). Only when we spectate ourselves; a running txAdmin spectate stays untouched.
AddEventHandler('onResourceStop', function(resourceName)
    if resourceName ~= GetCurrentResourceName() or not spectateTarget then return end
    setVoiceSpectating(false)
end)

TE.keybind('te_stopSpectate', { description = T('keys.stop_spectate'), key = 'BACK', press = function()
    if spectateTarget then stopSpectate() end
end })
