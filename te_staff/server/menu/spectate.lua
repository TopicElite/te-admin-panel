-- Spectate: the admin follows another player into their routing bucket and hears from their position.

Spectate = {}

-- Bucket before spectating. On the server and NOT in the player's state bag: a client can write its own state bag
-- and would otherwise put itself into any bucket through stopSpectate.
local returnBuckets = {}

-- The admin hears from the target (client), but their own ped stands invisible 15 m below it. With a voice range of
-- 15 m and more the people there would hear the admin "from the ground", so the server mutes them meanwhile
-- (te_bridge, area voice). Only what was muted here is freed; without a voice script, or one that cannot mute, nothing
-- happens (the client tells the admin).
local muted = {}

local function mute(src)
    if muted[src] then return end
    if Bridge:isVoiceMuted(src) == true then return end   -- already muted (e.g. down)
    if Bridge:setVoiceMuted(src, true) then muted[src] = true end
end

local function unmute(src)
    if not muted[src] then return end
    muted[src] = nil
    if not GetPlayerName(src) then return end
    -- down in the meantime: the medical script holds the mute and frees it on revive
    if Bridge:medicalHoldsVoice(src) then return end
    if not Bridge:setVoiceMuted(src, false) then
        errorPrint('Voice: unmuting %s after spectating failed (te_bridge, area voice)', tostring(src))
    end
end

function Spectate.start(src, targetId)
    local targetPed    = GetPlayerPed(targetId)
    local targetCoords = targetPed and GetEntityCoords(targetPed) or nil
    local srcBucket    = GetPlayerRoutingBucket(src)
    local tgtBucket    = GetPlayerRoutingBucket(targetId)
    if srcBucket ~= tgtBucket then
        returnBuckets[src] = srcBucket
        SetPlayerRoutingBucket(src, tgtBucket)
    end
    mute(src)
    TriggerClientEvent('te_staff:doSpectate', src, targetId, targetCoords)
end

--- Bucket and mute back. Also on character logout and when the rank is gone: the client's stopSpectate cannot get
--- through without a session any more.
function RestoreSpectateState(src)
    local previous = returnBuckets[src]
    if previous ~= nil then
        SetPlayerRoutingBucket(src, previous)
        returnBuckets[src] = nil
    end
    unmute(src)
end

AddEventHandler('playerDropped', function()
    local src = source
    returnBuckets[src] = nil
    muted[src] = nil   -- the voice script cleans up the player itself
end)
