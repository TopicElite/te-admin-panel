-- Fallback check when the panel gives no verdict on a connect (timeout or error). It only checks the account age
-- and CheaterStats: no whitelist, no bans.

local CS_TIMEOUT_MS = 10000
local POLL_MS       = 50

ConnectFallback = {}

-- Minimum account age the panel reported last (accountAgeMinDays of every connect answer, 0 = check off in the
-- panel). Kept across restarts in the KVP store: otherwise the fallback would block by the configured value again
-- after a restart while the panel is down. nil = never reported.
local PANEL_ACCOUNT_AGE_KVP = "panelAccountAgeMinDays"
local panelAccountAgeDays = tonumber(GetResourceKvpString(PANEL_ACCOUNT_AGE_KVP) or "")

function ConnectFallback.rememberAccountAge(response)
    local days = ConnectRules.reportedDays(response)
    if days == nil or days == panelAccountAgeDays then return end
    panelAccountAgeDays = days
    SetResourceKvp(PANEL_ACCOUNT_AGE_KVP, tostring(days))
    debugPrint("[Connect] the panel reports a minimum account age of %d days (the fallback follows it)", days)
end

local function lookupCheaterStats(discordId)
    local entries, done = nil, false
    Bridge:cheaterStatsLookup(discordId, function(result) entries, done = result, true end)
    local waited = 0
    while not done and waited < CS_TIMEOUT_MS do Wait(POLL_MS); waited = waited + POLL_MS end
    return entries
end

local function isIgnoredServer(serverId)
    for _, sid in ipairs(Config.Fallback.CheaterStats.IgnoredServers) do
        if sid == tostring(serverId) then return true end
    end
    return false
end

local function countedCheaterStatsEntries(entries)
    local count = 0
    for _, entry in ipairs(entries or {}) do
        if not isIgnoredServer(entry.serverId) then count = count + 1 end
    end
    return count
end

--- Connect verdict like the panel's: { allowed, queuePriority } or { allowed = false, securityBan = true }.
function ConnectFallback.check(identData)
    local allowed = { allowed = true, queuePriority = 500000 }
    -- "discord:123…" from getIdentifier: without cutting the prefix both checks would run into nothing
    local discordId = (tostring(identData.discordId or ""):gsub("^discord:", ""))
    if discordId == "" then return allowed end

    local minDays = ConnectRules.fallbackDays(panelAccountAgeDays, Config.Fallback.MinAccountAgeDays)
    if ConnectRules.accountTooYoung(discordId, minDays, os.time()) then
        return { allowed = false, securityBan = true }
    end

    -- only with te_bridge_cheaterstats_token set; te_bridge asks, te_staff makes no HTTP call
    if countedCheaterStatsEntries(lookupCheaterStats(discordId)) > 0 then
        return { allowed = false, securityBan = true }
    end
    return allowed
end
