-- Opening a job stash outside of FiveM, with the real te_jobs/server/points.lua and texts: only at its place, only with
-- the job and grade, through the server. Start from the repository root: lua5.3 src/test/lua/tejobs_points_test.lua

local failures = 0
local function check(ok, what)
    io.write((ok and "ok   " or "FAIL ") .. what .. "\n")
    if not ok then failures = failures + 1 end
end

local function vec(x, y, z)
    return setmetatable({ x = x, y = y, z = z }, {
        __sub = function(a, b) return vec(a.x - b.x, a.y - b.y, a.z - b.z) end,
        __len = function(a) return math.sqrt(a.x ^ 2 + a.y ^ 2 + a.z ^ 2) end,
    })
end
vector3 = vec

local AT, STREET, FAR = vec(100, 200, 30), vec(110, 200, 30), vec(3000, 200, 30)
local position, jobs, down, states = {}, {}, {}, {}
local opened, notes, registered, printed, handlers, callbacks, sent = {}, {}, {}, {}, {}, {}, {}
local answer = true
local realPrint = print
print = function(line) printed[#printed + 1] = line end   -- luacheck: ignore 121

local ROWS = {
    { id = 1, job = "police", kind = "stash", x = 100, y = 200, z = 30, radius = 2.0, min_grade = 2, data = { stashName = "police_1", shared = true } },
    { id = 2, job = "police", kind = "stash", x = 100, y = 200, z = 30, radius = 0.5, min_grade = 0, data = { stashName = "police_2", global = true, shared = true } },
    { id = 3, job = "police", kind = "cloakroom", x = 100, y = 200, z = 30, radius = 2.0, min_grade = 0, data = {} },
    { id = 4, job = "police", kind = "stash", x = 100, y = 200, z = 30, radius = 2.0, min_grade = 0, data = { stashName = "police_4" } },
}
Config = { locale = "en" }
MySQL = { query = { await = function() return ROWS end }, update = { await = function() end } }
json = { encode = function() return "{}" end }
CreateThread = function(fn) fn() end
Wait = function() error("nothing to wait for") end
AddEventHandler = function(name, fn) handlers[name] = fn end
RegisterNetEvent = AddEventHandler
TriggerClientEvent = function(name, target, job) sent[#sent + 1] = { name = name, target = target, job = job } end
GetPlayerPed = function(src) return position[src] and src or 0 end
GetEntityCoords = function(ped) return position[ped] end
Player = function(src) return { state = states[src] or {} } end
lib = { callback = { register = function(name, fn) callbacks[name] = fn end } }
exports = setmetatable({ te_bridge = { getJob = function(_, src) return jobs[src] end } }, { __call = function() end })
local bridge = {
    getInventoryFeatures = function() return { stashes = true } end,
    registerStash = function(stash) registered[stash.name] = stash return true end,
    getJob = function(src) return jobs[src] end,
    getDownState = function(src) return down[src] end,
    openStashForPlayer = function(src, name) if answer then opened[#opened + 1] = src .. ":" .. name end return answer end,
    notify = function(src, note) notes[src] = note.text end,
}
TeJobs = {
    AwaitSchema = function() end,
    decodeTable = function(data) return data end,
    actorId = tostring,
    exported = function(fn) return fn end,
    trim = tostring,
    bridge = function(fn, ...) return bridge[fn](...) end,
}
dofile("te_jobs/shared/locale.lua")
dofile("te_jobs/server/rules.lua")
dofile("te_jobs/server/points.lua")

local function ask(src, id)
    opened, notes = {}, {}
    source = src   -- luacheck: ignore 111
    handlers["te_jobs:openStash"](id)
    return opened[1], notes[src]
end

check(registered.police_1.serverOnly == true and registered.police_2.serverOnly == true and registered.police_4.serverOnly == true
    and registered.police_1.groups.police == 2 and registered.police_2.groups == nil and registered.police_4.personal == true,
    "every job stash is registered as server-only, its job lock stays")

position[1], jobs[1] = AT, { name = "police", grade = 2 }
check(ask(1, 1) == "1:police_1", "at the point with job and grade: opens")
check(ask(1, 4) == "1:police_4", "a personal stash opens under its name")
position[1] = vec(104.5, 200, 30)
check(ask(1, 1) == "1:police_1", "a few metres of lag are fine")

position[1] = STREET
local got, note = ask(1, 1)
check(got == nil and note == L("stash_too_far") and #printed == 0, "ten metres away: refused with a message, no log line")
position[1] = FAR
ask(1, 1)
got, note = ask(1, 1)
check(got == nil and note == L("stash_too_far") and #printed == 1, "from across the map: refused, one log line")
check(ask(1, 2) == nil and #printed == 2, "a stash for everybody opens only at its place too")
check(ask(9, 2) == nil, "a player without a ped is refused")

position[2], jobs[2] = AT, { name = "police", grade = 1 }
got, note = ask(2, 1)
check(got == nil and note == L("stash_not_allowed"), "below the minimum grade: refused")
jobs[2] = { name = "taxi", grade = 4 }
check(ask(2, 1) == nil and ask(2, 4) == nil, "another job: refused")
check(ask(2, 2) == "2:police_2", "a stash for everybody opens for another job at its place")
jobs[2] = nil
check(ask(2, 1) == nil, "no job known: refused")

position[1], down[1] = AT, "dead"
got, note = ask(1, 1)
check(got == nil and note == L("stash_not_now"), "a dead player opens nothing")
down[1], states[1] = nil, { isCuffed = true }
check(ask(1, 1) == nil, "a cuffed player opens nothing")
states[1] = nil

for _, id in ipairs({ 3, 99, "1", 1.5, { 1 }, false }) do
    if ask(1, id) then check(false, "bad id opened something") end
end
check(ask(1, nil) == nil and next(notes) == nil, "cloakroom, unknown point and broken arguments: nothing happens")

answer = false
got, note = ask(1, 1)
check(got == nil and note == L("stash_unavailable"), "the inventory cannot open it: a message")

check(#callbacks["te_jobs:myPoints"](1).points == 4, "the client still gets its points")
jobs[1] = { name = "police", grade = 0 }
check(#callbacks["te_jobs:myPoints"](1).points == 3, "and only from the minimum grade on")

local function mine(src)
    local state = callbacks["te_jobs:myPoints"](src)
    return state.points, state
end
jobs[2] = { name = "taxi", grade = 4 }
local points, state = mine(2)
check(#points == 1 and points[1].id == 2 and state.job == "taxi" and state.inventory == true, "another job gets the stash for everybody, nothing else")
check(points[1].x == 100 and points[1].radius == 0.5 and points[1].job == nil and points[1].minGrade == nil and points[1].data == nil,
    "and only its place, not the job, grade or stash name")
jobs[2] = nil
points, state = mine(2)
check(#points == 1 and points[1].id == 2 and state.job == nil, "without a known job as well")

local function save(id, global)
    sent = {}
    local p, why = TeJobs.UpsertPoint({ id = id, job = "police", kind = "stash", x = 100, y = 200, z = 30, data = { global = global } }, "test")
    if not p then check(false, "saving point " .. id .. ": " .. tostring(why)) end
    return sent[1]
end
local event = save(1, false)
check(event.target == -1 and event.job == "police", "a change of a job stash concerns the job")
check(save(1, true).job == nil and #mine(2) == 2, "opened to everybody: every player asks again and gets it")
check(save(1, false).job == nil and #mine(2) == 1, "closed again: every player asks again and loses it")
sent = {}
TeJobs.DeletePoint(2, "test")
check(sent[1].job == nil and #mine(2) == 0, "deleted: every player asks again")

print = realPrint   -- luacheck: ignore 121
io.write(failures == 0 and "all passed\n" or (failures .. " failed\n"))
os.exit(failures == 0 and 0 or 1)
