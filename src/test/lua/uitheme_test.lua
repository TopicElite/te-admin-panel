-- Theme of the in-game UI outside of FiveM: te_bridge/shared/uitheme.lua (defaults, validation, precedence panel >
-- Config.ui > default, logo addresses) and TE.uiTheme / TE.onUiTheme of te_bridge/imports/lib.lua over a stub
-- of GlobalState and AddStateBagChangeHandler. Start from the repository root: lua5.3 src/test/lua/uitheme_test.lua

local failures = 0
local function check(ok, what)
    if not ok then
        failures = failures + 1
        print("FAILED: " .. what)
    end
end

dofile("te_bridge/shared/uitheme.lua")

-- ---- defaults ----
local theme, warnings = UiTheme.merge(nil, nil, nil)
check(#warnings == 0, "no sources, no warnings")
for _, field in ipairs(UiTheme.FIELDS) do
    check(theme[field] == UiTheme.DEFAULTS[field], "default of " .. field)
end
check(theme.accent == "#9fb0c6" and theme.font == "fira" and theme.scale == 1 and theme.currency == "USD",
    "documented defaults")
local count = 0
for _ in pairs(UiTheme.DEFAULTS) do count = count + 1 end
check(count == #UiTheme.FIELDS, "every default has a field and the other way round")
for _, field in ipairs(UiTheme.FIELDS) do
    check(UiTheme.validate(field, UiTheme.DEFAULTS[field]) == UiTheme.DEFAULTS[field], "default of " .. field .. " is valid")
end
check(UiTheme.CONVARS == nil and UiTheme.readConvars == nil, "no convars for the theme")

-- ---- precedence per field ----
local panel = { accent = "#111111", font = "dm-sans" }
local config = { accent = "#333333", corners = "rounded", motion = "reduced", font = "fira" }
theme = UiTheme.merge(panel, config)
check(theme.accent == "#111111", "panel wins over config")
check(theme.font == "dm-sans", "panel wins for font")
check(theme.corners == "rounded" and theme.motion == "reduced", "config wins over the default")
check(theme.glow == "off", "default when no level sets it")

-- ---- invalid values fall through to the next level ----
theme, warnings = UiTheme.merge(
    { accent = "red", font = "comic", scale = 3, currency = "usd", logo = "http://x/y.png" },
    { accent = "#56B530", currency = "EUR", scale = "1.25", logo = "../a.png", glow = "bright" })
check(theme.accent == "#56b530", "bad panel colour skipped, config accent lowercased")
check(theme.font == "fira", "unknown font → default")
check(theme.scale == 1.25, "scale 3 out of range, the config string 1.25 applies as a number")
check(theme.currency == "EUR", "lower-case currency skipped")
check(theme.logo == "", "http and ../ logos skipped, no logo")
check(theme.glow == "off", "invalid config value → default")
check(#warnings == 7, "one warning per invalid value, got " .. #warnings)
local joined = table.concat(warnings, "\n")
check(joined:find("panel.accent", 1, true) and joined:find("Config.ui.glow", 1, true), "warnings name level and field")
check(joined:find('"red"', 1, true) ~= nil, "warning quotes the value")

-- ---- validate ----
check(UiTheme.validate("accent", "#ABCDEF") == "#abcdef", "accent lowercased")
check(UiTheme.validate("accent", "abcdef") == nil and UiTheme.validate("accent", "#abcdeg") == nil, "accent format")
check(UiTheme.validate("scale", 0.75) == 0.75 and UiTheme.validate("scale", 1.5) == 1.5, "scale bounds included")
check(UiTheme.validate("scale", 0.7) == nil and UiTheme.validate("scale", "x") == nil
    and UiTheme.validate("scale", true) == nil, "scale out of range or no number")
check(UiTheme.validate("motion", "off") == "off" and UiTheme.validate("motion", "fast") == nil, "motion values")
check(UiTheme.validate("glow", "on") == "on" and UiTheme.validate("surface", "translucent") == "translucent", "enums")
check(UiTheme.validate("numberLocale", "de-DE") == "de-DE" and UiTheme.validate("numberLocale", "") == ""
    and UiTheme.validate("numberLocale", "de") == "de", "number locales")
check(UiTheme.validate("numberLocale", "de_DE") == nil and UiTheme.validate("numberLocale", "DE-de") == nil,
    "bad number locales")
check(UiTheme.validate("currency", "EURO") == nil, "currency has three letters")
check(UiTheme.validate("logo", "") == "", "no logo is valid")
check(UiTheme.validate("logo", "a/b.png") == nil and UiTheme.validate("logo", "logo.gif") == nil
    and UiTheme.validate("logo", "logo.PNG") == nil, "logo: no folders, known lower-case extensions")
check(UiTheme.validate("logo", ("a"):rep(64) .. ".png") ~= nil and UiTheme.validate("logo", ("a"):rep(65) .. ".png") == nil,
    "logo name at most 64 characters before the extension")
check(UiTheme.validate("unknown", "x") == nil, "unknown field")

-- ---- logo ----
check(UiTheme.resolveLogo("https://cdn.example.org/logo.svg") == "https://cdn.example.org/logo.svg", "https stays")
check(UiTheme.resolveLogo("my-logo_2.webp") == "nui://te_bridge/ui/logo/my-logo_2.webp", "file name → nui address")
check(UiTheme.resolveLogo("") == "" and UiTheme.resolveLogo(nil) == "", "none stays none")
check(UiTheme.resolveLogo("http://x/y.png") == "" and UiTheme.resolveLogo("../a.png") == "", "anything else → none")
check(UiTheme.merge(nil, { logo = "brand.png" }).logo == "nui://te_bridge/ui/logo/brand.png", "file name resolved")
check(UiTheme.merge({ logo = "" }, { logo = "brand.png" }).logo == "", "panel can clear the logo")

check(UiTheme.equal(UiTheme.merge(), UiTheme.merge({}, {})), "equal themes")
check(not UiTheme.equal(UiTheme.merge(), UiTheme.merge({ glow = "on" })), "a changed field is a change")
check(not UiTheme.equal(nil, UiTheme.merge()), "no theme yet is a change")

-- ---- TE.uiTheme / TE.onUiTheme (imports/lib.lua, server side) ----
function GetCurrentResourceName() return "some_resource" end
function IsDuplicityVersion() return true end
function RegisterNetEvent() end
function AddEventHandler() end
function GetResourceMetadata() return nil end
exports = setmetatable({ te_bridge = {} }, { __call = function() end })
GlobalState = {}
local handlers = {}
function AddStateBagChangeHandler(key, bag, fn) handlers[#handlers + 1] = { key = key, bag = bag, fn = fn } end
function GetResourceState() return "started" end   -- te_bridge runs: calls go straight through
function StartFindKvp() return -1 end
dofile("te_bridge/imports/lib.lua")

local t = TE.uiTheme()
check(t.accent == "#9fb0c6" and t.scale == 1 and t.numberLocale == "", "defaults while the state is unset")
for _, field in ipairs(UiTheme.FIELDS) do
    check(t[field] == UiTheme.DEFAULTS[field], "lib.lua default of " .. field .. " equals UiTheme.DEFAULTS")
end
GlobalState.teUiTheme = UiTheme.merge({ accent = "#56b530" })
t = TE.uiTheme()
check(t.accent == "#56b530", "reads GlobalState.teUiTheme")
t.accent = "#000000"
check(GlobalState.teUiTheme.accent == "#56b530", "a copy: changing it changes nothing")

check(#handlers == 0, "no state bag handler before TE.onUiTheme")
local got = {}
TE.onUiTheme(function(theme) got[#got + 1] = theme end)
TE.onUiTheme(function() error("broken listener") end)
TE.onUiTheme(function(theme) got[#got + 1] = theme end)
local read = {}
TE.onUiTheme(function() read[#read + 1] = TE.uiTheme() end)
check(#handlers == 1 and handlers[1].key == "teUiTheme" and handlers[1].bag == "global", "one handler on the global bag")
local printed = {}
local realPrint = print
print = function(text) printed[#printed + 1] = text end   -- luacheck: ignore 121
handlers[1].fn("global", "teUiTheme", { accent = "#123456", font = "dm-sans" })
check(#got == 2 and got[1].accent == "#123456" and got[1].scale == 1, "listeners get the new value with defaults")
check(got[1] ~= got[2], "each listener gets its own copy")
handlers[1].fn("global", "teUiTheme", nil)
print = realPrint   -- luacheck: ignore 121
check(read[1].accent == "#123456" and read[2].accent == "#9fb0c6",
    "TE.uiTheme in a listener is the new theme, although GlobalState still holds the old one")
check(TE.uiTheme().accent == "#56b530", "afterwards GlobalState counts again")
check(got[3].accent == "#9fb0c6", "cleared state → defaults")
check(#printed == 2 and printed[1]:find("broken listener", 1, true), "a failing listener is reported, the others still run")

-- ---- rgb for the natively drawn fallbacks ----
do
    local r, g, b = UiTheme.rgb("#56B530")
    check(r == 86 and g == 181 and b == 48, "rgb of an accent")
    r, g, b = UiTheme.rgb(nil)
    check(r == 159 and g == 176 and b == 198, "rgb of nothing = default accent")
    r, g, b = UiTheme.rgb("red")
    check(r == 159 and g == 176 and b == 198, "rgb of an invalid accent = default accent")
end

if failures > 0 then
    print(("%d check(s) failed"):format(failures))
    os.exit(1)
end
print("all checks passed")
