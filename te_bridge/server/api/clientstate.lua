-- Hands the state of the own character to its client (client/player.lua): loaded or not and the job.
-- Client events: te_bridge:client:characterLoaded(job, characterId), te_bridge:client:characterUnloaded(),
-- te_bridge:client:jobChanged(job). After a restart of te_bridge the client asks once.

local function jobOf(src)
    return Framework.call("getJob", src)
end

local function characterIdOf(src)
    local character = Framework.call("getCharacter", src)
    return character and character.id or nil
end

AddEventHandler("te_bridge:characterLoaded", function(src)
    TriggerClientEvent("te_bridge:client:characterLoaded", src, jobOf(src), characterIdOf(src))
end)

AddEventHandler("te_bridge:characterUnloaded", function(src)
    TriggerClientEvent("te_bridge:client:characterUnloaded", src)
end)

AddEventHandler("te_bridge:jobChanged", function(src, job)
    TriggerClientEvent("te_bridge:client:jobChanged", src, job or jobOf(src))
end)

RegisterNetEvent("te_bridge:server:requestPlayerState", function()
    local src = source
    local character = Framework.call("getCharacter", src)
    if character then
        TriggerClientEvent("te_bridge:client:characterLoaded", src, jobOf(src), character.id)
    end
end)
