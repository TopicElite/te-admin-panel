-- Server export banPlayer(playerId, reason, data) for scripts that catch a cheat (a kill-exploit guard):
-- an anticheat script bans, the fallback only kicks. Returns true when the player was banned or kicked,
-- false when the player is not online. A provider gets (playerId, reason, data) and returns true when it
-- banned; data is a table with what the caller found (damage, weapon …), for the ban's evidence.

Integrations.area("ban", {
    side = "server",
    required = { "ban" },
    custom = "ban",
    fallback = "kick",
})

-- built in: no ban list of its own, the player is only kicked with the reason
Integrations.provide("ban", {
    id = "kick",
    ban = function(playerId, reason)
        DropPlayer(playerId, reason)
        return true
    end,
})

Integrations.provide("ban", {
    id = "WaveShield",
    resources = { "WaveShield" },
    ban = function(playerId, reason, data)
        exports.WaveShield:banPlayer(playerId, reason, data, -1)
        return true
    end,
})

if Integrations.IS_SERVER then
    exports("banPlayer", function(playerId, reason, data)
        playerId = tonumber(playerId)
        if not playerId or not GetPlayerName(playerId) then return false end
        reason = type(reason) == "string" and reason ~= "" and reason or "Banned"
        return (Integrations.call("ban", "ban", playerId, reason, type(data) == "table" and data or {})) == true
    end)
end
