-- Shared parts of the calls to the panel (server/panel/*.lua). Calls with a callback go out directly;
-- reports without one go through the event queue (EventQueue.push) to keep their order.

Panel = {}

-- The panel module behind the route is switched off: no error, the caller gets the neutral result.
Panel.MODULE_OFF = 204

function Panel.success(status)
    return status >= 200 and status < 300
end

--- Sends a signed request; cb(status, data) with data = the decoded JSON object, or nil when the
--- answer is no JSON object.
function Panel.request(method, path, body, cb)
    Http.send(method, path, body and json.encode(body) or nil, function(status, text)
        local ok, data = pcall(json.decode, text or "")
        cb(status, (ok and type(data) == "table") and data or nil)
    end)
end

--- Logs a failed call with its status; a 200 without a readable answer says so.
function Panel.failed(label, status, log)
    local write = log or errorPrint
    write("%s failed: %s", label, status == 200 and "answer not readable" or ("status " .. tostring(status)))
end

--- A character key for a query parameter. The signature covers the path exactly as sent, so this
--- encoding has to stay the same on both sides.
function Panel.encodeId(id)
    return (tostring(id):gsub(":", "%%3A"))
end

--- A list of ids as "1,2,3": json.encode({}) gives an empty object, which the panel cannot read as a
--- list, and an empty list is the normal case for most of them.
function Panel.idList(ids)
    return table.concat(ids or {}, ",")
end

--- Drops empty list fields: they would go out as {} and the panel would refuse the whole report (400).
--- The panel treats these fields as optional.
function Panel.dropEmptyLists(t, keys)
    if type(t) ~= "table" then return end
    for _, k in ipairs(keys) do
        if type(t[k]) == "table" and next(t[k]) == nil then t[k] = nil end
    end
end
