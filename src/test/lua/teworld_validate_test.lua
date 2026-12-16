-- Checks of te_world (te_world/server/validate.lua) outside of FiveM: blips, NPCs, the job lock of
-- elevator floors (table or text, same rule as FiveMWorldService.parseJobs), elevators, population.
-- Start from the repository root: lua5.3 src/test/lua/teworld_validate_test.lua

local failures = 0
local function check(ok, what)
    if not ok then
        failures = failures + 1
        print("FAILED: " .. what)
    end
end

-- The default floor label comes from the texts of the resource.
function L(key, ...) return key .. ":" .. table.concat({ ... }, ",") end

dofile("te_world/server/validate.lua")

local C = TeWorldClean

-- Blips: bounds and defaults
local b = C.blip({ x = 1, y = 2, z = 3, scale = 9, sprite = "x", title = "  Shop  " })
check(b and b.scale == 3.0 and b.sprite == 1 and b.title == "Shop", "blip clamped and trimmed")
check(b.shortRange == true and b.enabled == true, "blip switches default on")
local _, why = C.blip({ x = "a", y = 0, z = 0 })
check(why == "bad_coords", "blip without coordinates refused")
check(C.blip({ x = 99999, y = 0, z = 0 }).x == 12000.0, "x clamped to the map")

-- NPCs
check(C.npc({ x = 0, y = 0, z = 0, model = "a_m_y_business_01" }).scenario == "", "npc without scenario")
_, why = C.npc({ x = 0, y = 0, z = 0, model = "bad model" })
check(why == "bad_model", "model with space refused")
_, why = C.npc({ x = 0, y = 0, z = 0, model = "m", scenario = "WORLD-HUMAN" })
check(why == "bad_scenario", "scenario with dash refused")

-- Job lock: text and table
local jobs = C.jobs("ambulance:0, police 2; mechanic=1\ntaxi")
check(jobs.ambulance == 0 and jobs.police == 2 and jobs.mechanic == 1 and jobs.taxi == 0, "job text parsed")
check(C.jobs({ police = 3.7 }).police == 3, "job table, grade rounded down")
check(C.jobs("") == nil and C.jobs(nil) == nil, "empty = everybody")
_, why = C.jobs("police:x")
check(why == "bad_jobs", "broken grade refused")
_, why = C.jobs({ ["bad name"] = 1 })
check(why == "bad_jobs", "bad job name refused")
local many = {}
for i = 1, 21 do many["job" .. i] = 0 end
_, why = C.jobs(many)
check(why == "bad_jobs", "more than 20 jobs refused")

-- Elevators
local floor = { x = 0, y = 0, z = 0 }
local e = C.elevator({ name = " Tower ", floors = { floor, { x = 1, y = 1, z = 1, label = "Roof", jobs = "police" } } })
check(e and e.name == "Tower" and #e.floors == 2, "elevator with two floors")
check(e.floors[1].label == "floor:1" and e.floors[2].label == "Roof", "default floor label")
check(e.floors[2].jobs.police == 0 and e.floors[1].jobs == nil, "job lock per floor")
_, why = C.elevator({ name = "", floors = { floor, floor } })
check(why == "bad_name", "elevator without name refused")
_, why = C.elevator({ name = "E", floors = { floor } })
check(why == "need_two_floors", "one floor refused")
_, why = C.elevator({ name = "E", floors = { { x = 0, y = 0, z = 0, arrivalOnly = true }, { x = 0, y = 0, z = 0, arrivalOnly = true } } })
check(why == "no_stop", "arrival only everywhere refused")
_, why = C.elevator({ name = "E", direct = true, floors = { floor, floor, floor } })
check(why == "direct_two_floors", "passage with three floors refused")
local floors = {}
for i = 1, 21 do floors[i] = floor end
_, why = C.elevator({ name = "E", floors = floors })
check(why == "too_many_floors", "21 floors refused")
_, why = C.elevator({ name = "E", floors = { floor, { x = 0, y = 0, z = 0, jobs = "a:b" } } })
check(why == "bad_jobs", "broken job lock refuses the elevator")

-- Population
local p = C.population({ peds = 49.5, traffic = 0, parked = 150, scenario = "100", boats = true, randomCops = 1 })
check(p and p.peds == 50 and p.parked == 150 and p.scenario == 100, "percentages rounded")
check(p.boats == true and p.randomCops == false and p.dispatchFire == false, "switches only with true")
_, why = C.population({ peds = 151, traffic = 0, parked = 0, scenario = 0 })
check(why == "bad_percent", "over 150 refused")
_, why = C.population({ peds = 10, traffic = 0, parked = 0 })
check(why == "bad_percent", "missing percentage refused")

if failures > 0 then
    print(("teworld_validate_test: %d checks failed"):format(failures))
    os.exit(1)
end
print("teworld_validate_test: all checks passed")
