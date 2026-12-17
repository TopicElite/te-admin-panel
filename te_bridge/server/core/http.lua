-- The only place with PerformHttpRequest and SetHttpHandler. Panel and bridge sign every request in
-- both directions with the key of this server (HMAC-SHA256, scheme "TE1"); the key never travels:
--
--   TE1\n<METHOD>\n<path with query>\n<unix seconds>\n<nonce>\n<hex sha256 of the body>
--
-- The path is signed exactly as sent: "/api/fivem/..." after te_bridge_url, "/v1/..." in the other
-- direction (FiveM hands it over without the resource name). A request outside WINDOW_SEC, or with a
-- nonce already seen in that window, is refused. Test vectors: docs/bridge-api.md.

Http = {}

local SCHEME       = "TE1"
local WINDOW_SEC   = 120
local YIELD_BLOCKS = 64   -- large bodies: one tick per 4 KB hashed
local EMPTY_BODY_HASH = "e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855"

local HEADER_TIMESTAMP = "X-TE-Timestamp"
local HEADER_NONCE     = "X-TE-Nonce"
local HEADER_SIGNATURE = "X-TE-Signature"

local function bodyHash(body, yieldEvery)
    if body == nil or body == "" then return EMPTY_BODY_HASH end
    return Crypto.toHex(Crypto.sha256(body, yieldEvery))
end

local function signature(method, path, timestamp, nonce, hash)
    local text = table.concat({ SCHEME, method, path, tostring(timestamp), nonce, hash }, "\n")
    return Crypto.toHex(Crypto.hmacSha256(Config.Key, text))
end

local nonceCounter = 0

local function newNonce()
    nonceCounter = (nonceCounter + 1) & 0xffffff
    return ("%08x%04x%04x%06x"):format(os.time() & 0xffffffff, math.random(0, 0xffff), math.random(0, 0xffff), nonceCounter)
end

--- Sends a signed request to the panel. `path` starts with "/" and may carry a query; `body` is a
--- string or nil; cb(status, text, headers). Hashes in its own thread, so a large body never blocks
--- the caller. On a status >= 400 FiveM leaves the body empty and hands it over as errorData
--- (`HTTP 403: {...}`): `text` is then that, so callers still see the panel's refusal code.
function Http.send(method, path, body, cb)
    Citizen.CreateThread(function()
        local timestamp = os.time()
        local nonce = newNonce()
        local hash = bodyHash(body, YIELD_BLOCKS)
        local headers = {
            ["Content-Type"]   = "application/json",
            [HEADER_TIMESTAMP] = tostring(timestamp),
            [HEADER_NONCE]     = nonce,
            [HEADER_SIGNATURE] = signature(method, path, timestamp, nonce, hash),
        }
        PerformHttpRequest(Config.URL .. path, function(status, text, responseHeaders, errorData)
            if cb then cb(status or 0, text or errorData, responseHeaders) end
        end, method, body or "", headers)
    end)
end

--- Unsigned request to a third party (CheaterStats, the update check). Never to the panel. options: the options of
--- PerformHttpRequest (followLocation …), ignored by servers that do not know them.
function Http.external(url, method, body, headers, cb, options)
    PerformHttpRequest(url, function(status, text) cb(status or 0, text) end, method, body or "", headers or {}, options)
end

--- POST of a log message to a Discord webhook (server/core/discordlog.lua). Only a Discord webhook address is
--- sent to (DiscordLog.validUrl), never another host. cb(status, text, headers); status 0 when refused here.
function Http.discordWebhook(url, body, cb)
    if not (DiscordLog and DiscordLog.validUrl(url)) then
        cb(0, nil, nil)
        return
    end
    PerformHttpRequest(url, function(status, text, headers, errorData)
        cb(status or 0, text or errorData, headers)
    end, "POST", body or "", { ["Content-Type"] = "application/json" })
end

local seenNonces = {}   -- [nonce] = expires (os.time)

local function rememberNonce(nonce, now)
    if seenNonces[nonce] then return false end
    seenNonces[nonce] = now + 2 * WINDOW_SEC
    return true
end

Citizen.CreateThread(function()
    while true do
        Citizen.Wait(60000)
        local now = os.time()
        for nonce, expires in pairs(seenNonces) do
            if expires < now then seenNonces[nonce] = nil end
        end
    end
end)

local function header(request, name)
    local headers = request.headers or {}
    return headers[name] or headers[name:lower()]
end

--- The address without the port ("[::1]:5000" -> "::1").
local function hostOf(address)
    return address:match("^%[?([^%]]+)%]?:%d+$") or address
end

local function ipAllowed(address)
    if not address then return false end
    local ip = hostOf(address)
    for _, allowed in ipairs(Config.AllowedIPs) do
        -- "*": any address (Docker, changing IPs); the signature still has to match
        if allowed == "*" or ip == allowed then return true end
    end
    return false
end

--- nil when the request carries a valid signature, otherwise the reason (for the log only).
local function verify(request, body)
    if Config.Key == "" then return "no te_bridge_key set" end
    local timestamp = tonumber(header(request, HEADER_TIMESTAMP))
    local nonce     = header(request, HEADER_NONCE)
    local given     = header(request, HEADER_SIGNATURE)
    if not timestamp or type(nonce) ~= "string" or not nonce:match("^[%w%-]+$") or #nonce > 64 or type(given) ~= "string" then
        return "signature headers missing"
    end
    local now = os.time()
    if math.abs(now - timestamp) > WINDOW_SEC then
        return ("timestamp off by %d s (clocks of panel and game server must agree)"):format(now - timestamp)
    end
    local expected = signature(request.method, request.path, timestamp, nonce, bodyHash(body))
    if not Crypto.equals(expected, given:lower()) then return "signature does not match (different key?)" end
    if not rememberNonce(nonce, now) then return "nonce already used (replay)" end
    return nil
end

local JSON_HEADERS = { ["Content-Type"] = "application/json" }

function Http.sendJson(response, status, data)
    response.writeHead(status, JSON_HEADERS)
    response.send(json.encode(data))
end

function Http.sendRaw(response, status, text)
    response.writeHead(status, JSON_HEADERS)
    response.send(text)
end

local routes = {}

--- `pattern` is a Lua pattern on the path with query. The first matching route wins, so a longer
--- prefix must be registered before a shorter one it starts with.
function Http.route(method, pattern, handler)
    routes[#routes + 1] = { method = method, pattern = pattern, handler = handler }
end

local function dispatch(request, response)
    for _, route in ipairs(routes) do
        if route.method == request.method and request.path:match(route.pattern) then
            local ok, err = pcall(route.handler, request, response)
            if not ok then
                errorPrint("route %s failed: %s", request.path, tostring(err))
                pcall(Http.sendJson, response, 500, { error = tostring(err) })
            end
            return
        end
    end
    errorPrint("route not found: %s %s", request.method, request.path)
    Http.sendJson(response, 404, { error = "Route not found" })
end

local function handle(request, response, body)
    local refused = verify(request, body)
    if refused then
        errorPrint("request from %s refused: %s", tostring(request.address), refused)
        Http.sendJson(response, 401, { error = "Unauthorized" })
        return
    end
    dispatch(request, response)
end

local refusedAddresses, refusedCount = {}, 0

--- Says once per address (at most 50) that it is not in te_bridge_allowed_ips: with the panel in Docker
--- its requests come from an address nobody expects, and the panel only sees a 403. Without the port:
--- every request comes from another one, and the line is what belongs into the convar.
local function reportRefusedAddress(address)
    local text = type(address) == "string" and hostOf(address) or tostring(address)
    if refusedAddresses[text] or refusedCount >= 50 then return debugPrint("IP refused: %s", text) end
    refusedAddresses[text] = true
    refusedCount = refusedCount + 1
    consolePrint("request from %s refused: not in te_bridge_allowed_ips. If this is the panel, add %s there", text, text)
end

SetHttpHandler(function(request, response)
    debugPrint("HTTP %s %s | IP %s", request.method, request.path, tostring(request.address))
    if not ipAllowed(request.address) then
        reportRefusedAddress(request.address)
        -- Names the address as the bridge sees it, so the panel's connection test can say what belongs
        -- into te_bridge_allowed_ips. It is the caller's own address: nothing a caller does not have.
        Http.sendJson(response, 403, { error = "Forbidden", address = type(request.address) == "string" and hostOf(request.address) or nil })
        return
    end
    if request.method == "GET" then
        handle(request, response, "")
    else
        request.setDataHandler(function(body) handle(request, response, body) end)
    end
end)
