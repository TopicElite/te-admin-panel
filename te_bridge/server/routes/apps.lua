-- Mail from outside the game into te_apps. A program that holds this server's te_bridge key signs its request like the
-- panel does (TE1, address in te_bridge_allowed_ips); te_apps checks sender, address and idempotency key itself and
-- answers { status, body }. GET with a query like every route: the body of a request is not reliable here.

local APPS = "te_apps"

local function callApps(response, exportName, argument)
    if GetResourceState(APPS) ~= "started" then
        return Http.sendJson(response, 503, { ok = false, error = APPS .. " is not running" })
    end
    local ok, result = pcall(function() return exports[APPS][exportName](exports[APPS], argument) end)
    if not ok or type(result) ~= "table" or type(result.status) ~= "number" then
        return Http.sendJson(response, 500, { ok = false, error = "export " .. exportName .. " failed" })
    end
    Http.sendJson(response, result.status, result.body or {})
end

Http.route("GET", "^/v1/apps/mail/address", function(request, response)
    local p = Routes.params(request.path)
    if not p.address or p.address == "" then return Routes.refuseMissing(response, "address") end
    callApps(response, "MailApiAddress", p.address)
end)

Http.route("GET", "^/v1/apps/mail/send", function(request, response)
    local p = Routes.params(request.path)
    local missing = Routes.firstMissing(p, { "sender", "to", "subject", "message" })
    if missing then return Routes.refuseMissing(response, missing) end
    callApps(response, "MailApiSend", { sender = p.sender, to = p.to, subject = p.subject, message = p.message, key = p.key })
end)
