-- Character login and logout, the same for ESX, QBCore and Qbox (events of te_bridge).

local LOGIN_SETTLE_MS = 1500

local function sendAutoToken(playerId, token, rank, permissions)
    TriggerClientEvent('te_staff:autoToken', playerId, { token = token, rank = rank, permissions = permissions })
end

local function issueRankToken(playerId, discordId)
    LoadAdminRank(playerId, discordId, function(rank, permissions, groupName, groupColor)
        if not rank then return end
        sendAutoToken(playerId, GenerateAdminToken(playerId, discordId, rank, permissions, groupName, groupColor), rank, permissions)
        debugPrint("[AutoToken] token issued for %s (%s)", GetPlayerName(playerId) or '?', discordId)
    end)
end

local function issueCharacterToken(playerId, discordId, charIdentifier, charConfig)
    local perms = CharSessionPermissions(charConfig)
    local token = GenerateAdminToken(playerId, discordId, CHAR_RANK, perms, charConfig.icGroupName, charConfig.icGroupColor)
    sendAutoToken(playerId, token, CHAR_RANK, perms)
    debugPrint("[AutoToken] character token issued for %s (%s/%s)", GetPlayerName(playerId) or '?', discordId, charIdentifier)
end

--- Character ACEs, then the token: from the character's IC rights, otherwise the global rank. Shared by
--- te_bridge:characterLoaded and the start of te_staff.
local function setUpCharacter(playerId, charIdentifier)
    if not GetPlayerName(playerId) then return end
    local discordId = getDiscordId(playerId)
    if not discordId then return end
    applyCharPermissionsForPlayer(playerId, charIdentifier, function(charConfig)
        if not GetPlayerName(playerId) then return end
        if hasCharIcRights(charConfig) then
            issueCharacterToken(playerId, discordId, charIdentifier, charConfig)
        else
            issueRankToken(playerId, discordId)
        end
    end)
end

AddEventHandler('te_bridge:characterLoaded', function(playerId, character)
    if type(character) ~= 'table' or not character.id then return end
    local charIdentifier = character.id
    Bridge:notifyCharLogin({
        playerName = GetPlayerName(playerId),
        playerId   = playerId,
        identifier = charIdentifier,
        charId     = character.slot,
    })
    Citizen.SetTimeout(LOGIN_SETTLE_MS, function() setUpCharacter(playerId, charIdentifier) end)
end)

-- Start of te_staff (`restart te_staff`, or `restart te_bridge`, which starts te_staff again): players already in
-- the game get no te_bridge:characterLoaded any more, so without this pass nobody had a token (no menu, no duty)
-- until the next character change. Every loaded character goes through the same setup as on login; the login itself
-- is not reported to the panel again. Duty is off after a start (dutyPlayers is empty), so a state bag left by a
-- stop that did not finish is cleared. The client asks once on its own start too (te_staff:requestAutoToken), in
-- case this token went out before its scripts ran.
local START_SETTLE_MS = 2000

local function setUpLoadedCharacters()
    for _, src in ipairs(GetPlayers()) do
        local state = Player(tonumber(src)).state
        if state.teStaffDuty ~= nil and not dutyPlayers[tostring(getDiscordId(tonumber(src)))] then
            state:set('teStaffDuty', nil, false)
        end
    end
    local count = 0
    for _, src in ipairs(Bridge:getCharacterSources() or {}) do
        local playerId = tonumber(src)
        if playerId and GetPlayerName(playerId) then
            local character = Bridge:getCharacter(playerId)
            if type(character) == 'table' and character.id then
                setUpCharacter(playerId, character.id)
                count = count + 1
            end
        end
    end
    if count > 0 then consolePrint("[Start] rights and token set up again for %d players in the game", count) end
end

Citizen.SetTimeout(START_SETTLE_MS, setUpLoadedCharacters)

AddEventHandler('te_bridge:characterUnloaded', function(playerId)
    debugPrint("player %s logged out", playerId)
    removeCharPermissionsForPlayer(playerId)
    local discordId = getDiscordId(playerId)
    if discordId and IsDutyActive(discordId) then
        SetPlayerDuty(discordId, playerId, false)
        debugPrint("[Logout] duty of discord:%s reset on character change", discordId)
    end
    -- the client resets its admin states; for everyone else the admin is shown again
    TriggerClientEvent('te_staff:onCharLogout', playerId)
    ClearStaffHiddenModes(playerId)
    TrollClearTarget(playerId, 'character logout')
    -- Character IC rights end with the character: revoke the sessions at once (a modified client would keep its
    -- token). The new character gets its token through characterLoaded. The client's stopSpectate cannot get
    -- through any more, so bucket and mute are reset here.
    RestoreSpectateState(tonumber(playerId))
    RevokeAdminSessions(tonumber(playerId))
    Bridge:notifyCharLogout({
        playerName = GetPlayerName(playerId),
        playerId   = playerId,
        reason     = "",
        resource   = "",
        clientDropReason = "",
    })
end)
