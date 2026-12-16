-- How te_bridge's event queue treats answers of the panel (server/core/panelanswer.lua) outside of FiveM.
-- Start from the repository root: lua5.3 src/test/lua/panel_answer_test.lua

local failures = 0
local function check(ok, what)
    if not ok then
        failures = failures + 1
        print("FAILED: " .. what)
    end
end

-- json stub: only the answers the panel sends
json = {
    decode = function(text)
        if text == '{"error": "Only the main server may report", "code": "NOT_MAIN_SERVER"}' then return { code = "NOT_MAIN_SERVER" } end
        if text == '{"error": "Request origin not allowed", "code": "FORBIDDEN"}' then return { code = "FORBIDDEN" } end
        if text == '{"code": 5}' then return { code = 5 } end
        error("not JSON: " .. tostring(text))
    end,
}

dofile("te_bridge/server/core/panelanswer.lua")

check(PanelAnswer.code('{"error": "Only the main server may report", "code": "NOT_MAIN_SERVER"}') == "NOT_MAIN_SERVER", "code of a refusal")
check(PanelAnswer.code('HTTP 403: {"error": "Request origin not allowed", "code": "FORBIDDEN"}') == "FORBIDDEN", "FiveM's errorData with prefix")
check(PanelAnswer.code("<html>") == nil, "no JSON, no code")
check(PanelAnswer.code("HTTP 403") == nil, "errorData without body")
check(PanelAnswer.code(nil) == nil and PanelAnswer.code("") == nil, "no body, no code")
check(PanelAnswer.code('{"code": 5}') == nil, "a code that is no text is ignored")

check(PanelAnswer.classify(200, nil) == "sent" and PanelAnswer.classify(204, nil) == "sent", "2xx is sent (204 = module off)")
check(PanelAnswer.classify(403, "NOT_MAIN_SERVER") == "not_main", "not the main server: dropped as info, not as error")
check(PanelAnswer.classify(403, "FORBIDDEN") == "origin", "refused sender address is kept, not dropped")
check(PanelAnswer.classify(403, nil) == "drop", "a 403 without the panel's code is an error in the event")
check(PanelAnswer.classify(401, "UNAUTHORIZED") == "signature", "wrong key or clock is kept")
check(PanelAnswer.classify(400, nil) == "drop" and PanelAnswer.classify(404, nil) == "drop", "other 4xx are dropped")
check(PanelAnswer.classify(408, nil) == "retry" and PanelAnswer.classify(429, nil) == "retry", "408 and 429 are temporary")
check(PanelAnswer.classify(500, nil) == "server_error", "500 is counted")
check(PanelAnswer.classify(0, nil) == "retry" and PanelAnswer.classify(502, nil) == "retry", "unreachable or gateway errors wait")

check(PanelAnswer.setupMessage("origin", "http://panel:8080"):find("Requests of the bridge", 1, true) ~= nil, "origin message points to the server page")
check(PanelAnswer.setupMessage("signature", "http://panel:8080"):find("te_bridge_key", 1, true) ~= nil, "signature message names the key")
check(PanelAnswer.NOT_MAIN_MESSAGE:find("main server", 1, true) ~= nil and PanelAnswer.NOT_MAIN_MESSAGE:find("ERROR", 1, true) == nil, "main server text")
-- the reports do go out; the panel refuses them and te_bridge drops them (scenario find DOK-003)
check(PanelAnswer.NOT_MAIN_MESSAGE:find("refuses", 1, true) ~= nil and PanelAnswer.NOT_MAIN_MESSAGE:find("not sent", 1, true) == nil, "main server text says refused, not unsent")

if failures > 0 then
    print(failures .. " check(s) failed")
    os.exit(1)
end
print("panel_answer_test: all checks passed")
