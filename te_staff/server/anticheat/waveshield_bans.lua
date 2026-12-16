-- Bans by WaveShield to the panel, with WaveShield's ban ID.
-- The ban event does not always carry the ID. Then it comes from the disconnect reason ("BanId: 123"), which
-- arrives with playerDropped before or after the event, and as the last resort from a scan of getBanInfo above the
-- highest known ID (the watermark). Verified IDs and the scan raise the watermark.

WaveShieldBans = {}

local WATERMARK_KVP        = "WsBanIdHigh"
local REASON_WAIT_MS       = 3000   -- how long a ban event waits for the disconnect reason
local REASON_KEEP_MS       = 5000   -- how long a reason ID waits for its ban event
-- getBanInfo sometimes never returns for a brand-new ban ID (WaveShield's cloud sync not done) and would block the
-- calling thread for good; both waits are capped.
local VERIFY_TIMEOUT_MS    = 1500
local SCAN_DELAY_MS        = 3000
local SCAN_BUDGET_MS       = 15000
local SCAN_RANGE           = 50
local SCAN_MAX_MISSES      = 5
local SLOW_CALL_MS         = 200

local watermark = GetResourceKvpInt(WATERMARK_KVP)
local pendingBans = {}       -- [source of the ban event] = { banData, correlationId, ids }
local banIdFromReason = {}   -- [source] = ban ID from the disconnect reason, when playerDropped came first
local toolBans = {}          -- [discordId] = { correlationId, reason, timestamp }: bans started from the panel

function WaveShieldBans.raiseWatermark(banId)
    banId = tonumber(banId)
    if banId and banId > watermark then
        watermark = banId
        SetResourceKvpInt(WATERMARK_KVP, banId)
    end
end

function WaveShieldBans.watermark()
    return watermark
end

--- A ban the panel asked for: its correlation ID goes back with the ban, so the panel can match it.
function WaveShieldBans.expectToolBan(discordId, correlationId, reason)
    toolBans[tostring(discordId)] = { correlationId = correlationId, reason = reason, timestamp = os.time() }
end

local function send(banId, banData, correlationId)
    Bridge:sendAntiCheatBan(banId, banData, correlationId)
end

local function getBanInfo(banId)
    return pcall(function() return exports["WaveShield"]:getBanInfo(banId) end)
end

local function belongsTo(wsData, ids)
    for _, ident in ipairs(wsData.identifiers or {}) do
        local d = ident:match("^discord:(%d+)$")
        if d and ids.discord and d == tostring(ids.discord) then return true end
    end
    return false
end

--- Does a ban ID (guessed from the disconnect reason) belong to the banned player? Blocks until getBanInfo returns.
local function verifyBanId(banId, ids)
    local ok, exists, wsData = getBanInfo(banId)
    if not ok or not exists or not wsData or not wsData.identifiers then
        debugPrint("[WaveShield] ban ID %s not verifiable (ok=%s exists=%s)", tostring(banId), tostring(ok), tostring(exists))
        return false
    end
    return belongsTo(wsData, ids)
end

--- callback(true/false) with an answer in time, callback(nil) on timeout.
local function verifyBanIdAsync(banId, ids, callback)
    local done = false
    Citizen.CreateThread(function()
        local verified = verifyBanId(banId, ids)
        if not done then
            done = true
            callback(verified)
        end
    end)
    Citizen.SetTimeout(VERIFY_TIMEOUT_MS, function()
        if not done then
            done = true
            debugPrint("[WaveShield] getBanInfo(%s) timed out after %dms, verification skipped", tostring(banId), VERIFY_TIMEOUT_MS)
            callback(nil)
        end
    end)
end

local function scanForBanId(ids, isDone)
    local scanFrom, misses = watermark + 1, 0
    for checkId = scanFrom, scanFrom + SCAN_RANGE do
        if isDone() then return nil end
        local callStart = GetGameTimer()
        local ok, exists, wsData = getBanInfo(checkId)
        if GetGameTimer() - callStart > SLOW_CALL_MS then
            debugPrint("[WaveShield] scan: getBanInfo(%d) took %dms", checkId, GetGameTimer() - callStart)
        end
        if ok and exists and wsData then
            misses = 0
            if belongsTo(wsData, ids) then return checkId end
        else
            misses = misses + 1
            if misses >= SCAN_MAX_MISSES then break end
        end
    end
    errorPrint("[WaveShield] ban ID NOT found by scan (from %d, Discord:%s), the ban goes to the panel without it",
        scanFrom, tostring(ids.discord))
    return nil
end

--- Last resort when neither the ban event nor the disconnect reason has the ID. callback comes exactly once, with
--- the ID or nil (the ban then goes out without it).
local function findBanId(ids, callback)
    local done = false
    local function finish(found)
        if done then return end
        done = true
        callback(found)
    end
    Citizen.SetTimeout(SCAN_DELAY_MS + SCAN_BUDGET_MS, function()
        if not done then
            errorPrint("[WaveShield] scan cancelled after %ds, getBanInfo does not answer (Discord:%s); the ban goes out without its ID",
                math.floor((SCAN_DELAY_MS + SCAN_BUDGET_MS) / 1000), tostring(ids.discord))
            finish(nil)
        end
    end)
    Citizen.CreateThread(function()
        Wait(SCAN_DELAY_MS)
        if watermark == 0 then
            debugPrint("[WaveShield] watermark not set, scan skipped; run te_waveshield_watermark once")
            finish(nil)
            return
        end
        local found = scanForBanId(ids, function() return done end)
        if done then return end
        WaveShieldBans.raiseWatermark(found)
        finish(found)
    end)
end

local function sendWithScan(ids, banData, correlationId)
    findBanId(ids, function(foundId) send(foundId, banData, correlationId) end)
end

--- Sends a ban with an ID from the disconnect reason. Verified or not answered in time (the ID already comes from
--- the same player's disconnect; a scan would hit the same hanging call): sent with it. Not matching: scan.
local function sendWithReasonBanId(banId, ids, banData, correlationId)
    verifyBanIdAsync(banId, ids, function(verified)
        if verified == false then
            errorPrint("[WaveShield] ban ID %d from the disconnect reason does NOT match (Discord:%s), scanning instead",
                banId, tostring(ids.discord))
            sendWithScan(ids, banData, correlationId)
            return
        end
        WaveShieldBans.raiseWatermark(banId)
        debugPrint("[WaveShield] ban ID %d from the disconnect reason %s (Discord:%s)", banId,
            verified and "verified" or "unverified (timeout)", tostring(ids.discord))
        send(tostring(banId), banData, correlationId)
    end)
end

--- playerDropped: WaveShield writes the ban ID into the reason of every kick or ban.
function WaveShieldBans.onPlayerDropped(playerId, reason)
    local banId = tonumber((reason or ""):match("BanId:%s*(%d+)"))
    if not banId or banId <= 0 then return end
    WaveShieldBans.raiseWatermark(banId - 1)

    local pending = pendingBans[playerId]
    if pending then
        pendingBans[playerId] = nil
        sendWithReasonBanId(banId, pending.ids, pending.banData, pending.correlationId)
        return
    end
    -- the ban event has not arrived yet (the order is not guaranteed): keep the ID for it
    banIdFromReason[playerId] = banId
    Citizen.SetTimeout(REASON_KEEP_MS, function()
        if banIdFromReason[playerId] == banId then banIdFromReason[playerId] = nil end
    end)
end

local IDENTIFIER_PATTERNS = {
    { pattern = "^discord:(%d+)$", field = "discord" },
    { pattern = "^license:(.+)$",  field = "license", prefix = "license:" },
    { pattern = "^steam:(.+)$",    field = "steam",   prefix = "steam:" },
    { pattern = "^live:(.+)$",     field = "live",    prefix = "live:" },
    { pattern = "^xbl:(.+)$",      field = "xbl",     prefix = "xbl:" },
    { pattern = "^ip:(.+)$",       field = "ip" },
}

local function identifiersOf(data)
    local ids = {}
    for _, identifier in ipairs(data and data.identifiers or {}) do
        for _, kind in ipairs(IDENTIFIER_PATTERNS) do
            local value = identifier:match(kind.pattern)
            if value then ids[kind.field] = (kind.prefix or "") .. value end
        end
    end
    return ids
end

local function takeToolBan(discordId)
    if not discordId then return nil end
    local pending = toolBans[tostring(discordId)]
    toolBans[tostring(discordId)] = nil
    return pending and pending.correlationId or nil
end

--- WaveShield's data in the panel's format (AnticheatBanData); discord as the bare number.
local function banDataOf(data, ids)
    return {
        discord       = ids.discord,
        name          = data and data.name,
        reason        = data and data.reason,
        screenshoturl = data and data.screenshot,
        license       = ids.license,
        steam         = ids.steam,
        live          = ids.live,
        xbl           = ids.xbl,
        ip            = ids.ip,
        manual        = false,
        tokens        = {},
    }
end

local function waitForReason(source, ids, banData, correlationId)
    pendingBans[source] = { banData = banData, correlationId = correlationId, ids = ids }
    Citizen.SetTimeout(REASON_WAIT_MS, function()
        if not pendingBans[source] then return end
        pendingBans[source] = nil
        errorPrint("[WaveShield] no disconnect reason with a ban ID after %ds (Discord:%s), scanning",
            REASON_WAIT_MS / 1000, tostring(ids.discord))
        sendWithScan(ids, banData, correlationId)
    end)
end

AddEventHandler("__WaveShield_internal:playerBanned", function(source, data)
    local banId = data and data.id
    local ids = identifiersOf(data)
    local correlationId = takeToolBan(ids.discord)
    local banData = banDataOf(data, ids)
    debugPrint("[WaveShield] ban event: ID=%s, source %s, from the panel: %s", tostring(banId), tostring(source), tostring(correlationId ~= nil))

    if banId ~= nil then
        WaveShieldBans.raiseWatermark(banId)
        send(banId, banData, correlationId)
        return
    end

    local reasonBanId = banIdFromReason[source]
    if reasonBanId then
        banIdFromReason[source] = nil
        sendWithReasonBanId(reasonBanId, ids, banData, correlationId)
        return
    end

    -- Already gone before the ban (e.g. "Reliable network event overflow"): playerDropped ran without a ban ID in
    -- its reason, waiting brings nothing.
    if not GetPlayerName(source) then
        consolePrint("[WaveShield] player had left before the ban, scanning for the ban ID (Discord:%s)", tostring(ids.discord))
        sendWithScan(ids, banData, correlationId)
        return
    end

    waitForReason(source, ids, banData, correlationId)
end)
