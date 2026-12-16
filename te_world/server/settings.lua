-- Settings changed in the panel (table te_world_settings). One row per setting of TeWorldRules.EDITABLE:
--   file_value   JSON, the value from config.default.lua + config.lua, written here at every start
--                (so the panel can show it)
--   panel_value  JSON, written by the panel; NULL = the file value counts
-- The panel writes panel_value straight into the game database. te_world reads the column at the
-- start and every POLL_MS afterwards, checks every value and lays the valid ones over Config. A
-- refused value is reported in the console and the file value counts.
--
-- server/main.lua calls TeWorld.InitSettings once the tables stand (server/schema.lua).
-- Export: GetSettings(). Event (server): te_world:settingsChanged(summary).

TeWorld = TeWorld or {}

local POLL_MS = 10000

local fileConfig = TeWorldRules.copy(Config)
local loaded = false
local lastPanel = nil
local listeners = {}

local function decode(raw)
    if raw == nil then return nil end
    local ok, v = pcall(json.decode, raw)
    if ok then return v end
    return nil
end

--- Replaces the editable parts of the global Config in place.
local function applyToConfig(effective)
    for key, value in pairs(effective) do Config[key] = value end
end

--- Panel values as table plus a signature of the raw rows (to notice a change). nil = not readable.
local function readPanelValues()
    local rows = MySQL.query.await('SELECT name, panel_value FROM te_world_settings WHERE panel_value IS NOT NULL ORDER BY name')
    if type(rows) ~= 'table' then return nil end
    local values, parts = {}, {}
    for _, r in ipairs(rows) do
        parts[#parts + 1] = tostring(r.name) .. '=' .. tostring(r.panel_value)
        local v = decode(r.panel_value)
        if v ~= nil then values[r.name] = v
        else print(('^3[te_world] setting %s from the panel is not valid JSON, the file value counts^0'):format(r.name)) end
    end
    return values, table.concat(parts, '\n')
end

local function notifyListeners(summary)
    for _, fn in ipairs(listeners) do fn(summary) end
end

local function refresh(reason)
    local panel, signature = readPanelValues()
    if panel == nil then return end
    if loaded and signature == lastPanel then return end
    lastPanel = signature

    local effective, refused = TeWorldRules.apply(fileConfig, panel)
    for _, text in ipairs(refused) do
        print(('^3[te_world] setting from the panel refused (%s), the file value counts^0'):format(text))
    end
    applyToConfig(effective)
    local wasLoaded = loaded
    loaded = true
    local summary = TeWorldRules.summary(Config)
    if wasLoaded then
        print(('[te_world] settings changed in the panel (%s): population control %s'):format(reason,
            summary.population.enabled and 'on' or 'off'))
    end
    notifyListeners(summary)
    TriggerEvent('te_world:settingsChanged', summary)
end

--- Calls `fn(summary)` after the first load and after every change.
function TeWorld.OnSettings(fn)
    listeners[#listeners + 1] = fn
end

local function fileValueQueries()
    local queries = {}
    for key, value in pairs(TeWorldRules.fileValues(fileConfig)) do
        queries[#queries + 1] = {
            query = [[INSERT INTO te_world_settings (name, file_value) VALUES (?, ?)
                ON DUPLICATE KEY UPDATE file_value = VALUES(file_value)]],
            values = { key, json.encode(value) },
        }
    end
    return queries
end

--- `seed` ({ key = value }) becomes the panel value of rows that have none yet.
local function addSeedQueries(queries, seed)
    for key, value in pairs(seed or {}) do
        queries[#queries + 1] = {
            query = 'UPDATE te_world_settings SET panel_value = ?, updated_by = ? WHERE name = ? AND panel_value IS NULL',
            values = { json.encode(value), 'te_world:existing-installation', key },
        }
        print(('[te_world] existing installation: %s kept at %s (change it in the panel)'):format(key, tostring(value)))
    end
end

--- Database not readable: the file values count until the next poll succeeds.
local function useFileValues()
    applyToConfig((TeWorldRules.apply(fileConfig, {})))
    loaded = true
    print('^3[te_world] te_world_settings not readable, using config.lua^0')
    notifyListeners(TeWorldRules.summary(Config))
end

--- Writes the file values, stores `seed` as panel values of rows that are new, reads the panel values
--- and starts polling. Returns once the settings are loaded.
function TeWorld.InitSettings(seed)
    local queries = fileValueQueries()
    addSeedQueries(queries, seed)
    MySQL.transaction.await(queries)

    refresh('start')
    if not loaded then useFileValues() end
    CreateThread(function()
        while true do
            Wait(POLL_MS)
            refresh('poll')
        end
    end)
end

local function GetSettings()
    while not loaded do Wait(50) end
    return TeWorldRules.summary(Config)
end

exports('GetSettings', GetSettings)
