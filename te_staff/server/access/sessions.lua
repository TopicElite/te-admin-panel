-- Sessions of the admin menu: one token per player, the rank and IC rights the panel gave, and the right check.

local TOKEN_LENGTH      = 96
local TOKEN_TTL_SEC     = 3600
local TOKEN_CHARS       = 'ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789'
local MAX_FAIL_ATTEMPTS = 5

-- { [token] = { discordId, playerId, rank, permissions, groupName, groupColor, issuedAt, expiresAt } }
activeSessions = {}

-- { [playerId] = attemptCount }
failedAttempts = {}

-- Tokens the server took back (character logout, rank gone after icRefresh): { [token] = playerId }.
-- The genuine client still sends calls with the old token afterwards (stopSpectate, prop editor off); they must
-- not count as failed attempts, or an admin would be dropped after five of them.
revokedTokens = {}

-- Players whose sessions an icRefresh took back for lack of a rank: { [playerId] = true }. When a later icRefresh
-- brings the rank back, RefreshAdminSessions issues a fresh token, otherwise hotkeys, the noclip key and the quick
-- menu stayed dead until the menu is opened again.
rankRevokedPlayers = {}

local function generateToken(length)
    local result = {}
    -- GetNetworkTime only exists on the client, so several other sources feed the seed.
    math.randomseed(GetGameTimer() * 1000 + os.clock() * 1000000 + math.random(1, 2147483647))
    for i = 1, length do
        local j = math.random(1, #TOKEN_CHARS)
        result[i] = TOKEN_CHARS:sub(j, j)
    end
    return table.concat(result)
end

-- The all-rights flag goes into the map (`_allRights`) before it is stored and sent: HasPermission and the NUI
-- then only read the flag (StaffRules.allRights).
local function markAllRights(rank, permissions)
    if type(permissions) ~= 'table' then return end
    permissions._allRights = StaffRules.allRights(rank, permissions)
end

local function sessionsOf(src)
    local tokens = {}
    for token, session in pairs(activeSessions) do
        if session.playerId == src then tokens[#tokens + 1] = token end
    end
    return tokens
end

-- Calls the client still has under way with a revoked token must not count as failed attempts.
local function revokeTokensOf(src)
    for _, token in ipairs(sessionsOf(src)) do
        activeSessions[token] = nil
        revokedTokens[token]  = src
    end
end

function GenerateAdminToken(src, discordId, rank, permissions, groupName, groupColor)
    markAllRights(rank, permissions)
    revokeTokensOf(src)
    rankRevokedPlayers[src] = nil

    local token = generateToken(TOKEN_LENGTH)
    activeSessions[token] = {
        discordId   = discordId,
        playerId    = src,
        rank        = rank,
        permissions = permissions,
        groupName   = groupName,
        groupColor  = groupColor,
        issuedAt    = os.time(),
        expiresAt   = os.time() + TOKEN_TTL_SEC,
    }
    debugPrint("[Auth] token issued for player %s (Discord: %s, rank: %s)", src, discordId, rank)
    return token
end

local function countFailedAttempt(src)
    failedAttempts[src] = failedAttempts[src] + 1
    if failedAttempts[src] >= MAX_FAIL_ATTEMPTS then
        errorPrint("[Auth] security violation: player %s, %d invalid tokens, dropped", src, failedAttempts[src])
        DropPlayer(src, GameTexts.text('KICK_SECURITY'))
    end
end

--- true and the session, or false. A revoked or expired token of the player's own is refused silently.
function ValidateAdminToken(token, src)
    failedAttempts[src] = failedAttempts[src] or 0

    local session = activeSessions[token]
    if not session and revokedTokens[token] == src then return false, nil end

    if not session or session.playerId ~= src then
        countFailedAttempt(src)
        return false, nil
    end

    if os.time() > session.expiresAt then
        activeSessions[token] = nil
        -- Like a revoked token: when the 55-minute refresh fails (panel down), the health poll keeps sending the
        -- expired token every 4 s, and as failed attempts the admin would be dropped after 20 s.
        revokedTokens[token] = src
        debugPrint("[Auth] token expired for player %s", src)
        return false, nil
    end

    failedAttempts[src] = 0
    return true, session
end

--- Takes every session of a player back at once (character logout, rank gone). Only a new token from
--- GenerateAdminToken (te_bridge:characterLoaded, requestOpen) lets them act again.
function RevokeAdminSessions(src)
    -- character logout: the new character gets its token through te_bridge:characterLoaded, not icRefresh
    rankRevokedPlayers[src] = nil
    if #sessionsOf(src) > 0 then debugPrint("[Auth] sessions revoked for player %s", src) end
    revokeTokensOf(src)
end

--- Updates rank and rights of every session of a player in place (icRefresh). Deliberately no new token: the NUI
--- keeps its own copy (set only when opening); a new token would fail every action of the open menu and count as
--- failed attempts. The expiry stays. rank nil = no rank any more, the sessions are revoked.
--- Returns one of the tokens (to push to the client) or nil.
function UpdateAdminSessions(src, rank, permissions, groupName, groupColor)
    if not rank then
        RevokeAdminSessions(src)
        rankRevokedPlayers[src] = true
        return nil
    end
    permissions = permissions or {}
    markAllRights(rank, permissions)
    local anyToken = nil
    for _, token in ipairs(sessionsOf(src)) do
        local session = activeSessions[token]
        session.rank        = rank
        session.permissions = permissions
        session.groupName   = groupName
        session.groupColor  = groupColor
        anyToken = token
    end
    if anyToken then debugPrint("[Auth] session rights updated for player %s (rank: %s)", src, rank) end
    return anyToken
end

--- Extends the still valid session of a player by a full TTL and updates rank and rights (the client's 55-minute
--- refresh). Same token for the same reason as UpdateAdminSessions.
--- Returns the token or nil (no valid session: the caller issues one with GenerateAdminToken).
function RenewAdminSession(src, rank, permissions, groupName, groupColor)
    if not rank then return nil end
    local now = os.time()
    local liveToken = nil
    for _, token in ipairs(sessionsOf(src)) do
        if activeSessions[token].expiresAt >= now then liveToken = token end
    end
    if not liveToken then return nil end
    UpdateAdminSessions(src, rank, permissions, groupName, groupColor)
    activeSessions[liveToken].expiresAt = now + TOKEN_TTL_SEC
    return liveToken
end

--- true as soon as ONE of the rights holds. For reading handlers that only make sense together with one of the
--- actions (health and player details).
function HasAnyPermission(session, permissions)
    for _, permission in ipairs(permissions) do
        if HasPermission(session, permission) then return true end
    end
    return false
end

-- Allowed without duty; the right itself still counts. `duty` must be here, or nobody could ever go on duty.
local WITHOUT_DUTY = { duty = true, sendpm = true, teamchat = true, highteamchat = true, guidechat = true }

function HasPermission(session, permission)
    -- every IC right, also without duty (panel setting "FiveM group with all IC rights")
    if session.permissions._allRights == true then return true end

    if WITHOUT_DUTY[permission] then return session.permissions[permission] == true end

    if session.permissions['dutyRequired'] == true
        and session.permissions['dutyexempt'] ~= true
        and not IsDutyActive(tostring(session.discordId)) then
        return false
    end

    return session.permissions[permission] == true
end

--- true when the session holds one of the rights but HasPermission refuses it only because duty is required and
--- off. Lets a refusal tell "not on duty" instead of "no permission" (tabs of the menu).
function IsDutyMissing(session, permissions)
    if type(permissions) == 'string' then permissions = { permissions } end
    local perms = session.permissions
    if perms._allRights == true or perms['dutyRequired'] ~= true or perms['dutyexempt'] == true then return false end
    if IsDutyActive(tostring(session.discordId)) then return false end
    for _, permission in ipairs(permissions) do
        if not WITHOUT_DUTY[permission] and perms[permission] == true then return true end
    end
    return false
end

-- Negative cache for players without a rank: requestOpen/requestAutoToken are reachable before any rank check,
-- and the rate limit holds per player, so without it any player could make the panel answer every 2 s.
-- icRefresh clears an entry at once when a rank is granted.
local NO_RANK_TTL_SEC = 300
local noRankCache = {}   -- { [discordId] = expiresAt }

function InvalidateRankCache(discordId)
    if discordId == nil then return end
    noRankCache[tostring(discordId)] = nil
end

function LoadAdminRank(src, discordId, callback)
    local key = tostring(discordId)

    local blockedUntil = noRankCache[key]
    if blockedUntil and os.time() < blockedUntil then
        debugPrint("[Auth] no rank for Discord %s (negative cache)", discordId)
        callback(nil)
        return
    end

    Bridge:loadAdminRank(discordId, function(rank, permissions, groupName, groupColor)
        if rank then
            noRankCache[key] = nil
            debugPrint("[Auth] rank %s loaded for Discord %s", rank, discordId)
        else
            noRankCache[key] = os.time() + NO_RANK_TTL_SEC
            debugPrint("[Auth] no rank found for Discord %s", discordId)
        end
        callback(rank, permissions, groupName, groupColor)
    end)
end

AddEventHandler('playerDropped', function()
    local src = source
    failedAttempts[src] = nil
    rankRevokedPlayers[src] = nil
    for _, token in ipairs(sessionsOf(src)) do activeSessions[token] = nil end
    -- server IDs are reused: the next player must not try old tokens "silently"
    for token, playerId in pairs(revokedTokens) do
        if playerId == src then revokedTokens[token] = nil end
    end
end)
