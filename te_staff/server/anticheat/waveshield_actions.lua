-- WaveShield actions for the panel (exports, answer as a JSON string) and the console command for the watermark.

local function waveShield(fn)
    return pcall(fn)
end

--- { success, error } of a WaveShield call that answers true on success.
local function outcome(ok, result, what)
    if not ok then
        errorPrint("WaveShield %s failed: %s", what, tostring(result))
        return false, tostring(result)
    end
    if result == true then return true, nil end
    return false, "WaveShield " .. what .. " returned false"
end

function anticheatUnban(body)
    local banId  = body.banId
    local reason = body.reason or T("anticheat.unban_reason")
    local ok, result = waveShield(function() return exports["WaveShield"]:unbanPlayer(banId, reason, T("anticheat.actor")) end)
    local success, errMsg = outcome(ok, result, "unbanPlayer")
    return json.encode({ success = success, banId = banId, error = errMsg })
end

function anticheatBan(body)
    local playerId, errJson = resolvePlayer(body)
    if not playerId then return errJson end

    local reason        = body.reason or T("anticheat.ban_reason")
    local correlationId = body.correlationId
    if correlationId then
        local discordId = getDiscordId(playerId)
        if discordId then
            WaveShieldBans.expectToolBan(discordId, correlationId, reason)
        else
            errorPrint("[Anticheat] ban %s from the panel: no Discord ID for player %s, the panel will not get the ban ID",
                tostring(correlationId), tostring(playerId))
        end
    end

    local ok, result = waveShield(function() return exports["WaveShield"]:banPlayer(playerId, reason, nil, -1) end)
    local success, errMsg = outcome(ok, result, "banPlayer")
    debugPrint("[Anticheat] banPlayer for %s (correlation %s): success=%s error=%s",
        tostring(playerId), tostring(correlationId), tostring(success), tostring(errMsg))
    return json.encode({ success = success, playerName = GetPlayerName(playerId), error = errMsg })
end

local function webhook()
    return Config.AnticheatWebhook ~= "" and Config.AnticheatWebhook or nil
end

--- Answers at once; the address of the media goes to the panel afterwards (sendAntiCheatMedia).
local function captureMedia(body, kind, capture)
    local playerId = resolvePlayer(body)
    if not playerId then return end
    local discordId = getDiscordId(playerId)
    Citizen.CreateThread(function()
        local ok, url = waveShield(function() return capture(playerId, webhook()) end)
        if ok and url then
            Bridge:sendAntiCheatMedia(discordId, url, kind)
        else
            errorPrint("WaveShield %s failed: %s", kind, tostring(url))
        end
    end)
end

function anticheatScreenshot(body)
    captureMedia(body, "screenshot", function(pid, hook) return exports["WaveShield"]:screenshot(pid, hook) end)
end

--- The last five seconds as a video.
function anticheatVideo(body)
    captureMedia(body, "video", function(pid, hook) return exports["WaveShield"]:captureLastSeconds(pid, hook) end)
end

local WATERMARK_MAX_ID     = 10000
local WATERMARK_MAX_MISSES = 50
local WATERMARK_YIELD_EVERY = 100

-- Console only: te_waveshield_watermark [maxId] [maxMisses]. Finds the highest ban ID there is, so the scan of the
-- running ban pipeline finds a fresh ban. Sends nothing to the panel; older bans come through the panel's import.
Locale.command("te_waveshield_watermark", { restricted = true }, function(source, args)
    if source ~= 0 then
        errorPrint("te_waveshield_watermark is a console command")
        return
    end
    local maxId     = tonumber(args[1]) or WATERMARK_MAX_ID
    local maxMisses = tonumber(args[2]) or WATERMARK_MAX_MISSES
    consolePrint("[WaveShield] looking for the watermark up to ID %d (stop after %d misses in a row)", maxId, maxMisses)

    Citizen.CreateThread(function()
        local misses = 0
        for banId = 1, maxId do
            local ok, exists = waveShield(function() return exports["WaveShield"]:getBanInfo(banId) end)
            if ok and exists then
                misses = 0
                WaveShieldBans.raiseWatermark(banId)
            else
                misses = misses + 1
                if misses >= maxMisses then break end
            end
            if banId % WATERMARK_YIELD_EVERY == 0 then Wait(0) end
        end
        consolePrint("[WaveShield] watermark: %d", WaveShieldBans.watermark())
    end)
end)
