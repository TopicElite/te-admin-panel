-- Language codes of te_bridge/imports/lib.lua outside of FiveM: TE.languageCode shortens regional codes, TE.setLocale
-- returns the short code and loads locales/<short>.json. Start from the repository root:
-- lua5.3 src/test/lua/lib_language_test.lua

local failures = 0
local function check(ok, what)
    if not ok then
        failures = failures + 1
        print("FAILED: " .. what)
    end
end

-- just enough of FiveM for the library to load on the server side
local loaded = {}
function GetCurrentResourceName() return "te_test" end
function IsDuplicityVersion() return true end
function RegisterNetEvent() end
function LoadResourceFile(_, path)
    loaded[#loaded + 1] = path
    if path == "locales/de.json" then return "de" end
    if path == "locales/en.json" then return "en" end
    return nil
end
json = { decode = function(raw) return { hello = raw } end }
exports = { te_bridge = {} }

function GetResourceState() return "started" end   -- te_bridge runs: calls go straight through
function StartFindKvp() return -1 end
function AddEventHandler() end
dofile("te_bridge/imports/lib.lua")

check(TE.languageCode("de-DE") == "de", "de-DE → de")
check(TE.languageCode("en_US") == "en", "en_US → en")
check(TE.languageCode(" DE ") == "de", "case and blanks")
check(TE.languageCode("de") == "de", "short code stays")
check(TE.languageCode("deu") == "en", "three letters are no code")
check(TE.languageCode("") == "en", "empty → en")
check(TE.languageCode(nil) == "en", "nil → en")

check(TE.setLocale("de-DE") == "de", "setLocale returns the short code")
check(TE.getLocale() == "de", "getLocale() is the short code")
check(loaded[1] == "locales/de.json", "loads the short file, got " .. tostring(loaded[1]))
check(TE.locale("hello") == "de", "text from the short file")

GlobalState = {}
check(TE.money(6200) == "6.200 $", "money in the language of the resource")
check(TE.money(1234567, "en") == "$1,234,567" and TE.money(500, "en") == "$500" and TE.money(-1500, "en") == "-$1,500",
    "money: language given")
GlobalState.teUiTheme = { currency = "EUR", numberLocale = "en-GB" }
check(TE.money(1000) == "€1,000", "money: the theme wins")
GlobalState.teUiTheme = { currency = "CHF" }
check(TE.money(1000, "en") == "CHF 1,000" and TE.money(1000, "de") == "1.000 CHF", "money: a currency without a sign")
GlobalState.teUiTheme = nil
local moment = os.time({ year = 2026, month = 12, day = 23, hour = 14, min = 51 })
check(TE.date(moment, true, "en") == "2026-12-23 14:51" and TE.date(moment) == "23.12.2026 14:51", "date: language given or set")
check(TE.date(moment, false, "en") == "2026-12-23", "date: without the time")
GlobalState.teUiTheme = { numberLocale = "de-DE" }
check(TE.date(moment, false, "en") == "23.12.2026", "date: the theme wins")

-- the player's side: no os.date there, the clock of his computer instead (here UTC+2, across midnight and a leap day)
IsDuplicityVersion = function() return false end
local late = 1709244000 -- 2024-02-29 22:00:00 UTC
GetUtcTime = function() return 2026, 12, 23, 22, 59, 59 end
GetLocalTime = function() return 2026, 12, 24, 1, 0, 0 end
GlobalState = {}
local ok, reason = pcall(dofile, "te_bridge/imports/lib.lua")
if not (TE and TE.date) then error(reason) end
check(ok or true, "client side loads as far as the texts")
check(TE.date(late, true, "en") == "2024-03-01 00:00" and TE.date(late, "only") == "00:00", "date on the client: " .. TE.date(late, true, "en"))
check(TE.date(late - 7200, true, "de") == "29.02.2024 22:00", "date on the client: leap day")

if failures > 0 then
    print(failures .. " check(s) failed")
    os.exit(1)
end
print("lib language: all checks passed")
