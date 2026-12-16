-- Item images: the address to the NUI (server/features/itemimages.lua puts it into GlobalState). Two ways, so no
-- order gets lost: the NUI asks itself when it loads (getItemImageBase), and every later change comes as message
-- itemImageBase.

local STATE_KEY = 'teStaffItemImageBase'

RegisterNUICallback('getItemImageBase', function(_, cb)
    cb({ base = GlobalState[STATE_KEY] })
end)

AddStateBagChangeHandler(STATE_KEY, 'global', function(_, _, value)
    if type(value) == 'string' then
        SendNUIMessage({ action = 'itemImageBase', base = value })
    end
end)
