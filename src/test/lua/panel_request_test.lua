-- Shared parts of te_bridge's calls to the panel (server/panel/request.lua) outside of FiveM.
-- Start from the repository root: lua5.3 src/test/lua/panel_request_test.lua

local failures = 0
local function check(ok, what)
    if not ok then
        failures = failures + 1
        print("FAILED: " .. what)
    end
end

-- json stub: only what the tests send and answer
json = {
    encode = function(value) return value == nil and "null" or ("<" .. tostring(value.name or "table") .. ">") end,
    decode = function(text)
        if text == '{"ok":true}' then return { ok = true } end
        if text == '"text"' then return "text" end
        error("not JSON: " .. tostring(text))
    end,
}
local requests, answer = {}, nil
Http = {
    send = function(method, path, body, cb)
        requests[#requests + 1] = { method = method, path = path, body = body }
        cb(answer.status, answer.text)
    end,
}
local logged = {}
errorPrint = function(fmt, ...) logged[#logged + 1] = fmt:format(...) end
debugPrint = function() end

dofile("te_bridge/server/panel/request.lua")

local got
local function capture(status, data) got = { status = status, data = data } end

answer = { status = 200, text = '{"ok":true}' }
Panel.request("POST", "/api/x", { name = "body" }, capture)
check(requests[1].method == "POST" and requests[1].body == "<body>", "the body goes out as JSON")
check(got.status == 200 and got.data.ok == true, "a JSON object is decoded")

answer = { status = 200, text = "<html>" }
Panel.request("GET", "/api/x", nil, capture)
check(requests[2].body == nil, "no body, nothing encoded")
check(got.data == nil, "unreadable answer gives nil")

answer = { status = 200, text = '"text"' }
Panel.request("GET", "/api/x", nil, capture)
check(got.data == nil, "JSON that is no object gives nil")

answer = { status = 0, text = nil }
Panel.request("GET", "/api/x", nil, capture)
check(got.status == 0 and got.data == nil, "unreachable panel")

check(Panel.success(204) and Panel.success(200) and not Panel.success(0) and not Panel.success(409), "2xx is success")
check(Panel.MODULE_OFF == 204, "204 = module off")

Panel.failed("fetchX", 200)
Panel.failed("fetchY", 503)
check(logged[1] == "fetchX failed: answer not readable", "a 200 that failed was not readable")
check(logged[2] == "fetchY failed: status 503", "otherwise the status")

check(Panel.encodeId("char1:abc") == "char1%3Aabc", "the colon of a character key is encoded")
check(Panel.idList({ "1", "2" }) == "1,2" and Panel.idList(nil) == "" and Panel.idList({}) == "", "id lists as text")

local ban = { targetIds = {}, targetHwids = { "h" }, name = "x" }
Panel.dropEmptyLists(ban, { "targetIds", "targetHwids" })
check(ban.targetIds == nil and ban.targetHwids[1] == "h" and ban.name == "x", "only empty lists are dropped")
Panel.dropEmptyLists(nil, { "x" })

if failures > 0 then
    print(("%d check(s) failed"):format(failures))
    os.exit(1)
end
print("all checks passed")
