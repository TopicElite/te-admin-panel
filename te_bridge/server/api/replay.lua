-- Export replayAt(occurredAtMs, name, ...): imports/lib.lua of another resource sends here a call it kept while
-- te_bridge restarted (class queue: logs, team actions, reports to the panel). The export `name` runs as if called
-- directly, but a report it queues for the panel carries the time the call was made, not the time of the replay.
-- The caller is te_bridge itself here, so lib.lua sets options.resource of `log` before it keeps the call.

exports("replayAt", function(occurredAtMs, name, ...)
    if type(name) ~= "string" or name == "replayAt" then return nil end
    local own = exports[GetCurrentResourceName()]
    return EventQueue.replayed(occurredAtMs, function(...) return own[name](own, ...) end, ...)
end)
