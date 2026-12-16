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

if failures > 0 then
    print(failures .. " check(s) failed")
    os.exit(1)
end
print("lib language: all checks passed")
