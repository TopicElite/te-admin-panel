-- Character key format of te_bridge (server/framework/characterid.lua) outside of FiveM, the same cases as the
-- panel's CharacterIdFormatTest. Start from the repository root: lua5.3 src/test/lua/characterid_test.lua

local failures = 0
local function check(ok, what)
    if not ok then
        failures = failures + 1
        print("FAILED: " .. what)
    end
end

local realPrint = print
local warned = {}
print = function(msg) warned[#warned + 1] = msg end
Config = { characterIdFormat = "auto" }
dofile("te_bridge/server/framework/characterid.lua")

local HASH = "1a2b3c4d5e6f7a8b9c0d1a2b3c4d5e6f7a8b9c0d"

-- auto: slot from any "<letters><slot>:<hex>" key, every other key is slot 1
check(CharacterKey.slot("char2:" .. HASH) == 2, "auto: ESX multicharacter")
check(CharacterKey.slot("Char3-" .. HASH) == 3, "auto: own prefix and separator")
check(CharacterKey.slot(HASH) == 1, "auto: ESX without multicharacter is slot 1")
check(CharacterKey.slot("ABC12345") == 1, "auto: citizenid is slot 1")
check(CharacterKey.format() == "auto", "auto is reported as auto")

-- ESX default
CharacterKey.configure("char{slot}:{license}")
check(CharacterKey.slot("char4:" .. HASH) == 4, "ESX format: slot 4")
check(CharacterKey.slot("Char4-" .. HASH) == nil, "ESX format: other prefix does not fit")
check(CharacterKey.format() == "char{slot}:{license}", "format is reported")

-- own prefix with characters that are magic in Lua patterns
CharacterKey.configure("my.char{slot}-{license}")
check(CharacterKey.slot("my.char7-" .. HASH) == 7, "own prefix with a dot")
check(CharacterKey.slot("myxchar7-" .. HASH) == nil, "the dot is no wildcard")

-- ESX without multicharacter
CharacterKey.configure("{license}")
check(CharacterKey.slot(HASH) == 1, "license only: one character")
check(CharacterKey.slot("char1:" .. HASH) == nil, "license only: a slotted key does not fit")

-- QBCore / Qbox
CharacterKey.configure("{citizenid}")
check(CharacterKey.slot("ABC12345") == 1, "citizenid: slot 1 (qb.lua takes players.cid first)")

-- invalid formats fall back to auto with a warning
for _, bad in ipairs({ "{slot}{license}", "{slot}:x", "{license}{citizenid}", "{foo}", "a b{license}", "" }) do
    check(CharacterKey.compile(bad) == nil, "invalid: " .. bad)
end
local before = #warned
CharacterKey.configure("{slot}{license}")
check(#warned == before + 1 and CharacterKey.format() == "auto", "invalid setting warns and uses auto")

print = realPrint
if failures > 0 then
    print(("%d check(s) failed"):format(failures))
    os.exit(1)
end
print("all checks passed")
