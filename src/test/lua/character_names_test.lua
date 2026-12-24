-- Export getCharacterNames of te_bridge (server/api/players.lua) with the real ESX, QBCore and Qbox adapters outside of
-- FiveM: one query for the whole list, ids only as parameters. Start from the repository root:
-- lua5.3 src/test/lua/character_names_test.lua

local fx = dofile("src/test/lua/fx_exports.lua")   -- calls between resources lose what FiveM loses
local failures = 0
local function check(ok, what)
    if not ok then
        failures = failures + 1
        print("FAILED: " .. what)
    end
end

local exported, adapters, active, queries, answer = {}, {}, nil, {}, nil
IsDuplicityVersion = function() return true end
AddEventHandler = function() end
RegisterNetEvent = function() end
GetGameTimer = function() return 0 end
GetResourceState = function() return "started" end
exports = setmetatable({}, { __call = function(_, name, fn) exported[name] = fx.cross(fn) end })
FrameworkObject = { get = function() return {} end, watch = function() end }
CharacterKey = { slot = function() return 1 end }
JobRemap = { cases = function() end }
Db = { await = function(sql, values)
    queries[#queries + 1] = { sql = sql, values = values }
    return answer
end }
Framework = {
    register = function(adapter) adapters[adapter.name] = adapter end,
    isActive = function() return true end,
    get = function() return active end,
    call = function(fn, ...) return active and active[fn] and active[fn](...) or nil end,
    characterLoaded = function() end, characterUnloaded = function() end, jobChanged = function() end,
}

dofile("te_bridge/server/framework/esx.lua")
dofile("te_bridge/server/framework/qb.lua")
dofile("te_bridge/server/framework/qbox.lua")
dofile("te_bridge/server/api/players.lua")

local ROWS = {
    esx = { { identifier = "a", firstname = "Mia", lastname = "Torres" }, { identifier = "b", firstname = "", lastname = nil } },
    qbcore = { { id = "a", name = "Mia Torres" }, { id = "b", name = "" } },
}
ROWS.qbox = ROWS.qbcore

for _, name in ipairs({ "esx", "qbcore", "qbox" }) do
    active = adapters[name]
    check(active ~= nil and active.characterNames ~= nil, name .. ": adapter answers characterNames")
    queries, answer = {}, ROWS[name]
    local names = exported.getCharacterNames({ "a", "b", "a", "x'); DROP", 5, "" })
    check(#queries == 1, name .. ": one query for the list")
    check(#queries[1].values == 3, name .. ": each id once, only texts")
    local _, marks = queries[1].sql:gsub("%?", "")
    check(marks == 3 and not queries[1].sql:find("DROP", 1, true), name .. ": ids are parameters")
    check(names.a == "Mia Torres", name .. ": full name")
    check(names.b == nil and names["x'); DROP"] == nil, name .. ": no name, no entry")
    queries = {}
    check(next(exported.getCharacterNames({})) == nil and next(exported.getCharacterNames(nil)) == nil and #queries == 0,
        name .. ": an empty list asks nothing")
    answer = nil
    check(exported.getCharacterNames({ "a" }) == nil, name .. ": nil when the database does not answer")
end

if failures > 0 then
    print(failures .. " check(s) failed")
    os.exit(1)
end
print("character names: all checks passed")
