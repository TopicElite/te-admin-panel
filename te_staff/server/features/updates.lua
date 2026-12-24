-- Update notice for admins: when a player with the ACE of the setting updateNoticeAce loads a character for the first
-- time after joining, one notification names how many te_ resources have a newer release. The releases come from
-- te_bridge (export getUpdates; te_bridge fetches them, this resource never does HTTP).

local NOTICE_DELAY_MS = 8000
local noticed = {}   -- [source] = true until the player leaves

local function updateCount()
    local ok, updates = pcall(function() return Bridge:getUpdates() end)
    if not ok or type(updates) ~= 'table' then return 0 end
    return #updates
end

AddEventHandler('te_bridge:characterLoaded', function(playerId)
    local src = tonumber(playerId)
    if not src or noticed[src] or not Config.UpdateNoticeAce then return end
    noticed[src] = true
    Citizen.SetTimeout(NOTICE_DELAY_MS, function()
        if not GetPlayerName(src) then return end
        -- an older te_bridge has no TE.aceAllowed: no notice then, rather than a check that lets 0 pass
        if not TE.aceAllowed or not TE.aceAllowed(src, Config.UpdateNoticeAce) then return end
        local count = updateCount()
        if count == 0 then return end
        Bridge:notify(src, {
            title    = T('updates.title'),
            text     = T(count == 1 and 'updates.one' or 'updates.many', { count = count }),
            kind     = 'info',
            duration = 12000,
        })
    end)
end)

AddEventHandler('playerDropped', function()
    noticed[source] = nil
end)
