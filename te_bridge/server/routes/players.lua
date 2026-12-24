-- Panel functions that need no staff menu. While te_staff runs it takes kick, relog and messages (its own texts and
-- its warning screen); without it te_bridge does them itself. The whitelist change only passes on to the area whitelist.

local MESSAGE_MS = 20000

local function text(key, vars)
    local language = TE.languageCode(Config.locale)
    local function of(lang)
        local raw = LoadResourceFile(GetCurrentResourceName(), ("locales/%s.json"):format(lang))
        local ok, list = pcall(json.decode, raw or "")
        return ok and type(list) == "table" and type(list.panel) == "table" and list.panel[key] or nil
    end
    local found = of(language) or of("en") or key
    return (found:gsub("{(%w+)}", function(name) return tostring(vars and vars[name] or "") end))
end

local function hasDiscordId(src, wanted)
    for _, id in ipairs(GetPlayerIdentifiers(src) or {}) do
        if id == "discord:" .. wanted then return true end
    end
    return false
end

--- Server id of the player: source first, 0 stands for "not given".
local function findPlayer(p)
    if p.source and p.source ~= "" and p.source ~= "0" then
        local src = tonumber(p.source)
        return src and GetPlayerName(src) and src or nil
    end
    if not p.discordId or p.discordId == "" or p.discordId == "0" then return nil end
    for _, src in ipairs(GetPlayers()) do
        if hasDiscordId(src, p.discordId) then return tonumber(src) end
    end
    return nil
end

local function notify(src, title, message, kind)
    TriggerClientEvent("te_bridge:notify", src, { title = title, text = message, kind = kind, duration = MESSAGE_MS })
end

local ALONE = {
    relogPlayer = function(src, p)
        if not exports[GetCurrentResourceName()]:logoutPlayer(src) then
            return { success = false, error = "no multicharacter script set (te_bridge/config/config.lua: logout)" }
        end
        notify(src, text("relogTitle"), p.reason or text("relogReason"), "info")
        return { success = true }
    end,
    dropPlayer = function(src, p)
        DropPlayer(src, text("kick", { reason = p.reason or text("noReason"), by = p.kickedBy or "Admin" }))
        return { success = true }
    end,
    sanctionNotify = function(src, p)
        if p.presenter == "true" then
            notify(src, text("warning", { by = p.adminName or "Admin" }), p.reason or text("noReason"), "warning")
        else
            notify(src, p.title, p.message, p.type)
        end
        return { success = true }
    end,
}

--- The answer without te_staff for a route of server/routes/staff.lua, nil when te_staff is needed.
function Routes.withoutStaff(exportName, p)
    local run = ALONE[exportName]
    if not run then return nil end
    local src = findPlayer(p)
    if not src then return { success = false, message = "player not online" } end
    return run(src, p)
end

Http.route("GET", "^/v1/security/whitelist/update", function(request, response)
    local p = Routes.params(request.path)
    local missing = Routes.firstMissing(p, { "discordId", "whitelisted" })
    if missing then return Routes.refuseMissing(response, missing) end
    exports[GetCurrentResourceName()]:whitelistChanged(p.discordId, p.whitelisted, p.reason, p.updatedBy or "System")
    Http.sendJson(response, 200, { success = true, discordId = p.discordId, whitelisted = p.whitelisted == "true" })
end)
