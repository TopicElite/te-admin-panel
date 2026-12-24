-- The hub of the area admin (hub/): a list of the admin tools the server says this player may use. A click only asks
-- the server to open the tool; the server checks the right again and opens the tool's own UI.

local open = false

-- The operator's setting like every other window of the server, not the language of the player's game: a German game
-- on an English server would otherwise get this one window in German.
local function language()
    local locale = Config and Config.locale
    return type(locale) == "string" and locale:lower():match("^de%f[%A]") and "de" or "en"
end

local function close()
    if not open then return end
    open = false
    TE.nui.close({ action = "hub:close" })
end

RegisterNetEvent("te_bridge:admin:hub", function(tools)
    open = true
    TE.nui.open({ action = "hub:open", tools = type(tools) == "table" and tools or {}, lang = language() }, {
        onTimeout = function() open = false end,
    })
end)

RegisterNetEvent("te_bridge:admin:openExport", function(resource, fn)
    if type(resource) ~= "string" or type(fn) ~= "string" then return end
    if GetResourceState(resource) ~= "started" then return end
    local ok, err = pcall(function() return exports[resource][fn](exports[resource]) end)
    if not ok then print(("^1[te_bridge] admin tool %s:%s failed: %s^0"):format(resource, fn, tostring(err))) end
end)

local REFUSED = {
    en = "This admin tool is not available to you right now.",
    de = "Dieses Admin-Werkzeug steht dir gerade nicht zur Verfügung.",
}

-- The hub is already closed when the answer comes, so a refusal goes to the game feed.
RegisterNetEvent("te_bridge:admin:opened", function(ok)
    if ok then return end
    BeginTextCommandThefeedPost("STRING")
    AddTextComponentSubstringPlayerName(REFUSED[language()])
    EndTextCommandThefeedPostTicker(false, false)
end)

RegisterNUICallback("hub:open", function(data, cb)
    cb({ ok = true })
    if type(data) ~= "table" or type(data.key) ~= "string" then return end
    close()
    TriggerServerEvent("te_bridge:admin:open", data.key)
end)

RegisterNUICallback("hub:close", function(_, cb)
    close()
    cb({ ok = true })
end)

AddEventHandler("onResourceStop", function(resource)
    if resource == GetCurrentResourceName() and open then SetNuiFocus(false, false) end
end)
