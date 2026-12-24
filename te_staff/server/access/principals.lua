-- ACE groups and single ACEs of players, characters and groups, as the panel assigns them.

-- { [discordId] = { groups = {}, aces = {}, playerId = 1 } }
assignedPerms = assignedPerms or {}

local permFetchPending = {}
local STARTUP_DELAY_MS = 5000

-- Group and ACE names end up as text in ExecuteCommand. A space, `;` or line break in them would be a second
-- console command, so only what matches the pattern goes through; everything else is dropped and logged.
local GROUP_PATTERN = '^[%w_%-]+$'
local ACE_PATTERN   = '^[%w_%.%-:]+$'

local function validGroup(g)
    return type(g) == 'string' and g:match(GROUP_PATTERN) ~= nil
end

local function validAce(ace, value)
    return type(ace) == 'string' and ace:match(ACE_PATTERN) ~= nil
        and (value == 'allow' or value == 'deny')
end

local function principalOf(discordId)
    return "identifier.discord:" .. discordId
end

-- Every change of a principal or an ACE: the chat suggestions of te_bridge depend on them and FXServer reports none.
-- te_bridge answers a burst once; an older one has no such export.
local function setRight(command)
    ExecuteCommand(command)
    pcall(function() Bridge:refreshCommandHelp() end)
end

local Ace = {}

function Ace.addGroup(discordId, group)
    setRight("add_principal " .. principalOf(discordId) .. " group." .. group)
end

function Ace.removeGroup(discordId, group)
    setRight("remove_principal " .. principalOf(discordId) .. " group." .. group)
end

function Ace.add(discordId, ace, value)
    setRight("add_ace " .. principalOf(discordId) .. " " .. ace .. " " .. value)
end

function Ace.remove(discordId, ace, value)
    setRight("remove_ace " .. principalOf(discordId) .. " " .. ace .. " " .. value)
end

-- Only valid entries are kept: what is dropped here is neither set nor remembered in assignedPerms (and so never
-- "removed" later with remove_*).
local function filterGroups(groups, ctx)
    local out = {}
    for _, g in ipairs(groups or {}) do
        if validGroup(g) then
            out[#out + 1] = g
        else
            errorPrint("[Perms] invalid group dropped (%s): %s", tostring(ctx), tostring(g))
        end
    end
    return out
end

local function filterAces(aces, ctx)
    local out = {}
    for _, a in ipairs(aces or {}) do
        if type(a) == 'table' and validAce(a.ace, a.value) then
            out[#out + 1] = { ace = a.ace, value = a.value }
        else
            errorPrint("[Perms] invalid ACE dropped (%s): %s", tostring(ctx),
                type(a) == 'table' and (tostring(a.ace) .. ' ' .. tostring(a.value)) or tostring(a))
        end
    end
    return out
end

local function aceKey(a) return a.ace .. "|" .. a.value end

local function setOf(list, keyOf)
    local set = {}
    for _, entry in ipairs(list) do set[keyOf and keyOf(entry) or entry] = true end
    return set
end

local function joinedOrNone(list)
    return #list > 0 and table.concat(list, ", ") or "none"
end

--- Sets the rights of a player to exactly (newGroups, newAces); only real changes go out as commands.
local function applyPermDiff(discordId, playerId, newGroups, newAces)
    local existing = assignedPerms[discordId] or { groups = {}, aces = {} }
    newGroups = filterGroups(newGroups, 'discord:' .. tostring(discordId))
    newAces   = filterAces(newAces, 'discord:' .. tostring(discordId))

    local hadGroup, hasGroup = setOf(existing.groups), setOf(newGroups)
    local hadAce, hasAce     = setOf(existing.aces, aceKey), setOf(newAces, aceKey)

    for _, g in ipairs(existing.groups) do
        if not hasGroup[g] then
            Ace.removeGroup(discordId, g)
            debugPrint("[Perms]   - group.%s for discord:%s", g, discordId)
        end
    end
    for _, g in ipairs(newGroups) do
        if not hadGroup[g] then
            Ace.addGroup(discordId, g)
            debugPrint("[Perms]   + group.%s for discord:%s", g, discordId)
        end
    end
    for _, a in ipairs(existing.aces) do
        if not hasAce[aceKey(a)] then
            Ace.remove(discordId, a.ace, a.value)
            debugPrint("[Perms]   - ace %s %s for discord:%s", a.ace, a.value, discordId)
        end
    end
    for _, a in ipairs(newAces) do
        if not hadAce[aceKey(a)] then
            Ace.add(discordId, a.ace, a.value)
            debugPrint("[Perms]   + ace %s %s for discord:%s", a.ace, a.value, discordId)
        end
    end

    assignedPerms[discordId] = { groups = newGroups, aces = newAces, playerId = playerId }
end

function applyPermissionsForPlayer(playerId)
    local discordId = getDiscordId(playerId)
    if not discordId then return end

    local key = tostring(discordId)
    if permFetchPending[key] then
        debugPrint("[Perms] fetch for discord:%s already running, skipped", key)
        return
    end
    permFetchPending[key] = true

    Bridge:fetchUserConfig(discordId, function(data)
        permFetchPending[key] = nil
        data = data or { groups = {}, aces = {} }
        local newGroups = data.groups or {}
        local newAces   = data.aces   or {}
        applyPermDiff(discordId, playerId, newGroups, newAces)
        debugPrint("[Perms] updated discord:%s | groups: %s | single ACEs: %d", discordId, joinedOrNone(newGroups), #newAces)
    end)
end

-- Group resolution for ESX, shortly before it creates the player: the character is known by then, so character
-- rights count too. The panel resolves the group (it knows the sort order); probing with IsPlayerAceAllowed
-- would fail, because add_principal only takes effect in the next tick.
function resolveGroupForPlayer(playerId, charIdentifier, callback)
    local discordId = getDiscordId(playerId)
    if not discordId then
        debugPrint("[Perms] resolveGroup: no Discord ID for player %s", tostring(playerId))
        callback(nil)
        return
    end

    Bridge:fetchResolvedGroup(discordId, charIdentifier, function(data)
        if not data or not data.group then
            errorPrint("[Perms] resolveGroup failed for discord:%s (char:%s), ESX keeps the database value",
                discordId, tostring(charIdentifier))
            callback(nil)
            return
        end
        applyPermDiff(discordId, playerId, data.groups, data.aces)
        debugPrint("[Perms] group resolved for discord:%s | primary: %s | groups: %s | ACEs: %d",
            discordId, data.group, joinedOrNone(data.groups or {}), #(data.aces or {}))
        callback(data.group)
    end)
end

-- No callback crosses to es_extended: function references do not survive the resource boundary reliably (ESX
-- ran into its timeout every time). Instead two synchronous exports, ESX polls:
--   requestGroupResolve(...)  starts the fetch
--   getResolvedGroup(...)     nil = still running, false = failed, string = the group
-- { [playerId] = { status = "pending"|"done", group = string|nil, charIdentifier = string } }
local resolveCache = {}

function requestGroupResolve(playerId, charIdentifier)
    playerId = tonumber(playerId)
    if not playerId then return end

    local entry = resolveCache[playerId]
    if entry and entry.charIdentifier == charIdentifier and entry.status == "pending" then return end

    resolveCache[playerId] = { status = "pending", charIdentifier = charIdentifier }
    resolveGroupForPlayer(playerId, charIdentifier, function(group)
        resolveCache[playerId] = { status = "done", group = group, charIdentifier = charIdentifier }
    end)
end

function getResolvedGroup(playerId, charIdentifier)
    playerId = tonumber(playerId)
    local entry = playerId and resolveCache[playerId]
    if not entry or entry.charIdentifier ~= charIdentifier or entry.status ~= "done" then
        return nil
    end
    return entry.group or false   -- false: resolved but failed, ESX takes its database value
end

local function clearResolvedGroup(playerId)
    playerId = tonumber(playerId)
    if playerId then resolveCache[playerId] = nil end
end

local function removeAll(discordId, groups, aces, why)
    for _, g in ipairs(groups or {}) do
        if validGroup(g) then
            Ace.removeGroup(discordId, g)
            debugPrint("[Perms]   - group.%s (%s)", g, why)
        end
    end
    for _, a in ipairs(aces or {}) do
        if type(a) == 'table' and validAce(a.ace, a.value) then
            Ace.remove(discordId, a.ace, a.value)
            debugPrint("[Perms]   - ace %s %s (%s)", a.ace, a.value, why)
        end
    end
end

function removePermissionsForPlayer(playerId)
    -- server IDs are reused: the next player with this ID would inherit the resolved group
    clearResolvedGroup(playerId)

    local discordId = getDiscordId(playerId)
    if not discordId then return end

    local existing = assignedPerms[discordId]
    if existing then
        removeAll(discordId, existing.groups, existing.aces, 'disconnect')
        debugPrint("[Perms] every right removed on disconnect for discord:%s | groups: %d | ACEs: %d",
            discordId, #(existing.groups or {}), #(existing.aces or {}))
    else
        debugPrint("[Perms] no stored rights for discord:%s on disconnect", discordId)
    end
    assignedPerms[discordId] = nil
end

-- "group|value" of a diff body, split into ace and value
local function splitAce(text)
    return tostring(text):match("^(.+)|([^|]+)$")
end

local function removeFromList(list, matches)
    for i = #list, 1, -1 do
        if matches(list[i]) then table.remove(list, i); return end
    end
end

local function contains(list, matches)
    for _, entry in ipairs(list) do
        if matches(entry) then return true end
    end
    return false
end

local function present(value) return value and value ~= "" end

--- Applies one change (add or remove a group or an ACE) the panel already knows, without asking it.
function applyDiffForPlayer(discordId, body)
    local existing = assignedPerms[discordId] or { groups = {}, aces = {} }

    debugPrint("[Perms] diff for discord:%s | addGroup=%s removeGroup=%s addAce=%s removeAce=%s",
        discordId, tostring(body.addGroup), tostring(body.removeGroup), tostring(body.addAce), tostring(body.removeAce))

    if present(body.removeGroup) then
        local g = body.removeGroup
        if validGroup(g) then
            Ace.removeGroup(discordId, g)
            removeFromList(existing.groups, function(eg) return eg == g end)
        else
            errorPrint("[Perms] invalid removeGroup dropped (discord:%s): %s", discordId, tostring(g))
        end
    end

    if present(body.addGroup) then
        local g = body.addGroup
        if validGroup(g) then
            Ace.addGroup(discordId, g)
            if not contains(existing.groups, function(eg) return eg == g end) then table.insert(existing.groups, g) end
        else
            errorPrint("[Perms] invalid addGroup dropped (discord:%s): %s", discordId, tostring(g))
        end
    end

    if present(body.removeAce) then
        local ace, value = splitAce(body.removeAce)
        if validAce(ace, value) then
            Ace.remove(discordId, ace, value)
            removeFromList(existing.aces, function(a) return a.ace == ace and a.value == value end)
        else
            errorPrint("[Perms] invalid removeAce dropped (discord:%s): %s", discordId, tostring(body.removeAce))
        end
    end

    if present(body.addAce) then
        local ace, value = splitAce(body.addAce)
        if validAce(ace, value) then
            Ace.add(discordId, ace, value)
            if not contains(existing.aces, function(a) return a.ace == ace and a.value == value end) then
                table.insert(existing.aces, { ace = ace, value = value })
            end
        else
            errorPrint("[Perms] invalid addAce dropped (discord:%s): %s", discordId, tostring(body.addAce))
        end
    end

    local playerId = (assignedPerms[discordId] or {}).playerId
    assignedPerms[discordId] = { groups = existing.groups, aces = existing.aces, playerId = playerId }
    debugPrint("[Perms] diff applied for discord:%s | groups: %s | ACEs: %d",
        discordId, joinedOrNone(existing.groups), #existing.aces)
end

-- Character rights: { [charIdentifier] = charConfigData } for the runtime of the server,
-- and the active character per player { [playerId] = charIdentifier }.
local charPermCache = {}
local activePlayerChar = {}

local function applyCharPermsToDiscord(discordId, charIdentifier, data)
    -- the same filter removeCharPermissionsForPlayer applies on logout
    for _, g in ipairs(filterGroups(data.groups, charIdentifier)) do Ace.addGroup(discordId, g) end
    for _, a in ipairs(filterAces(data.aces, charIdentifier)) do Ace.add(discordId, a.ace, a.value) end
    debugPrint("[CharPerms] character rights set for %s (discord:%s) | groups: %d | ACEs: %d",
        charIdentifier, discordId, #(data.groups or {}), #(data.aces or {}))
end

--- Sets the ACE rights of a character when it is loaded. callback(data) with its config, or nil without one.
function applyCharPermissionsForPlayer(playerId, charIdentifier, callback)
    local discordId = getDiscordId(playerId)
    if not discordId then
        if callback then callback(nil) end
        return
    end

    activePlayerChar[playerId] = charIdentifier
    charPermCache[charIdentifier] = nil   -- the menu must always see fresh rights

    Bridge:fetchCharConfig(charIdentifier, function(data)
        if not data then
            debugPrint("[CharPerms] no character rights for %s", charIdentifier)
            if callback then callback(nil) end
            return
        end
        charPermCache[charIdentifier] = data
        applyCharPermsToDiscord(discordId, charIdentifier, data)
        if callback then callback(data) end
    end)
end

--- Removes the ACE rights of a character on character logout (not on disconnect). The cache stays for a
--- re-login with the same character.
function removeCharPermissionsForPlayer(playerId)
    local charIdentifier = activePlayerChar[playerId]
    if not charIdentifier then return end

    local discordId = getDiscordId(playerId)
    local data = discordId and charPermCache[charIdentifier]
    if data then
        removeAll(discordId, data.groups, data.aces, 'character logout')
        debugPrint("[CharPerms] character rights removed for %s (discord:%s)", charIdentifier, discordId)
    end
    activePlayerChar[playerId] = nil
end

--- On disconnect without removing rights: removePermissionsForPlayer already removed all of them.
function clearPlayerCharTracking(playerId)
    activePlayerChar[playerId] = nil
end

function getActiveCharForPlayer(playerId)
    return activePlayerChar[playerId]
end

function getCachedCharData(charIdentifier)
    return charPermCache[charIdentifier]
end

--- Does a character config carry IC rights? Yes as soon as an IC group hangs on it OR at least one right is set.
--- The one rule for te_bridge:characterLoaded and the effective rank of the menu; counting only the group took
--- the running session away from a character with single rights on every icRefresh.
function hasCharIcRights(data)
    if type(data) ~= 'table' then return false end
    if data.icGroupName ~= nil then return true end
    for _, v in pairs(data.icPermissions or {}) do
        if v == true then return true end
    end
    return false
end

local function storeCharIcData(charIdentifier, data)
    local cached = charPermCache[charIdentifier]
    if cached then
        cached.icGroupName   = data and data.icGroupName   or nil
        cached.icGroupColor  = data and data.icGroupColor  or nil
        cached.icPermissions = data and data.icPermissions or nil
        cached.dutyRequired  = data and data.dutyRequired  or false
    elseif data then
        -- empty groups/aces: nothing was applied for this character at login
        charPermCache[charIdentifier] = {
            groups = {}, aces = {},
            icGroupName = data.icGroupName, icGroupColor = data.icGroupColor,
            icPermissions = data.icPermissions, dutyRequired = data.dutyRequired,
        }
    end
end

--- Fetches the IC part of the character config again (icRefresh): the cache is otherwise only filled at login, and
--- revoked character rights held until the next login. Only the IC fields are replaced: groups/aces stay, because
--- the logout must remove exactly what the login set.
--- callback(ok) always comes, also without an active character (ok = true). ok = false: the panel did not answer
--- (timeout, 5xx); the cache stays and the caller must not take that as a revocation.
function refreshCharIcData(playerId, callback)
    local charIdentifier = activePlayerChar[playerId]
    if not charIdentifier then
        callback(true)
        return
    end
    Bridge:fetchCharConfig(charIdentifier, function(data, errStatus)
        if errStatus ~= nil then
            debugPrint("[CharPerms] character config of %s not available (status %s), cache stays", charIdentifier, tostring(errStatus))
            callback(false)
            return
        end
        if activePlayerChar[playerId] == charIdentifier then storeCharIcData(charIdentifier, data) end
        callback()
    end)
end

-- Group ACEs and inheritance at resource start. When this fails, NO group has its ACEs; that hardly shows, because
-- group.admin usually has "command allow" in server.cfg. Hence loud logging and retries: STARTUP_MAX_TRIES fast
-- ones (panel restarting along with the server), then one every STARTUP_SLOW_RETRY_MS until the panel answers.
-- Giving up for good left a server without ACEs until its next restart.
local STARTUP_RETRY_MS      = 15000
local STARTUP_SLOW_RETRY_MS = 120000
local STARTUP_MAX_TRIES     = 5

local function applyGroup(group)
    local groupName = group.name
    if not validGroup(groupName) then
        errorPrint("[Startup] invalid group name skipped: %s", tostring(groupName))
        return false
    end
    -- the default group itself has no inheritsFrom, otherwise add_principal group.user group.user
    local parent = group.inheritsFrom
    if parent ~= groupName and validGroup(parent) then
        setRight("add_principal group." .. groupName .. " group." .. parent)
        debugPrint("[Startup]   + group.%s inherits from group.%s", groupName, parent)
    end
    for _, a in ipairs(filterAces(group.aces, 'group.' .. groupName)) do
        setRight("add_ace group." .. groupName .. " " .. a.ace .. " " .. a.value)
    end
    return true
end

local function applyGroupSync(tryCount)
    Bridge:fetchGroupSync(function(groups)
        if not groups then
            if tryCount < STARTUP_MAX_TRIES then
                debugPrint("[Startup] group sync failed (try %d/%d), next try in %ds",
                    tryCount, STARTUP_MAX_TRIES, STARTUP_RETRY_MS / 1000)
                Citizen.SetTimeout(STARTUP_RETRY_MS, function() applyGroupSync(tryCount + 1) end)
            else
                errorPrint("[Startup] group sync failed (try %d), NO group has its ACEs yet! Next try in %ds",
                    tryCount, STARTUP_SLOW_RETRY_MS / 1000)
                Citizen.SetTimeout(STARTUP_SLOW_RETRY_MS, function() applyGroupSync(tryCount + 1) end)
            end
            return
        end

        local applied = 0
        for _, group in ipairs(groups) do
            if applyGroup(group) then applied = applied + 1 end
        end
        consolePrint("[Startup] group ACEs applied, %d groups", applied)

        local players = GetPlayers()
        if #players > 0 then
            debugPrint("[Startup] reloading the rights of %d players online", #players)
            for _, pid in ipairs(players) do applyPermissionsForPlayer(tonumber(pid)) end
        end
    end)
end

Citizen.SetTimeout(STARTUP_DELAY_MS, function() applyGroupSync(1) end)
