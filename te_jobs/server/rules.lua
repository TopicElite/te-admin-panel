-- Game rules of te_jobs: which settings the panel may change, checks, effective values.
-- Plain Lua without natives, so src/test/lua/tejobs_rules_test.lua can load it outside FiveM.
-- server/settings.lua keeps the values in the table te_jobs_settings and applies them to Config.
--
-- A setting comes from config.default.lua + config.lua (file value) and may be overridden in the
-- panel or in the admin UI of te_jobs (panel value, wins). Only the keys in EDITABLE can be overridden.

TeJobsRules = {}

--- Job types in the order the panel and te_staff show them.
TeJobsRules.TYPES = { 'legal', 'state', 'crime' }

local KNOWN_TYPE = {}
for _, t in ipairs(TeJobsRules.TYPES) do KNOWN_TYPE[t] = true end

TeJobsRules.MAX_BAN_DAYS = 3650
TeJobsRules.FALLBACK_JOB = 'unemployed'
-- Size of a new stash: bounds and the value without a setting (the same as server/points.lua checks).
TeJobsRules.STASH_SLOTS = { min = 1, max = 500, default = 50 }
TeJobsRules.STASH_WEIGHT = { min = 1000, max = 1000000000, default = 100000 }

local JOB_NAME = '^[%w_%-]+$'

local function integer(min, max)
    return function(v)
        local n = math.tointeger(tonumber(v))
        if not n or n < min or n > max then return nil, 'bad_value' end
        return n
    end
end

local function boolean(v)
    if type(v) ~= 'boolean' then return nil, 'bad_value' end
    return v
end

local function types(v)
    if type(v) ~= 'table' then return nil, 'bad_value' end
    local out, seen = {}, {}
    for _, t in ipairs(v) do
        if not KNOWN_TYPE[t] then return nil, 'bad_type' end
        if not seen[t] then out[#out + 1] = t; seen[t] = true end
    end
    return out
end

local function jobName(v)
    if type(v) ~= 'string' or #v > 50 or not v:match(JOB_NAME) then return nil, 'bad_value' end
    return v
end

--- Settings the panel may change: path in Config → check (value → clean value | nil, reason).
TeJobsRules.EDITABLE = {
    ['factionBan.enabled']      = boolean,
    ['factionBan.maxDays']      = integer(1, TeJobsRules.MAX_BAN_DAYS),
    ['factionBan.defaultDays']  = integer(1, TeJobsRules.MAX_BAN_DAYS),
    ['factionBan.dismissOnSet'] = boolean,
    ['factionBanTypes']         = types,
    ['defaultJob']              = jobName,
    ['stash.slots']             = integer(TeJobsRules.STASH_SLOTS.min, TeJobsRules.STASH_SLOTS.max),
    ['stash.maxWeight']         = integer(TeJobsRules.STASH_WEIGHT.min, TeJobsRules.STASH_WEIGHT.max),
}

--- Names of EDITABLE in a fixed order.
function TeJobsRules.editableKeys()
    local keys = {}
    for k in pairs(TeJobsRules.EDITABLE) do keys[#keys + 1] = k end
    table.sort(keys)
    return keys
end

local function copy(v)
    if type(v) ~= 'table' then return v end
    local out = {}
    for k, x in pairs(v) do out[k] = copy(x) end
    return out
end
TeJobsRules.copy = copy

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

--- Checks a value for `key`. → clean value | nil, reason ('unknown_setting', 'bad_value', 'bad_type')
function TeJobsRules.check(key, value)
    local fn = TeJobsRules.EDITABLE[key]
    if not fn then return nil, 'unknown_setting' end
    return fn(value)
end

--- The editable values as they stand in `config` (file values for the table te_jobs_settings).
function TeJobsRules.fileValues(config)
    local out = {}
    for _, key in ipairs(TeJobsRules.editableKeys()) do out[key] = copy(get(config, key)) end
    return out
end

--- Effective settings: `fileConfig` with the valid `panelValues` ({ key = value }) laid over it, then
--- made consistent. Returns the new table and the list of panel values that were refused.
function TeJobsRules.apply(fileConfig, panelValues)
    local config = copy(fileConfig or {})
    local refused = {}
    for _, key in ipairs(TeJobsRules.editableKeys()) do
        local value = panelValues and panelValues[key]
        if value ~= nil then
            local clean, reason = TeJobsRules.check(key, value)
            if clean == nil then refused[#refused + 1] = ('%s: %s'):format(key, reason)
            else set(config, key, clean) end
        end
    end

    local ban = type(config.factionBan) == 'table' and config.factionBan or {}
    config.factionBan = ban
    if type(ban.enabled) ~= 'boolean' then ban.enabled = true end
    ban.maxDays = math.tointeger(tonumber(ban.maxDays)) or 365
    if ban.maxDays < 1 then ban.maxDays = 1 elseif ban.maxDays > TeJobsRules.MAX_BAN_DAYS then ban.maxDays = TeJobsRules.MAX_BAN_DAYS end
    ban.defaultDays = math.tointeger(tonumber(ban.defaultDays)) or 5
    if ban.defaultDays < 1 then ban.defaultDays = 1 elseif ban.defaultDays > ban.maxDays then ban.defaultDays = ban.maxDays end
    ban.dismissOnSet = ban.dismissOnSet == true
    config.factionBanTypes = types(config.factionBanTypes) or {}
    config.protectedJobs = type(config.protectedJobs) == 'table' and config.protectedJobs or {}
    if jobName(config.defaultJob) == nil then
        config.defaultJob = jobName(config.protectedJobs[1]) or TeJobsRules.FALLBACK_JOB
    end
    local stash = type(config.stash) == 'table' and config.stash or {}
    config.stash = stash
    stash.slots = integer(TeJobsRules.STASH_SLOTS.min, TeJobsRules.STASH_SLOTS.max)(stash.slots) or TeJobsRules.STASH_SLOTS.default
    stash.maxWeight = integer(TeJobsRules.STASH_WEIGHT.min, TeJobsRules.STASH_WEIGHT.max)(stash.maxWeight) or TeJobsRules.STASH_WEIGHT.default
    return config, refused
end

--- Checks all rules sent together. → { [key] = clean value } | nil, reason ('bad_data', 'bad_rule:<key>',
--- 'bad_default_days'). Stricter than apply: whoever types a value gets told, instead of te_jobs lowering it later.
function TeJobsRules.checkAll(values)
    if type(values) ~= 'table' then return nil, 'bad_data' end
    local clean = {}
    for _, key in ipairs(TeJobsRules.editableKeys()) do
        local value = TeJobsRules.check(key, values[key])
        if value == nil then return nil, ('bad_rule:%s'):format(key) end
        clean[key] = value
    end
    if clean['factionBan.defaultDays'] > clean['factionBan.maxDays'] then return nil, 'bad_default_days' end
    return clean
end

--- Equal values; lists (job types) without regard to their order.
local function same(a, b)
    if type(a) ~= 'table' or type(b) ~= 'table' then return a == b end
    if #a ~= #b then return false end
    local seen = {}
    for _, v in ipairs(a) do seen[v] = true end
    for _, v in ipairs(b) do if not seen[v] then return false end end
    return true
end

--- What to store per key: { value = v }, or { file = true } for a value equal to the file, so nothing of its own is
--- stored and a later change in config.lua counts. The panel does the same.
function TeJobsRules.overrides(fileConfig, clean)
    local out = {}
    for key, value in pairs(clean) do
        out[key] = same(get(fileConfig, key), value) and { file = true } or { value = value }
    end
    return out
end

--- Size of a new stash without own values: slots, maxWeight.
function TeJobsRules.stashDefaults(config)
    local stash = config and type(config.stash) == 'table' and config.stash or {}
    return stash.slots or TeJobsRules.STASH_SLOTS.default, stash.maxWeight or TeJobsRules.STASH_WEIGHT.default
end

--- Job a character falls back to.
function TeJobsRules.defaultJob(config)
    return (config and jobName(config.defaultJob)) or TeJobsRules.FALLBACK_JOB
end

--- The job cannot be deleted (defaultJob or protectedJobs).
function TeJobsRules.isProtected(config, name)
    if name == TeJobsRules.defaultJob(config) then return true end
    for _, n in ipairs(config and config.protectedJobs or {}) do if n == name then return true end end
    return false
end

function TeJobsRules.banEnabled(config)
    return not (config and type(config.factionBan) == 'table' and config.factionBan.enabled == false)
end

--- A faction ban keeps characters out of jobs of this type (switched on and type listed).
function TeJobsRules.isFactionType(config, jobType)
    if not TeJobsRules.banEnabled(config) then return false end
    for _, t in ipairs(config and config.factionBanTypes or {}) do if t == jobType then return true end end
    return false
end

function TeJobsRules.isKnownType(jobType)
    return KNOWN_TYPE[jobType] == true
end

--- Duration of a new ban. → whole days | nil, 'faction_ban_off' | 'bad_days'
function TeJobsRules.checkDays(config, days)
    if not TeJobsRules.banEnabled(config) then return nil, 'faction_ban_off' end
    days = math.tointeger(tonumber(days))
    local max = (config and config.factionBan and config.factionBan.maxDays) or 365
    if not days or days < 1 or days > max then return nil, 'bad_days' end
    return days
end

--- What the exports hand out (te_staff, other scripts).
function TeJobsRules.summary(config)
    local ban = config and config.factionBan or {}
    local slots, maxWeight = TeJobsRules.stashDefaults(config)
    return {
        defaultJob = TeJobsRules.defaultJob(config),
        stash = { slots = slots, maxWeight = maxWeight },
        protectedJobs = copy(config and config.protectedJobs or {}),
        factionBan = {
            enabled = TeJobsRules.banEnabled(config),
            types = copy(config and config.factionBanTypes or {}),
            maxDays = ban.maxDays or 365,
            defaultDays = ban.defaultDays or 5,
            dismissOnSet = ban.dismissOnSet == true,
        },
    }
end
