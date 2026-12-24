-- Config channel (docs/bridge-api.md#config-channel): blocks of settings a resource takes from the panel without a
-- file or a restart. Tables in sql/config.sql. The panel writes a snapshot and the revision that counts, then tells
-- the bridge: over the signed route /v1/config/changed when it reaches the server, and always as action
-- "config.changed" in the mailbox (te_bridge_actions), which reaches every server through its game database. The
-- bridge announces the change once as the server event te_bridge:configChanged(resource, name, revision); the
-- resource asks getConfig and reports what it took with reportConfig. A rare comparison against te_config_active
-- catches a missed notice, so no resource polls its own settings.
--
-- A block without rows in te_config_active (a resource with its own settings table, like te_jobs) still gets the
-- event: the panel uses the channel only as the notice, revision is then 0.

-- ConfigChannel.TESTING (set before loading, only by the Lua tests) leaves out the natives at the end.
ConfigChannel = ConfigChannel or {}
ConfigChannel.RESYNC_MS = 5 * 60 * 1000
ConfigChannel.MAX_BYTES = 4 * 1024 * 1024
ConfigChannel.EVENT = "te_bridge:configChanged"

local NAME_PATTERN = "^[%w_%-%.]+$"

-- ["resource/name"] = { revision = n, data = table|nil } for every block a resource asked for since the start
local cache = {}
-- ["resource/name"] = last stamp announced: the route and the mailbox carry the same notice, it counts once
local stamps = {}

local function key(resource, name) return resource .. "/" .. name end

function ConfigChannel.validName(value)
    return type(value) == "string" and #value > 0 and #value <= 64 and value:match(NAME_PATTERN) ~= nil
end

local function checksum(text)
    return Crypto.toHex(Crypto.sha256(text, 4096))
end
ConfigChannel.checksum = checksum

-- A resource may ask right at the start, before the bridge created its tables.
local SCHEMA_WAIT_MS = 30000

--- Reads the block that counts from the game database. Call from a thread.
--- → { revision, data } (revision 0 and data nil = no panel value, the file counts), or nil, problem.
function ConfigChannel.load(resource, name)
    local waited = 0
    while not Schema.ready and waited < SCHEMA_WAIT_MS do
        Citizen.Wait(250)
        waited = waited + 250
    end
    if not Schema.ready then return nil, "tables of te_bridge are not ready" end
    local rows = Db.await([[
        SELECT a.revision, s.data, s.checksum FROM te_config_active a
        LEFT JOIN te_config_snapshot s ON s.resource = a.resource AND s.name = a.name AND s.revision = a.revision
        WHERE a.resource = ? AND a.name = ?]], { resource, name })
    if rows == nil then return nil, "database not readable" end
    local row = rows[1]
    local revision = row and tonumber(row.revision) or 0
    if revision <= 0 then return { revision = 0 } end
    if type(row.data) ~= "string" then return nil, ("snapshot of revision %d is missing"):format(revision) end
    if type(row.checksum) == "string" and row.checksum ~= "" and checksum(row.data):lower() ~= row.checksum:lower() then
        return nil, ("checksum of revision %d does not match"):format(revision)
    end
    local ok, data = pcall(json.decode, row.data)
    if not ok or type(data) ~= "table" then return nil, ("revision %d is not a JSON object or list"):format(revision) end
    return { revision = revision, data = Config_floatPositions(data) }
end

--- The block from the cache, loaded on first use. → data (nil = the file counts), revision; nil, nil and the problem
--- when the database cannot give it (the resource keeps what it has).
function ConfigChannel.get(resource, name)
    if not ConfigChannel.validName(resource) or not ConfigChannel.validName(name) then
        return nil, nil, "invalid resource or block name"
    end
    local entry = cache[key(resource, name)]
    if not entry then
        local loaded, problem = ConfigChannel.load(resource, name)
        if not loaded then return nil, nil, problem end
        entry = loaded
        cache[key(resource, name)] = entry
    end
    return entry.data, entry.revision
end

--- ConfigChannel.get for the export. An export answer that starts with nil arrives empty: FiveM packs the results as an
--- array only without holes, so nil, 0 reached the caller as no value at all and "nothing published" looked like a
--- failed read. false keeps the place. → data or false, revision or false, problem.
function ConfigChannel.exportGet(resource, name)
    local data, revision, problem = ConfigChannel.get(resource, name)
    return data or false, revision or false, problem
end

--- Loads the block again and announces it. stamp: the same stamp twice (route and mailbox) announces once.
--- → true, or false and the problem.
function ConfigChannel.changed(resource, name, stamp)
    if not ConfigChannel.validName(resource) or not ConfigChannel.validName(name) then
        return false, "invalid resource or block name"
    end
    local k = key(resource, name)
    if stamp ~= nil and stamp ~= "" and stamps[k] == tostring(stamp) then return true end
    local loaded, problem = ConfigChannel.load(resource, name)
    if not loaded then return false, problem end
    cache[k] = loaded
    if stamp ~= nil and stamp ~= "" then stamps[k] = tostring(stamp) end
    debugPrint("config %s changed, revision %d", k, loaded.revision)
    TriggerEvent(ConfigChannel.EVENT, resource, name, loaded.revision)
    return true
end

-- Writes that arrive before the tables exist (resources report and publish right at their start, while the bridge
-- still runs sql/config.sql): kept in order per block and written once Schema.ready, so the first start does not
-- lose the file state. Only the last of each kind per block counts.
local pending = {}       -- list of { kind, key, args }
local pendingIndex = {}  -- ["kind:resource/name"] = position in pending

local function deferred(kind, resource, name, args)
    if Schema.ready then return false end
    local k = kind .. ":" .. key(resource, name)
    local at = pendingIndex[k]
    if at then
        pending[at].args = args
    else
        pending[#pending + 1] = { kind = kind, args = args }
        pendingIndex[k] = #pending
    end
    return true
end

--- Writes what waited for the tables. Called once when they are ready (and by the tests).
function ConfigChannel.flushPending()
    local list = pending
    pending, pendingIndex = {}, {}
    for _, entry in ipairs(list) do
        if entry.kind == "report" then
            ConfigChannel.report(table.unpack(entry.args, 1, 5))
        else
            ConfigChannel.publishFile(table.unpack(entry.args, 1, 3))
        end
    end
    return #list
end

local MAX_PROBLEM = 500

--- The problems of a report as one text, a line each; nil when there are none. Cut between lines so that it fits the
--- column, and never inside a UTF-8 character, which the database would refuse together with the whole report.
local function problemText(head, problem)
    local lines = {}
    for _, line in ipairs(type(problem) == "table" and problem or { problem }) do
        line = tostring(line):gsub("%s*[\r\n]+%s*", " ")
        if line ~= "" then lines[#lines + 1] = line end
    end
    if #lines == 0 then return nil end
    local text, room = head .. lines[1], MAX_PROBLEM - 20
    if #text > room then
        local cut = room
        while cut > 0 and (text:byte(cut + 1) & 0xC0) == 0x80 do cut = cut - 1 end
        text = text:sub(1, cut) .. "…"
    end
    for i = 2, #lines do
        if #text + 1 + #lines[i] > room then return ("%s\n… +%d"):format(text, #lines - i + 1) end
        text = text .. "\n" .. lines[i]
    end
    return text
end
ConfigChannel.problemText = problemText

--- What the resource took. ok = false keeps applied_revision and stores the problem. ok with a problem = taken
--- without its invalid parts: both are stored; the head of the text tells the panel which of the two it is
--- (ConfigBlockState.partial).
function ConfigChannel.report(resource, name, revision, ok, problem)
    if not ConfigChannel.validName(resource) or not ConfigChannel.validName(name) then return false end
    if deferred("report", resource, name, { resource, name, revision, ok, problem }) then return true end
    revision = math.tointeger(tonumber(revision)) or 0
    if ok then
        return Db.await([[
            INSERT INTO te_config_active (resource, name, applied_revision, applied_at, problem) VALUES (?, ?, ?, NOW(), NULLIF(?, ''))
            ON DUPLICATE KEY UPDATE applied_revision = VALUES(applied_revision), applied_at = NOW(), problem = VALUES(problem)]],
            { resource, name, revision, problemText(("revision %d partly taken: "):format(revision), problem) or "" }) ~= nil
    end
    local head = ("revision %d: "):format(revision)
    local text = problemText(head, problem) or (head .. "refused")
    errorPrint("config %s/%s refused: %s", resource, name, text)
    return Db.await([[
        INSERT INTO te_config_active (resource, name, problem) VALUES (?, ?, ?)
        ON DUPLICATE KEY UPDATE problem = VALUES(problem)]], { resource, name, text }) ~= nil
end

--- Stores the block as the files of the resource define it. data: a table (encoded here) or JSON text.
function ConfigChannel.publishFile(resource, name, data)
    if not ConfigChannel.validName(resource) or not ConfigChannel.validName(name) then
        return false, "invalid resource or block name"
    end
    local text = data
    if type(data) == "table" then
        local ok, encoded = pcall(json.encode, data)
        if not ok then return false, "data cannot be encoded as JSON" end
        text = encoded
    end
    if type(text) ~= "string" then return false, "data must be a table or JSON text" end
    if #text > ConfigChannel.MAX_BYTES then return false, ("data larger than %d bytes"):format(ConfigChannel.MAX_BYTES) end
    if deferred("publish", resource, name, { resource, name, text }) then return true end
    local done = Db.await([[
        INSERT INTO te_config_file (resource, name, data, checksum) VALUES (?, ?, ?, ?)
        ON DUPLICATE KEY UPDATE data = VALUES(data), checksum = VALUES(checksum)]],
        { resource, name, text, checksum(text) })
    if done == nil then return false, "database not writable" end
    return true
end

ConfigChannel.KEEP_SNAPSHOTS = 20

--- A new revision written by the game server itself (an admin saving in game), the same way the panel publishes:
--- snapshot, then the revision that counts, then the announcement. The panel numbers its next revision above the
--- highest one in the game database, so both writers never collide. Call from a thread.
--- → revision, or nil and the problem.
function ConfigChannel.publish(resource, name, data, author)
    if not ConfigChannel.validName(resource) or not ConfigChannel.validName(name) then
        return nil, "invalid resource or block name"
    end
    if type(data) ~= "table" then return nil, "data must be a table" end
    local ok, text = pcall(json.encode, data)
    if not ok or type(text) ~= "string" then return nil, "data cannot be encoded as JSON" end
    if #text > ConfigChannel.MAX_BYTES then return nil, ("data larger than %d bytes"):format(ConfigChannel.MAX_BYTES) end
    -- Unlike a report, a publication cannot wait: the caller wants the revision.
    if not Schema.ready then return nil, "tables of te_bridge are not ready" end
    local rows = Db.await([[
        SELECT GREATEST(
            COALESCE((SELECT MAX(revision) FROM te_config_snapshot WHERE resource = ? AND name = ?), 0),
            COALESCE((SELECT MAX(revision) FROM te_config_active WHERE resource = ? AND name = ?), 0)) AS top]],
        { resource, name, resource, name })
    if type(rows) ~= "table" then return nil, "database not readable" end
    local revision = (tonumber(rows[1] and rows[1].top) or 0) + 1
    local by = tostring(author or "game"):sub(1, 120)
    local written = Db.transaction({
        { query = [[INSERT INTO te_config_snapshot (resource, name, revision, data, checksum, created_by)
            VALUES (?, ?, ?, ?, ?, ?)]], values = { resource, name, revision, text, checksum(text), by } },
        { query = [[INSERT INTO te_config_active (resource, name, revision) VALUES (?, ?, ?)
            ON DUPLICATE KEY UPDATE revision = VALUES(revision)]], values = { resource, name, revision } },
    })
    if not written then return nil, "database not writable" end
    -- Same retention as the panel; the revision that counts is the newest, so it always stays.
    Db.await([[
        DELETE FROM te_config_snapshot WHERE resource = ? AND name = ? AND revision <= ?]],
        { resource, name, revision - ConfigChannel.KEEP_SNAPSHOTS })
    local announced, problem = ConfigChannel.changed(resource, name, "game-" .. revision)
    if not announced then return nil, problem end
    return revision
end

--- The comparison against missed notices: every cached block whose revision moved is announced again.
function ConfigChannel.resync()
    local rows = Db.await("SELECT resource, name, revision FROM te_config_active", {})
    if type(rows) ~= "table" then return end
    for _, row in ipairs(rows) do
        local entry = cache[key(row.resource, row.name)]
        if entry and entry.revision ~= (tonumber(row.revision) or 0) then
            consolePrint("config %s/%s: a change was missed, loading revision %s", row.resource, row.name, tostring(row.revision))
            ConfigChannel.changed(row.resource, row.name)
        end
    end
end

--- Forgets the cache of a resource that stopped: after its restart it gets the current state from the database.
function ConfigChannel.forget(resource)
    for k in pairs(cache) do
        if k:sub(1, #resource + 1) == resource .. "/" then cache[k] = nil end
    end
end

if not ConfigChannel.TESTING then
    Actions.register("config.changed", function(payload)
        local ok, problem = ConfigChannel.changed(payload.resource, payload.name, payload.stamp)
        return ok, ok and "announced" or problem
    end)

    Http.route("GET", "^/v1/config/changed", function(request, response)
        local p = Routes.params(request.path)
        local missing = Routes.firstMissing(p, { "resource", "name" })
        if missing then return Routes.refuseMissing(response, missing) end
        if not ConfigChannel.validName(p.resource) or not ConfigChannel.validName(p.name) then
            return Http.sendJson(response, 400, { success = false, error = "invalid_name" })
        end
        Citizen.CreateThread(function() ConfigChannel.changed(p.resource, p.name, p.stamp) end)
        Http.sendJson(response, 200, { success = true })
    end)

    AddEventHandler("onResourceStop", function(resource) ConfigChannel.forget(resource) end)

    Citizen.CreateThread(function()
        while not Schema.ready do Citizen.Wait(250) end
        local written = ConfigChannel.flushPending()
        if written > 0 then debugPrint("config: %d write(s) from before the tables were ready", written) end
        while true do
            Citizen.Wait(ConfigChannel.RESYNC_MS)
            ConfigChannel.resync()
        end
    end)

    --- → data (false = the file counts), revision; false, false, problem when the database cannot give it. Call from a
    --- thread. Since 1.2.0.
    exports("getConfig", ConfigChannel.exportGet)
    --- Since 1.2.0.
    exports("reportConfig", function(resource, name, revision, ok, problem)
        return ConfigChannel.report(resource, name, revision, ok == true, problem)
    end)
    --- Since 1.2.0.
    exports("publishFileConfig", function(resource, name, data) return ConfigChannel.publishFile(resource, name, data) end)
    --- → revision, or false and the problem (see exportGet). Call from a thread. Since 1.2.0.
    exports("publishConfig", function(resource, name, data, author)
        local revision, problem = ConfigChannel.publish(resource, name, data, author)
        return revision or false, problem
    end)
end
