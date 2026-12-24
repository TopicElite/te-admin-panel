-- State the client files share, the token of the menu and its refresh.

panelOpen     = false
quickMenuOpen = false

-- player list, shared by menu and quick menu
qmPlayers = {}

-- modes, set by playermodes.lua and devtools.lua, read by the quick menu
noclipEnabled   = false
godmodeActive   = false
invisibleActive = false
superJumpActive = false

-- the quick menu dialog that is open (read by nui_callbacks.lua)
qmModalTargetId = nil
qmModalType     = nil

local TOKEN_REFRESH_MS = 55 * 60000

-- token for quick menu actions and hotkeys, and its rights for checks outside the quick menu
cachedToken       = nil
cachedPermissions = {}
cachedRank        = nil
cachedTeamChats   = nil   -- team chats of the server (setting teamChats), from te_staff:openPanel

-- what the next te_staff:openPanel opens: 'quickmenu' | 'panel' | nil
pendingOpenMode = nil
-- page the next full panel opens on instead of the last one (command teadmin of te_bridge: 'staffcenter')
pendingOpenPage = nil

function closePanel()
    if not panelOpen then return end
    panelOpen = false
    StaffNui.close({ action = 'closePanel' })
end

AddEventHandler('onResourceStop', function(resourceName)
    if resourceName ~= GetCurrentResourceName() then return end
    SendNUIMessage({ action = 'closePanel' })
    SendNUIMessage({ action = 'closeQuickMenu' })
    SetNuiFocus(false, false)
    panelOpen     = false
    quickMenuOpen = false
    NetworkSetInSpectatorMode(false, PlayerPedId())
    SetEntityVisible(PlayerPedId(), true, false)
    clearStaffInvincible()
end)

-- after te_bridge:characterLoaded and on every refresh
RegisterNetEvent('te_staff:autoToken', function(data)
    cachedToken       = data.token
    cachedPermissions = data.permissions or {}
    cachedRank        = data.rank
    -- the quick menu takes the rights too, so hotkeys know them
    if setAutoTokenData then setAutoTokenData(data) end
    logger.info("token set (rank: %s)", tostring(data.rank))
end)

-- Start of the resource with the character already loaded (`restart te_staff`, `restart te_bridge`): no
-- te_bridge:characterLoaded comes any more. The server hands out tokens on its own start, but that event can
-- arrive before this script runs, so the client asks once when it still has none. The server checks the rank as
-- always (players without one hit its negative cache).
local START_REQUEST_MS = 8000
local START_WAIT_LOADED_MS = 60000

Citizen.CreateThread(function()
    Citizen.Wait(START_REQUEST_MS)
    local waited = 0
    while not TE.isLoaded() and waited < START_WAIT_LOADED_MS do
        Citizen.Wait(2000)
        waited = waited + 2000
    end
    if cachedToken or not TE.isLoaded() then return end
    TriggerServerEvent('te_staff:requestAutoToken')
end)

-- the token lives 3600 s on the server
Citizen.CreateThread(function()
    while true do
        Citizen.Wait(TOKEN_REFRESH_MS)
        if cachedToken then TriggerServerEvent('te_staff:requestAutoToken') end
    end
end)
