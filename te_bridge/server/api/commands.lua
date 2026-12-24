-- Restricted commands of every resource (TE.command with `restricted`): the spellings a player may type and the ACE
-- that decides. Only the English name is registered restricted, so FXServer shows the other spellings to everyone; a
-- chat that lists commands asks here instead (te_hud), and a refused player hears it once.

local restricted = {}   -- [resource] = { [spelling in lower case] = ace }
local REFUSAL_GAP_MS = 3000
local lastRefusal = {}

local function text(key)
    local language = TE.languageCode(Config.locale)
    local function of(lang)
        local raw = LoadResourceFile(GetCurrentResourceName(), ("locales/%s.json"):format(lang))
        local ok, list = pcall(json.decode, raw or "")
        return ok and type(list) == "table" and type(list.command) == "table" and list.command[key] or nil
    end
    return of(language) or of("en")
end

--- For the commands of te_bridge itself (def.text of TE.command): its texts are nested, "command.x" is command → x.
--- nil when there is no such text.
function CommandText(key) return text((key:gsub("^command%.", ""))) end

--- names = the spellings of one command, ace = "command.<English name>". A second report of the resource for the
--- same ACE replaces the first.
exports("reportRestrictedCommand", function(names, ace)
    if type(names) ~= "table" or type(ace) ~= "string" or ace == "" then return false end
    local resource = GetInvokingResource() or GetCurrentResourceName()
    local list = restricted[resource] or {}
    for spelling, owner in pairs(list) do
        if owner == ace then list[spelling] = nil end
    end
    for _, name in ipairs(names) do
        if type(name) == "string" and name ~= "" then list[name:lower()] = ace end
    end
    restricted[resource] = list
    return true
end)

--- { [spelling in lower case] = ace } of all running resources.
exports("getRestrictedCommands", function()
    local all = {}
    for _, list in pairs(restricted) do
        for spelling, ace in pairs(list) do all[spelling] = ace end
    end
    return all
end)

--- Tells a player that a command is not theirs, at most once every few seconds.
exports("refuseCommand", function(src)
    src = tonumber(src)
    if not src or src <= 0 or not GetPlayerName(src) then return false end
    local now = GetGameTimer()
    if lastRefusal[src] and now - lastRefusal[src] < REFUSAL_GAP_MS then return true end
    lastRefusal[src] = now
    TriggerClientEvent("te_bridge:notify", src, { text = text("refused") or "refused", kind = "error" })
    return true
end)

AddEventHandler("onResourceStop", function(resource) restricted[resource] = nil end)
AddEventHandler("playerDropped", function() lastRefusal[source] = nil end)
