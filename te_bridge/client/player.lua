-- The own character on the client, the same on ESX, QBCore and Qbox (server/api/clientstate.lua sends it).
--   isPlayerLoaded()  true while a character is loaded
--   getPlayerJob()    { name, label, grade, gradeLabel, gradeName, boss, onDuty } or nil
--   getPlayerCharacterId()  id of the own character (as getCharacterId on the server) or nil
-- Local events for other scripts: te_bridge:playerLoaded(job, characterId), te_bridge:playerUnloaded(),
-- te_bridge:jobChanged(job). Scripts read the state through TE.getJob() & co. (imports/lib.lua), which cache it
-- from these events; calling the exports in a loop serializes the job table every time.

local loaded, job, characterId = false, nil, nil

RegisterNetEvent("te_bridge:client:characterLoaded", function(newJob, newCharacterId)
    loaded, job, characterId = true, newJob, newCharacterId
    TriggerEvent("te_bridge:playerLoaded", job, characterId)
end)

RegisterNetEvent("te_bridge:client:characterUnloaded", function()
    loaded, job, characterId = false, nil, nil
    TriggerEvent("te_bridge:playerUnloaded")
end)

RegisterNetEvent("te_bridge:client:jobChanged", function(newJob)
    job = newJob
    TriggerEvent("te_bridge:jobChanged", job)
end)

CreateThread(function()
    while not NetworkIsPlayerActive(PlayerId()) do Wait(500) end
    TriggerServerEvent("te_bridge:server:requestPlayerState")
end)

exports("isPlayerLoaded", function() return loaded end)
exports("getPlayerJob", function() return job end)
exports("getPlayerCharacterId", function() return characterId end)
