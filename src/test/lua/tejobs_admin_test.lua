-- Admin UI of te_jobs (te_jobs/server/admin/) outside of FiveM: who may do what, that every call checks the right
-- itself, what reaches the write functions; the game rules it stores (server/rules.lua, checkAll and overrides); and
-- how its two tools are registered with te_bridge. Start from the repository root: lua5.3 src/test/lua/tejobs_admin_test.lua

local fx = dofile("src/test/lua/fx_exports.lua")   -- calls between resources lose what FiveM loses
local realPrint = print
local failures = 0
local function check(ok, what)
    if not ok then
        failures = failures + 1
        realPrint("FAILED: " .. what)
    end
end

-- ---- stubs ----
local callbacks, tools, commands, handlers, clientEvents, logged = {}, {}, {}, {}, {}, {}
local aces, staffRights = {}, {}
local now = 0

print = function() end   -- luacheck: ignore 121
Config = {
    locale = "en",
    admin = { staffRight = false, staffEditRight = "editjobs" },
}
L = function(key) return key end
GetGameTimer = function() return now end
GetPlayerName = function(src) return "player" .. src end
GetPlayerIdentifierByType = function(src, kind) return kind == "discord" and ("discord:" .. src) or nil end
GetPlayerPed = function(src) return src == 9 and 0 or src end
GetEntityCoords = function() return { x = 10.5, y = 20.5, z = 30.5 } end
GetEntityHeading = function() return 90.0 end
AddEventHandler = function(name, fn) handlers[name] = fn end
TriggerClientEvent = function(name, target, ...) clientEvents[#clientEvents + 1] = { name = name, target = target, args = { ... } } end
exports = fx.exports({ te_bridge = { log = function(_, event, _, actor, data, options)
    logged[#logged + 1] = { event = event, actor = actor, data = data, options = options }
end } })

TE = {
    callback = { register = function(name, fn) callbacks[name] = fn end },
    command = function(name, _, fn) commands[name] = fn end,
    admin = {
        register = function(tool) tools[tool.id] = tool return "te_jobs:" .. tool.id end,
        -- like te_bridge: the ACE, or the staff right the tool names
        allowed = function(src, id, ace)
            if ace and aces[src] == ace then return true end
            local tool = tools[id]
            return tool ~= nil and tool.staffRight ~= nil and staffRights[src] == tool.staffRight
        end,
    },
}

local writes = {}
local function writer(name, answer)
    return function(...)
        writes[#writes + 1] = { name = name, args = { ... } }
        if type(answer) == "function" then return answer(...) end
        return answer == nil and true or answer
    end
end

local nameQueries = {}
local jobs = { police = { name = "police", label = "Police", grades = { { grade = 0, name = "a" } } } }
local points = { { id = 4, job = "police", kind = "stash", x = 1.0, y = 2.0, z = 3.0, heading = 5.0 } }
TeJobs = {
    trim = function(v, max)
        v = tostring(v or ""):gsub("^%s+", ""):gsub("%s+$", "")
        return max and v:sub(1, max) or v
    end,
    bridge = function(fn, src)
        if fn == "getCharacterNames" then
            nameQueries[#nameQueries + 1] = src
            return { gone = "Name offline" }
        end
        if fn == "getCharacterSources" then return { 3, 1 } end
        if fn == "getCharacterId" then return "char" .. src end
        if fn == "getCharacterName" then return "Name " .. src end
    end,
    GetJobList = function() return { { name = "police" } } end,
    GetJobTypes = function() return {} end,
    GetSettings = function() return {} end,
    HasStashes = function() return true end,
    GetJob = function(name) return jobs[name] end,
    GetPoints = function() return points end,
    ChangedRules = function() return {} end,
    ListFactionBans = function() return { { characterId = "char1", ["until"] = "x" }, { characterId = "gone", ["until"] = "y" },
        { characterId = "deleted", ["until"] = "z" } } end,
    SaveJob = writer("SaveJob"),
    SaveJobSettings = writer("SaveJobSettings"),
    DeleteJob = writer("DeleteJob"),
    UpsertPoint = writer("UpsertPoint", function(p) return { id = 7, job = p.job, kind = p.kind } end),
    DeletePoint = writer("DeletePoint"),
    SaveRules = writer("SaveRules"),
    ResetRules = writer("ResetRules"),
    SetFactionBan = writer("SetFactionBan", { ["until"] = "2026-12-31 00:00:00" }),
    RemoveFactionBan = writer("RemoveFactionBan"),
}

dofile("te_jobs/server/rules.lua")
dofile("te_jobs/server/admin/access.lua")
dofile("te_jobs/server/admin/api.lua")

--- Calls the UI's callback like te_bridge does; far enough apart for the rate limit.
local function call(src, name, ...)
    now = now + 1000
    return callbacks["admin:" .. name](src, ...)
end

-- ---- who may do what ----
local FULL, EDIT, NOBODY = 1, 2, 3
aces[FULL] = "command.jobadmin"
staffRights[EDIT] = "editjobs"

local ARGS = {
    job = { "police" },
    createJob = { { name = "taxi", label = "Taxi" } },
    saveJob = { { name = "police", label = "Police", grades = { {} } } },
    saveSettings = { "police", { type = "state" } },
    savePoint = { { job = "police", kind = "stash", x = 1, y = 2, z = 3 } },
    deletePoint = { 4 },
    gotoPoint = { 4 },
    deleteJob = { "police", "police" },
    saveRules = { {} },
    setBan = { "char1", 5, "" },
    removeBan = { "char1" },
}
local ONLY_FULL = { deleteJob = true, rules = true, saveRules = true, resetRules = true, bans = true, setBan = true, removeBan = true }

local count = 0
for name in pairs(TeJobsAdmin.NEEDS) do
    count = count + 1
    check(callbacks["admin:" .. name] ~= nil, "call registered: " .. name)
    writes, logged = {}, {}
    local args = ARGS[name] or {}
    local refused = call(NOBODY, name, table.unpack(args))
    check(refused.ok == false and refused.reason == "not_allowed" and refused.jobs == nil, "without a right refused: " .. name)
    check(#writes == 0 and #logged == 0, "without a right nothing written: " .. name)
    check(call(0, name, table.unpack(args)).ok == false, "no player, no right: " .. name)
    local edit = call(EDIT, name, table.unpack(args))
    if ONLY_FULL[name] then
        check(edit.reason == "not_allowed" and #writes == 0, "the smaller right does not reach: " .. name)
    else
        check(edit.ok == true and edit.level == "edit", "the smaller right reaches: " .. name)
    end
    local full = call(FULL, name, table.unpack(args))
    check(full.ok == true and full.level == "full", "the ACE reaches: " .. name .. " " .. tostring(full.reason))
end
local registered = 0
for _ in pairs(callbacks) do registered = registered + 1 end
check(registered == count, "no call without an entry in NEEDS")
check(TeJobsAdmin.permits("full", "unknown") == false, "an unknown call is refused even with everything")

-- the right is asked again for each call, not remembered
check(call(FULL, "menu").ok == true, "allowed before")
aces[FULL] = nil
check(call(FULL, "menu").reason == "not_allowed", "the right taken away counts at once")
aces[FULL] = "command.jobadmin"

-- ---- tools of te_bridge ----
check(tools.jobs.ace == "command.jobadmin" and tools.jobs.staffRight == nil, "full tool: ACE only by default")
check(tools.edit.hidden == true and tools.edit.staffRight == "editjobs", "edit tool: hidden, carries the staff right")
check(tools.jobs.open.event == "te_jobs:client:openAdmin", "both open the same UI")
Config.admin.staffEditRight = false
check(call(EDIT, "menu").reason == "not_allowed", "staffEditRight = false takes the smaller right away")
Config.admin.staffEditRight = "editjobs"

commands.jobadmin(FULL)
check(clientEvents[1] and clientEvents[1].name == "te_jobs:client:openAdmin" and clientEvents[1].target == FULL, "command opens the UI")
clientEvents = {}
commands.jobadmin(NOBODY)
check(#clientEvents == 0, "command without a right opens nothing")

-- ---- what is written ----
writes = {}
call(EDIT, "savePoint", { job = "police", kind = "stash", x = 999, y = 999, z = 999 }, true)
local p = writes[1].args[1]
check(p.x == 10.5 and p.y == 20.5 and p.z == 30.5 and p.heading == 90.0, "here: the server's position wins over the client's")
check(writes[1].args[2].id == "discord:2", "actor = Discord id")
staffRights[9] = "editjobs"
check(call(9, "savePoint", { job = "police", kind = "stash" }, true).reason == "no_position", "here without a ped is refused")
local place = call(EDIT, "gotoPoint", 4)
check(place.x == 1.0 and place.heading == 5.0, "go to: coordinates of the location")
check(call(EDIT, "gotoPoint", { x = 1 }).reason == "not_found", "go to: no coordinates of the client")

writes = {}
check(call(EDIT, "createJob", { name = "police", label = "x" }).reason == "job_exists" and #writes == 0, "creating never overwrites a job")
check(call(EDIT, "saveJob", { name = "gone", grades = {} }).reason == "unknown_job" and #writes == 0, "saving never revives a deleted job")
call(EDIT, "createJob", { name = "taxi", label = "Taxi" })
check(#writes[1].args[1].grades == 1, "a new job starts with one grade")
writes = {}
check(call(FULL, "deleteJob", "police", "polic").reason == "confirm_name" and #writes == 0, "deleting needs the typed name")
call(EDIT, "saveSettings", "police", { type = "state", bossGrades = {}, whitelisted = true, services = false })
check(writes[1].args[2].bossGrades == nil and writes[1].args[2].whitelisted == nil and writes[1].args[2].services == false,
    "settings pass on type and services only")

TeJobs.SaveJob = function() return nil, "grade_in_use:2" end
logged = {}
local answer = call(EDIT, "saveJob", { name = "police", grades = {} })
check(answer.ok == false and answer.reason == "grade_in_use:2" and #logged == 0, "a refusal reaches the UI and is not logged")

logged = {}
call(EDIT, "deletePoint", 4)
check(logged[1] and logged[1].options.team.category == "jobs" and logged[1].data.menuAction == "jobPointDelete" and logged[1].data.job == "police",
    "writes are team actions")

nameQueries = {}
local bans = call(FULL, "bans")
check(bans.players[1].src == 1 and bans.bans[1].name == "Name 1", "bans: name of a character online")
check(bans.bans[2].name == "Name offline", "bans: name of a character offline")
check(bans.bans[3].name == nil, "bans: a deleted character stays with its id")
check(#nameQueries == 1 and #nameQueries[1] == 2, "bans: one question for all characters offline, none for those online")
writes = {}
check(call(FULL, "setBan", ("x"):rep(65), 5).reason == "bad_character" and #writes == 0, "a character id longer than the column is refused")
call(FULL, "setBan", " char1 ", 5, "  ")
check(writes[1].args[1] == "char1" and writes[1].args[3] == nil, "ban: id trimmed, empty reason left out")

-- ---- rate limit ----
local limiter = TeJobsAdmin.limiter()
check(limiter.allow(1, "saveJob", 1000) and not limiter.allow(1, "saveRules", 1100), "writes share one gap")
check(limiter.allow(1, "job", 1100), "reading right after writing works")
check(limiter.allow(2, "saveJob", 1100), "each player for himself")
limiter.forget(1)
check(limiter.allow(1, "saveJob", 1100), "forgotten when the player left")

-- ---- game rules ----
local file = TeJobsRules.fileValues((TeJobsRules.apply({}, {})))
file.factionBanTypes = { "state", "crime" }
local clean = TeJobsRules.checkAll(file)
check(clean ~= nil, "the defaults are valid")
local function with(key, value)
    local values = TeJobsRules.copy(file)
    values[key] = value
    return values
end
local _, why = TeJobsRules.checkAll(with("factionBan.maxDays", 3))
check(why == "bad_default_days", "suggested duration above the longest ban is refused, not lowered")
_, why = TeJobsRules.checkAll(with("stash.slots", 0))
check(why == "bad_rule:stash.slots", "names the setting that is wrong")
_, why = TeJobsRules.checkAll(with("defaultJob", nil))
check(why == "bad_rule:defaultJob", "a missing setting is refused")
_, why = TeJobsRules.checkAll("x")
check(why == "bad_data", "no table")

local nested = { factionBan = { enabled = true, maxDays = 365, defaultDays = 5, dismissOnSet = false }, factionBanTypes = { "state", "crime" },
    defaultJob = "unemployed", stash = { slots = 50, maxWeight = 100000 } }
local changed = with("factionBan.enabled", false)
changed.factionBanTypes = { "crime", "state" }
local overrides = TeJobsRules.overrides(nested, TeJobsRules.checkAll(changed))
check(overrides["factionBan.enabled"].value == false, "off is stored as a value")
check(overrides["stash.slots"].file and overrides.factionBanTypes.file, "equal to the file (types in any order) stores nothing")

-- ---- one entry for both levels, shown inside an entry point ----
check(tools.edit.hidden == true and tools.edit.of == "jobs", "the edit right reaches the entry of the full tool")
check(tools.jobs.page == "web/index.html" and tools.edit.page == nil, "the full tool carries the page")

if failures > 0 then
    realPrint(failures .. " check(s) failed")
    os.exit(1)
end
realPrint("te_jobs admin UI: all checks passed")
