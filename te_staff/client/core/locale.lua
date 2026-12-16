-- The client follows the language of the server (GlobalState.teStaffLanguage, set from the setting `language` or
-- the convar te_staff_language) and passes it to the NUI. The NUI also asks once itself (getLocale), because a
-- message sent before the page has loaded is lost.

local function apply(code)
    Locale.set(code)
    SendNUIMessage({ action = 'setLocale', locale = Locale.current() })
end

apply(GlobalState.teStaffLanguage)

-- The operator's command names (setting commands in config/config.lua), before the client registers its commands.
do
    local ok, settings = pcall(function() return exports.te_bridge:loadConfig(GetCurrentResourceName(), 'config/') end)
    TE.setCommands(ok and type(settings) == 'table' and settings.commands or nil)
end

AddStateBagChangeHandler('teStaffLanguage', 'global', function(_, _, value)
    apply(value)
end)

RegisterNUICallback('getLocale', function(_, cb)
    cb({ locale = Locale.current() })
end)
