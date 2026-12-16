-- /report from the game (te_staff). Not queued: a screenshot (~300 KB of Base64) would sit in the KVP
-- and hold up every join and leave behind it. When the panel is unreachable the report is lost and the
-- player is told so at once.

--- Creates the report. callback(data) with { accepted, message, reportId, ticketNumber } or nil; the
--- panel always answers 200, `message` is the text for the reporting player.
local function reportCreate(payload, callback)
    Panel.request("POST", "/api/fivem/report/create", payload, function(status, data)
        if status == Panel.MODULE_OFF then return callback({ accepted = false }) end
        if status == 200 and data and type(data.data) == "table" then return callback(data.data) end
        Panel.failed("reportCreate", status)
        callback(nil)
    end)
end

--- The screenshot (data: URI) of one captured player, or why there is none (err = 'timeout' | 'failed').
--- Refused images (too late, too large) are only logged, te_staff is not told.
local function reportScreenshot(reportId, serverId, image, err)
    local path = "/api/fivem/report/" .. tostring(reportId) .. "/screenshot"
    Http.send("POST", path, json.encode({ serverId = serverId, image = image, error = err }), function(status, text)
        if not Panel.success(status) then
            debugPrint("reportScreenshot #%s (player %s): status %s %s", tostring(reportId), tostring(serverId), tostring(status), tostring(text))
        end
    end)
end

--- callback(data) with { enabled, radius, maxPlayers, cooldownSeconds, screenshots, screenshotStaff } or nil.
local function fetchReportConfig(callback)
    Panel.request("GET", "/api/fivem/report/config", nil, function(status, data)
        if status == Panel.MODULE_OFF then return callback({ enabled = false }) end
        if status == 200 and data and type(data.data) == "table" then return callback(data.data) end
        Panel.failed("fetchReportConfig", status, debugPrint)
        callback(nil)
    end)
end

exports("reportCreate",      reportCreate)
exports("reportScreenshot",  reportScreenshot)
exports("fetchReportConfig", fetchReportConfig)
