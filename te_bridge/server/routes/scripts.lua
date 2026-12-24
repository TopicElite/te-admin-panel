-- Jobs and world pages of the panel: straight to the exports of te_jobs and te_world. Both keep everything in memory,
-- so there is no database way past them; te_staff is not involved. The panel checked the user's right, the signature
-- (server/core/http.lua) proves the panel; actor = { name, id } lands in updated_by of the resource.
--
-- A refusal answers 409 with the code of the resource (bad_name, grade_in_use:3 …), which the panel translates.
--
-- ⚠️ The first matching route wins: /v1/jobs/point/delete before /v1/jobs/point.

--- Calls an export: its value, or nil and the reason. A refusal comes as { error = reason }, because an export
--- returns only its first value across resources.
local function callScript(resource, export, ...)
    if GetResourceState(resource) ~= "started" then return nil, resource .. " is not running" end
    local ok, result = pcall(function(...) return exports[resource][export](exports[resource], ...) end, ...)
    if not ok then
        errorPrint("export %s of %s failed: %s", export, resource, tostring(result))
        return nil, ("%s could not answer (%s), see the server console"):format(resource, export)
    end
    if type(result) == "table" and result.error then return nil, tostring(result.error) end
    return result
end

local function actorOf(p)
    return { name = tostring(p.actorName or "Panel"):sub(1, 80), id = tostring(p.actorId or "panel"):sub(1, 80) }
end

local function object(raw)
    local ok, value = pcall(json.decode, raw)
    return ok and type(value) == "table" and value or nil
end

local function refuse(response, reason)
    Http.sendJson(response, 409, { error = reason or "rejected by the game server" })
end

--- A route: required parameters first, then run(p, actor) → true or a table of answer fields, or nil/false and the reason.
local function scriptRoute(pattern, fields, run)
    Http.route("GET", pattern, function(request, response)
        local p = Routes.params(request.path)
        local missing = Routes.firstMissing(p, fields)
        if missing then return Routes.refuseMissing(response, missing) end
        local result, reason = run(p, actorOf(p))
        if not result then return refuse(response, reason) end
        local answer = type(result) == "table" and result or {}
        answer.success = true
        Http.sendJson(response, 200, answer)
    end)
end

-- Jobs (te_jobs)

local function tejobs(export, ...) return callScript("te_jobs", export, ...) end

scriptRoute("^/v1/jobs/save", { "def" }, function(p, actor)
    local def = object(p.def)
    if not def then return nil, "def is not JSON" end
    return tejobs("SaveJob", def, actor)
end)

scriptRoute("^/v1/jobs/delete", { "jobName" }, function(p, actor)
    return tejobs("DeleteJob", p.jobName, actor)
end)

scriptRoute("^/v1/jobs/settings", { "jobName", "data" }, function(p, actor)
    local data = object(p.data)
    if not data then return nil, "data is not JSON" end
    return tejobs("SaveJobSettings", p.jobName, data, actor)
end)

scriptRoute("^/v1/jobs/point/delete", { "id" }, function(p, actor)
    local id = tonumber(p.id)
    if not id then return nil, "not_found" end
    return tejobs("DeletePoint", id, actor)
end)

scriptRoute("^/v1/jobs/point", { "point" }, function(p, actor)
    local point = object(p.point)
    if not point then return nil, "point is not JSON" end
    local saved, reason = tejobs("UpsertPoint", point, actor)
    return saved and { id = saved.id }, reason
end)

scriptRoute("^/v1/jobs/faction%-ban/set", { "identifier", "days" }, function(p, actor)
    local days = tonumber(p.days)
    if not days then return nil, "bad_days" end
    local ban, reason = tejobs("SetFactionBan", p.identifier, days, p.reason, actor)
    return ban and { ["until"] = ban["until"] }, reason
end)

scriptRoute("^/v1/jobs/faction%-ban/remove", { "identifier" }, function(p, actor)
    return tejobs("RemoveFactionBan", p.identifier, actor)
end)

-- World (te_world)

local WORLD = {
    blip       = { save = "UpsertBlip",     delete = "DeleteBlip" },
    npc        = { save = "UpsertNpc",      delete = "DeleteNpc" },
    elevator   = { save = "UpsertElevator", delete = "DeleteElevator" },
    population = { save = "SetPopulation" },
}

scriptRoute("^/v1/world/delete", { "kind", "id" }, function(p, actor)
    local kind, id = WORLD[p.kind], tonumber(p.id)
    if not kind or not kind.delete or not id then return nil, "bad_data" end
    return callScript("te_world", kind.delete, id, actor)
end)

scriptRoute("^/v1/world/save", { "kind", "data" }, function(p, actor)
    local kind, data = WORLD[p.kind], object(p.data)
    if not kind or not data then return nil, "bad_data" end
    local saved, reason = callScript("te_world", kind.save, data, actor)
    return saved and { id = saved.id }, reason
end)
