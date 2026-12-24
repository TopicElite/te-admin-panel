-- Routes the bridge answers itself, without te_staff: health, panel check, vehicles, immigration, multijob, the
-- online characters with their job and the UI theme push.
-- Signature and IP are checked in server/core/http.lua before a route runs.

local function trimmed(value)
    return tostring(value or ""):match("^%s*(.-)%s*$")
end

--- Also read by the panel's "Test connection": it keeps framework, integrations and characterIdFormat. resources[]
--- carry bridgeMin/compatible (manifest entry te_bridge_min), updates the newer releases (server/status/updates.lua).
Http.route("GET", "^/v1/server/health", function(_, response)
    local adapter = Framework.get()
    local updates = Updates.list()
    local answer = json.encode({
        status            = "online",
        bridge            = BridgeVersion,
        framework         = adapter and adapter.name or nil,
        characterIdFormat = CharacterKey.format(),
        inventory         = Inventory.system(),
        staff             = GetResourceState("te_staff"),
        playerCount       = #GetPlayers(),
        integrations      = Integrations.report(),
        resources         = RunningResources.list(),
        updates           = #updates > 0 and updates or nil,
    })
    -- json.encode({}) gives an empty object, which the panel does not read as a list: an empty list is written here
    if #updates == 0 then answer = answer:gsub("^{", '{"updates":[],', 1) end
    Http.sendRaw(response, 200, answer)
end)

local PANEL_CHECK_MS = 5000

--- "Test connection" of the panel, the way back: the bridge calls the panel's health route (signed, Http.send) and reports
--- the status it got (0 = no answer within PANEL_CHECK_MS) with the refusal code and the te_bridge_url it
--- used. The panel names a refused sender address itself (Settings -> Servers).
Http.route("GET", "^/v1/server/panel%-check", function(_, response)
    local answered = false
    local function answer(status, text)
        if answered then return end
        answered = true
        Http.sendJson(response, 200, { status = status or 0, code = PanelAnswer.code(text), url = Config.URL })
    end
    Http.send("GET", "/api/fivem/server/health", nil, answer)
    Citizen.SetTimeout(PANEL_CHECK_MS, function() answer(0, nil) end)
end)

Http.route("GET", "^/v1/vehicle/store", function(request, response)
    local p = Routes.params(request.path)
    if not p.plate or p.plate == "" then return Routes.refuseMissing(response, "plate") end
    Vehicles.store(p.plate, function(ok)
        Http.sendJson(response, 200, ok and { success = true } or { success = false, error = "not_found" })
    end)
end)

--- The panel has changed the database already; this only updates the cache of ox_inventory, where
--- glovebox and trunk are keyed by plate.
Http.route("GET", "^/v1/vehicle/plate", function(request, response)
    local p = Routes.params(request.path)
    local oldPlate, newPlate = trimmed(p.oldPlate), trimmed(p.newPlate)
    if oldPlate == "" or newPlate == "" then return Routes.refuseMissing(response, "oldPlate/newPlate") end
    if GetResourceState("ox_inventory") ~= "started" then
        return Http.sendJson(response, 200, { success = true, skipped = "ox_inventory" })
    end
    local ok, err = pcall(function() exports.ox_inventory:UpdateVehicle(oldPlate, newPlate) end)
    if not ok then errorPrint("ox_inventory:UpdateVehicle (%s -> %s): %s", oldPlate, newPlate, tostring(err)) end
    Http.sendJson(response, 200, ok and { success = true } or { success = false, error = "ox_inventory" })
end)

--- { available, players }; available = false makes the panel read the database instead.
Http.route("GET", "^/v1/immigration/waiting", function(_, response)
    local result = Immigration.waiting()
    -- json.encode({}) gives an empty object, which the panel does not read as a list
    if #result.players == 0 then
        return Http.sendRaw(response, 200, ('{"available":%s,"players":[]}'):format(result.available and "true" or "false"))
    end
    Http.sendJson(response, 200, result)
end)

--- The provider of the area admits; the script reports the admission itself (counted as "panel").
Http.route("GET", "^/v1/immigration/admit", function(request, response)
    local p = Routes.params(request.path)
    local missing = Routes.firstMissing(p, { "officerSrc", "targetSrc" })
    if missing then return Routes.refuseMissing(response, missing) end
    local ok, errorCode = Immigration.admit(p.officerSrc, p.targetSrc, p.note)
    Http.sendJson(response, 200, ok and { success = true } or { success = false, error = errorCode })
end)

-- Multijob: the panel changes employments only through the multijob script (area multijob), never in its table.
-- A refusal of the script (job already held, limit reached, job not held) and "no multijob script runs" answer
-- 409 with the reason, so the panel does not take them for an unreachable server.

local function multijobParams(request, response, fields)
    local p = Routes.params(request.path)
    p.identifier, p.jobName = trimmed(p.identifier), trimmed(p.jobName)
    for _, field in ipairs(fields) do
        if p[field] == nil or p[field] == "" then
            Routes.refuseMissing(response, field)
            return nil
        end
    end
    return p
end

local function multijobAnswer(response, result, err, refusal)
    if err then return Http.sendJson(response, 409, { error = err }) end
    if result ~= true then return Http.sendJson(response, 409, { error = refusal }) end
    Http.sendJson(response, 200, { success = true })
end

Http.route("GET", "^/v1/multijob/add", function(request, response)
    local p = multijobParams(request, response, { "identifier", "jobName" })
    if not p then return end
    local result, err = Multijob.add(p.identifier, p.jobName, p.grade)
    -- false for limit reached OR job already held; the script does not tell which
    multijobAnswer(response, result, err, "refused: job already held or the maximum number of jobs reached")
end)

Http.route("GET", "^/v1/multijob/remove", function(request, response)
    local p = multijobParams(request, response, { "identifier", "jobName" })
    if not p then return end
    local result, err = Multijob.remove(p.identifier, p.jobName)
    multijobAnswer(response, result, err, "refused: the character does not have this job")
end)

Http.route("GET", "^/v1/multijob/grade", function(request, response)
    local p = multijobParams(request, response, { "identifier", "jobName", "grade" })
    if not p then return end
    local result, err = Multijob.setGrade(p.identifier, p.jobName, p.grade)
    multijobAnswer(response, result, err, "refused: the character does not have this job")
end)

--- Runtime job of a character online; the panel writes the stored job itself, so offline is a success.
Http.route("GET", "^/v1/multijob/active", function(request, response)
    local p = multijobParams(request, response, { "identifier", "jobName" })
    if not p then return end
    local src = Framework.call("getSourceByCharacterId", p.identifier)
    if not src then return Http.sendJson(response, 200, { success = true, online = false }) end
    local ok, err = Framework.call("setJob", src, p.jobName, math.tointeger(tonumber(p.grade)) or 0)
    if ok ~= true then
        errorPrint("multijob: setJob for %s failed: %s", p.identifier, tostring(err))
        return Http.sendJson(response, 409, { error = "the runtime job could not be set" })
    end
    Http.sendJson(response, 200, { success = true, online = true })
end)

--- { available, maxJobs }; maxJobs is missing when the script does not say.
Http.route("GET", "^/v1/multijob/limit", function(_, response)
    Http.sendJson(response, 200, { available = Multijob.available(), maxJobs = Multijob.limit() })
end)

--- { characters = [ { id, job, grade } ] }: the online characters with their live job. The panel counts job members
--- from the database, which ESX and QBCore update late (logout, save interval); with this list it counts online
--- characters live and leaves them out of the database count.
Http.route("GET", "^/v1/jobs/online", function(_, response)
    local characters = {}
    for _, src in ipairs(Framework.call("getLoadedSources") or {}) do
        local c = Framework.call("getCharacter", src)
        if c and c.id then
            local job = Framework.call("getJob", src)
            characters[#characters + 1] = {
                id    = c.id,
                job   = job and job.name or nil,
                grade = job and (math.tointeger(tonumber(job.grade)) or 0) or nil,
            }
        end
    end
    -- json.encode({}) gives an empty object, which the panel does not read as a list
    if #characters == 0 then return Http.sendRaw(response, 200, '{"characters":[]}') end
    Http.sendJson(response, 200, { characters = characters })
end)

--- The panel changed the UI theme (Settings → Game UI): fetch it again (server/panel/uitheme.lua). The
--- answer does not wait for the fetch.
Http.route("GET", "^/v1/ui/theme", function(_, response)
    UiThemeSync.refresh()
    Http.sendJson(response, 200, { ok = true })
end)
