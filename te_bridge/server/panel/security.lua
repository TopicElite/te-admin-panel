-- Bans from txAdmin and the anti-cheat, whitelist imports and the CheaterStats fallback check.

local WHITELIST_IMPORT_REASON = "Imported from Blacklist Enforcer"

local function sendTxAdminBan(banEvent)
    Panel.dropEmptyLists(banEvent, { "targetIds", "targetHwids" })
    debugPrint("TxAdminBan queued: %s", tostring(banEvent and banEvent.actionId))
    EventQueue.push("/api/fivem/txAdmin/banEvent", "TxAdminBan", banEvent)
end

local function sendAntiCheatBan(banId, data, correlationId)
    Panel.dropEmptyLists(data, { "tokens" })
    debugPrint("anti-cheat ban queued: banId=%s correlationId=%s discord=%s",
        tostring(banId), tostring(correlationId), tostring(data and data.discord))
    EventQueue.push("/api/fivem/anticheat/banEvent", "AnticheatBan", {
        banId         = banId ~= nil and tostring(banId) or nil,
        data          = data,
        correlationId = correlationId,
    })
end

local function sendAntiCheatMedia(discordId, url, mediaType)
    EventQueue.push("/api/fivem/anticheat/media", "AnticheatMedia", { discordId = discordId, url = url, type = mediaType })
end

local function syncWhitelistToBackend(discordId, reason, whitelistDate)
    EventQueue.push("/api/fivem/security/whitelist/import", "WhitelistSync", {
        discordId     = tostring(discordId),
        reason        = (reason and reason ~= "") and reason or WHITELIST_IMPORT_REASON,
        whitelistDate = (whitelistDate and whitelistDate ~= "") and whitelistDate or nil,
    })
end

--- Fallback check of te_staff when the panel gives no verdict on connect. A request to a third party,
--- so it runs here and not in te_staff. callback(entries) with the list `data` of CheaterStats,
--- callback(nil) without a token or on an error.
local function cheaterStatsLookup(discordId, callback)
    local token = Config.CheaterStats.Token
    if token == "" or not tostring(discordId):match("^%d+$") then return callback(nil) end
    Http.external(
        Config.CheaterStats.Url:format(discordId), "GET", nil, { ["Authorization"] = "Bearer " .. token },
        function(status, text)
            local ok, decoded = pcall(json.decode, text or "")
            if status == 200 and ok and type(decoded) == "table" then
                callback(type(decoded.data) == "table" and decoded.data or {})
            else
                Panel.failed("cheaterStatsLookup", status, debugPrint)
                callback(nil)
            end
        end
    )
end

exports("sendTxAdminBan",         sendTxAdminBan)
exports("sendAntiCheatBan",       sendAntiCheatBan)
exports("sendAntiCheatMedia",     sendAntiCheatMedia)
exports("syncWhitelistToBackend", syncWhitelistToBackend)
exports("cheaterStatsLookup",     cheaterStatsLookup)
