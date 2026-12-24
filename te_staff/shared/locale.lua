-- Texts of te_staff in German and English, on the server and in the client.
-- The texts live in locales/<code>.lua (Locale.add); the language is the setting `language` (Locale.choose). The server publishes it as GlobalState.teStaffLanguage, the client and the
-- NUI follow it. Plain Lua without natives, tested in src/test/lua/locale_test.lua.

Locale = Locale or {}

Locale.SUPPORTED = { de = true, en = true }
-- English unless the setting says otherwise.
Locale.DEFAULT  = 'en'
-- A key missing in the chosen language falls back to English, then to the key itself.
Locale.FALLBACK = 'en'

local texts = Locale.texts or {}
Locale.texts = texts
local current = Locale.DEFAULT

--- 'de' or 'en' for a language code ('DE', 'en-GB', ' de '), nil for anything else.
function Locale.normalize(code)
    if type(code) ~= 'string' then return nil end
    local short = code:lower():match('^%s*(%a%a)')
    if short and Locale.SUPPORTED[short] then return short end
    return nil
end

--- The language to use: the setting, anything unknown gives the default.
function Locale.choose(setting)
    return Locale.normalize(setting) or Locale.DEFAULT
end

--- Convars carry only secrets and connection data; the language is the setting alone. A value of the former
--- convar te_staff_language still set gives the warning printed once at the start, else nil.
function Locale.legacyConvarWarning(value)
    if type(value) ~= 'string' or value == '' then return nil end
    return ('convar te_staff_language (%s) is ignored: set language in te_staff/config/config.lua instead and'
        .. ' remove the line from server.cfg'):format(value:sub(1, 20))
end

function Locale.add(code, entries)
    texts[code] = texts[code] or {}
    for key, text in pairs(entries) do texts[code][key] = text end
end

function Locale.set(code)
    current = Locale.normalize(code) or Locale.DEFAULT
    return current
end

function Locale.current()
    return current
end

--- Replaces {name} with vars[name]; placeholders without a value stay as they are.
function Locale.format(text, vars)
    if not vars then return text end
    return (text:gsub('{([%w_%.]+)}', function(name)
        local value = vars[name]
        if value == nil then return nil end
        return tostring(value)
    end))
end

--- Text of a key in the current language (or `code`), with its placeholders filled.
function Locale.t(key, vars, code)
    local lang = Locale.normalize(code) or current
    local text = (texts[lang] and texts[lang][key])
        or (texts[Locale.FALLBACK] and texts[Locale.FALLBACK][key])
        or key
    return Locale.format(text, vars)
end

T = Locale.t

--- A command of te_staff through TE.command (te_bridge/imports/lib.lua): the English name always, the name of the
--- language from `command.<name>` on top, the chat help from `command.<name>.help` and `.param1` … ACE and key bindings stay on the English name. The language is the one at
--- registration (resource start); a later change of the language needs a restart of te_staff for the command names.
function Locale.command(name, def, handler)
    if type(def) == 'function' then def, handler = nil, def end
    def = def or {}
    def.key = 'command.' .. name
    def.localized = Locale.t(def.key)
    def.text = Locale.t
    def.lang = def.lang or current
    return TE.command(name, def, handler)
end
