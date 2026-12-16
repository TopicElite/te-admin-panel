-- Helpers of the admin menu shared by its files and by the features (items, bundles, troll, jobs, world).
-- One copy only: a second name check, amount cap or log layout would drift and get fixed on one side only.

MenuShared = {}

-- Free texts that are broadcast to clients or passed to the panel. Without a cap a megabyte string to every client
-- is a cheap freeze.
local MAX_TEXT_LEN = 500
-- Radii go to client-side entity loops; a string or 1e9 derails them.
local MAX_RADIUS = 500.0
local MAX_COUNT  = 10000

function MenuShared.clampText(value, fallback)
    local text = tostring(value or '')
    if text == '' then text = tostring(fallback or '') end
    return text:sub(1, MAX_TEXT_LEN)
end

function MenuShared.clampRadius(value, default)
    local radius = tonumber(value) or default
    if radius ~= radius then return default end   -- NaN
    return math.max(1.0, math.min(MAX_RADIUS, radius + 0.0))
end

function MenuShared.clampCount(value, default)
    local count = math.tointeger(tonumber(value)) or default
    return math.max(1, math.min(MAX_COUNT, count))
end

--- Display duration of an announcement or message: seconds from the menu, 3 to 60 s, 20 by default.
function MenuShared.durationMs(seconds)
    return math.max(3000, math.min(60000, (tonumber(seconds) or 20) * 1000))
end

--- Cuts after characters, not bytes: text cut in the middle of an umlaut is invalid UTF-8 and crashes Loki/Grafana
--- ("invalid UTF-8 rune"). Item labels carry umlauts.
function MenuShared.utf8Cut(value, max)
    local text = tostring(value or '')
    local len = utf8.len(text)
    if not len then return text:sub(1, max) end
    if len <= max then return text end
    return text:sub(1, utf8.offset(text, max + 1) - 1)
end

function MenuShared.getCharName(playerId)
    local name = Bridge:getCharacterName(playerId)
    return name ~= '' and name or nil
end

--- 'on'/'off' for the log of a switch.
function MenuShared.state(active)
    return active and 'on' or 'off'
end

--- Record of a menu action in the log script of te_bridge (area log).
function MenuShared.logLocally(session, action, targetId, reason, extra)
    local getCharName = MenuShared.getCharName
    local data = {
        adminDiscordId  = session.discordId,
        adminName       = GetPlayerName(session.playerId),
        adminCharName   = getCharName(session.playerId) or GetPlayerName(session.playerId),
        menuAction      = action,
        isOnDuty        = IsDutyActive(tostring(session.discordId)),
        reason          = reason,
        targetServerId  = targetId,
        targetName      = targetId and getCharName(targetId) or nil,
        targetDiscordId = targetId and getDiscordId(targetId) or nil,
    }
    for k, v in pairs(extra or {}) do data[k] = v end
    staffLog('ic_admin_menu_action', 'info', session.playerId, data, { team = { category = 'menu', target = targetId } })
end

--- A change in the in-game editors (jobs, world) as a team action. category = 'jobs' | 'world'.
function MenuShared.logEditor(session, category, action, details)
    local data = {
        adminDiscordId = session.discordId,
        adminName      = GetPlayerName(session.playerId),
        menuAction     = action,
        isOnDuty       = IsDutyActive(tostring(session.discordId)),
    }
    for k, v in pairs(details or {}) do data[k] = v end
    staffLog('ic_admin_editor', 'info', session.playerId, data, { team = { category = category } })
end

--- Record of a menu action in the panel and in the log script.
function MenuShared.logAction(session, action, targetId, reason, extra)
    Bridge:logAction({
        adminDiscordId  = session.discordId,
        targetDiscordId = targetId and getDiscordId(targetId) or nil,
        action          = action,
        reason          = reason,
    })
    MenuShared.logLocally(session, action, targetId, reason, extra)
end

-- The first argument of an ox_lib command line, when it is a player online.
local function commandTarget(raw)
    local firstArg = raw:match('^%S+%s+(%S+)')
    local maybeId  = firstArg and tonumber(firstArg)
    if maybeId and GetPlayerName(maybeId) then return maybeId end
    return nil
end

--- Export logAdminCommand: commands of other resources (ox_lib, txAdmin …) in the log script.
function logAdminCommand(data)
    local getCharName = MenuShared.getCharName
    local discordId = data.source and getDiscordId(data.source) or nil
    local raw = data.raw
    local payload = {
        adminName      = data.adminName,
        adminCharName  = (data.source and (getCharName(data.source) or GetPlayerName(data.source))) or nil,
        adminDiscordId = discordId,
        adminServerId  = data.source,
        isOnDuty       = discordId and IsDutyActive(tostring(discordId)) or false,
        command        = data.command,
        right          = data.right or (data.restricted and data.restricted:gsub('^group%.', ''))
            or (data.group ~= nil and data.group ~= '' and data.group) or nil,
        raw            = raw,
        resource       = data.resource,
    }
    if type(data.target) == 'table' then
        local tSrc = data.target.source
        payload.target_source     = tSrc
        payload.target_name       = data.target.name
        payload.target_discord_id = tSrc and getDiscordId(tSrc) or nil
    elseif raw and raw ~= '' then
        local target = commandTarget(raw)
        if target then
            payload.target_source     = target
            payload.target_name       = getCharName(target) or GetPlayerName(target)
            payload.target_discord_id = getDiscordId(target)
        end
    end
    staffLog('admin_command', 'info', data.source, payload, { team = {
        category = 'command',
        target   = payload.target_source,
        -- console and txAdmin have no server id: their name stands for the actor
        actor    = not data.source and { name = data.adminName, discordId = discordId } or nil,
    } })
end

--- Answers of a menu request: the opening check every net event of the menu shares.
--- Returns the session when the token is valid and the rate limit allows the call.
function MenuShared.session(src, token, rateKind)
    if type(token) ~= 'string' then return nil end
    if rateKind and not checkRateLimit(src, rateKind) then return nil end
    local valid, session = ValidateAdminToken(token, src)
    if not valid then return nil end
    return session
end
