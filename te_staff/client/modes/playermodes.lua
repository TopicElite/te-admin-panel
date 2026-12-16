-- Godmode, super jump and invisibility. Only the server switches them (te_staff:do…).

RegisterNetEvent('te_staff:doGodmode', function(active)
    godmodeActive = active
    if active then
        setStaffInvincible('godmode', true)
        Citizen.CreateThread(function()
            -- every frame: other resources may overwrite the flag
            while godmodeActive do
                SetEntityInvincible(PlayerPedId(), true)
                Citizen.Wait(0)
            end
            setStaffInvincible('godmode', false)
        end)
    else
        setStaffInvincible('godmode', false)
    end
    SendNUIMessage({ action = 'godmodeState', active = active })
    setModeHud('godmode', active)
    if quickMenuOpen then sendQmUpdate() end
end)


RegisterNetEvent('te_staff:doSuperJump', function(active)
    superJumpActive = active
    if active then
        -- protection: the landing after a super jump would otherwise cause fall damage or injuries of the medical script
        setStaffInvincible('superjump', true)
        Citizen.CreateThread(function()
            local pid     = PlayerId()
            local counter = 0
            while superJumpActive do
                counter = counter + 1
                if counter > 200 then RestorePlayerStamina(pid, 100.0); counter = 0 end
                SetPedMoveRateOverride(PlayerPedId(), 1.75)
                SetSuperJumpThisFrame(pid)
                Citizen.Wait(0)
            end
            setStaffInvincible('superjump', false)
        end)
    else
        setStaffInvincible('superjump', false)
    end
    SendNUIMessage({ action = 'superJumpState', active = active })
    setModeHud('superjump', active)
    if quickMenuOpen then sendQmUpdate() end
end)

-- Invisible: the server broadcasts the hidden admins, every client hides them (also those in noclip).

local invisibleAdmins  = {}
local invisLoopRunning = false

local function startInvisLoop()
    if invisLoopRunning then return end
    invisLoopRunning = true
    Citizen.CreateThread(function()
        local myId = GetPlayerServerId(PlayerId())
        while next(invisibleAdmins) do
            for serverId in pairs(invisibleAdmins) do
                if serverId ~= myId then
                    local localId = GetPlayerFromServerId(serverId)
                    if localId ~= -1 and NetworkIsPlayerActive(localId) then
                        local adminPed = GetPlayerPed(localId)
                        SetEntityVisible(adminPed, false, false)
                        -- no local collision with the admin: players walk through, bullets pass
                        SetEntityCollision(adminPed, false, false)
                        SetEntityNoCollisionEntity(PlayerPedId(), adminPed, true)
                    end
                end
            end
            Citizen.Wait(0)
        end
        invisLoopRunning = false
    end)
end

RegisterNetEvent('te_staff:setAdminInvisible', function(targetServerId, active)
    if active then
        invisibleAdmins[targetServerId] = true
        startInvisLoop()
    else
        invisibleAdmins[targetServerId] = nil
        local localId = GetPlayerFromServerId(targetServerId)
        if localId ~= -1 and NetworkIsPlayerActive(localId) then
            local adminPed = GetPlayerPed(localId)
            SetEntityVisible(adminPed, true, false)
            ResetEntityAlpha(adminPed)
            SetEntityCollision(adminPed, true, true)
        end
    end
end)

-- the list of hidden admins for a player who joins
RegisterNetEvent('te_staff:syncInvisibleAdmins', function(list)
    for adminSrc in pairs(list) do
        invisibleAdmins[tonumber(adminSrc)] = true
    end
    if next(invisibleAdmins) then startInvisLoop() end
end)

-- Asked for at start: the server's push (playerJoining + 2 s) often arrives before this script runs on a fresh join,
-- and the player would see admins in noclip or invisible.
Citizen.CreateThread(function()
    while not NetworkIsPlayerActive(PlayerId()) do Citizen.Wait(500) end
    TriggerServerEvent('te_staff:requestHiddenAdmins')
end)

-- own client: slightly transparent (alpha 50), so the admin still sees themself faintly
RegisterNetEvent('te_staff:doInvisible', function(active)
    invisibleActive = active
    local ped = PlayerPedId()
    if active then
        SetEntityAlpha(ped, 50, false)
        setStaffInvincible('invisible', true)
        SetPedCanRagdoll(ped, false)
        Citizen.CreateThread(function()
            while invisibleActive do
                local myPed = PlayerPedId()
                -- other player peds: no local collision (remote entities, their position comes over the network; no
                -- visible effect for them)
                for _, playerId in ipairs(GetActivePlayers()) do
                    local otherPed = GetPlayerPed(playerId)
                    if otherPed ~= myPed and DoesEntityExist(otherPed) then
                        SetEntityCollision(otherPed, false, false)
                    end
                end
                -- vehicles: SetEntityNoCollisionEntity is enough
                for _, veh in ipairs(GetGamePool('CVehicle')) do
                    if DoesEntityExist(veh) then
                        SetEntityNoCollisionEntity(myPed, veh, true)
                    end
                end
                Citizen.Wait(0)
            end
            -- collision of every player ped back
            local myPed = PlayerPedId()
            for _, playerId in ipairs(GetActivePlayers()) do
                local otherPed = GetPlayerPed(playerId)
                if DoesEntityExist(otherPed) and otherPed ~= myPed then
                    SetEntityCollision(otherPed, true, true)
                end
            end
        end)
    else
        ResetEntityAlpha(ped)
        setStaffInvincible('invisible', false)
        SetPedCanRagdoll(ped, true)
    end
    SendNUIMessage({ action = 'invisibleState', active = active })
    if quickMenuOpen then sendQmUpdate() end
end)
