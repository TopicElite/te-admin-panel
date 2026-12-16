-- Player IDs above the heads. Only the server switches them on (te_staff:doPlayerIds after its right check).

playerIdsSettings = { showCharName = true, showFivemName = false, showHealth = false, showArmor = false, showJob = false }
playerIdsActive = false

local CLOSE_DIST   = 100.0   -- below this distance: extra information
local MAX_DIST     = 250.0   -- tags further away are unreadable and only cost frames
local MIN_SCALE    = 0.28
local MAX_SCALE    = 0.50
local SEAT_BONES   = { [-1] = 'seat_dside_f', [0] = 'seat_pside_f', [1] = 'seat_dside_r', [2] = 'seat_pside_r' }

local function nameText(localId, serverId, p)
    local fivemName = GetPlayerName(localId) or tostring(serverId)
    local text = '[' .. serverId .. ']'
    if playerIdsSettings.showCharName and p and p.charName then
        text = text .. ' ' .. p.charName
        if playerIdsSettings.showFivemName then text = text .. ' ~s~(' .. fivemName .. ')' end
    elseif playerIdsSettings.showFivemName then
        text = text .. ' ' .. fivemName
    end
    if NetworkIsPlayerTalking(localId) then text = '~o~' .. text .. '~s~' end
    return text
end

local function detailLines(ped, p)
    local text, stats = '', {}
    if playerIdsSettings.showHealth then
        local hp = math.max(0, math.floor(((GetEntityHealth(ped) - 100) / 100) * 100))
        stats[#stats + 1] = '~r~HP ' .. hp .. '%~w~'
    end
    if playerIdsSettings.showArmor then stats[#stats + 1] = '~b~AR ' .. GetPedArmour(ped) .. '~w~' end
    if #stats > 0 then text = text .. '~n~' .. table.concat(stats, '  ') end
    if playerIdsSettings.showJob and p and p.jobLabel then
        text = text .. '~n~' .. p.jobLabel .. (p.gangLabel and (' | ' .. p.gangLabel) or '')
    end
    return text
end

--- Where the tag goes: above the head, in a vehicle above the roof at the seat. GetModelDimensions is reliable for
--- local and remote peds; bones of VEHICLES are reliable (vehicles are fully synced); GetEntityCoords of a ped in a
--- vehicle always gives the middle of the vehicle, not the seat.
local function tagPosition(ped)
    local pedBase = GetEntityCoords(ped)
    local _, pedMax = GetModelDimensions(GetEntityModel(ped))
    local aboveHead = vector3(pedBase.x, pedBase.y, pedBase.z + pedMax.z + 0.1)
    if not IsPedInAnyVehicle(ped, false) then return aboveHead, pedBase end
    local veh = GetVehiclePedIsIn(ped, false)
    if not DoesEntityExist(veh) then return aboveHead, pedBase end

    local boneName = SEAT_BONES[-1]
    for seat = -1, 2 do
        if GetPedInVehicleSeat(veh, seat) == ped then boneName = SEAT_BONES[seat] or boneName; break end
    end
    local boneIdx = GetEntityBoneIndexByName(veh, boneName)
    local seatPos = (boneIdx ~= -1) and GetWorldPositionOfEntityBone(veh, boneIdx) or GetEntityCoords(veh)
    local _, vehMax = GetModelDimensions(GetEntityModel(veh))
    return vector3(seatPos.x, seatPos.y, GetEntityCoords(veh).z + vehMax.z + 0.15), pedBase
end

--- Text size from the screen height the ped takes, never below MIN_SCALE (like txAdmin). With the feet out of view
--- the difference would be rubbish: minimum size.
local function textScale(topY, pedBase)
    local botOnScreen, _, botY = GetScreenCoordFromWorldCoord(pedBase.x, pedBase.y, pedBase.z)
    if not botOnScreen then return MIN_SCALE end
    return math.max(MIN_SCALE, math.min(MAX_SCALE, math.abs(topY - botY) * 2.0))
end

-- ⚠️ Do NOT go back to SetDrawOrigin: the native allows 32 draw origins per FRAME (shared by all resources). From the
-- 33rd tag on EndTextCommandDisplayText(0.0, 0.0) is taken absolutely, and the remaining IDs pile up in the top left
-- corner. Converting by hand has no such limit.
local function drawPlayerTag(localId, ped, serverId, selfPos, dataById)
    -- Only skip a ped that does not exist. Dead or downed players keep their tag: in ESX last stand counts as dead,
    -- and exactly those the admin wants to see.
    if not DoesEntityExist(ped) then return end
    local dist = #(selfPos - GetEntityCoords(ped))
    if dist > MAX_DIST then return end

    local p = dataById[serverId]
    local text = nameText(localId, serverId, p)
    if dist <= CLOSE_DIST then text = text .. detailLines(ped, p) end

    local drawPos, pedBase = tagPosition(ped)
    -- ⚠️ This check MUST stay: when false, the screen coordinates are useless and the text lands top left.
    local onScreen, screenX, topY = GetScreenCoordFromWorldCoord(drawPos.x, drawPos.y, drawPos.z)
    if not onScreen then return end

    local scale = textScale(topY, pedBase)
    SetTextScale(scale, scale)
    SetTextFont(4)
    SetTextCentre(true)
    SetTextColour(255, 255, 255, 220)
    SetTextOutline()
    BeginTextCommandDisplayText('STRING')
    AddTextComponentSubstringPlayerName(text)
    EndTextCommandDisplayText(screenX, topY)
end

function startPlayerIdsThread()
    Citizen.CreateThread(function()
        while playerIdsActive do
            local dataById = {}
            for _, p in ipairs(qmPlayers) do dataById[p.id] = p end
            local selfPos = (noclipEnabled and getNoclipPos()) or GetEntityCoords(PlayerPedId())
            local selfLocalId = PlayerId()
            -- the own tag explicitly: GetActivePlayers() does not always include the local player
            drawPlayerTag(selfLocalId, PlayerPedId(), GetPlayerServerId(selfLocalId), selfPos, dataById)
            for _, localId in ipairs(GetActivePlayers()) do
                if localId ~= selfLocalId then
                    drawPlayerTag(localId, GetPlayerPed(localId), GetPlayerServerId(localId), selfPos, dataById)
                end
            end
            Citizen.Wait(0)
        end
    end)
end

-- The key mapping exists on EVERY client (FiveM has no server-side binding), so the toggle goes through the server:
-- without the right or duty no te_staff:doPlayerIds comes back. Only players with a rank have cachedToken.
Locale.command('te_toggle_playerids', { keymap = { description = T('keys.playerids'), key = '' } }, function()
    if not cachedToken then return end
    TriggerServerEvent('te_staff:action', cachedToken, 'playerids', nil, { active = not playerIdsActive })
end)

-- the only way to switch playerIdsActive on, from the server after its right check
RegisterNetEvent('te_staff:doPlayerIds', function(active)
    playerIdsActive = active == true
    if playerIdsActive then startPlayerIdsThread() end
    SendNUIMessage({ action = 'playerIdsToggled', active = playerIdsActive })
    if quickMenuOpen then sendQmUpdate() end
end)
