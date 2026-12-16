-- Settings the panel may change, checks, effective values. Plain Lua without natives, so src/test/lua/teworld_rules_test.lua can load it outside FiveM.
-- server/settings.lua keeps the panel values in the table te_world_settings and applies them to Config;
-- the clients use the helpers for the marker colour and the ride time.
--
-- A setting comes from config.default.lua + config.lua (file value) and may be overridden in the
-- panel (panel value, wins). Only the keys in EDITABLE can be overridden.

TeWorldRules = {}

--- Population values of a new installation: the single-player game (100 %). Switches stay off.
TeWorldRules.FIRST_POPULATION = { peds = 100, traffic = 100, parked = 100, scenario = 100 }

local DEFAULT_RIDE = { baseMs = 300, perFloorMs = 500, passageMs = 150 }
local DEFAULT_MARKER = { 0, 182, 0, 140 }
local MAX_RIDE_MS = 10000

local function boolean(v)
    if type(v) ~= 'boolean' then return nil, 'bad_value' end
    return v
end

--- Settings the panel may change: path in Config → check (value → clean value | nil, reason).
TeWorldRules.EDITABLE = {
    ['population.enabled'] = boolean,
}

--- Names of EDITABLE in a fixed order.
function TeWorldRules.editableKeys()
    local keys = {}
    for k in pairs(TeWorldRules.EDITABLE) do keys[#keys + 1] = k end
    table.sort(keys)
    return keys
end

local function copy(v)
    if type(v) ~= 'table' then return v end
    local out = {}
    for k, x in pairs(v) do out[k] = copy(x) end
    return out
end
TeWorldRules.copy = copy

local function get(config, path)
    local node = config
    for part in path:gmatch('[^%.]+') do
        if type(node) ~= 'table' then return nil end
        node = node[part]
    end
    return node
end

local function set(config, path, value)
    local node, last = config, nil
    for part in path:gmatch('[^%.]+') do
        if last then
            if type(node[last]) ~= 'table' then node[last] = {} end
            node = node[last]
        end
        last = part
    end
    node[last] = value
end

--- Checks a value for `key`. → clean value | nil, reason ('unknown_setting', 'bad_value')
function TeWorldRules.check(key, value)
    local fn = TeWorldRules.EDITABLE[key]
    if not fn then return nil, 'unknown_setting' end
    return fn(value)
end

--- The editable values as they stand in `config` (file values for the table te_world_settings).
function TeWorldRules.fileValues(config)
    local out = {}
    for _, key in ipairs(TeWorldRules.editableKeys()) do out[key] = copy(get(config, key)) end
    return out
end

--- Effective settings: `fileConfig` with the valid `panelValues` ({ key = value }) laid over it.
--- Returns the new table and the list of panel values that were refused.
function TeWorldRules.apply(fileConfig, panelValues)
    local config = copy(fileConfig or {})
    local refused = {}
    for _, key in ipairs(TeWorldRules.editableKeys()) do
        local value = panelValues and panelValues[key]
        if value ~= nil then
            local clean, reason = TeWorldRules.check(key, value)
            if clean == nil then refused[#refused + 1] = ('%s: %s'):format(key, reason)
            else set(config, key, clean) end
        end
    end
    local population = type(config.population) == 'table' and config.population or {}
    config.population = population
    population.enabled = population.enabled == true
    return config, refused
end

function TeWorldRules.populationEnabled(config)
    return config ~= nil and type(config.population) == 'table' and config.population.enabled == true
end

--- Panel values te_world stores once when it creates te_world_settings. An installation that already
--- had te_world_population ran with population control before the switch existed and keeps it on.
function TeWorldRules.seedValues(populationTableExisted, settingsTableExisted)
    if populationTableExisted and not settingsTableExisted then
        return { ['population.enabled'] = true }
    end
    return {}
end

local function whole(v, min, max, default)
    local n = math.tointeger(tonumber(v))
    if not n or n < min or n > max then return default end
    return n
end

--- Milliseconds of black for a ride over `floors` floors (`direct` = passage).
function TeWorldRules.rideMs(config, floors, direct)
    local ride = config and type(config.elevatorRide) == 'table' and config.elevatorRide or {}
    if direct then return whole(ride.passageMs, 0, MAX_RIDE_MS, DEFAULT_RIDE.passageMs) end
    local base = whole(ride.baseMs, 0, MAX_RIDE_MS, DEFAULT_RIDE.baseMs)
    local per = whole(ride.perFloorMs, 0, MAX_RIDE_MS, DEFAULT_RIDE.perFloorMs)
    return base + math.abs(tonumber(floors) or 0) * per
end

--- Without a menu script: the next stop after `here` (1 … count, round) that `isAllowed(i)` lets the
--- player use; nil when there is none.
function TeWorldRules.nextStop(count, here, isAllowed)
    for step = 1, count - 1 do
        local i = (here - 1 + step) % count + 1
        if isAllowed(i) then return i end
    end
    return nil
end

--- Marker colour as r, g, b, a (each 0 to 255); the default for a broken value.
function TeWorldRules.markerColour(config)
    local c = config and config.markerColour
    if type(c) ~= 'table' then return table.unpack(DEFAULT_MARKER) end
    local out = {}
    for i = 1, 4 do
        out[i] = whole(c[i], 0, 255, nil)
        if out[i] == nil then return table.unpack(DEFAULT_MARKER) end
    end
    return table.unpack(out)
end

--- What the export GetSettings hands out.
function TeWorldRules.summary(config)
    return { population = { enabled = TeWorldRules.populationEnabled(config) } }
end
