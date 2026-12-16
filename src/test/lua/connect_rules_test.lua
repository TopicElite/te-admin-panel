-- Connect rules of te_staff outside of FiveM (te_staff/server/core/connectrules.lua): queue settings and the account age
-- rule of the fallback check, read through te_bridge's settings loader like on the server (only keys of
-- config/config.default.lua can be changed in config/config.lua). Start from the repository root:
-- lua5.3 src/test/lua/connect_rules_test.lua

local failures = 0
local function check(ok, what)
    if not ok then
        failures = failures + 1
        print("FAILED: " .. what)
    end
end

local function readDisk(path)
    local f = io.open(path, "r")
    if not f then return nil end
    local s = f:read("a")
    f:close()
    return s
end

-- ---- te_bridge's loader with the files of the repository; config.lua of te_staff as given per case ----
local override = nil
local warnings = {}
GetCurrentResourceName = function() return "te_bridge" end
IsDuplicityVersion = function() return true end
exports = function() end
LoadResourceFile = function(resource, path)
    if resource == "te_staff" and path == "config/config.lua" then return override end
    if resource == "te_staff" and path == "config/config.default.lua" then return readDisk("te_staff/config/config.default.lua") end
    if resource == "te_bridge" and path == "config/config.default.lua" then return readDisk("te_bridge/config/config.default.lua") end
    return nil
end
local realPrint = print
print = function(text) warnings[#warnings + 1] = tostring(text) end
dofile("te_bridge/shared/config.lua")
dofile("te_staff/server/core/connectrules.lua")
print = realPrint

local function settings(source)
    override = source
    warnings = {}
    print = function(text) warnings[#warnings + 1] = tostring(text) end
    local loaded = Config_load("te_staff", "config/")
    print = realPrint
    return loaded
end

-- ---- defaults = behaviour so far ----
local defaults = settings(nil)
local queue = ConnectRules.queueSettings(defaults)
check(queue.enabled == true, "queue is on by default")
check(queue.maxConnecting == 20, "20 players load at the same time by default")
check(ConnectRules.configuredFallbackDays(defaults) == 14, "fallback blocks accounts younger than 14 days by default")

-- ---- the operator's config.lua can change all three ----
local changed = settings("return { queue = { enabled = false, maxConnecting = 5 }, fallbackMinAccountAgeDays = 0 }")
check(#warnings == 0, "the new keys are known to the loader (" .. table.concat(warnings, " | ") .. ")")
queue = ConnectRules.queueSettings(changed)
check(queue.enabled == false, "config.lua switches the queue off")
check(queue.maxConnecting == 5, "config.lua sets maxConnecting")
check(ConnectRules.configuredFallbackDays(changed) == 0, "config.lua switches the fallback age check off")

local partial = settings("return { queue = { maxConnecting = 8 } }")
queue = ConnectRules.queueSettings(partial)
check(queue.enabled == true and queue.maxConnecting == 8, "only the changed queue key differs")

-- ---- broken values keep the default ----
local broken = settings("return { queue = { enabled = 'no', maxConnecting = 0 }, fallbackMinAccountAgeDays = 'x' }")
queue = ConnectRules.queueSettings(broken)
check(queue.enabled == true, "a wrong type keeps the queue on")
check(queue.maxConnecting == 20, "maxConnecting below 1 falls back to 20")
check(ConnectRules.configuredFallbackDays(broken) == 14, "a wrong type keeps 14 days")
check(ConnectRules.queueSettings(nil).enabled == true, "no settings at all: queue on")
check(ConnectRules.configuredFallbackDays({ fallbackMinAccountAgeDays = -3 }) == 14, "negative days keep 14")

-- ---- value the panel reports with each connect answer ----
check(ConnectRules.reportedDays({ allowed = true, accountAgeMinDays = 30 }) == 30, "reported minimum is read")
check(ConnectRules.reportedDays({ allowed = true, accountAgeMinDays = 0 }) == 0, "0 = check off in the panel")
check(ConnectRules.reportedDays({ allowed = true }) == nil, "an older panel reports nothing")
check(ConnectRules.reportedDays({ accountAgeMinDays = "14" }) == nil, "text is not a report")
check(ConnectRules.reportedDays(nil) == nil, "no answer, no report")

-- ---- fallback follows the panel once it has reported ----
check(ConnectRules.fallbackDays(nil, 14) == 14, "before any report the configured value applies")
check(ConnectRules.fallbackDays(0, 14) == 0, "panel check off: the fallback does not block young accounts")
check(ConnectRules.fallbackDays(30, 14) == 30, "the panel's minimum replaces the configured one")
check(ConnectRules.fallbackDays(nil, 0) == 0, "configured 0 switches it off before any report")

-- ---- account age from the Discord ID ----
local DAY = 24 * 60 * 60
-- ID created at Unix second 1600000000 (2020-09-13): (1600000000000 - epoch) << 22
local id = string.format("%.0f", (1600000000000 - 1420070400000) * 2^22)
local created = ConnectRules.accountCreatedAt(id)
check(created and math.abs(created - 1600000000) <= 1, "creation time from the snowflake (got " .. tostring(created) .. ")")
check(ConnectRules.accountCreatedAt("discord:" .. id) == created, "the discord: prefix is removed")
check(ConnectRules.accountCreatedAt("abc") == nil, "unreadable ID")
check(ConnectRules.accountTooYoung(id, 14, 1600000000 + 3 * DAY) == true, "3 days old is too young for 14")
check(ConnectRules.accountTooYoung(id, 14, 1600000000 + 20 * DAY) == false, "20 days old passes 14")
check(ConnectRules.accountTooYoung(id, 0, 1600000000 + 3 * DAY) == false, "0 days = no check")
check(ConnectRules.accountTooYoung("", 14, 1600000000) == false, "no ID, no account age block")

if failures > 0 then
    print(("%d check(s) failed"):format(failures))
    os.exit(1)
end
print("connect_rules_test: all checks passed")
