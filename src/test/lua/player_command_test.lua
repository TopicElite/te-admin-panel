-- Player commands of te_staff (te_staff/server/core/log.lua, RegisterPlayerCommand → TE.command of
-- te_bridge/imports/lib.lua) outside of FiveM: English name plus the name of the language, and the whole rest of the
-- line arrives as one text (with ox_lib, `/report Two words` must not arrive as "Two").
-- Start from the repository root: lua5.3 src/test/lua/player_command_test.lua

local failures = 0
local function check(ok, what)
    if not ok then
        failures = failures + 1
        print("FAILED: " .. what)
    end
end

local fx = dofile("src/test/lua/fx_aces.lua")   -- RegisterCommand and ACEs like FXServer
fx.install(_G)
local commands, reported = fx.commands, nil
exports = { te_bridge = { reportCommandHelp = function(_, name, names, help, params)
    reported = { name = name, names = names, help = help, params = params }
end } }
json = { decode = function(raw) return raw end }
GetCurrentResourceName = function() return "te_staff" end
IsDuplicityVersion = function() return true end
LoadResourceFile = function() return nil end
RegisterNetEvent, AddEventHandler = function() end, function() end
TriggerClientEvent = function() end
Config = {}
CreateThread = function() end
Citizen = { CreateThread = function() end, SetTimeout = function() end }
local realPrint = print
print = function() end

function GetResourceState() return "started" end   -- te_bridge runs: calls go straight through
function StartFindKvp() return -1 end
dofile("te_bridge/imports/lib.lua")
dofile("te_staff/shared/locale.lua")
dofile("te_staff/locales/de.lua")
dofile("te_staff/locales/en.lua")
Locale.set("de")
dofile("te_staff/server/core/log.lua")
print = realPrint

local received
RegisterPlayerCommand("report", "help", "topic", "topic help", function(src, text) received = { src, text } end)

check(commands.report ~= nil, "English name registered")
check(commands.melden ~= nil, "German name registered (command.report)")
check(commands.report and commands.report.restricted == false, "open to every player")
check(reported and #reported.names == 2 and reported.help == "help" and reported.params[1].name == "topic",
    "the chat gets the description and the parameter for both names")

Bridge.getCharacterId = function(_, src) return src == 3 and "ABC12345" or nil end
commands.report.fn(3, { "Two", "words" }, "report Two words")
check(received and received[1] == 3 and received[2] == "Two words", "the rest of the line is one text (got "
    .. tostring(received and received[2]) .. ")")
received = nil
commands.melden.fn(3, { "AB", "123" }, "/melden  AB 123 ")
check(received and received[2] == "AB 123", "the German name hands over the rest of the line as well")
received = nil
commands.report.fn(3, {}, "report")
check(received and received[1] == 3 and received[2] == nil, "no text gives nil")
received = nil
commands.report.fn(4, { "no", "character" }, "report no character")
check(received == nil, "players without a loaded character are ignored")
received = nil
commands.report.fn(0, { "console" }, "report console")
check(received == nil, "the console is ignored")

if failures > 0 then
    print(("%d check(s) failed"):format(failures))
    os.exit(1)
end
print("player_command_test: all checks passed")
