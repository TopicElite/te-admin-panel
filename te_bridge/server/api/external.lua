-- Outgoing requests of other resources to third parties: export externalRequest. Only te_bridge talks
-- HTTP (server/core/http.lua), so a script that needs a web service (a shop asking Tebex about a payment,
-- the phone asking for an upload address) names one of the targets of the setting `external` and a path
-- below its address. Nothing else is reachable: no free URL, no other host, only the methods of the target.
-- A header value "convar:<name>" is read from that server convar here ("convar:a|b": the first one that is
-- set), so the secret never sits in the calling resource or in a settings file.

local MAX_PATH = 512
local MAX_BODY = 65536
-- Characters a path below a target may use: letters, digits and what a URL path with query needs.
local PATH_PATTERN = "^[%w%-%._~/%%%?=&:,%+@]*$"
local CONTENT_TYPES = { ["application/json"] = true, ["application/x-www-form-urlencoded"] = true, ["text/plain"] = true }

--- Header value with "convar:" resolved; nil + the convar names when none of them is set.
local function headerValue(value, getConvar)
    if type(value) ~= "string" then return nil, "" end
    local names = value:match("^convar:(.+)$")
    if not names then return value end
    for name in names:gmatch("[^|%s]+") do
        local found = getConvar(name, "")
        if found ~= "" then return found end
    end
    return nil, names
end

--- The request to send, or nil + reason. `targets` is the setting `external`, `getConvar` GetConvar.
--- request = { method = "GET", path = "payments/abc", body = string|nil, contentType = string|nil }.
--- Global for the tests.
function External_prepare(targets, name, request, getConvar)
    local target = type(targets) == "table" and type(name) == "string" and targets[name] or nil
    if type(target) ~= "table" or type(target.url) ~= "string" or not target.url:match("^https://[^/]+/") then
        return nil, "unknown target"
    end
    request = type(request) == "table" and request or {}
    local method = type(request.method) == "string" and request.method:upper() or "GET"
    local allowed = false
    for _, m in ipairs(type(target.methods) == "table" and target.methods or { "GET" }) do
        if m == method then allowed = true break end
    end
    if not allowed then return nil, "method not allowed" end

    local path = request.path == nil and "" or request.path
    if type(path) ~= "string" or #path > MAX_PATH or not path:match(PATH_PATTERN)
        or path:find("..", 1, true) or path:sub(1, 1) == "/" or path:find("//", 1, true) then
        return nil, "bad path"
    end

    local body = request.body
    if body ~= nil and (type(body) ~= "string" or #body > MAX_BODY or method == "GET") then return nil, "bad body" end

    local headers = {}
    for header, value in pairs(type(target.headers) == "table" and target.headers or {}) do
        local resolved, missing = headerValue(value, getConvar)
        if not resolved then return nil, "convar not set: " .. missing end
        headers[header] = resolved
    end
    if body ~= nil then
        local contentType = request.contentType or "application/json"
        if not CONTENT_TYPES[contentType] then return nil, "bad content type" end
        headers["Content-Type"] = contentType
    end
    return { url = target.url .. path, method = method, body = body, headers = headers }
end

--- cb(status, body, err): status 0 and err when the request was refused here or no answer came.
local function externalRequest(name, request, cb)
    if type(cb) ~= "table" and type(cb) ~= "function" then return false end
    local prepared, err = External_prepare(Config.external, name, request, GetConvar)
    if not prepared then
        errorPrint("externalRequest of %s refused: %s (target %s)", tostring(GetInvokingResource()), err, tostring(name))
        cb(0, nil, err)
        return false
    end
    debugPrint("externalRequest %s %s for %s", prepared.method, tostring(name), tostring(GetInvokingResource()))
    Http.external(prepared.url, prepared.method, prepared.body, prepared.headers, function(status, text)
        cb(status, text, status == 0 and "no answer" or nil)
    end)
    return true
end

exports("externalRequest", externalRequest)
