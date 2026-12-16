-- Identifiers of a connected player and finding a player by Discord ID.

local IDENTIFIER_FIELDS = {
    { prefix = 'discord:',  field = 'discordId' },
    { prefix = 'license2:', field = 'license2Id' },
    { prefix = 'license:',  field = 'license1Id' },
    { prefix = 'steam:',    field = 'steamId' },
    { prefix = 'fivem:',    field = 'fiveMId' },
    { prefix = 'xbl:',      field = 'xblId' },
    { prefix = 'live:',     field = 'liveId' },
}

local function discordIdentifier(playerId)
    for _, id in ipairs(GetPlayerIdentifiers(playerId)) do
        if id:find('discord:', 1, true) then return id end
    end
    return nil
end

--- All identifiers and hardware tokens of a player.
function getIdentifier(playerId)
    local data = {
        playerName  = GetPlayerName(playerId),
        discordId   = "",
        hardwareIds = {},
        id          = playerId,
    }
    for _, id in ipairs(GetPlayerIdentifiers(playerId)) do
        -- license2: before license:, the second contains the first
        for _, kind in ipairs(IDENTIFIER_FIELDS) do
            if id:find(kind.prefix, 1, true) then
                data[kind.field] = id
                break
            end
        end
    end
    for i = 0, GetNumPlayerTokens(playerId) - 1 do
        table.insert(data.hardwareIds, GetPlayerToken(playerId, i))
    end
    return data
end

--- Discord ID of a player as a number, nil without one.
function getDiscordId(playerId)
    local id = discordIdentifier(playerId)
    return id and tonumber((id:gsub('discord:', ''))) or nil
end

--- Server ID of the player with this Discord ID, nil when nobody online has it.
function getPlayerByDiscordId(discordId)
    local wanted = tostring(discordId)
    for _, playerId in ipairs(GetPlayers()) do
        local id = discordIdentifier(playerId)
        if id and id:gsub('discord:', '') == wanted then return playerId end
    end
    return nil
end

function validatePlayerId(playerId)
    if not playerId then return false end
    return GetPlayerName(tostring(playerId)) ~= nil
end

--- Player of a panel request body (source or discordId): playerId, or nil and the JSON answer for the panel.
function resolvePlayer(body)
    if not body or (not body.source and not body.discordId) then
        return nil, json.encode({ success = false, error = "source or discordId missing" })
    end

    local playerId
    if body.source and body.source ~= 0 then
        playerId = tonumber(body.source)
    elseif body.discordId and body.discordId ~= 0 then
        playerId = getPlayerByDiscordId(body.discordId)
    end

    if not playerId or not validatePlayerId(playerId) then
        return nil, json.encode({ success = false, message = "player not online" })
    end
    return playerId, nil
end
