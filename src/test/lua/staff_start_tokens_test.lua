-- Start of te_staff with players already in the game (te_staff/server/connect/character.lua): after `restart te_staff`
-- or `restart te_bridge` no te_bridge:characterLoaded comes any more, so the start pass sets up character ACEs and the
-- token (character or rank token) for every loaded character and clears a left-over duty state bag.
-- Start from the repository root: lua5.3 src/test/lua/staff_start_tokens_test.lua

local failures = 0
local function check(ok, what)
    if not ok then
        failures = failures + 1
        print("FAILED: " .. what)
    end
end

local timers, handlers, sent, charLogins, charAces, rankLookups, bags

-- players: [src] = { name, discord, character (nil = not loaded), admin rank, IC rights of the character }
local players

local function setup()
    timers, handlers, sent, charLogins, charAces, rankLookups, bags = {}, {}, {}, {}, {}, {}, {}
    players = {
        [1] = { name = "Admin", discord = "111", character = { id = "char1:aaa", slot = 1 }, rank = "admin" },
        [2] = { name = "IcCop", discord = "222", character = { id = "char1:bbb", slot = 1 }, ic = true },
        [3] = { name = "Player", discord = "333", character = { id = "char1:ccc", slot = 1 } },
        [4] = { name = "InMenu", discord = "444", character = nil, rank = "admin" },   -- still choosing a character
        [5] = { name = "NoDiscord", discord = nil, character = { id = "char1:eee", slot = 1 }, rank = "admin" },
    }
    bags = { [1] = { teStaffDuty = true }, [3] = {} , [2] = {}, [4] = {}, [5] = {} }

    Citizen = { SetTimeout = function(ms, fn) timers[#timers + 1] = { ms = ms, fn = fn } end }
    function AddEventHandler(name, fn) handlers[name] = fn end
    function GetPlayerName(src) return players[src] and players[src].name or nil end
    function GetPlayers()
        local list = {}
        for src in pairs(players) do list[#list + 1] = tostring(src) end
        table.sort(list)
        return list
    end
    function Player(src)
        local bag = bags[src]
        return { state = setmetatable({
            set = function(_, key, value) bag[key] = value end,
        }, { __index = bag }) }
    end
    dutyPlayers = {}
    function getDiscordId(src) return players[src] and players[src].discord end
    function debugPrint() end
    function consolePrint() end
    CHAR_RANK = "character"
    function CharSessionPermissions(cfg) return cfg.icPermissions or {} end
    function hasCharIcRights(cfg) return type(cfg) == "table" and cfg.icGroupName ~= nil end
    function applyCharPermissionsForPlayer(src, charId, cb)
        charAces[#charAces + 1] = { src = src, char = charId }
        cb(players[src].ic and { icGroupName = "LSPD", icPermissions = { kick = true } } or nil)
    end
    function LoadAdminRank(src, _, cb)
        rankLookups[#rankLookups + 1] = src
        cb(players[src].rank, players[src].rank and { all = true } or nil)
    end
    function GenerateAdminToken(src) return "token-" .. src end
    function TriggerClientEvent(name, src, data) sent[#sent + 1] = { name = name, src = src, data = data } end
    function ClearStaffHiddenModes() end
    function removeCharPermissionsForPlayer() end
    function IsDutyActive() return false end
    function TrollClearTarget() end
    function RestoreSpectateState() end
    function RevokeAdminSessions() end
    Bridge = {
        notifyCharLogin = function(_, data) charLogins[#charLogins + 1] = data end,
        notifyCharLogout = function() end,
        getCharacterSources = function()
            local list = {}
            for src, p in pairs(players) do if p.character then list[#list + 1] = src end end
            table.sort(list)
            return list
        end,
        getCharacter = function(_, src) return players[src] and players[src].character end,
    }
    dofile("te_staff/server/connect/character.lua")
end

local function runTimers()
    local list = timers
    timers = {}
    for _, t in ipairs(list) do t.fn() end
end

local function tokensFor(src)
    local list = {}
    for _, e in ipairs(sent) do
        if e.name == "te_staff:autoToken" and e.src == src then list[#list + 1] = e.data end
    end
    return list
end

-- start pass: one timer after a short settle
setup()
check(#timers == 1, "the start pass waits for one timer")
check(timers[1] and timers[1].ms >= 1000, "the start pass waits a moment after the start")
runTimers()

local admin = tokensFor(1)
check(#admin == 1 and admin[1].rank == "admin" and admin[1].token == "token-1", "the loaded admin gets a rank token")
local cop = tokensFor(2)
check(#cop == 1 and cop[1].rank == "character" and cop[1].permissions.kick == true,
    "a character with IC rights gets the character token")
check(#tokensFor(3) == 0, "a player without a rank gets no token")
check(#tokensFor(4) == 0, "a player without a loaded character is left out")
check(#tokensFor(5) == 0, "a player without Discord is left out")
check(#charAces == 3, "character ACEs set for every loaded character with Discord")
check(#charLogins == 0, "the start pass does not report the login to the panel again")
check(bags[1].teStaffDuty == nil, "a left-over duty state bag is cleared (duty is off after the start)")

-- an admin on duty in the new run keeps the bag
setup()
dutyPlayers["111"] = { playerId = 1 }
runTimers()
check(bags[1].teStaffDuty == true, "the bag of an admin on duty in this run stays")

-- player left between start and pass
setup()
local sources = Bridge.getCharacterSources
Bridge.getCharacterSources = function(self) local l = sources(self); players[1] = nil; return l end
runTimers()
check(#tokensFor(1) == 0, "a player gone meanwhile gets nothing")

-- the login itself still works as before: settle, then the same setup
setup()
runTimers()
sent = {}
handlers["te_bridge:characterLoaded"](1, players[1].character)
check(#charLogins == 1, "characterLoaded reports the login")
check(#timers == 1, "characterLoaded waits the login settle")
runTimers()
check(#tokensFor(1) == 1, "characterLoaded issues the token")

if failures > 0 then
    print(("%d check(s) failed"):format(failures))
    os.exit(1)
end
print("staff_start_tokens_test: all checks passed")
