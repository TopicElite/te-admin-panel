-- Settings of the queue and the account age rule of the fallback check. Plain Lua without natives, so
-- src/test/lua/connect_rules_test.lua can run it.

ConnectRules = {}

local DISCORD_EPOCH_MS = 1420070400000
local SECONDS_PER_DAY  = 24 * 60 * 60

local DEFAULT_MAX_CONNECTING = 20
local DEFAULT_FALLBACK_DAYS  = 14

--- Whole number >= 0, or nil for anything else (strings, fractions, negative numbers).
local function wholeDays(value)
    if type(value) ~= "number" or value ~= value or value < 0 or value ~= math.floor(value) then return nil end
    return math.floor(value)
end

--- Queue settings from config.default.lua + config.lua: { enabled, maxConnecting }.
function ConnectRules.queueSettings(settings)
    local queue = type(settings) == "table" and type(settings.queue) == "table" and settings.queue or {}
    local maxConnecting = wholeDays(queue.maxConnecting)
    if not maxConnecting or maxConnecting < 1 then maxConnecting = DEFAULT_MAX_CONNECTING end
    return { enabled = queue.enabled ~= false, maxConnecting = maxConnecting }
end

--- Configured minimum account age of the fallback (setting fallbackMinAccountAgeDays), 14 when invalid.
function ConnectRules.configuredFallbackDays(settings)
    local days = type(settings) == "table" and wholeDays(settings.fallbackMinAccountAgeDays) or nil
    if days == nil then return DEFAULT_FALLBACK_DAYS end
    return days
end

--- Minimum account age the panel reported with a connect answer (accountAgeMinDays), nil when the answer
--- does not carry it (older panel).
function ConnectRules.reportedDays(response)
    if type(response) ~= "table" then return nil end
    return wholeDays(response.accountAgeMinDays)
end

--- Minimum account age the fallback check demands: the panel's last reported value once there is one,
--- otherwise the configured value. 0 = no account age check.
function ConnectRules.fallbackDays(reported, configured)
    local fromPanel = wholeDays(reported)
    if fromPanel ~= nil then return fromPanel end
    return wholeDays(configured) or DEFAULT_FALLBACK_DAYS
end

--- Creation time of a Discord account in Unix seconds, from its ID ("123…" or "discord:123…"); nil when unreadable.
function ConnectRules.accountCreatedAt(discordId)
    local digits = tostring(discordId or ""):gsub("^discord:", "")
    local id = tonumber(digits)
    if not id or not digits:match("^%d+$") then return nil end
    return math.floor(((id / 2^22) + DISCORD_EPOCH_MS) / 1000)
end

--- true when the account is younger than minDays at nowSeconds. minDays 0 or an unreadable ID: false.
function ConnectRules.accountTooYoung(discordId, minDays, nowSeconds)
    if not minDays or minDays <= 0 then return false end
    local created = ConnectRules.accountCreatedAt(discordId)
    if not created then return false end
    return (nowSeconds - created) < minDays * SECONDS_PER_DAY
end
