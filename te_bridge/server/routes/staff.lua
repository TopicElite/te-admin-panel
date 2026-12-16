-- Routes the panel calls that hand over to an export of te_staff. They answer 503 while te_staff does
-- not run, 500 when the export is missing.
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
        if GetResourceState(STAFF) ~= "started" then
            return Http.sendJson(response, 503, { error = STAFF .. " is not running" })
        end
        local p = Routes.params(request.path)
        if opts.player and not p.source and not p.discordId then
            return Routes.refuseMissing(response, "source or discordId")
        end
        local missing = Routes.firstMissing(p, opts.fields)
        if missing then return Routes.refuseMissing(response, missing) end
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

-- Players
staffRoute("^/v1/player/relog",   "relogPlayer",    { player = true })
staffRoute("^/v1/player/kick",    "dropPlayer",     { player = true })
staffRoute("^/v1/server/message", "sanctionNotify", { player = true })

-- Anti-cheat; screenshot and video answer at once, their URL comes later through the event queue
staffRoute("^/v1/anticheat/unban",      "anticheatUnban",      { fields = { "banId" } })
staffRoute("^/v1/anticheat/ban",        "anticheatBan",        { player = true, prepare = number("correlationId") })
staffRoute("^/v1/anticheat/screenshot", "anticheatScreenshot", { player = true, async = true })
staffRoute("^/v1/anticheat/video",      "anticheatVideo",      { player = true, async = true, prepare = number("durationSeconds") })

staffRoute("^/v1/security/whitelist/update", "securityWhitelistUpdate", {
    fields = { "discordId", "whitelisted" },
    prepare = function(p) p.whitelisted = (p.whitelisted == "true") return p end,
})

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

-- Jobs (te_jobs): no database fallback, te_jobs keeps everything in memory
staffRoute("^/v1/jobs/save",                "jobsSave",         { fields = { "def" }, conflict = true })
staffRoute("^/v1/jobs/delete",              "jobsDelete",       { fields = { "jobName" }, conflict = true })
staffRoute("^/v1/jobs/settings",            "jobsSettings",     { fields = { "jobName", "data" }, conflict = true })
staffRoute("^/v1/jobs/point/delete",        "jobsPointDelete",  { fields = { "id" }, conflict = true })
staffRoute("^/v1/jobs/point",               "jobsPointUpsert",  { fields = { "point" }, conflict = true })
staffRoute("^/v1/jobs/faction%-ban/set",    "factionBanSet",    { fields = { "identifier", "days" }, conflict = true })
staffRoute("^/v1/jobs/faction%-ban/remove", "factionBanRemove", { fields = { "identifier" }, conflict = true })

-- World (te_world)
staffRoute("^/v1/world/delete", "worldDelete", { fields = { "kind", "id" }, conflict = true })
staffRoute("^/v1/world/save",   "worldSave",   { fields = { "kind", "data" }, conflict = true })

staffRoute("^/v1/report/config/reload", "reportConfigReload", { conflict = true })

-- 200 { online = false }: not loaded, the panel writes the stored inventory itself.
-- 409: rejected (full, too heavy, unknown item), then there is no offline way.
staffRoute("^/v1/bundle/grant", "bundleGrant", { fields = { "identifier", "items", "reason", "createdBy", "bundleId" }, conflict = true })

-- 200 { loaded = false }: not in memory, the panel writes the table itself. 409: rejected, then there
-- is no database way. `owner` is optional (shared stashes).
staffRoute("^/v1/stash/remove%-item", "stashRemoveItem", { fields = { "name", "slot", "count", "item" }, conflict = true })

staffRoute("^/v1/server/maintenance/kick", "maintenanceKick")
staffRoute("^/v1/server/maintenance", "setMaintenance", {
    fields = { "active" },
    prepare = function(p) return { active = p.active == "true", title = p.title, message = p.message } end,
})
