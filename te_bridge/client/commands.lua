-- Commands that exist only for a key binding (TE.keybind of every resource). Nobody types them, so a chat that lists
-- the player's commands leaves them out (te_hud). FiveM has no native that lists key mappings, hence this register.

local keyOnly = {}   -- [resource] = { [name in lower case] = true }

--- name = one command registered only for a key binding ("+name" and "-name" are reported one by one).
exports("reportKeyCommand", function(name)
    if type(name) ~= "string" or name == "" then return false end
    local resource = GetInvokingResource() or GetCurrentResourceName()
    local list = keyOnly[resource] or {}
    list[name:lower()] = true
    keyOnly[resource] = list
    return true
end)

--- { [name in lower case] = true } of all running resources.
exports("getKeyCommands", function()
    local all = {}
    for _, list in pairs(keyOnly) do
        for name in pairs(list) do all[name] = true end
    end
    return all
end)

AddEventHandler("onClientResourceStop", function(resource) keyOnly[resource] = nil end)
