-- Last client script: te_bridge runs on this client, every export exists. The server waits for this after a restart of
-- te_bridge before it starts the resources that went down with it (server/status/dependents.lua); otherwise a client
-- could start them first and fail on `@te_bridge/imports/lib.lua` or a missing export.
CreateThread(function()
    TriggerServerEvent("te_bridge:server:clientStarted")
end)
