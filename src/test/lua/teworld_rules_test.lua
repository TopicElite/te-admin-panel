-- Settings of te_world (te_world/shared/rules.lua) outside of FiveM: population switch, the seed for
-- existing installations, ride time and marker colour. Start from the repository root:
-- lua5.3 src/test/lua/teworld_rules_test.lua

local failures = 0
local function check(ok, what)
    if not ok then
        failures = failures + 1
        print("FAILED: " .. what)
    end
end

dofile("te_world/shared/rules.lua")

-- The shipped defaults, read the way te_bridge reads them (plain data, empty environment).
local source = assert(io.open("te_world/config.default.lua")):read("a")
local defaults = assert(load(source, "@te_world/config.default.lua", "t", {}))()

-- Defaults: a new installation leaves the population alone
local config = TeWorldRules.apply(defaults, {})
check(config.locale == "en", "default locale en")
check(not TeWorldRules.populationEnabled(config), "population control off by default")
check(TeWorldRules.summary(config).population.enabled == false, "summary says off")
check(defaults.population.enabled == false, "apply leaves the file table alone")

-- Every editable key has a file value
local file = TeWorldRules.fileValues(defaults)
for _, key in ipairs(TeWorldRules.editableKeys()) do
    check(file[key] ~= nil, "file value for " .. key)
end

-- Switched on in the panel
config = TeWorldRules.apply(defaults, { ["population.enabled"] = true })
check(TeWorldRules.populationEnabled(config), "panel switches population control on")

-- Invalid panel values are refused, the file value counts
local refused
config, refused = TeWorldRules.apply(defaults, { ["population.enabled"] = "yes", ["unknown"] = 1 })
check(#refused == 1, "invalid value refused, unknown keys ignored")
check(not TeWorldRules.populationEnabled(config), "file value kept")
check(select(2, TeWorldRules.check("nope", 1)) == "unknown_setting", "unknown setting")

-- A config.lua without the population block: off
check(not TeWorldRules.populationEnabled(TeWorldRules.apply({}, {})), "missing block = off")

-- Seed: only an installation that had te_world_population but not yet te_world_settings keeps it on
local seed = TeWorldRules.seedValues(true, false)
check(seed["population.enabled"] == true, "existing installation keeps population control")
check(next(TeWorldRules.seedValues(false, false)) == nil, "new installation: no seed")
check(next(TeWorldRules.seedValues(true, true)) == nil, "settings table already there: no seed")
config = TeWorldRules.apply(defaults, seed)
check(TeWorldRules.populationEnabled(config), "seeded value switches it on")

-- First population values: the single-player game
for _, k in ipairs({ "peds", "traffic", "parked", "scenario" }) do
    check(TeWorldRules.FIRST_POPULATION[k] == 100, "first value 100 % for " .. k)
end

-- Ride time: today's values by default
check(TeWorldRules.rideMs(defaults, 1, false) == 800, "one floor = 300 + 500 ms")
check(TeWorldRules.rideMs(defaults, -3, false) == 1800, "three floors down = 300 + 3 * 500 ms")
check(TeWorldRules.rideMs(defaults, 1, true) == 150, "passage 150 ms")
check(TeWorldRules.rideMs({ elevatorRide = { baseMs = 0, perFloorMs = 100, passageMs = 50 } }, 2, false) == 200, "own ride time")
check(TeWorldRules.rideMs({ elevatorRide = { baseMs = -5 } }, 0, false) == 300, "broken value = default")
check(TeWorldRules.rideMs({}, 1, true) == 150, "missing block = default")

-- Marker colour
local r, g, b, a = TeWorldRules.markerColour(defaults)
check(r == 0 and g == 182 and b == 0 and a == 140, "default marker colour")
r, g, b, a = TeWorldRules.markerColour({ markerColour = { 255, 0, 0, 200 } })
check(r == 255 and g == 0 and b == 0 and a == 200, "own marker colour")
r = TeWorldRules.markerColour({ markerColour = { 300, 0, 0, 200 } })
check(r == 0, "colour out of range = default")
r = TeWorldRules.markerColour({ markerColour = { 1, 2 } })
check(r == 0, "short colour = default")

-- Without a menu script: the next stop the player may use, round
local open = function() return true end
check(TeWorldRules.nextStop(3, 1, open) == 2 and TeWorldRules.nextStop(3, 3, open) == 1, "next stop, round")
check(TeWorldRules.nextStop(4, 1, function(i) return i == 4 end) == 4, "locked floors are skipped")
check(TeWorldRules.nextStop(3, 2, function(i) return i == 2 end) == nil, "only the own floor: none")

if failures > 0 then
    print(("%d check(s) failed"):format(failures))
    os.exit(1)
end
print("teworld_rules_test: all checks passed")
