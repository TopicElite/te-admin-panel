-- Texts of te_staff outside of FiveM (te_staff/shared/locale.lua, te_staff/locales/*.lua): language choice, fallback,
-- placeholders, and both languages with the same keys. Start from the repository root:
-- lua5.3 src/test/lua/locale_test.lua

local failures = 0
local function check(ok, what)
    if not ok then
        failures = failures + 1
        print("FAILED: " .. what)
    end
end

dofile("te_staff/shared/locale.lua")
dofile("te_staff/locales/de.lua")
dofile("te_staff/locales/en.lua")

-- language choice: the convar wins, anything unknown gives English
check(Locale.choose(nil) == "en", "default is English")
check(Locale.choose("en") == "en", "setting en")
check(Locale.choose("de", "en") == "de", "the setting alone counts, the former convar is ignored")
check(Locale.choose("fr") == "en", "unknown setting gives the default")
check(Locale.choose(" EN-gb ") == "en", "code with region and case")
check(Locale.legacyConvarWarning("") == nil and Locale.legacyConvarWarning(nil) == nil, "no former convar, no warning")
local legacy = Locale.legacyConvarWarning("de")
check(legacy and legacy:find("te_staff_language (de) is ignored", 1, true) and legacy:find("config.lua", 1, true),
    "former convar set: one warning naming the setting")
check(Locale.normalize(42) == nil, "no string, no language")

-- placeholders, filled when given, kept when missing
check(Locale.format("a {x} b {y}", { x = 1 }) == "a 1 b {y}", "missing placeholder stays")
check(Locale.format("{a.b}", { ["a.b"] = "ok" }) == "ok", "placeholder with a dot")
check(Locale.format("100%", {}) == "100%", "a percent sign is no pattern")

Locale.set("de")
check(T("menu.player_not_found") == "Spieler nicht gefunden.", "German text")
check(T("menu.kicked_count", { count = 3 }) == "3 Spieler gekickt.", "German text with a value")
check(T("menu.player_not_found", nil, "en") == "Player not found.", "explicit language")
Locale.set("en")
check(T("menu.player_not_found") == "Player not found.", "English text")
check(Locale.set("xx") == "en", "unknown language falls back to English")

-- a key only in English is shown in English, an unknown key as itself
Locale.add("en", { ["test.only_en"] = "only English" })
Locale.set("de")
check(T("test.only_en") == "only English", "fallback to English")
check(T("test.unknown") == "test.unknown", "unknown key as itself")

-- both languages carry every key, and no text is empty
local de, en = Locale.texts.de, Locale.texts.en
en["test.only_en"] = nil
for key, text in pairs(de) do
    check(en[key] ~= nil, "English text for " .. key)
    check(text ~= "", "German text not empty: " .. key)
end
for key, text in pairs(en) do
    check(de[key] ~= nil, "German text for " .. key)
    check(text ~= "", "English text not empty: " .. key)
end
-- the same placeholders in both languages
for key, text in pairs(de) do
    local function names(t)
        local list = {}
        for name in tostring(t):gmatch("{([%w_%.]+)}") do list[#list + 1] = name end
        table.sort(list)
        return table.concat(list, ",")
    end
    if en[key] then check(names(text) == names(en[key]), "same placeholders: " .. key) end
end

if failures > 0 then
    print(failures .. " check(s) failed")
    os.exit(1)
end
print("locale_test: all checks passed")
