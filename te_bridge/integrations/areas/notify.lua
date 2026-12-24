-- Messages to the player. Server: notify(src, data) sends it to that client; client: notify(data).
--   data = { title?, text, kind? = success|error|warning|info, duration? (ms), id?, sound? }
-- A provider (also export:/event:) gets the cleaned-up table.
-- Client event te_bridge:notified(data, shown) after every message, for scripts that log or test what a player saw.

Integrations.area("notify", {
    side = "client",
    required = { "show" },
    custom = "show",
})

local POSITIONS = {
    ["top-right"] = true, ["top"] = true, ["top-left"] = true, ["center-right"] = true, ["center-left"] = true,
    ["bottom-right"] = true, ["bottom"] = true, ["bottom-left"] = true,
}

--- Setting notifyPosition when it is a known position, else nil (the provider's own default). Global for the tests.
function Notify_position(value)
    return type(value) == "string" and POSITIONS[value] and value or nil
end

Integrations.provide("notify", {
    id = "te_hud",
    resources = { "te_hud" },
    priority = 10,
    show = function(data) exports.te_hud:NotifyData(data) end,
})

Integrations.provide("notify", {
    id = "ox_lib",
    resources = { "ox_lib" },
    show = function(data)
        TriggerEvent("ox_lib:notify", {
            id = data.id, title = data.title, description = data.text, duration = data.duration,
            type = data.kind == "info" and "inform" or data.kind,
            position = Notify_position(Config and Config.notifyPosition),
        })
    end,
})

Integrations.provide("notify", {
    id = "esx",
    resources = { "es_extended" },
    show = function(data)
        TriggerEvent("esx:showNotification", data.text, data.kind == "warning" and "info" or data.kind,
            data.duration, data.title)
    end,
})

Integrations.provide("notify", {
    id = "qbcore",
    resources = { "qbx_core", "qb-core" },
    show = function(data)
        local qbType = (data.kind == "info" or data.kind == "warning") and "primary" or data.kind
        TriggerEvent("QBCore:Notify", data.title and { text = data.text, caption = data.title } or data.text,
            qbType, data.duration)
    end,
})

local function normKind(kind)
    if kind == "success" or kind == "error" or kind == "warning" then return kind end
    return "info"
end

--- The cleaned-up message, nil when there is nothing to show. Global for the tests.
function Notify_clean(data)
    if type(data) ~= "table" or type(data.text) ~= "string" or data.text == "" then return nil end
    return {
        title = type(data.title) == "string" and data.title ~= "" and data.title or nil,
        text = data.text,
        kind = normKind(data.kind),
        duration = tonumber(data.duration),
        id = data.id,
        sound = data.sound,
    }
end

if Integrations.IS_SERVER then
    exports("notify", function(src, data)
        data = Notify_clean(data)
        if data then TriggerClientEvent("te_bridge:notify", src, data) end
    end)
else
    local function notify(data)
        data = Notify_clean(data)
        if not data then return false end
        local shown = Integrations.call("notify", "show", data)
        TriggerEvent("te_bridge:notified", data, shown)
        return shown
    end
    RegisterNetEvent("te_bridge:notify", notify)
    exports("notify", notify)
end
