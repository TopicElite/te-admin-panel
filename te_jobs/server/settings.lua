-- Game rules changed in the panel (table te_jobs_settings). One row per setting of TeJobsRules.EDITABLE:
--   file_value   JSON, the value from config.default.lua + config.lua, written here at every start
--                (so the panel can show it)
--   panel_value  JSON, written by the panel; NULL = the file value counts
-- The panel writes panel_value straight into the game database. te_jobs reads the column at the
-- start and every POLL_MS afterwards, checks every value and lays the valid ones over Config
-- (server side only; the clients do not use these settings). A refused value is reported in the
-- console and the file value counts.
--
-- Exports: GetSettings(), GetJobTypes(), GetDefaultJob(). Event (server): te_jobs:settingsChanged(summary).

local POLL_MS = 10000

local fileConfig = TeJobsRules.copy(Config)
local loaded = false
local lastPanel = nil

local function decode(raw)
    if raw == nil then return nil end
    local ok, v = pcall(json.decode, raw)
    if ok then return v end
    return nil
end

--- Replaces the editable parts of the global Config in place (the other files hold no copies).
local function applyToConfig(effective)
    for key, value in pairs(effective) do Config[key] = value end
end

--- Panel values as table plus a signature of the raw rows (to notice a change). nil = not readable.
local function readPanelValues()
    local rows = MySQL.query.await('SELECT name, panel_value FROM te_jobs_settings WHERE panel_value IS NOT NULL ORDER BY name')
    if type(rows) ~= 'table' then return nil end
    local values, parts = {}, {}
    for _, r in ipairs(rows) do
        parts[#parts + 1] = tostring(r.name) .. '=' .. tostring(r.panel_value)
        local v = decode(r.panel_value)
        if v ~= nil then values[r.name] = v
        else print(('^3[te_jobs] setting %s from the panel is not valid JSON, the file value counts^0'):format(r.name)) end
    end
    return values, table.concat(parts, '\n')
end

local function refresh(reason)
    local panel, signature = readPanelValues()
    if panel == nil then return end
    if loaded and signature == lastPanel then return end
    lastPanel = signature

    local effective, refused = TeJobsRules.apply(fileConfig, panel)
    for _, text in ipairs(refused) do
        print(('^3[te_jobs] setting from the panel refused (%s), the file value counts^0'):format(text))
    end
    applyToConfig(effective)
    local wasLoaded = loaded
    loaded = true
    local summary = TeJobsRules.summary(Config)
    if wasLoaded then
        print(('[te_jobs] game rules changed in the panel (%s): faction bans %s'):format(reason,
            summary.factionBan.enabled and 'on' or 'off'))
    end
    TriggerEvent('te_jobs:settingsChanged', summary)
end

--- Writes the file values into te_jobs_settings, so the panel can show them next to its own.
local function writeFileValues()
    local queries = {}
    for key, value in pairs(TeJobsRules.fileValues(fileConfig)) do
        queries[#queries + 1] = {
            query = [[INSERT INTO te_jobs_settings (name, file_value) VALUES (?, ?)
                ON DUPLICATE KEY UPDATE file_value = VALUES(file_value)]],
            values = { key, json.encode(value) },
        }
    end
    MySQL.transaction.await(queries)
end

--- Database not readable: the file values count until the next poll succeeds.
local function useFileValues()
    applyToConfig((TeJobsRules.apply(fileConfig, {})))
    loaded = true
    print('^3[te_jobs] te_jobs_settings not readable, using config.lua^0')
end

CreateThread(function()
    TeJobs.AwaitSchema()
    writeFileValues()
    refresh('start')
    if not loaded then useFileValues() end
    while true do
        Wait(POLL_MS)
        refresh('poll')
    end
end)

function TeJobs.AwaitSettings()
    while not loaded do Wait(50) end
end

--- Translated names of the job types: { { name, label, groupLabel } } in the order of TeJobsRules.TYPES.
local function GetJobTypes()
    local out = {}
    for _, t in ipairs(TeJobsRules.TYPES) do
        out[#out + 1] = { name = t, label = L('type_' .. t), groupLabel = L('type_group_' .. t) }
    end
    return out
end

--- Text naming the job types a faction ban keeps a character out of, in the language of te_jobs.
--- nil when faction bans are switched off.
function TeJobs.FactionBanHint()
    if not TeJobsRules.banEnabled(Config) then return nil end
    local names = {}
    for _, t in ipairs(Config.factionBanTypes or {}) do names[#names + 1] = L('type_' .. t) end
    if #names == 0 then return L('faction_ban_hint_none') end
    return L('faction_ban_hint', table.concat(names, ', '))
end

--- { defaultJob, protectedJobs, factionBan = { enabled, types, maxDays, defaultDays, dismissOnSet, hint } }
local function GetSettings()
    TeJobs.AwaitSettings()
    local summary = TeJobsRules.summary(Config)
    summary.factionBan.hint = TeJobs.FactionBanHint()
    return summary
end

local function GetDefaultJob()
    TeJobs.AwaitSettings()
    return TeJobsRules.defaultJob(Config)
end

exports('GetSettings', GetSettings)
exports('GetJobTypes', GetJobTypes)
exports('GetDefaultJob', GetDefaultJob)
