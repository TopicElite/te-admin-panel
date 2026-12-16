-- Settings. config.default.lua + optional config.lua, merged by te_bridge (export loadConfig). Without
-- te_bridge (not started yet) the defaults apply.

local function defaults()
    local source = LoadResourceFile(GetCurrentResourceName(), 'config.default.lua')
    local chunk = source and load(source, '@te_world/config.default.lua', 't', {})
    local ok, result = pcall(chunk or function() return {} end)
    return ok and type(result) == 'table' and result or {}
end

local ok, loaded = pcall(function() return exports.te_bridge:loadConfig(GetCurrentResourceName(), '') end)
Config = (ok and type(loaded) == 'table') and loaded or defaults()
-- Short language code like te_bridge: de-DE, en_US → de, en.
Config.locale = type(Config.locale) == "string" and Config.locale:lower():match("^%s*(%a%a)%f[%A]") or "en"
