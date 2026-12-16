-- Mailbox of the panel (table te_bridge_actions). The panel calls only the main server over HTTP; it
-- reaches every server through its game database instead. A row waits as 'pending' until the bridge
-- runs the handler of "<area>.<action>" and answers done/error with a short result, so a server that
-- is down gets its rows when it runs again.

Actions = { handlers = {} }

local POLL_MS = 5000
local BATCH = 10

--- handler(payload, row) -> ok, result text. Runs in a thread.
function Actions.register(name, handler)
    Actions.handlers[name] = handler
end

local function finish(id, ok, result)
    Db.await(
        "UPDATE te_bridge_actions SET status = ?, result = ?, done_at = NOW() WHERE id = ? AND status = 'pending'",
        { ok and "done" or "error", tostring(result or ""):sub(1, 500), id }
    )
end

local function run(row)
    local handler = Actions.handlers[("%s.%s"):format(row.area, row.action)]
    if not handler then
        finish(row.id, false, "unknown action " .. tostring(row.area) .. "." .. tostring(row.action))
        return
    end
    local payload = row.payload and row.payload ~= "" and json.decode(row.payload) or {}
    local ok, success, result = pcall(handler, payload, row)
    if not ok then
        errorPrint("action #%s %s.%s failed: %s", row.id, row.area, row.action, tostring(success))
        finish(row.id, false, "error in te_bridge: " .. tostring(success))
        return
    end
    finish(row.id, success, result)
end

Citizen.CreateThread(function()
    while not Schema.ready do Citizen.Wait(1000) end
    while true do
        local rows = Db.await(
            "SELECT id, area, action, payload FROM te_bridge_actions WHERE status = 'pending' ORDER BY id LIMIT ?",
            { BATCH }
        )
        for _, row in ipairs(type(rows) == "table" and rows or {}) do
            debugPrint("action #%s %s.%s", row.id, row.area, row.action)
            run(row)
        end
        Citizen.Wait(POLL_MS)
    end
end)
