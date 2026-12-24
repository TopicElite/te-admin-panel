-- Settings of te_bridge (server and client): config/config.default.lua with the operator's
-- config/config.lua merged in key by key; a list replaces the default list as a whole. Secrets never
-- come from here, see server/core/convars.lua.

local CONFIG_FOLDER = "config/"
-- Where the operator's file lived before config/. Only the server can still read it: it is not part
-- of `files` in fxmanifest.lua, so the clients use the defaults until it is moved.
local LEGACY_OVERRIDE = "config.lua"

local function warn(text, ...)
    print(("^3[te_bridge] " .. text .. "^0"):format(...))
end

--- Reads a settings file. nil when it does not exist, nil + error when it is broken.
local function readFile(resource, path)
    local source = LoadResourceFile(resource, path)
    if not source then return nil end
    -- empty environment: plain data, no functions or convars
    local chunk, err = load(source, ("@%s/%s"):format(resource, path), "t", {})
    if not chunk then return nil, err end
    local ok, result = pcall(chunk)
    if not ok then return nil, result end
    if type(result) ~= "table" then return nil, "must return a table" end
    return result
end

local function isList(t)
    return t[1] ~= nil
end

--- Whether the dotted setting name is one of the patterns in `whole` ("*" stands for any one key).
local function isWhole(whole, name)
    if not whole then return false end
    for _, pattern in ipairs(whole) do
        local expr = "^" .. pattern:gsub("[%^%$%(%)%%%.%[%]%+%-%?]", "%%%0"):gsub("%*", "[^.]+") .. "$"
        if name:find(expr) then return true end
    end
    return false
end

-- A table of the defaults is merged key by key. It is replaced as a whole when it or the override is a list,
-- when it is empty (it has no keys to check against) or when the resource names it in `whole` (a map the
-- operator fills with own keys, e.g. workshops by id).
local function merge(target, override, path, problems, whole)
    for key, value in pairs(override) do
        local name = path .. tostring(key)
        local current = target[key]
        if current == nil then
            problems[#problems + 1] = ("unknown setting %s"):format(name)
        elseif type(current) ~= type(value) then
            problems[#problems + 1] = ("%s must be a %s, keeping the default"):format(name, type(current))
        elseif type(value) == "table" and not isList(value) and not isList(current) and next(current) ~= nil
            and not isWhole(whole, name) then
            merge(current, value, name .. ".", problems, whole)
        else
            target[key] = value
        end
    end
end

local POSITION_KEYS = { "x", "y", "z", "w", "h", "heading" }

--- Turns whole numbers in every position ({ x, y, z, … }) of a settings table into floats, in place: natives read an
--- integer as a broken float (see imports/lib.lua). → value
function Config_floatPositions(value)
    if type(value) ~= "table" then return value end
    if tonumber(value.x) and tonumber(value.y) and tonumber(value.z) then
        for _, key in ipairs(POSITION_KEYS) do
            if math.type(value[key]) == "integer" then value[key] = value[key] + 0.0 end
        end
    end
    for _, entry in pairs(value) do Config_floatPositions(entry) end
    return value
end

--- Merges the override file `path` into `defaults`; false when it does not exist.
local function applyOverride(defaults, resource, path, whole)
    local override, err = readFile(resource, path)
    if err then
        warn("%s/%s is ignored: %s", resource, path, err)
        return true
    end
    if not override then return false end
    local problems = {}
    merge(defaults, override, "", problems, whole)
    for _, problem in ipairs(problems) do warn("%s/%s: %s", resource, path, problem) end
    return true
end

--- Defaults of <folder>config.default.lua with <folder>config.lua merged in. `whole`: optional list of
--- dotted names of maps the operator's file replaces as a whole instead of key by key ("*" = any one key).
function Config_load(resource, folder, whole)
    folder = folder or ""
    local defaults, err = readFile(resource, folder .. "config.default.lua")
    if not defaults then
        warn("%s/%sconfig.default.lua: %s", resource, folder, err or "missing")
        defaults = {}
    end
    applyOverride(defaults, resource, folder .. "config.lua", type(whole) == "table" and whole or nil)
    return Config_floatPositions(defaults)
end

--- The settings of te_bridge itself, with the operator's file from its old place as long as it is there.
local function loadOwnConfig()
    local resource = GetCurrentResourceName()
    local moved = LoadResourceFile(resource, CONFIG_FOLDER .. "config.lua") ~= nil
    local legacy = LoadResourceFile(resource, LEGACY_OVERRIDE) ~= nil
    if moved or not legacy then
        if moved and legacy and IsDuplicityVersion() then
            warn("%s/%s is ignored, %s%s is used; delete the old file", resource, LEGACY_OVERRIDE, CONFIG_FOLDER, "config.lua")
        end
        return Config_load(resource, CONFIG_FOLDER)
    end
    warn("%s/%s has moved to %sconfig.lua: move it, until then only the server reads it and the clients use the defaults",
        resource, LEGACY_OVERRIDE, CONFIG_FOLDER)
    local config = Config_load(resource, CONFIG_FOLDER)
    applyOverride(config, resource, LEGACY_OVERRIDE)
    return config
end

Config = loadOwnConfig()
Config.integrations = Config.integrations or {}
Config.Debug = Config.debug == true

--- Settings of another resource in the same layout (te_staff: loadConfig("te_staff", "config/")); `whole` as
--- in Config_load (te_mechanic: { "Workshops", "Services.*" }).
exports("loadConfig", function(resource, folder, whole)
    return Config_load(resource, folder, whole)
end)
