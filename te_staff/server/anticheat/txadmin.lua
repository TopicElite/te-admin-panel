-- Bans made in txAdmin go to the panel.

AddEventHandler('txAdmin:events:playerBanned', function(eventData)
    debugPrint("txAdmin ban: %s by %s, reason: %s", eventData.targetName, eventData.author, eventData.reason)
    Bridge:sendTxAdminBan(eventData)
end)
