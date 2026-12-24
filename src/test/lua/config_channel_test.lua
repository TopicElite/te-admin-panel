-- Config channel of te_bridge (te_bridge/server/core/configchannel.lua) outside of FiveM: names, loading the revision
-- that counts with its checksum, the cache, one announcement per stamp, reports, the file state and the resync.
-- Start from the repository root: lua5.3 src/test/lua/config_channel_test.lua

local failures = 0
local function check(ok, what)
    if ok then print("ok   " .. what) else
        failures = failures + 1
        print("FAILED: " .. what)
    end
end

-- stubs
Citizen = { Wait = function() end }
Schema = { ready = true }
debugPrint = function() end
consolePrint = function() end
local errors = {}
errorPrint = function(fmt, ...) errors[#errors + 1] = fmt:format(...) end

local decoded = { ['{"zones":[1,2]}'] = { zones = { 1, 2 } }, ['{"zones":[3]}'] = { zones = { 3 } }, ["[]"] = {},
    ['{"presets":[]}'] = { presets = {} } }
json = {
    decode = function(text)
        local v = decoded[text]
        if v == nil then error("invalid JSON") end
        return v
    end,
    encode = function(t) return t.encoded or "{}" end,
}

local events = {}
TriggerEvent = function(name, ...) events[#events + 1] = { name = name, args = { ... } } end

-- game database: active rows, snapshots, file rows, written statements
local db = { active = {}, snapshots = {}, files = {}, failNext = false, writes = {} }
Db = { await = function(query, params)
    if db.failNext then db.failNext = false return nil end
    if query:find("FROM te_config_active a") then
        local row = db.active[params[1] .. "/" .. params[2]]
        if not row then return {} end
        local snap = db.snapshots[params[1] .. "/" .. params[2] .. "/" .. tostring(row.revision)]
        return { { revision = row.revision, data = snap and snap.data, checksum = snap and snap.checksum } }
    end
    if query:find("SELECT resource, name, revision FROM te_config_active") then
        local rows = {}
        for k, row in pairs(db.active) do
            local resource, name = k:match("^(.-)/(.*)$")
            rows[#rows + 1] = { resource = resource, name = name, revision = row.revision }
        end
        return rows
    end
    if query:find("AS top") then
        local top = 0
        for k, row in pairs(db.active) do
            if k == params[1] .. "/" .. params[2] then top = math.max(top, tonumber(row.revision) or 0) end
        end
        for k in pairs(db.snapshots) do
            local r = k:match("^" .. params[1] .. "/" .. params[2] .. "/(%d+)$")
            if r then top = math.max(top, tonumber(r)) end
        end
        return { { top = top } }
    end
    db.writes[#db.writes + 1] = { query = query, params = params }
    return { affectedRows = 1 }
end }
-- a transaction applies the snapshot and the active revision as the real tables would
Db.transaction = function(queries)
    if db.failTransaction then db.failTransaction = false return false end
    for _, q in ipairs(queries) do
        local v = q.values
        if q.query:find("INSERT INTO te_config_snapshot") then
            db.snapshots[v[1] .. "/" .. v[2] .. "/" .. v[3]] = { data = v[4], checksum = v[5], by = v[6] }
        elseif q.query:find("INSERT INTO te_config_active") then
            db.active[v[1] .. "/" .. v[2]] = { revision = v[3] }
        end
    end
    return true
end

dofile("te_bridge/server/core/crypto.lua")
ConfigChannel = { TESTING = true }
Config_floatPositions = function(value) return value end   -- its own test: float_coords_test.lua
dofile("te_bridge/server/core/configchannel.lua")

local function snapshot(resource, name, revision, data, checksum)
    db.snapshots[resource .. "/" .. name .. "/" .. revision] = { data = data, checksum = checksum or ConfigChannel.checksum(data) }
end

-- names
check(ConfigChannel.validName("te_example") and ConfigChannel.validName("zones.v2") and ConfigChannel.validName("a-b"),
    "names: letters, digits, _ - .")
check(not ConfigChannel.validName("") and not ConfigChannel.validName("a/b") and not ConfigChannel.validName(("x"):rep(65))
    and not ConfigChannel.validName(nil) and not ConfigChannel.validName("a b"), "names: empty, slash, too long, nil, space refused")

-- checksum: the same as the panel's (SHA-256 of the text, lower-case hex)
check(ConfigChannel.checksum("abc") == "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad", "checksum: SHA-256 hex")

-- no row: the file counts
local data, revision = ConfigChannel.get("te_example", "zones")
check(data == nil and revision == 0, "no panel value: data nil, revision 0")

-- the cache answers without the database
db.active["te_example/zones"] = { revision = 4 }
snapshot("te_example", "zones", 4, '{"zones":[1,2]}')
data, revision = ConfigChannel.get("te_example", "zones")
check(data == nil and revision == 0, "cache: a later change counts only after the notice")

-- notice: loads, announces once per stamp
check(ConfigChannel.changed("te_example", "zones", "stamp-1") == true, "changed: loads the new revision")
data, revision = ConfigChannel.get("te_example", "zones")
check(revision == 4 and data.zones[2] == 2, "changed: cache holds revision 4")
check(#events == 1 and events[1].name == "te_bridge:configChanged" and events[1].args[1] == "te_example"
    and events[1].args[2] == "zones" and events[1].args[3] == 4, "changed: event with resource, name, revision")
ConfigChannel.changed("te_example", "zones", "stamp-1")
check(#events == 1, "changed: the same stamp (route and mailbox) announces once")
ConfigChannel.changed("te_example", "zones", "stamp-2")
check(#events == 2, "changed: a new stamp announces again")

-- a notice for a resource without rows of its own (settings table of te_jobs)
ConfigChannel.changed("te_jobs", "settings", "s")
check(events[#events].args[1] == "te_jobs" and events[#events].args[3] == 0, "changed: block without snapshot still gets the event, revision 0")

-- wrong checksum, missing snapshot, unreadable data: nothing announced, the cache keeps the last valid revision
db.active["te_example/zones"] = { revision = 5 }
snapshot("te_example", "zones", 5, '{"zones":[3]}', "00")
local before = #events
local ok, problem = ConfigChannel.changed("te_example", "zones", "stamp-3")
check(ok == false and problem:find("checksum"), "checksum mismatch refused")
check(#events == before and select(2, ConfigChannel.get("te_example", "zones")) == 4, "checksum mismatch: last valid revision stays")
db.active["te_example/zones"] = { revision = 6 }
ok, problem = ConfigChannel.changed("te_example", "zones", "stamp-4")
check(ok == false and problem:find("missing"), "missing snapshot refused")
db.active["te_example/zones"] = { revision = 7 }
snapshot("te_example", "zones", 7, "not json")
ok, problem = ConfigChannel.changed("te_example", "zones", "stamp-5")
check(ok == false and problem:find("JSON"), "invalid JSON refused")
db.failNext = true
ok, problem = ConfigChannel.changed("te_example", "zones", "stamp-6")
check(ok == false and problem:find("database"), "database error: nothing announced")
check(ConfigChannel.changed("../x", "zones") == false, "changed: invalid name refused")

-- revision 0 again: back to the file
db.active["te_example/zones"] = { revision = 0 }
ConfigChannel.changed("te_example", "zones", "stamp-7")
data, revision = ConfigChannel.get("te_example", "zones")
check(data == nil and revision == 0, "revision 0: the file counts again")

-- resync: only cached blocks whose revision moved
db.active["te_example/zones"] = { revision = 4 }
db.active["te_other/x"] = { revision = 9 }
before = #events
ConfigChannel.resync()
check(#events == before + 1 and events[#events].args[1] == "te_example" and events[#events].args[3] == 4,
    "resync: a missed change of a cached block is announced, unknown blocks are left alone")
ConfigChannel.resync()
check(#events == before + 1, "resync: nothing moved, nothing announced")

-- forget on resource stop
ConfigChannel.forget("te_example")
db.active["te_example/zones"] = { revision = 0 }
check(select(2, ConfigChannel.get("te_example", "zones")) == 0, "forget: a restarted resource reads the database again")

-- reports
db.writes = {}
check(ConfigChannel.report("te_example", "zones", 4, true) == true and db.writes[1].query:find("applied_revision = VALUES")
    and db.writes[1].params[3] == 4, "report ok: applied revision written, problem cleared")
ConfigChannel.report("te_example", "zones", 5, false, "zone 'x' without a centre")
check(db.writes[2].query:find("problem = VALUES") and not db.writes[2].query:find("applied_revision =")
    and db.writes[2].params[3]:find("revision 5: zone 'x'"), "report refused: problem stored, applied revision kept")
check(#errors > 0 and errors[#errors]:find("refused"), "report refused: console line")
ConfigChannel.report("te_example", "zones", 5, true, { "preset x: layout is missing", "Default: not a\ntable" })
check(db.writes[3].query:find("applied_revision = VALUES") and db.writes[3].params[3] == 5
    and db.writes[3].params[4] == "revision 5 partly taken: preset x: layout is missing\nDefault: not a table",
    "report partly taken: applied revision and every problem on a line")
ConfigChannel.report("te_example", "zones", 6, true, {})
check(db.writes[4].params[4] == "", "report ok with an empty list: no problem")
ConfigChannel.report("te_example", "zones", 7, false, {})
check(db.writes[5].params[3] == "revision 7: refused", "report refused without a reason says so")
do
    local many = {}
    for i = 1, 60 do many[i] = "Vorlage ü" .. i end
    local text = ConfigChannel.problemText("revision 8: ", many)
    check(#text <= 500 and text:match("\n… %+%d+$") and utf8.len(text), "a long list is cut between lines and counts the rest")
    for shift = 0, 1 do
        text = ConfigChannel.problemText(("x"):rep(shift), ("ü"):rep(400))
        check(#text <= 500 and utf8.len(text), "a long line is never cut inside a character")
    end
end
check(ConfigChannel.report("bad name", "x", 1, true) == false, "report: invalid name refused")

-- file state
db.writes = {}
ok = ConfigChannel.publishFile("te_example", "zones", { encoded = '{"zones":[3]}' })
check(ok == true and db.writes[1].params[3] == '{"zones":[3]}'
    and db.writes[1].params[4] == ConfigChannel.checksum('{"zones":[3]}'), "file state: JSON and checksum stored")
check(ConfigChannel.publishFile("te_example", "zones", '{"a":1}') == true and db.writes[2].params[3] == '{"a":1}', "file state: JSON text taken as is")
ok, problem = ConfigChannel.publishFile("te_example", "zones", 42)
check(ok == false and problem:find("table"), "file state: a number is refused")
ok, problem = ConfigChannel.publishFile("te_example", "zones", ("x"):rep(ConfigChannel.MAX_BYTES + 1))
check(ok == false and problem:find("larger"), "file state: too large refused")

-- writes before the tables exist wait and go out once they are ready
db.writes = {}
Schema.ready = false
check(ConfigChannel.publishFile("te_early", "catalog", { a = 1 }) == true and #db.writes == 0,
    "before the tables: file state accepted, nothing written yet")
check(ConfigChannel.publishFile("te_early", "catalog", '{"a":2}') == true, "before the tables: a second file state")
check(ConfigChannel.report("te_early", "catalog", 0, true) == true and #db.writes == 0, "before the tables: report accepted")
Schema.ready = true
check(ConfigChannel.flushPending() == 2 and #db.writes == 2 and db.writes[1].params[3] == '{"a":2}'
    and db.writes[2].query:find("applied_revision"), "tables ready: the last file state and the report are written in order")
check(ConfigChannel.flushPending() == 0, "nothing left to write afterwards")

-- publication from the game server: numbered above the highest revision, activated, announced, old ones pruned
db.writes = {}
db.snapshots, db.active = {}, {}
snapshot("te_sample", "layouts", 3, '{"zones":[3]}')
db.active["te_sample/layouts"] = { revision = 2 }
before = #events
local published
published, problem = ConfigChannel.publish("te_sample", "layouts", { encoded = '{"presets":[]}' }, "Admin (1)")
check(published == 4 and db.active["te_sample/layouts"].revision == 4, "publish: next revision above snapshot and active")
check(db.snapshots["te_sample/layouts/4"].checksum == ConfigChannel.checksum('{"presets":[]}')
    and db.snapshots["te_sample/layouts/4"].by == "Admin (1)", "publish: snapshot with checksum and author")
check(#events == before + 1 and events[#events].args[1] == "te_sample" and events[#events].args[3] == 4,
    "publish: announced like a panel publication")
data, revision = ConfigChannel.get("te_sample", "layouts")
check(revision == 4 and type(data.presets) == "table", "publish: the cache holds the new revision")
check(db.writes[#db.writes].query:find("DELETE FROM te_config_snapshot") and db.writes[#db.writes].params[3] == 4 - ConfigChannel.KEEP_SNAPSHOTS,
    "publish: older snapshots beyond the retention are pruned")
db.failTransaction = true
published, problem = ConfigChannel.publish("te_sample", "layouts", { encoded = '{"presets":[]}' })
check(published == nil and problem:find("writable") and db.active["te_sample/layouts"].revision == 4,
    "publish: a failed write keeps the revision that counts")
check(ConfigChannel.publish("te_sample", "a/b", {}) == nil, "publish: invalid name refused")
check(ConfigChannel.publish("te_sample", "layouts", "text") == nil, "publish: only a table")
Schema.ready = false
published, problem = ConfigChannel.publish("te_sample", "layouts", {})
Schema.ready = true
check(published == nil and problem:find("not ready"), "publish: refused before the tables exist")

-- the export across resources
local fx = dofile("src/test/lua/fx_exports.lua")
local function transported(...)
    local values = table.pack(...)
    return fx.cross(function() return table.unpack(values, 1, values.n) end)()
end
data, revision = transported(ConfigChannel.exportGet("te_fresh", "layouts"))
check(data == false and revision == 0, "export: nothing published arrives as false, 0")
db.failNext = true
data, revision, problem = transported(ConfigChannel.exportGet("te_broken", "layouts"))
check(data == false and revision == false and problem == "database not readable", "export: a failed read arrives with its reason")
data, revision = transported(ConfigChannel.exportGet("te_sample", "layouts"))
check(revision == 4 and type(data.presets) == "table", "export: a revision arrives unchanged")

-- TE.onConfig and TE.publishConfig in the calling resource, on top of these exports
local printed, reports, threads = {}, {}, {}
local answer
do
    local realPrint = print
    local noop = function() end
    local export = {
        getConfig = function(_, resource, name) return transported(answer(resource, name)) end,
        reportConfig = function(_, _, _, rev, accepted, reason)
            reports[#reports + 1] = { rev = rev, accepted = accepted, reason = reason }
        end,
        publishConfig = function() return false, "database not writable" end,
    }
    exports = setmetatable({}, {
        __index = function(_, name) return name == "te_bridge" and setmetatable(export, { __index = function() return noop end }) or nil end,
        __call = noop,
    })
    GetCurrentResourceName = function() return "te_sample" end
    IsDuplicityVersion = function() return true end
    GetResourceState = function() return "started" end
    GetResourceMetadata = noop
    RegisterNetEvent, AddEventHandler, RegisterCommand, LoadResourceFile = noop, noop, noop, noop
    StartFindKvp, FindKvp, EndFindKvp = noop, noop, noop
    GetGameTimer = function() return 0 end
    Wait = noop
    CreateThread = function(fn) threads[#threads + 1] = fn end
    print = function(line) printed[#printed + 1] = line end   -- luacheck: ignore 121
    dofile("te_bridge/imports/lib.lua")
    print = realPrint   -- luacheck: ignore 121
end

local function onConfig(source, result, reason)
    answer, printed, reports, threads = source, {}, {}, {}
    local calls = {}
    local realPrint = print
    print = function(line) printed[#printed + 1] = line end   -- luacheck: ignore 121
    TE.onConfig("layouts", function(value, rev) 
        calls[#calls + 1] = { value = value, rev = rev }
        return result, reason
    end)
    for _, fn in ipairs(threads) do fn() end
    print = realPrint   -- luacheck: ignore 121
    return calls
end

local calls = onConfig(function() return ConfigChannel.exportGet("te_fresh", "layouts") end)
check(#printed == 0, "onConfig: no stored revision is normal, no warning")
check(#calls == 1 and calls[1].value == nil and calls[1].rev == 0, "onConfig: the handler learns that the file counts (nil, 0)")
check(select("#", transported(ConfigChannel.get("te_fresh", "layouts"))) == 0,
    "without the export form the same answer arrives empty: the cause of the warning")
calls = onConfig(function() return ConfigChannel.exportGet("te_fresh", "layouts") end)
check(#printed == 0 and #calls == 1, "onConfig: nor after a restart of the resource, te_bridge running")
check(#reports == 1 and reports[1].rev == 0 and reports[1].accepted == true, "onConfig: the file state is reported")
calls = onConfig(function() return false, false, "database not readable" end)
check(#calls == 0 and #printed == 1 and printed[1]:find("not readable (database not readable)", 1, true),
    "onConfig: a failed read warns with the reason, the handler does not run")
calls = onConfig(function() return nil end)
check(#calls == 0 and #printed == 1 and not printed[1]:find("nil", 1, true), "onConfig: no answer at all warns without nil")
calls = onConfig(function() return { a = 1 }, 7 end)
check(#calls == 1 and calls[1].value.a == 1 and calls[1].rev == 7 and #printed == 0, "onConfig: a revision reaches the handler")
onConfig(function() return { a = 1 }, 8 end, true, { "preset x" })
check(reports[1].accepted == true and reports[1].reason[1] == "preset x", "onConfig: taken without some parts reaches the bridge")
onConfig(function() return { a = 1 }, 9 end, false, "no list")
check(reports[1].accepted == false and reports[1].reason == "no list", "onConfig: a refusal reaches the bridge")
revision, problem = TE.publishConfig("layouts", {}, "Admin")
check(revision == nil and problem == "database not writable", "publishConfig: a refusal keeps its reason")

if failures > 0 then
    print(("%d check(s) failed"):format(failures))
    os.exit(1)
end
print("all checks passed")
