-- Client export setInvincible(enabled), for medical scripts that count injuries on their own; the natives
-- stay with the caller. A provider gets (enabled).

Integrations.area("invincible", {
    side = "client",
    required = { "set" },
    custom = "set",
})

if not Integrations.IS_SERVER then
    exports("setInvincible", function(enabled)
        return (Integrations.call("invincible", "set", enabled == true))
    end)
end
