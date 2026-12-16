-- Game rules of te_jobs (te_jobs/server/rules.lua) outside of FiveM: defaults, values from the panel,
-- faction ban on/off, durations, default job. Start from the repository root:
-- lua5.3 src/test/lua/tejobs_rules_test.lua

local failures = 0
local function check(ok, what)
    if not ok then
        failures = failures + 1
        print("FAILED: " .. what)
    end
end

dofile("te_jobs/server/rules.lua")

-- The shipped defaults, read the way te_bridge reads them (plain data, empty environment).
local source = assert(io.open("te_jobs/config.default.lua")):read("a")
local defaults = assert(load(source, "@te_jobs/config.default.lua", "t", {}))()

-- Defaults: today's behaviour (ban on, state + crime, 1–365 days, 5 suggested, unemployed)
local config = TeJobsRules.apply(defaults, {})
check(config.locale == "en", "default locale en")
check(config.markerDistance == 15.0, "default marker distance 15")
check(TeJobsRules.banEnabled(config), "ban on by default")
check(TeJobsRules.isFactionType(config, "state") and TeJobsRules.isFactionType(config, "crime"), "state and crime are factions")
check(not TeJobsRules.isFactionType(config, "legal"), "legal is no faction")
check(config.factionBan.maxDays == 365 and config.factionBan.defaultDays == 5, "365 / 5 days")
check(config.factionBan.dismissOnSet == false, "dismissOnSet off")
check(TeJobsRules.defaultJob(config) == "unemployed", "default job unemployed")
check(TeJobsRules.isProtected(config, "unemployed"), "unemployed protected")
check(not TeJobsRules.isProtected(config, "police"), "police not protected")
check(TeJobsRules.checkDays(config, 5) == 5 and TeJobsRules.checkDays(config, 365) == 365, "1–365 accepted")
local _, why = TeJobsRules.checkDays(config, 366)
check(why == "bad_days", "366 refused")
_, why = TeJobsRules.checkDays(config, 0)
check(why == "bad_days", "0 refused")
check(defaults.factionBan.enabled == true, "apply leaves the file table alone")

-- Every editable key has a file value
local file = TeJobsRules.fileValues(defaults)
for _, key in ipairs(TeJobsRules.editableKeys()) do
    check(file[key] ~= nil, "file value for " .. key)
end

-- Switched off in the panel: no faction types, no new bans
config = TeJobsRules.apply(defaults, { ["factionBan.enabled"] = false })
check(not TeJobsRules.banEnabled(config), "panel switches the ban off")
check(not TeJobsRules.isFactionType(config, "state"), "off: state no longer enforced")
_, why = TeJobsRules.checkDays(config, 5)
check(why == "faction_ban_off", "off: setting a ban refused")
check(TeJobsRules.summary(config).factionBan.enabled == false, "summary says off")

-- Panel values: limits, types, default job; the default suggestion follows a smaller maximum
config = TeJobsRules.apply(defaults, {
    ["factionBan.maxDays"] = 30,
    ["factionBan.defaultDays"] = 60,
    ["factionBanTypes"] = { "crime", "crime" },
    ["defaultJob"] = "civ",
    ["factionBan.dismissOnSet"] = true,
})
check(config.factionBan.maxDays == 30, "max days from the panel")
check(config.factionBan.defaultDays == 30, "suggestion clamped to the maximum")
check(#config.factionBanTypes == 1 and TeJobsRules.isFactionType(config, "crime"), "types from the panel, no duplicates")
check(not TeJobsRules.isFactionType(config, "state"), "state taken out")
check(TeJobsRules.defaultJob(config) == "civ" and TeJobsRules.isProtected(config, "civ"), "default job from the panel is protected")
check(config.factionBan.dismissOnSet == true, "dismissOnSet from the panel")
_, why = TeJobsRules.checkDays(config, 31)
check(why == "bad_days", "31 refused with max 30")

-- Invalid panel values are refused, the file value counts
local refused
config, refused = TeJobsRules.apply(defaults, {
    ["factionBan.maxDays"] = 0,
    ["factionBan.enabled"] = "no",
    ["factionBanTypes"] = { "mafia" },
    ["defaultJob"] = "bad name",
    ["unknown"] = 1,
})
check(#refused == 4, "four invalid values refused, unknown keys ignored")
check(config.factionBan.maxDays == 365 and TeJobsRules.banEnabled(config), "file values kept")
check(TeJobsRules.defaultJob(config) == "unemployed", "default job kept")
check(select(2, TeJobsRules.check("nope", 1)) == "unknown_setting", "unknown setting")

-- An old config.lua without defaultJob: the first protected job
config = TeJobsRules.apply({ protectedJobs = { "jobless" } }, {})
check(TeJobsRules.defaultJob(config) == "jobless", "defaultJob falls back to protectedJobs[1]")
check(TeJobsRules.banEnabled(config), "missing factionBan block = on")
check(config.factionBan.maxDays == 365 and config.factionBan.defaultDays == 5, "missing block = 365 / 5")

-- Size of a new stash: 50 slots / 100 000 g by default, from the panel, refused out of range
config = TeJobsRules.apply(defaults, {})
local slots, weight = TeJobsRules.stashDefaults(config)
check(slots == 50 and weight == 100000, "stash defaults 50 / 100000")
check(TeJobsRules.summary(config).stash.slots == 50, "summary carries the stash size")
config = TeJobsRules.apply(defaults, { ["stash.slots"] = 80, ["stash.maxWeight"] = 250000 })
slots, weight = TeJobsRules.stashDefaults(config)
check(slots == 80 and weight == 250000, "stash size from the panel")
config, refused = TeJobsRules.apply(defaults, { ["stash.slots"] = 501, ["stash.maxWeight"] = 10 })
slots, weight = TeJobsRules.stashDefaults(config)
check(#refused == 2 and slots == 50 and weight == 100000, "stash size out of range refused")
slots, weight = TeJobsRules.stashDefaults(TeJobsRules.apply({}, {}))
check(slots == 50 and weight == 100000, "missing stash block = 50 / 100000")
local r, g, b, a = table.unpack(defaults.markerColour)
check(r == 0 and g == 182 and b == 0 and a == 160, "default marker colour")

-- Empty type list: switched on, but no job counts as faction
config = TeJobsRules.apply(defaults, { ["factionBanTypes"] = {} })
check(not TeJobsRules.isFactionType(config, "state"), "empty type list enforces nothing")

if failures > 0 then
    print(("%d check(s) failed"):format(failures))
    os.exit(1)
end
print("tejobs_rules_test: all checks passed")
