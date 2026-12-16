-- Team chats: the NUI talks to the server through these callbacks.

RegisterNUICallback('teamchat:send', function(data, cb)
    TriggerServerEvent('te_staff:teamchat:send', cachedToken, data.chatType, data.message, data.replyToId)
    cb({})
end)

RegisterNUICallback('teamchat:loadHistory', function(data, cb)
    TriggerServerEvent('te_staff:teamchat:loadHistory', cachedToken, data.chatType)
    cb({})
end)

RegisterNUICallback('teamchat:showNotif', function(data, cb)
    -- the NUI knows the label of each chat (setting teamChats, sent with openPanel)
    local label = type(data.label) == 'string' and data.label ~= '' and data.label or 'Team Chat'
    hudNotify(label, tostring(data.senderName or '?') .. ': ' .. tostring(data.message or ''), 'info', 5000)
    cb({})
end)

RegisterNetEvent('te_staff:teamchat:receive', function(msgData)
    SendNUIMessage({ action = 'teamchatReceive', msg = msgData })
end)

RegisterNetEvent('te_staff:teamchat:history', function(chatType, messages)
    SendNUIMessage({ action = 'teamchatHistory', chatType = chatType, messages = messages })
end)
