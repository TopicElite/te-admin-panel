-- Job offer of a boss in the app "Dienste" (server/services.lua): the player confirms through the te_bridge
-- area input (dialog script or the GTA fallback).

lib.callback.register('te_jobs:hireAsk', function(boss, label)
    local ok, yes = pcall(function()
        return exports.te_bridge:confirmDialog({ title = L('hire_header'), text = L('hire_text', tostring(boss), tostring(label)) })
    end)
    return ok and yes == true
end)
