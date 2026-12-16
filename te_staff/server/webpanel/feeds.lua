-- What goes to the panel on a schedule: the player list (every 30 minutes) and the positions for the live map.

local PLAYER_LIST_FIRST_MS = 15 * 60000
local PLAYER_LIST_EVERY_MS = 30 * 60000
local LIVEMAP_INTERVAL_MS  = 4000

local function playerListEntry(pid)
    local ids = getIdentifier(pid)
    local character = Bridge:getCharacter(tonumber(pid))
    return {
        playerName  = ids.playerName,
        playerId    = tonumber(ids.id),
        discordId   = ids.discordId,
        license1Id  = ids.license1Id,
        license2Id  = ids.license2Id,
        steamId     = ids.steamId,
        fiveMId     = ids.fiveMId,
        xblId       = ids.xblId,
        liveId      = ids.liveId,
        hardwareIds = ids.hardwareIds,
        charId      = character and character.slot or nil,
    }
end

Citizen.CreateThread(function()
    Citizen.Wait(PLAYER_LIST_FIRST_MS)
    while true do
        local playerList = {}
        for _, pid in ipairs(GetPlayers()) do table.insert(playerList, playerListEntry(pid)) end
        Bridge:sendPlayerList(playerList)
        Citizen.Wait(PLAYER_LIST_EVERY_MS)
    end
end)

local function position(pid)
    local ped = GetPlayerPed(pid)
    if not ped or ped == 0 then return nil end
    local coords = GetEntityCoords(ped)
    return {
        playerId  = tonumber(pid),
        discordId = getIdentifier(pid).discordId,
        worldX    = coords.x,
        worldY    = coords.y,
        heading   = GetEntityHeading(ped),
        ping      = GetPlayerPing(pid),
        inVehicle = GetVehiclePedIsIn(ped, false) ~= 0,
    }
end

Citizen.CreateThread(function()
    while true do
        Citizen.Wait(LIVEMAP_INTERVAL_MS)
        local positions = {}
        for _, pid in ipairs(GetPlayers()) do
            local entry = position(pid)
            if entry then table.insert(positions, entry) end
        end
        if #positions > 0 then Bridge:sendPlayerPositions(positions) end
    end
end)
