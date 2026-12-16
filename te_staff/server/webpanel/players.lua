-- Exports the panel calls through te_bridge: they take the request body and answer with a JSON string.

local NAME_PATTERN = "^[%w_%-]+$"

local function ok(fields)
    fields = fields or {}
    fields.success = true
    return json.encode(fields)
end

local function refused(message)
    return json.encode({ success = false, error = message })
end

local function validDiscordId(value)
    local discordId = tostring(value or '')
    if discordId:match("^%d+$") then return discordId end
    return nil
end

function relogPlayer(body)
    local playerId, errJson = resolvePlayer(body)
    if not playerId then return errJson end

    local reason = body.reason or T('webpanel.relog_reason')
    -- needs the multicharacter script of te_bridge (area logout)
    if not Bridge:logoutPlayer(playerId) then
        return refused("no multicharacter script set (te_bridge/config/config.lua: logout)")
    end
    TriggerClientEvent("te_staff:showNotification", playerId, T('webpanel.relog_title'), reason, "info")
    debugPrint("player relogged: %s, reason: %s", GetPlayerName(playerId), reason)
    return ok({ message = "player relogged", playerName = GetPlayerName(playerId) })
end

function dropPlayer(body)
    local playerId, errJson = resolvePlayer(body)
    if not playerId then return errJson end

    local reason   = body.reason   or T('webpanel.kick_reason')
    local kickedBy = body.kickedBy or T('webpanel.kicked_by')
    DropPlayer(playerId, GameTexts.text('KICK_STAFF', { reason = reason, ['staff.name'] = kickedBy }))
    debugPrint("player kicked, reason: %s", reason)
    return ok({ message = "player kicked" })
end

function securityWhitelistUpdate(body)
    local discordId   = tostring(body.discordId)
    local whitelisted = body.whitelisted
    local updatedBy   = body.updatedBy or "System"
    debugPrint("whitelist update: %s whitelisted: %s by: %s", discordId, tostring(whitelisted), updatedBy)
    -- scripts with their own copy of the list hear of it through te_bridge (area whitelist)
    Bridge:whitelistChanged(discordId, whitelisted, body.reason, updatedBy)
    return ok({ discordId = discordId, whitelisted = whitelisted })
end

function sanctionNotify(body)
    local playerId, errJson = resolvePlayer(body)
    if not playerId then return errJson end

    if body.presenter == true or body.presenter == "true" then
        TriggerClientEvent('te_staff:showSanctionPresenter', playerId, {
            type      = body.sanctionType or 'warn',
            reason    = body.reason    or '',
            adminName = body.adminName or 'Admin',
        })
    else
        TriggerClientEvent("te_staff:showNotification", playerId, body.title, body.message, body.type)
    end
    return ok({ playerName = GetPlayerName(playerId) })
end

local function memberOf(entry, groupName)
    for _, g in ipairs(entry.groups or {}) do
        if g == groupName then return true end
    end
    return false
end

function syncGroupPermissions(body)
    local groupName = tostring(body.groupName)
    if groupName == "" then return refused("groupName missing") end

    local count = 0
    for _, entry in pairs(assignedPerms) do
        if memberOf(entry, groupName) then
            applyPermissionsForPlayer(entry.playerId)
            count = count + 1
        end
    end
    debugPrint("[Perms] group sync for '%s': %d players updated", groupName, count)
    return ok({ groupName = groupName, playersRefreshed = count })
end

local function validParent(parent, groupName)
    return type(parent) == "string" and parent ~= "" and parent ~= groupName and parent:match(NAME_PATTERN) ~= nil
end

--- Moves a group in the principal inheritance. oldParent/newParent are the effective parents the panel already
--- resolved (with the fallback to the default group); empty = nothing to do. Server-wide, so for every member.
function syncGroupParent(body)
    local groupName = tostring(body.groupName)
    if not groupName:match(NAME_PATTERN) then return refused("invalid groupName") end

    if validParent(body.oldParent, groupName) then
        ExecuteCommand("remove_principal group." .. groupName .. " group." .. body.oldParent)
        debugPrint("[Perms] group.%s no longer inherits from group.%s", groupName, body.oldParent)
    end
    if validParent(body.newParent, groupName) then
        ExecuteCommand("add_principal group." .. groupName .. " group." .. body.newParent)
        debugPrint("[Perms] group.%s now inherits from group.%s", groupName, body.newParent)
    end
    return ok({ groupName = groupName })
end

local function hasDiff(body)
    for _, key in ipairs({ 'addGroup', 'removeGroup', 'addAce', 'removeAce' }) do
        if body[key] and body[key] ~= "" then return true end
    end
    return false
end

function icRefresh(body)
    local discordId = validDiscordId(body.discordId)
    if not discordId then return refused("invalid discordId") end

    -- the rank may just have been granted: without this the new admin could not open the menu for minutes
    InvalidateRankCache(discordId)

    local pid = getPlayerByDiscordId(discordId)
    if hasDiff(body) then
        applyDiffForPlayer(discordId, body)
    elseif pid then
        applyPermissionsForPlayer(tonumber(pid))
    end
    -- open menu sessions follow at once (same token), otherwise revoked IC rights held until the token expired
    if pid then RefreshAdminSessions(tonumber(pid)) end
    return ok({ discordId = discordId })
end

--- Pushes a design change to the open menu of the player. Offline: nothing, the menu takes the values from the
--- rank answer when it is opened next.
function designUpdate(body)
    local discordId = validDiscordId(body and body.discordId)
    if not discordId then return refused("invalid discordId") end
    local pid = getPlayerByDiscordId(discordId)
    if pid then
        TriggerClientEvent('te_staff:applyDesign', tonumber(pid), {
            theme   = body.theme,
            corners = body.corners,
            accent  = body.accent,
        })
    end
    return ok({ discordId = discordId })
end
