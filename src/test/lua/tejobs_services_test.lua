-- Boss menu of te_jobs for the app "Dienste" (server/services.lua): money moves only against money, one booking at a
-- time, nobody manages a higher rank, a suspended boss and a stale hiring change nothing. Runs the real file against
-- a small bridge. Start from the repository root: lua5.3 src/test/lua/tejobs_services_test.lua

local failures = 0
local function check(ok, what)
    if ok then
        io.write("ok   " .. what .. "\n")
    else
        failures = failures + 1
        io.write("FAIL " .. what .. "\n")
    end
end

local clock = 100000
local exported, bridge, handlers, printed = {}, {}, {}, {}
function GetGameTimer() return clock end
function GetPlayerName(src) return "player" .. src end
function GetPlayerPed(src) return src end
function GetEntityCoords() return setmetatable({}, { __sub = function() return setmetatable({}, { __len = function() return 1.0 end }) end }) end
function GetCurrentResourceName() return "te_jobs" end
function AddEventHandler(name, fn) handlers[name] = fn end
function CreateThread(fn) return coroutine.wrap(fn)() end
function SetTimeout() end
function Wait() coroutine.yield() end
local realPrint = print
function print(text) printed[#printed + 1] = tostring(text) end
function L(key) return key end
json = { encode = function() return "{}" end, decode = function() return {} end }
exports = setmetatable({}, { __call = function(_, name, fn) exported[name] = fn end, __index = function() return setmetatable({}, { __index = function() return function() end end }) end })
Config = { services = { directory = { cafe = { menu = true } }, bonusMax = 10000, moneyMax = 50000, menuPages = 5, imageHosts = { "pics.example" }, hireDistance = 5.0 } }

-- world: sources, characters, money, jobs
local people = {
    [1] = { char = "lead", job = "cafe", grade = 3 },     -- the lower boss
    [2] = { char = "owner", job = "cafe", grade = 4 },    -- the higher boss
    [3] = { char = "cook", job = "cafe", grade = 0 },
    [4] = { char = "guest", job = "none", grade = 0 },
}
local money, society, log, staff, notes, notified = {}, 0, {}, {}, {}, {}
local function reset()
    for src = 1, 4 do money[src] = { cash = 1000, bank = 2000 } end
    society, log, staff, notes, notified = 5000, {}, {}, {}, {}
    people[1].job, people[1].grade, people[2].job, people[2].grade = "cafe", 3, "cafe", 4
    people[3].job, people[3].grade, people[4].job, people[4].grade = "cafe", 0, "none", 0
    clock = clock + 100000
end

function bridge.getCharacterId(src) return people[src] and people[src].char end
function bridge.getCharacterName(src) return people[src] and people[src].char end
function bridge.getCharacterSources() return { 1, 2, 3, 4 } end
function bridge.getJob(src) local p = people[src] return p and { name = p.job, grade = p.grade, onDuty = true } end
function bridge.getSourceByCharacterId(char) for src, p in pairs(people) do if p.char == char and not p.offline then return src end end end
function bridge.getMultijobs() return nil end
function bridge.getJobEmployees(job)
    local out = { { id = "away", name = "Away", grade = 4 }, { id = "awaylow", name = "Low", grade = 1 } }
    for _, p in pairs(people) do if p.job == job then out[#out + 1] = { id = p.char, name = p.char, grade = p.grade } end end
    return out
end
function bridge.setJob(src, job, grade) people[src].job, people[src].grade = job, grade return true end
function bridge.setDuty() return true end
function bridge.getMoney(src) return money[src] end
-- the framework of the attack: says yes although the account does not cover it
function bridge.removeMoney(src, account, amount) money[src][account] = money[src][account] - amount return true end
function bridge.addMoney(src, account, amount) money[src][account] = money[src][account] + amount return true end
function bridge.getSocietyMoney() return society end
function bridge.addSocietyMoney(_, amount) society = society + amount return true end
function bridge.removeSocietyMoney(_, amount) if society < amount then return false end society = society - amount return true end
function bridge.notify(src, data) notified[#notified + 1] = { src = src, text = data.text } end
function bridge.log(event, level, src, data) log[#log + 1] = { event = event, level = level, src = src, data = data } end

local function suspendedRow(char) return staff[char] and { suspended = staff[char] } or nil end
MySQL = {
    query = { await = function(sql, values)
        if sql:find("suspended", 1, true) and sql:find("INSERT INTO te_jobs_staff (job, character_id, suspended)", 1, true) then staff[values[2]] = values[3] end
        return {}
    end },
    single = { await = function(_, values) return suspendedRow(values[2]) end },
    scalar = { await = function(_, values) return notes[values[1]] end },
    insert = { await = function(_, values) notes[#notes + 1] = values[2] return #notes end },
}
lib = { callback = { await = function() return true end } }

TeJobs = {
    Jobs = { cafe = { label = "Cafe", bossGrades = { "lead", "owner" }, grades = {
        { grade = 0, name = "cook", label = "Cook" }, { grade = 1, name = "waiter", label = "Waiter" },
        { grade = 3, name = "lead", label = "Lead" }, { grade = 4, name = "owner", label = "Owner" } } } },
    bridge = function(fn, ...) return bridge[fn](...) end,
    AwaitSchema = function() end, AwaitSettings = function() end, AwaitReady = function() end,
}
TeJobsRules = { defaultJob = function() return "none" end, isFactionType = function() return false end }
TeJobsGrades = { isBossGrade = function(grades, bosses, grade)
    for _, g in ipairs(grades) do for _, b in ipairs(bosses) do if g.grade == grade and g.name == b then return true end end end
    return false
end }
local bridgeStub = TeJobs.bridge
dofile("te_jobs/server/support.lua")
TeJobs.bridge = bridgeStub
dofile("te_jobs/server/directory.lua")
dofile("te_jobs/server/services.lua")

local function admin(src, op, ...) return exported.JobAdmin(src, "cafe", op, { ... }) end

-- Money ----------------------------------------------------------------------------------------------------------------
reset()
local r = admin(1, "deposit", 1500, false)
check(not r.ok and r.reason == "money" and society == 5000 and money[1].cash == 1000, "deposit without the cash is refused, nothing booked")
r = admin(1, "deposit", 1000, false)
check(r.ok and society == 6000 and money[1].cash == 0, "deposit of the money the boss has works")
r = admin(1, "deposit", 500, true)
check(r.ok and society == 6500 and money[1].bank == 1500, "deposit from the bank works")
for _, bad in ipairs({ -5, 0, 1.5, "abc", 50001, 1 / 0, {} }) do
    check(not admin(1, "deposit", bad, false).ok and not admin(1, "withdraw", bad, false).ok, "amount refused: " .. tostring(bad))
end
check(not admin(1, "deposit").ok, "no amount refused")
check(society == 6500, "bad amounts booked nothing")

reset()
local realRemove = bridge.removeMoney
bridge.removeMoney = function() return false end
check(not admin(1, "deposit", 100, false).ok and society == 5000, "no credit unless the player was charged")
bridge.removeMoney = function() return nil end
check(not admin(1, "deposit", 100, false).ok and society == 5000, "no answer counts as not charged")
bridge.removeMoney = realRemove
local realAdd = bridge.addSocietyMoney
bridge.addSocietyMoney = function() return false end
check(not admin(1, "deposit", 100, false).ok and money[1].cash == 1000, "the player gets it back when the company account fails")
bridge.addSocietyMoney = realAdd

reset()
r = admin(1, "withdraw", 6000, false)
check(not r.ok and r.reason == "money" and money[1].cash == 1000, "withdrawal above the balance refused")
check(admin(1, "withdraw", 5000, true).ok and society == 0 and money[1].bank == 7000, "withdrawal works")

-- one booking at a time: the bridge yields between check and booking
reset()
local answers = {}
local instant = bridge.removeSocietyMoney
bridge.removeSocietyMoney = function(job, amount)
    if society < amount then return false end
    coroutine.yield()
    society = society - amount
    return true
end
local first = coroutine.create(function() answers[1] = admin(1, "withdraw", 5000, true) end)
local second = coroutine.create(function() answers[2] = admin(2, "withdraw", 5000, true) end)
coroutine.resume(first)
coroutine.resume(second)
coroutine.resume(first)
check(answers[1] and answers[1].ok and answers[2] and answers[2].reason == "busy", "a second booking during the first is refused")
check(society == 0 and money[1].bank == 7000 and money[2].bank == 2000, "the money moved once")
bridge.removeSocietyMoney = instant
society = 100
check(admin(2, "withdraw", 100, true).ok, "the next booking works again")
bridge.removeSocietyMoney = function() error("broken") end
check(not admin(2, "withdraw", 1, true).ok, "an error answers with a refusal")
bridge.removeSocietyMoney = instant
society = 1
check(admin(2, "withdraw", 1, true).ok, "an error leaves no lock behind")

reset()
check(admin(1, "bonus", "cook", 500).ok and society == 4500 and money[3].bank == 2500, "bonus for an employee")
check(admin(1, "bonus", "guest", 500).reason == "member" and society == 4500, "no bonus for somebody who does not work here")
check(not admin(1, "bonus", "cook", 10001).ok, "bonus above the limit refused")
check(admin(3, "deposit", 10, false).reason == "denied", "no boss, no boss menu")
check(admin(4, "withdraw", 10, false).reason == "denied", "another job, no boss menu")

-- Rank -----------------------------------------------------------------------------------------------------------------
reset()
check(admin(1, "setGrade", "owner", 0).reason == "rank" and people[2].grade == 4, "a lower boss does not demote a higher one")
check(#log == 1 and log[1].level == "warn" and log[1].src == 1, "one warn line for it")
check(admin(1, "fire", "owner").reason == "rank" and people[2].job == "cafe", "a lower boss does not fire a higher one")
check(admin(1, "suspend", "owner", true).reason == "rank" and staff.owner == nil, "a lower boss does not suspend a higher one")
check(admin(1, "hireDate", "owner", "2026-01-01").reason == "rank", "no hire date of a higher one")
check(admin(1, "akte", "owner").reason == "rank" and admin(1, "addAkte", "owner", "notiz", "x").reason == "rank", "no personnel file of a higher one")
check(#log == 1, "no second line within a minute")
check(admin(1, "fire", "away").reason == "rank", "an offline higher boss is protected as well")
check(admin(1, "setGrade", "cook", 4).reason == "rank" and people[3].grade == 0, "nobody is promoted above the boss")
check(admin(1, "setGrade", "lead", 4).reason == "rank" and admin(1, "setGrade", "lead", 0).reason == "denied", "not the own grade")
check(admin(1, "setGrade", "cook", 3).ok and people[3].grade == 3, "promotion up to the own grade works")
check(admin(1, "setGrade", "cook", 1).ok and people[3].grade == 1, "and can be taken back")
check(admin(2, "setGrade", "lead", 1).ok and people[1].grade == 1, "the higher boss demotes the lower one")
people[1].grade = 3
check(admin(1, "setGrade", "guest", 1).reason == "member" and people[4].job == "none", "no grade for somebody who does not work here")
check(admin(1, "suspend", "guest", true).reason == "member" and staff.guest == nil, "no suspension of a stranger")
check(admin(1, "suspend", "cook", true).ok and staff.cook == 1, "suspending an employee works")
check(admin(1, "fire", "cook").ok and people[3].job == "none", "firing an employee works")

reset()
notes = { "owner", "lead", "cook" }
check(admin(1, "delAkte", 1).reason == "rank", "no deleting of an entry about a higher one")
check(admin(1, "delAkte", 2).reason == "denied", "no deleting of an entry about oneself")
check(admin(1, "delAkte", 3).ok, "deleting an entry about an employee works")
check(admin(1, "delAkte", 99).ok == false, "an entry that is not there")

-- Suspended ------------------------------------------------------------------------------------------------------------
reset()
staff.lead = 1
check(admin(1, "withdraw", 10, false).reason == "suspended" and society == 5000, "a suspended boss has no boss menu")
check(exported.JobLogo(1, "cafe", "https://pics.example/a.png").ok == false, "and does not change the picture")

-- Hiring ---------------------------------------------------------------------------------------------------------------
reset()
check(admin(1, "hire", "guest").ok and people[4].job == "cafe" and people[4].grade == 0, "hiring with consent works")
reset()
lib.callback.await = function() people[1].job = "none" return true end
check(admin(1, "hire", "guest").ok and people[4].job == "none", "a boss who lost the job meanwhile hires nobody")
reset()
lib.callback.await = function() coroutine.yield() return true end
check(admin(1, "hire", "guest").ok, "question is open")
check(admin(2, "hire", "guest").reason == "asked", "no second question while one is open")
lib.callback.await = function() return false end
reset()
people[4].char = "guest2"
check(admin(1, "hire", "guest2").ok and people[4].job == "none", "declined")
check(admin(1, "hire", "guest2").reason == "asked", "not asked again at once")
clock = clock + 21000
check(admin(1, "hire", "guest2").ok, "asked again later")

-- Menu card ------------------------------------------------------------------------------------------------------------
reset()
check(admin(1, "uploadMenu", "https://pics.example/a.png").ok, "menu page on an allowed host")
check(admin(1, "uploadMenu", "https://cdn.pics.example/a.png").ok, "and on a subdomain")
check(admin(1, "uploadMenu", "https://elsewhere.example/a.png").reason == "link", "not on another host")
check(admin(1, "uploadMenu", "https://pics.example.elsewhere.example/a.png").reason == "link", "not on a host that only starts like it")
check(admin(1, "uploadMenu", 'https://pics.example/a.png");x:url("https://elsewhere.example/b').reason == "link", "no quote in a link")
admin(1, "saveMenu", { "https://pics.example/a.png", "https://elsewhere.example/a.png" })
local pages = admin(1, "settings").data.menupages
check(#pages == 1 and pages[1] == "https://pics.example/a.png", "saving keeps only allowed pages")

-- Telling the employee ------------------------------------------------------------------------------------------------
local function told(char) -- texts that player got since the last look, joined
    local out = {}
    for _, n in ipairs(notified) do if people[n.src].char == char then out[#out + 1] = n.text end end
    notified = {}
    return table.concat(out, " ")
end
reset()
admin(1, "setGrade", "cook", 1)
check(told("cook") == "promoted_you", "a promotion is told once")
admin(1, "setGrade", "cook", 1)
check(told("cook") == "", "the same grade again is no news")
admin(1, "setGrade", "cook", 0)
check(told("cook") == "demoted_you", "a demotion is told")
admin(1, "suspend", "cook", true)
check(told("cook") == "suspended_you", "a suspension is told")
admin(1, "suspend", "cook", true)
check(told("cook") == "", "but not twice")
admin(1, "suspend", "cook", false)
staff.cook = nil
check(told("cook") == "unsuspended_you", "and its end")
admin(1, "setGrade", "owner", 0)
admin(1, "fire", "owner")
admin(1, "fire", "lead")
check(#notified == 0, "a refused action tells nobody")
admin(1, "suspend", "awaylow", true)
check(#notified == 0, "an offline employee: nobody to tell")
admin(1, "fire", "cook")
check(told("cook") == "fired_you" and #notified == 0, "being fired is told")

for _, line in ipairs(printed) do realPrint(line) end
if failures > 0 then
    realPrint(failures .. " check(s) failed")
    os.exit(1)
end
realPrint("te_jobs services: all checks passed")
