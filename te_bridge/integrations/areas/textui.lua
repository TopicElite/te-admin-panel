-- A hint that stays on screen until it is hidden ("[E] open garage"), client:
--   showTextUI(text)   hideTextUI()
-- Without a text UI script the fallback shows it as GTA help text.

Integrations.area("textui", {
    side = "client",
    required = { "show", "hide" },
    fallback = "native",
})

Integrations.provide("textui", {
    id = "te_hud",
    resources = { "te_hud" },
    priority = 10,
    show = function(text) exports.te_hud:ShowTextUI(text) end,
    hide = function() exports.te_hud:HideTextUI() end,
})

Integrations.provide("textui", {
    id = "ox_lib",
    resources = { "ox_lib" },
    show = function(text) exports.ox_lib:showTextUI(text) end,
    hide = function() exports.ox_lib:hideTextUI() end,
})

-- ---- fallback: help text drawn every frame ----

local shown = nil

Integrations.provide("textui", {
    id = "native",
    show = function(text)
        local first = shown == nil
        shown = text
        if not first then return end
        CreateThread(function()
            while shown do
                BeginTextCommandDisplayHelp("STRING")
                AddTextComponentSubstringPlayerName(shown)
                EndTextCommandDisplayHelp(0, false, false, -1)
                Wait(0)
            end
        end)
    end,
    hide = function() shown = nil end,
})

if not Integrations.IS_SERVER then
    exports("showTextUI", function(text)
        if type(text) ~= "string" or text == "" then return end
        Integrations.call("textui", "show", text)
    end)
    exports("hideTextUI", function() Integrations.call("textui", "hide") end)
end
