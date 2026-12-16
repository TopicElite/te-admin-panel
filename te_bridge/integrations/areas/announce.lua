-- Announcements to players: a large message a HUD script shows (server-wide news, maintenance …).
-- Server: announce(target, data) sends it to one client or to all (-1); client: announce(data).
--   data = { title?, text, duration? (ms) }
-- A provider (also export:/event:) gets the cleaned-up table. Without a script for announcements the
-- fallback shows it as a message of the area notify.

Integrations.area("announce", {
    side = "client",
    required = { "show" },
    custom = "show",
    fallback = "notify",
})

local DEFAULT_DURATION_MS = 20000

--- The cleaned-up announcement, nil when there is nothing to show. Global for the tests.
function Announce_clean(data)
    if type(data) ~= "table" or type(data.text) ~= "string" or data.text == "" then return nil end
    local duration = tonumber(data.duration)
    return {
        title = type(data.title) == "string" and data.title ~= "" and data.title or nil,
        text = data.text,
        duration = duration and duration > 0 and duration or DEFAULT_DURATION_MS,
    }
end

Integrations.provide("announce", {
    id = "te_hud",
    resources = { "te_hud" },
    priority = 10,
    show = function(data) exports.te_hud:AnnounceData(data) end,
})

Integrations.provide("announce", {
    id = "notify",
    show = function(data)
        local message = Notify_clean({ title = data.title, text = data.text, kind = "info", duration = data.duration })
        if not message or not Integrations.call("notify", "show", message) then
            error("no script for messages (area notify)", 0)
        end
    end,
})

if Integrations.IS_SERVER then
    exports("announce", function(target, data)
        data = Announce_clean(data)
        target = tonumber(target)
        if not data or not target then return false end
        TriggerClientEvent("te_bridge:announce", target, data)
        return true
    end)
else
    local function announce(data)
        data = Announce_clean(data)
        if not data then return false end
        return (Integrations.call("announce", "show", data))
    end
    RegisterNetEvent("te_bridge:announce", announce)
    exports("announce", announce)
end
