-- The theme of the in-game UI (accent colour, font, corners, motion, glow, surface, logo, scale, currency, number
-- locale): defaults, validation and the merge of its sources. Pure Lua without natives, so the test loads it as is
-- (src/test/lua/uitheme_test.lua). server/panel/uitheme.lua fetches the sources and publishes the result as
-- GlobalState.teUiTheme; imports/lib.lua reads it in the other resources (TE.uiTheme, TE.onUiTheme).
--
-- Precedence per field: panel > Config.ui > default. There are no convars for the theme, because convars are kept for
-- secrets and connection data. An invalid value at any level is skipped with a warning, and the next level applies.

UiTheme = {}

UiTheme.DEFAULTS = {
    accent = "#9fb0c6",
    font = "fira",
    corners = "sharp",
    motion = "normal",
    glow = "off",
    surface = "opaque",
    logo = "",
    scale = 1,
    currency = "USD",
    numberLocale = "",
}

-- Field order for loops and messages (pairs has none).
UiTheme.FIELDS = { "accent", "font", "corners", "motion", "glow", "surface", "logo", "scale", "currency", "numberLocale" }

UiTheme.SCALE_MIN = 0.75
UiTheme.SCALE_MAX = 1.5
UiTheme.LOGO_FOLDER = "nui://te_bridge/ui/logo/"

local CHOICES = {
    font = { fira = true, ["dm-sans"] = true },
    corners = { sharp = true, rounded = true },
    motion = { normal = true, reduced = true, off = true },
    glow = { off = true, on = true },
    surface = { opaque = true, translucent = true },
}

local LOGO_EXTENSIONS = { png = true, jpg = true, jpeg = true, webp = true, svg = true }

--- A plain file name of the logo folder: letter or digit first, then letters, digits, ".", "_", "-", at most 64
--- characters before the extension. No slash, so no way out of the folder.
local function isLogoFile(v)
    local base, ext = v:match("^([A-Za-z0-9][A-Za-z0-9._%-]*)%.(%l+)$")
    return base ~= nil and #base <= 64 and LOGO_EXTENSIONS[ext] == true
end

local function isHttps(v)
    return v:match("^https://[^%s\"'()<>\\]+$") ~= nil and #v <= 2048
end

--- The normalized value of a field, nil when it is invalid or the field is unknown.
function UiTheme.validate(field, value)
    if field == "scale" then
        local n = tonumber(value)
        if type(value) ~= "number" and type(value) ~= "string" then return nil end
        if not n or n ~= n or n < UiTheme.SCALE_MIN or n > UiTheme.SCALE_MAX then return nil end
        return n
    end
    if type(value) ~= "string" then return nil end
    if field == "accent" then
        return value:match("^#%x%x%x%x%x%x$") and value:lower() or nil
    elseif CHOICES[field] then
        return CHOICES[field][value] and value or nil
    elseif field == "logo" then
        if value == "" or isHttps(value) or isLogoFile(value) then return value end
        return nil
    elseif field == "currency" then
        return value:match("^%u%u%u$") and value or nil
    elseif field == "numberLocale" then
        if value == "" or value:match("^%l%l%l?$") or value:match("^%l%l%l?%-%u%u$") then return value end
        return nil
    end
    return nil
end

--- The address the NUI loads: an https address as is, a file name inside te_bridge/ui/logo/, anything else "".
function UiTheme.resolveLogo(v)
    if type(v) ~= "string" or v == "" then return "" end
    if isHttps(v) then return v end
    if isLogoFile(v) then return UiTheme.LOGO_FOLDER .. v end
    return ""
end

local function describe(value)
    if type(value) == "string" then return ("%q"):format(value) end
    return tostring(value)
end

--- The full theme from the two sources (each a table or nil, nil field = not set there), highest first:
--- panel > config > defaults. Returns theme, warnings (one line per invalid value, in field order).
--- The logo of the result is resolved (UiTheme.resolveLogo).
function UiTheme.merge(panel, config)
    local levels = {
        { name = "panel", values = type(panel) == "table" and panel or {} },
        { name = "Config.ui", values = type(config) == "table" and config or {} },
    }
    local theme, warnings = {}, {}
    for _, field in ipairs(UiTheme.FIELDS) do
        local chosen = nil
        for _, level in ipairs(levels) do
            local raw = level.values[field]
            if raw ~= nil then
                local value = UiTheme.validate(field, raw)
                if value ~= nil then
                    chosen = value
                    break
                end
                warnings[#warnings + 1] = ("UI theme: %s.%s has an invalid value %s, ignored")
                    :format(level.name, field, describe(raw))
            end
        end
        if chosen == nil then chosen = UiTheme.DEFAULTS[field] end
        theme[field] = chosen
    end
    theme.logo = UiTheme.resolveLogo(theme.logo)
    return theme, warnings
end

--- Whether two themes have the same value in every field.
function UiTheme.equal(a, b)
    if type(a) ~= "table" or type(b) ~= "table" then return false end
    for _, field in ipairs(UiTheme.FIELDS) do
        if a[field] ~= b[field] then return false end
    end
    return true
end

--- Red, green, blue (0-255) of an accent "#rrggbb"; the default accent when the value is not one. For the natively
--- drawn fallbacks (DrawRect), which cannot read the CSS tokens of the NUI.
function UiTheme.rgb(accent)
    local hex = UiTheme.validate("accent", accent) or UiTheme.DEFAULTS.accent
    return tonumber(hex:sub(2, 3), 16), tonumber(hex:sub(4, 5), 16), tonumber(hex:sub(6, 7), 16)
end
