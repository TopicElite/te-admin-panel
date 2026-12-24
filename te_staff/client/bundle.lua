-- Bundle window (te_bundle) for EVERY player. The NUI runs at every player (ui_page), not only at admins, so the
-- window needs neither token nor admin session: only the server opens it (te_staff:bundleData), and it checks every
-- action again against slot, bundleId and owner (server/features/bundle.lua).

local bundleWindowOpen = false

-- keep the focus while the admin menu is open, it still needs it
local function releaseFocus()
    if not panelOpen then SetNuiFocus(false, false) end
end

local NOTIFY_TYPES = { success = true, error = true, warning = true, info = true, inform = true }

RegisterNetEvent('te_staff:bundleData', function(data)
    if type(data) ~= 'table' then return end

    if data.closed then
        if bundleWindowOpen then
            bundleWindowOpen = false
            SendNUIMessage({ action = 'bundleData', data = { closed = true } })
            releaseFocus()
        end
        if type(data.message) == 'string' and data.message ~= '' then
            hudNotify('Bundle', data.message, NOTIFY_TYPES[data.messageType] and data.messageType or 'info')
        end
        return
    end

    bundleWindowOpen = true
    StaffNui.open({ action = 'bundleData', data = data }, { onTimeout = function() bundleWindowOpen = false end })
end)

-- only passed on: the server checks whether the slot still holds the bundle and whose it is
RegisterNUICallback('bundleAction', function(data, cb)
    cb({})
    if not bundleWindowOpen or type(data) ~= 'table' then return end
    TriggerServerEvent('te_staff:bundleAction', data.slot, data.bundleId, data.action, data.name, data.count)
end)

RegisterNUICallback('bundleClosed', function(_, cb)
    cb({})
    bundleWindowOpen = false
    releaseFocus()
end)

-- after a character change the open window belongs to the old character
RegisterNetEvent('te_staff:onCharLogout', function()
    if not bundleWindowOpen then return end
    bundleWindowOpen = false
    SendNUIMessage({ action = 'bundleData', data = { closed = true } })
    releaseFocus()
end)

