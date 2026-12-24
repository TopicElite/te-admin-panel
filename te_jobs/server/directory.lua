-- Entries of the app "Dienste" (te_apps): what a job shows there. Plain Lua without natives, so
-- src/test/lua/tejobs_directory_test.lua can load it outside FiveM.
--
-- Two sources: the job data (`services` in te_jobs.data, set in the panel's job creator) and
-- Config.services.directory (config.lua). With own data, show, call, message, place and blips always come
-- from it; label, top, shop, menu, autoDuty and logo only when the panel set them (missing = the config
-- value stays the default of that field). A job without own data falls back to its config entry, as before.

TeJobsDirectory = {}

TeJobsDirectory.MAX_PLACE = 60
TeJobsDirectory.MAX_TITLE = 60
TeJobsDirectory.MAX_BLIPS = 10
TeJobsDirectory.MAX_LABEL = 50
TeJobsDirectory.MAX_LOGO = 500
-- map bounds of GTA V, wide enough for every island
TeJobsDirectory.MAX_COORD = 10000

local OWN_KEYS = { 'show', 'call', 'message', 'place', 'blips' }
-- set only when the panel chose a value; missing = the field of the config entry
local OPTIONAL_KEYS = { 'label', 'logo', 'top', 'shop', 'menu', 'autoDuty' }
local FLAGS = { 'top', 'shop', 'menu', 'autoDuty' }

local function text(value, max)
    if type(value) ~= 'string' then return '' end
    value = value:gsub('^%s+', ''):gsub('%s+$', '')
    if #value > max then value = value:sub(1, max) end
    return value
end

local function coord(value)
    local n = tonumber(value)
    if not n or n ~= n or math.abs(n) > TeJobsDirectory.MAX_COORD then return nil end
    return n
end

--- Picture link of the directory: https only, like the boss's own picture in server/services.lua.
function TeJobsDirectory.isLink(value)
    return type(value) == 'string' and #value <= TeJobsDirectory.MAX_LOGO and value:match('^https://[%w%.%-]+/[^%s"\'<>()\\]*$') ~= nil
end

--- A picture link on one of the hosts (or a subdomain of it).
function TeJobsDirectory.isHosted(value, hosts)
    if not TeJobsDirectory.isLink(value) then return false end
    local host = value:match('^https://([%w%.%-]+)/'):lower()
    for _, allowed in ipairs(type(hosts) == 'table' and hosts or {}) do
        allowed = tostring(allowed):lower()
        if allowed ~= '' and (host == allowed or host:sub(-(#allowed + 1)) == '.' .. allowed) then return true end
    end
    return false
end

--- Checks the job data of the app. → { show, call, message, place, blips, label?, logo?, top?, shop?, menu?,
--- autoDuty? } | nil (nothing usable). Optional fields that are missing or invalid are left out (= config value).
function TeJobsDirectory.clean(data)
    if type(data) ~= 'table' then return nil end
    local blips = {}
    for _, b in ipairs(type(data.blips) == 'table' and data.blips or {}) do
        local x, y = type(b) == 'table' and coord(b.x), type(b) == 'table' and coord(b.y)
        if x and y and #blips < TeJobsDirectory.MAX_BLIPS then
            blips[#blips + 1] = { x = x, y = y, title = text(b.title, TeJobsDirectory.MAX_TITLE) }
        end
    end
    local out = {
        show = data.show ~= false,
        call = data.call ~= false,
        message = data.message ~= false,
        place = text(data.place, TeJobsDirectory.MAX_PLACE),
        blips = blips,
    }
    local label = text(data.label, TeJobsDirectory.MAX_LABEL)
    if label ~= '' then out.label = label end
    if TeJobsDirectory.isLink(data.logo) then out.logo = data.logo end
    for _, k in ipairs(FLAGS) do
        if type(data[k]) == 'boolean' then out[k] = data[k] end
    end
    return out
end

--- Effective entry of a job: job data over the config entry. → table | nil (job unknown to the app)
function TeJobsDirectory.entry(configEntry, own)
    local base = type(configEntry) == 'table' and configEntry or nil
    if type(own) ~= 'table' then return base end
    local out = {}
    for k, v in pairs(base or {}) do out[k] = v end
    for _, k in ipairs(OWN_KEYS) do out[k] = own[k] end
    for _, k in ipairs(OPTIONAL_KEYS) do
        if own[k] ~= nil then out[k] = own[k] end
    end
    return out
end

--- Names of all jobs with an entry: config entries plus jobs with own data. `jobs` = { [name] = job }.
function TeJobsDirectory.names(directory, jobs)
    local seen, out = {}, {}
    for name, e in pairs(type(directory) == 'table' and directory or {}) do
        if type(e) == 'table' and not seen[name] then seen[name] = true; out[#out + 1] = name end
    end
    for name, job in pairs(type(jobs) == 'table' and jobs or {}) do
        if type(job) == 'table' and type(job.services) == 'table' and not seen[name] then
            seen[name] = true; out[#out + 1] = name
        end
    end
    table.sort(out)
    return out
end
