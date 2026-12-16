-- Server export logoutPlayer(playerId): back to the character selection; false without a
-- multicharacter script. A provider gets (playerId).

Integrations.area("logout", {
    side = "server",
    required = { "logout" },
    custom = "logout",
})

Integrations.provide("logout", {
    id = "ZSX_Multicharacter",
    resources = { "ZSX_Multicharacter" },
    logout = function(playerId) TriggerClientEvent("ZSX_Multicharacter:LogoutPlayer", playerId) end,
})

if Integrations.IS_SERVER then
    exports("logoutPlayer", function(playerId)
        playerId = tonumber(playerId)
        if not playerId or not GetPlayerName(playerId) then return false end
        return (Integrations.call("logout", "logout", playerId))
    end)
end
