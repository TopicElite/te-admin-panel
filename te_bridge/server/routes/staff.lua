-- Routes for functions of te_staff: they hand over to one of its exports. While te_staff does not run they answer 503,
-- except those te_bridge can do alone (Routes.withoutStaff, players.lua); 500 when the export is missing. What needs
-- no staff menu does not belong here (scripts.lua, stash.lua, players.lua, bridge.lua).
--
-- ⚠️ The first matching route wins (Lua pattern on the path): a longer prefix must come before a
-- shorter one it starts with, e.g. /v1/permissions/sync-group-parent before /v1/permissions/sync-group.

local STAFF = "te_staff"

local function normalizePlayer(p)
    if p.source    then p.source    = tonumber(p.source)    end
    if p.discordId then p.discordId = tonumber(p.discordId) end
end

local function number(field)
    return function(p)
        if p[field] then p[field] = tonumber(p[field]) end
        return p
    end
end

local function only(fields)
    return function(p)
        local picked = {}
        for _, field in ipairs(fields) do picked[field] = p[field] end
        return picked
    end
end

local function callStaff(exportName, argument)
    return exports[STAFF][exportName](exports[STAFF], argument)
end

--- The export said no (success = false). Some routes have a database fallback in the panel that may
--- only run when the server is unreachable: as 200 the rejection would look like success, as a
--- transport error it would start the fallback past the check. 409 keeps them apart.
local function rejection(raw)
    local ok, data = pcall(json.decode, raw)
    if ok and type(data) == "table" and data.success == false then return data.error or "rejected by the game server" end
    return nil
end

--- Route to an export of te_staff.
---   fields   required parameters
---   player   needs `source` or `discordId` (numbers afterwards)
---   prepare  function(p) -> table: turns the parameters into the argument of the export
---   async    answer 200 at once, the export runs afterwards
---   conflict a `success = false` of the export becomes HTTP 409
local function staffRoute(pattern, exportName, opts)
    opts = opts or {}
    Http.route("GET", pattern, function(request, response)
        local p = Routes.params(request.path)
        if opts.player and not p.source and not p.discordId then
            return Routes.refuseMissing(response, "source or discordId")
        end
        local missing = Routes.firstMissing(p, opts.fields)
        if missing then return Routes.refuseMissing(response, missing) end
        if GetResourceState(STAFF) ~= "started" then
            local answer = Routes.withoutStaff(exportName, p)
            if answer then return Http.sendJson(response, 200, answer) end
            return Http.sendJson(response, 503, { error = STAFF .. " is not running" })
        end
        if opts.player then normalizePlayer(p) end
        local argument = opts.prepare and opts.prepare(p) or p

        if opts.async then
            Http.sendJson(response, 200, { success = true, discordId = p.discordId })
            callStaff(exportName, argument)
            return
        end

        local raw = callStaff(exportName, argument)
        local refused = opts.conflict and rejection(raw)
        if refused then return Http.sendJson(response, 409, { error = refused }) end
        Http.sendRaw(response, 200, raw)
    end)
end

-- Players: with the texts and the warning screen of te_staff, without it te_bridge alone (players.lua)
staffRoute("^/v1/player/relog",   "relogPlayer",    { player = true })
staffRoute("^/v1/player/kick",    "dropPlayer",     { player = true })
staffRoute("^/v1/server/message", "sanctionNotify", { player = true })

-- Anti-cheat; screenshot and video answer at once, their URL comes later through the event queue
staffRoute("^/v1/anticheat/unban",      "anticheatUnban",      { fields = { "banId" } })
staffRoute("^/v1/anticheat/ban",        "anticheatBan",        { player = true, prepare = number("correlationId") })
staffRoute("^/v1/anticheat/screenshot", "anticheatScreenshot", { player = true, async = true })
staffRoute("^/v1/anticheat/video",      "anticheatVideo",      { player = true, async = true, prepare = number("durationSeconds") })

-- Permissions and the design of the in-game menu, both applied after the answer
staffRoute("^/v1/permissions/sync%-group%-parent", "syncGroupParent",      { fields = { "groupName" } })
staffRoute("^/v1/permissions/sync%-group",         "syncGroupPermissions", { fields = { "groupName" } })
staffRoute("^/v1/permissions/refresh", "icRefresh", {
    fields = { "discordId" },
    async = true,
    prepare = only({ "discordId", "addGroup", "removeGroup", "addAce", "removeAce" }),
})
staffRoute("^/v1/design/update", "designUpdate", {
    fields = { "discordId" },
    async = true,
    prepare = only({ "discordId", "theme", "corners", "accent" }),
})

staffRoute("^/v1/report/config/reload", "reportConfigReload", { conflict = true })

-- 200 { online = false }: not loaded, the panel writes the stored inventory itself.
-- 409: rejected (full, too heavy, unknown item), then there is no offline way.
staffRoute("^/v1/bundle/grant", "bundleGrant", { fields = { "identifier", "items", "reason", "createdBy", "bundleId" }, conflict = true })

staffRoute("^/v1/server/maintenance/kick", "maintenanceKick")
staffRoute("^/v1/server/maintenance", "setMaintenance", {
    fields = { "active" },
    prepare = function(p) return { active = p.active == "true", title = p.title, message = p.message } end,
})
