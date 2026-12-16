-- Changes of the panel's security whitelist (server): players on it skip the security checks when they connect.
-- The panel keeps the list itself; scripts that keep their own copy (a queue, an anti-cheat) hear of every change
-- here. Server export whitelistChanged(discordId, whitelisted, reason, updatedBy); a provider gets the same
-- arguments. Nothing is set up by default: nothing listens.
--   integrations = { whitelist = "event:my_queue:whitelistChanged" }

Integrations.area("whitelist", {
    side = "server",
    required = { "changed" },
    custom = "changed",
})

if Integrations.IS_SERVER then
    exports("whitelistChanged", function(discordId, whitelisted, reason, updatedBy)
        if discordId == nil or discordId == "" then return false end
        return (Integrations.call("whitelist", "changed", tostring(discordId),
            whitelisted == true or whitelisted == "true", reason, updatedBy))
    end)
end
