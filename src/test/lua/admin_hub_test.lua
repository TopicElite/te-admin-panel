-- Language of the admin hub (te_bridge/client/admin.lua): Config.locale decides, the language of the player's game
-- never does, English is the fallback. Start from the repository root: lua5.3 src/test/lua/admin_hub_test.lua

local failures = 0
local function check(ok, what)
    if not ok then
        failures = failures + 1
        print("FAILED: " .. what)
    end
end

local messages, feed, events = {}, {}, {}
RegisterNetEvent = function(name, fn) events[name] = fn end
RegisterNUICallback = function() end
AddEventHandler = function() end
SetNuiFocus = function() end
SendNUIMessage = function(message) messages[#messages + 1] = message end
BeginTextCommandThefeedPost = function() end
EndTextCommandThefeedPostTicker = function() end
AddTextComponentSubstringPlayerName = function(text) feed[#feed + 1] = text end
GlobalState = {}
-- 2 = a German game client
GetCurrentLanguage = function() return 2 end
Config = {}
-- the page has loaded; what happens before that is in nui_ready_test.lua
TE = { nui = { open = function(message) SendNUIMessage(message) end, close = function() end } }
dofile("te_bridge/client/admin.lua")

local function hubLanguage(locale)
    Config.locale = locale
    messages = {}
    events["te_bridge:admin:hub"]({})
    check(messages[#messages].action == "hub:open", "the hub opens")
    return messages[#messages].lang
end

check(hubLanguage("en") == "en", "locale en stays English on a German game")
check(hubLanguage("de") == "de", "locale de")
check(hubLanguage("de-DE") == "de" and hubLanguage("DE") == "de", "region and case do not matter")
check(hubLanguage("fr") == "en", "a language without texts falls back to English")
check(hubLanguage("den") == "en", "only the language code counts")
check(hubLanguage(nil) == "en" and hubLanguage(false) == "en", "no setting: English")

Config.locale = "en"
events["te_bridge:admin:opened"](false)
Config.locale = "de"
events["te_bridge:admin:opened"](false)
events["te_bridge:admin:opened"](true)
check(#feed == 2 and feed[1]:find("not available", 1, true) and feed[2]:find("steht dir", 1, true),
    "the refusal uses the same language, a success says nothing")

if failures > 0 then
    print(failures .. " check(s) failed")
    os.exit(1)
end
print("admin hub: all checks passed")
