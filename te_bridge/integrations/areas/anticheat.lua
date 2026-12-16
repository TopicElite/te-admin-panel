-- Anti-cheat grace (server): a script that gives or takes weapons itself (a paintball marker, a hunting
-- rifle) asks the anti-cheat to look away for a few seconds, so it does not ban for that.
--   anticheatGrace(src, seconds) -> true when an anti-cheat took it
-- A provider (also export:/event:) gets (src, seconds). Without an anti-cheat script nothing happens.

Integrations.area("anticheat", {
    side = "server",
    required = { "grace" },
    custom = "grace",
})

Integrations.provide("anticheat", {
    id = "WaveShield",
    resources = { "WaveShield" },
    grace = function(src, seconds) exports.WaveShield:tempBypass(src, seconds) end,
})

if Integrations.IS_SERVER then
    exports("anticheatGrace", function(src, seconds)
        src, seconds = tonumber(src), tonumber(seconds)
        if not src or not seconds or seconds <= 0 then return false end
        return (Integrations.call("anticheat", "grace", src, seconds))
    end)
end
