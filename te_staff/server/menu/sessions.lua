-- Opening the menu and the tokens of the client: effective rank (character or global), refresh and push.

-- Rank of every character session. The IC group name only shows: a group that happens to be called "superadmin"
-- must not trigger the superadmin fallback of the all-rights flag (StaffRules.allRights).
CHAR_RANK = 'char'

--- Permission map of a character session from its config (IC rights + whether duty is required).
function CharSessionPermissions(data)
    local perms = {}
    for k, v in pairs(data.icPermissions or {}) do perms[k] = v end
    perms.dutyRequired = data.dutyRequired == true
    return perms
end

local function charSession(src, charIdentifier, data, callback)
    debugPrint("[Menu] character rank for player %s (char %s): %s", src, charIdentifier, tostring(data.icGroupName))
    callback(CHAR_RANK, CharSessionPermissions(data), data.icGroupName, data.icGroupColor)
end

--- Character data with IC rights decide (true); without them (false) the global rank does. Single rights without an
--- IC group: the global rank goes first (design, all rights), the character only without one; otherwise an
--- icRefresh took the session away from a pure character admin whose token carries exactly these rights.
local function tryCharacter(src, discordId, charIdentifier, data, callback)
    if not hasCharIcRights(data) then return false end
    if data.icGroupName then
        charSession(src, charIdentifier, data, callback)
        return true
    end
    LoadAdminRank(src, discordId, function(rank, permissions, groupName, groupColor)
        if rank then
            callback(rank, permissions, groupName, groupColor)
        else
            charSession(src, charIdentifier, data, callback)
        end
    end)
    return true
end

--- Effective rank: the active character's IC rights when it has any, otherwise the global rank of the Discord ID.
local function loadEffectiveRank(src, discordId, callback)
    local charIdentifier = getActiveCharForPlayer(src)
    if not charIdentifier then return LoadAdminRank(src, discordId, callback) end

    local cached = getCachedCharData(charIdentifier)
    if cached then
        if not tryCharacter(src, discordId, charIdentifier, cached, callback) then
            LoadAdminRank(src, discordId, callback)
        end
        return
    end
    Bridge:fetchCharConfig(charIdentifier, function(data)
        if not tryCharacter(src, discordId, charIdentifier, data, callback) then
            LoadAdminRank(src, discordId, callback)
        end
    end)
end

local function pushToken(src, token, rank, permissions, groupName, groupColor)
    -- the client updates hotkey and quick menu rights with it (or gets its new token)
    TriggerClientEvent('te_staff:autoToken', src, {
        token = token, rank = rank, groupName = groupName, groupColor = groupColor, permissions = permissions,
    })
end

local function hasSession(src)
    for _, session in pairs(activeSessions) do
        if session.playerId == src then return true end
    end
    return false
end

local function applyRefreshedRank(src, discordId, rank, permissions, groupName, groupColor)
    if not rank then
        -- Rank gone: end noclip/invisible (on the client too, it would run on without the right). The client's
        -- stopSpectate cannot get through without a session, so bucket and mute are reset here.
        ClearStaffHiddenModes(src)
        RestoreSpectateState(src)
        UpdateAdminSessions(src, nil)
        return
    end
    local token = UpdateAdminSessions(src, rank, permissions, groupName, groupColor)
    if token then
        -- rank stays, but maybe without `noclip`/`invisible`
        HiddenAdmins.clearRevoked(src, activeSessions[token])
    elseif rankRevokedPlayers[src] then
        -- rank back after a revocation: fresh token (the old one is revoked; an open menu fails silently with it)
        token = GenerateAdminToken(src, discordId, rank, permissions, groupName, groupColor)
    end
    if token then pushToken(src, token, rank, permissions, groupName, groupColor) end
end

--- icRefresh: updates rank and rights of open sessions in place (same token, UpdateAdminSessions); otherwise revoked
--- rights held until the token expired (60 min). No rank any more: sessions are revoked. When an earlier icRefresh
--- revoked them and the rank is back, there is a fresh token.
function RefreshAdminSessions(src)
    if not hasSession(src) and not rankRevokedPlayers[src] then return end
    local discordId = getDiscordId(src)
    if not discordId then return end

    local charBefore = getActiveCharForPlayer(src)
    refreshCharIcData(src, function(fetchOk)
        -- character config not available (timeout, 5xx): an outage is no revocation
        if fetchOk == false then return end
        loadEffectiveRank(src, discordId, function(rank, permissions, groupName, groupColor)
            if not GetPlayerName(src) then return end
            -- character changed meanwhile: the new token comes through te_bridge:characterLoaded
            if getActiveCharForPlayer(src) ~= charBefore then return end
            applyRefreshedRank(src, discordId, rank, permissions, groupName, groupColor)
        end)
    end)
end

-- The client's refresh every 55 minutes.
RegisterNetEvent('te_staff:requestAutoToken', function()
    local src = source
    if not checkRateLimit(src, 'requestOpen') then return end
    local discordId = getDiscordId(src)
    if not discordId then return end
    loadEffectiveRank(src, discordId, function(rank, permissions, groupName, groupColor)
        if not rank then return end
        -- Extend the running session instead of replacing it: the NUI keeps its token from openPanel, a new one would
        -- fail every action of the open menu and drop the admin after five of them.
        local token = RenewAdminSession(src, rank, permissions, groupName, groupColor)
        if token then
            HiddenAdmins.clearRevoked(src, activeSessions[token])
        else
            token = GenerateAdminToken(src, discordId, rank, permissions, groupName, groupColor)
        end
        pushToken(src, token, rank, permissions, groupName, groupColor)
        debugPrint("[AutoToken] token refreshed for %s", GetPlayerName(src) or '?')
    end)
end)

local function playerRows()
    local players, discordIds = {}, {}
    for _, pid in ipairs(GetPlayers()) do
        local row = MenuPlayers.row(tonumber(pid), true)
        players[#players + 1] = row
        if row.discord then discordIds[#discordIds + 1] = row.discord end
    end
    table.sort(players, function(a, b) return a.id < b.id end)
    return players, discordIds
end

--- Adds from the panel whether a player is observed and the colour of their group.
local function withPanelInfo(players, discordIds, done)
    if #discordIds == 0 then return done() end
    Bridge:fetchPlayersInfo(discordIds, function(infoList)
        local infoMap = {}
        for _, info in ipairs(infoList) do infoMap[tostring(info.discordId)] = info end
        for _, player in ipairs(players) do
            local info = player.discord and infoMap[tostring(player.discord)]
            if info then
                player.isObserved = info.isObserved == true
                player.groupColor = info.groupColor
            end
        end
        done()
    end)
end

RegisterNetEvent('te_staff:requestOpen', function()
    local src = source
    if not checkRateLimit(src, 'requestOpen') then return end
    local discordId = getDiscordId(src)
    if not discordId then
        TriggerClientEvent('te_staff:openDenied', src, T('menu.open_no_discord'))
        return
    end
    loadEffectiveRank(src, discordId, function(rank, permissions, groupName, groupColor)
        if not rank then
            debugPrint("[Menu] no rank for Discord %s, access refused", discordId)
            TriggerClientEvent('te_staff:openDenied', src, T('menu.open_no_rank'))
            return
        end
        local token = GenerateAdminToken(src, discordId, rank, permissions, groupName, groupColor)
        local players, discordIds = playerRows()
        withPanelInfo(players, discordIds, function()
            TriggerClientEvent('te_staff:openPanel', src, {
                token = token, rank = rank, groupName = groupName,
                groupColor = groupColor, permissions = permissions, players = players,
                teamChats = TeamChatsForClient(),
                adminTools = StaffAdminTools.listFor(src),
            })
        end)
    end)
end)
