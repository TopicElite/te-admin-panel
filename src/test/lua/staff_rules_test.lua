-- Staff rules of te_staff outside of FiveM (te_staff/server/core/staffrules.lua): duty outfit and needs, team chats,
-- default garage and the all-rights flag, read through te_bridge's settings loader like on the server (only keys
-- of config/config.default.lua can be changed in config/config.lua). Start from the repository root:
-- lua5.3 src/test/lua/staff_rules_test.lua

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
dofile("te_staff/server/core/staffrules.lua")
print = realPrint

local function settings(source)
    override = source
    warnings = {}
    print = function(text) warnings[#warnings + 1] = tostring(text) end
    local loaded = Config_load("te_staff", "config/")
    print = realPrint
    return loaded
end

-- ---- defaults of a new installation ----
local defaults = settings(nil)
local duty, problems = StaffRules.duty(defaults)
check(duty.outfit == false, "no duty outfit by default")
check(duty.endsWhenOutfitLost == false, "without an outfit, losing it cannot end duty")
check(duty.freezeNeeds == true, "hunger and thirst are frozen on duty by default")
check(#duty.outfits.male == 0 and #duty.outfits.female == 0 and #problems == 0, "no outfit pieces by default")

local chats = StaffRules.teamChats(defaults)
check(#chats == 3, "three team chats by default (got " .. #chats .. ")")
check(chats[1].id == "high_team" and chats[1].command == "htc" and chats[1].permission == "highteamchat",
    "High Team chat as before")
check(chats[2].id == "team" and chats[2].command == "tmc" and chats[2].permission == "teamchat", "Team chat as before")
check(chats[3].id == "guide" and chats[3].command == "gdc" and chats[3].permission == "guidechat", "Guide chat as before")
check(StaffRules.retentionDays(defaults) == 7, "messages are kept 7 days by default")
check(StaffRules.defaultGarageSetting(defaults) == "", "no default garage by default")

-- ---- an operator's config.lua keeps the behaviour so far ----
-- Not part of the repository: only a checkout that carries an operator file runs these cases.
local operatorConfig = readDisk("te_staff/config/config.lua")
if operatorConfig then
    local existing = settings(operatorConfig)
    check(#warnings == 0, "te_staff/config/config.lua only uses known keys (" .. table.concat(warnings, " | ") .. ")")
    duty, problems = StaffRules.duty(existing)
    check(duty.outfit == true and duty.endsWhenOutfitLost == true, "existing server: outfit on, losing it ends duty")
    check(#duty.outfits.male == 14 and #duty.outfits.female == 14 and #problems == 0, "existing server: both outfits complete")
    check(duty.outfits.female[3].shirt == 558 and duty.outfits.female[3].texture == 1, "existing server: shirt 558")
    check(StaffRules.defaultGarageSetting(existing) == "legion_square", "existing server: default garage legion_square")
end

-- ---- duty switches ----
local changed = settings("return { dutyOutfit = true, dutyEndsWhenOutfitLost = false, dutyFreezeNeeds = false,"
    .. " dutyOutfits = { male = { { shirt = 15 }, { hat = 'x' }, { shirt = 1, jacket = 2 } } } }")
check(#warnings == 0, "the duty keys are known to the loader (" .. table.concat(warnings, " | ") .. ")")
duty, problems = StaffRules.duty(changed)
check(duty.outfit == true and duty.endsWhenOutfitLost == false and duty.freezeNeeds == false, "config.lua sets the duty switches")
check(#duty.outfits.male == 1 and duty.outfits.male[1].shirt == 15 and duty.outfits.male[1].texture == 0,
    "a valid piece is kept, texture 0 by default")
check(#problems == 2, "two broken pieces are reported (got " .. #problems .. ")")
check(#duty.outfits.female == 0, "the female outfit keeps its default")
duty = StaffRules.duty(settings("return { dutyOutfit = true }"))
check(duty.endsWhenOutfitLost == true, "with an outfit, losing it ends duty by default")
check(StaffRules.duty(nil).freezeNeeds == true and StaffRules.duty(nil).outfit == false, "no settings: defaults")

-- ---- team chats ----
local own = settings([[return { teamchatRetentionDays = 30, teamChats = {
    { id = "team", label = "Team", command = "tc", permission = "teamchat" },
    { id = "support", label = "Support", command = "sc", permission = "teamchat", enabled = true },
    { id = "high_team", label = "High", command = "htc", permission = "highteamchat", enabled = false },
    { id = "Bad-ID", command = "bad", permission = "teamchat" },
    { id = "nope", command = "np", permission = "admin" },
    { id = "team", command = "tc2", permission = "teamchat" },
    { id = "other", command = "TC", permission = "guidechat" },
    { id = "a_very_long_chat_identifier", command = "long", permission = "teamchat" },
    { id = "nolabel", command = "nl", permission = "guidechat" },
} }]])
check(#warnings == 0, "team chat keys are known to the loader (" .. table.concat(warnings, " | ") .. ")")
chats, problems = StaffRules.teamChats(own)
check(#chats == 3, "valid and enabled chats only (got " .. #chats .. ")")
check(chats[1].id == "team" and chats[2].id == "support" and chats[3].id == "nolabel", "the configured order is kept")
check(chats[2].permission == "teamchat", "a further chat shares an existing right")
check(chats[3].label == "nolabel", "without a label the id is shown")
check(#problems == 5, "bad id, unknown right, repeated id, repeated command, too long id are reported (got " .. #problems .. ")")
check(StaffRules.chat(chats, "support") ~= nil and StaffRules.chat(chats, "high_team") == nil, "a switched-off chat is unknown")
check(StaffRules.retentionDays(own) == 30, "config.lua sets the retention")
check(StaffRules.retentionDays({ teamchatRetentionDays = 0 }) == 0, "0 keeps every message")
check(StaffRules.retentionDays({ teamchatRetentionDays = -1 }) == 7, "negative days keep 7")
check(StaffRules.retentionDays({ teamchatRetentionDays = 1.5 }) == 7, "fractions keep 7")
check(#StaffRules.teamChats(settings("return { teamChats = {} }")) == 0, "an empty list switches all chats off")

-- ---- default garage ----
local garages = { { name = "pier", type = "boat" }, { name = "square", type = "car" }, { name = "lot", type = "car" } }
check(StaffRules.defaultGarage("legion_square", garages, "car") == "legion_square", "the configured garage wins")
check(StaffRules.defaultGarage("", garages, "car") == "square", "empty: the first garage of the type")
check(StaffRules.defaultGarage("", garages, "boat") == "pier", "empty: the first boat garage for a boat")
check(StaffRules.defaultGarage("", garages, "air") == nil, "no garage of the type: none")
check(StaffRules.defaultGarageSetting({ defaultGarage = "  pier " }) == "pier", "the setting is trimmed")
check(StaffRules.defaultGarageSetting({ defaultGarage = 3 }) == "", "a wrong type means none")

-- ---- all IC rights ----
check(StaffRules.allRights("superadmin", { _allRights = false }) == false, "the panel's answer wins over the group name")
check(StaffRules.allRights("admin", { _allRights = true }) == true, "any group the panel names gets all rights")
check(StaffRules.allRights("superadmin", {}) == true, "an older panel without the flag: superadmin as before")
check(StaffRules.allRights("admin", {}) == false, "an older panel without the flag: other groups not")
check(StaffRules.allRights("char", { _allRights = true }) == false, "character sessions never")

if failures > 0 then
    print(("%d check(s) failed"):format(failures))
    os.exit(1)
end
print("staff_rules_test: all checks passed")
