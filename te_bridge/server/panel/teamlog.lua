-- Team actions for the panel: an entry of the export log with options.team goes through the event queue to
-- POST /api/internal/admin/team-action and is stored there (table team_action), whatever log script runs and
-- whether a Discord webhook is set. The panel takes it only while its module ic-menu is on (else 204).
--
--   options.team = { category = "menu" | "command" | "devtools" | "jobs" | "world" | own,
--                    target = server id of the player acted on (optional),
--                    actor = { name, discordId, characterId } (optional, e.g. a console command),
--                    targetInfo = { name, discordId, characterId } (optional, a player offline) }
--
-- TeamLog.payload has no natives and is tested in src/test/lua/teamlog_test.lua.

TeamLog = {}

TeamLog.PATH = "/api/internal/admin/team-action"
TeamLog.MAX_DATA = 8000   -- characters of the JSON of data; above it only the size and the message stay
local MAX_MESSAGE = 500

local function text(value, max)
    if value == nil then return nil end
    local s = tostring(value)
    if s == "" then return nil end
    return s:sub(1, max)
end

--- Overrides of the caller win over what the server reads; discordId always as text (a Lua number loses digits).
function TeamLog.merge(party, override)
    party = party or {}
    if type(override) == "table" then
        party.name = text(override.name, 128) or party.name
        party.discordId = text(override.discordId, 32) or party.discordId
        party.characterId = text(override.characterId, 64) or party.characterId
        party.serverId = tonumber(override.serverId) or party.serverId
    end
    if party.discordId then party.discordId = tostring(party.discordId):gsub("^discord:", "") end
    return next(party) and party or nil
end

--- The body for the panel. data = the details of the entry (table); encode = json.encode.
function TeamLog.payload(event, level, data, options, actorParty, targetParty, encode)
    options = type(options) == "table" and options or {}
    local team = type(options.team) == "table" and options.team or {}
    local details = nil
    if type(data) == "table" and next(data) ~= nil then
        local ok, json = pcall(encode, data)
        if ok and type(json) == "string" and #json <= TeamLog.MAX_DATA then
            details = data
        else
            details = { truncated = true, size = ok and type(json) == "string" and #json or nil,
                message = type(data.message) == "string" and data.message:sub(1, MAX_MESSAGE) or nil }
        end
    end
    return {
        event = text(event, 64) or "unknown",
        level = text(level, 8) or "info",
        category = text(team.category or options.category, 32),
        resource = text(options.resource, 64),
        actor = actorParty,
        target = targetParty,
        data = details,
    }
end

--- Who a server id is: name (character, else the player's), Discord ID, character id. nil when nobody is online.
function TeamLog.party(src, override)
    local id = tonumber(src)
    local party = {}
    if id and id > 0 and GetPlayerName(id) then
        party.serverId = id
        party.name = GetPlayerName(id)
        local discord = GetPlayerIdentifierByType(tostring(id), "discord")
        if discord then party.discordId = discord end
        local character = Framework and Framework.call("getCharacter", id)
        if type(character) == "table" then
            party.characterId = character.id
            if type(character.name) == "string" and character.name ~= "" then party.name = character.name end
        end
    end
    return TeamLog.merge(party, override)
end

--- Actor and target of an entry, for the panel and the Discord webhook.
function TeamLog.people(actor, options)
    local team = type(options) == "table" and type(options.team) == "table" and options.team or {}
    return {
        actor = TeamLog.party(actor, team.actor),
        target = (team.target or team.targetInfo) and TeamLog.party(team.target, team.targetInfo) or nil,
    }
end

--- Queues a team action for the panel. Never raises: a broken entry must not break the action it records.
function TeamLog.report(event, level, data, options, people)
    local ok, err = pcall(function()
        local body = TeamLog.payload(event, level, data, options, people.actor, people.target, json.encode)
        EventQueue.push(TeamLog.PATH, "TeamAction", body)
    end)
    if not ok then errorPrint("team action %s not queued: %s", tostring(event), tostring(err)) end
end
