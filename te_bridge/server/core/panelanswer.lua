-- How the event queue (server/core/eventqueue.lua) treats an answer of the panel. No FiveM natives, so
-- it runs outside the server too: src/test/lua/panel_answer_test.lua.

PanelAnswer = {}

--- The `code` of the panel's JSON refusal ({"error": "...", "code": "..."}), nil when there is none.
--- FiveM hands the body of a failed request over with a prefix (`HTTP 403: {...}`), so the JSON is
--- looked for inside the text.
function PanelAnswer.code(text)
    if type(text) ~= "string" or text == "" then return nil end
    local json_text = text:match("%b{}")
    if not json_text then return nil end
    local ok, data = pcall(json.decode, json_text)
    if ok and type(data) == "table" and type(data.code) == "string" then return data.code end
    return nil
end

--- What to do with an event after this answer:
---   "sent"         2xx, done
---   "not_main"     403 NOT_MAIN_SERVER: this server is not the panel's main server (normal for a test
---                  server), dropped; the panel takes reports only from its main server so far
---   "origin"       403 FORBIDDEN: the panel refuses the sender address (panel in Docker, behind NAT or a
---                  proxy); kept, it is a matter of the setup and works once the address is allowed
---   "signature"    401: key or clock differ; kept for the same reason
---   "drop"         any other 4xx: an error in the event itself, repeating does not help
---   "server_error" 500: counted, dropped after many in a row
---   "retry"        panel unreachable or busy (0, 408, 429, 502, ...)
function PanelAnswer.classify(status, code)
    if status >= 200 and status < 300 then return "sent" end
    if status == 403 and code == "NOT_MAIN_SERVER" then return "not_main" end
    if status == 403 and code == "FORBIDDEN" then return "origin" end
    if status == 401 then return "signature" end
    if status == 408 or status == 429 then return "retry" end
    if status >= 400 and status < 500 then return "drop" end
    if status == 500 then return "server_error" end
    return "retry"
end

--- The console line for a kept setup problem ("origin", "signature"), said once until it is solved.
function PanelAnswer.setupMessage(kind, url)
    if kind == "origin" then
        return ("the panel at %s refuses the address this server sends from (403). When the panel runs in Docker or behind NAT or a proxy, "
            .. "open Settings -> Servers -> this server in the panel: it shows the refused address under 'Requests of the bridge' "
            .. "and allows it with one click. Reports wait and go out once it is allowed"):format(url)
    end
    return ("the panel at %s refuses the signature (401): te_bridge_key differs from the key of this server in the panel, "
        .. "or the clocks of both machines are more than two minutes apart. Reports wait and go out once it is fixed"):format(url)
end

PanelAnswer.NOT_MAIN_MESSAGE = "this server is not the main server in the panel: the panel takes reports (players, bans, logs) "
    .. "only from its main server so far; it refuses the ones of this server and te_bridge drops them. Normal for a test server; "
    .. "requests of the panel to this "
    .. "server work as usual"
