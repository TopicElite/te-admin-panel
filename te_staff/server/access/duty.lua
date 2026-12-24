-- Duty mode of the admin menu. Not the immigration service: te_bridge reports that one (area immigration).

-- { [discordId] = { playerId = src, onDutyAt = os.time() } }
dutyPlayers = dutyPlayers or {}

local DUTY_SYNC_MS     = 5 * 60 * 1000
local SYNC_START_DELAY = 5000

local function dutyConfig()
    local duty = Config.Duty or {}
    return {
        dutyOutfitEnabled      = duty.outfit == true,
        dutyEndsWhenOutfitLost = duty.endsWhenOutfitLost == true,
        dutyFreezeNeeds        = duty.freezeNeeds ~= false,
        dutyOutfits            = duty.outfits or { male = {}, female = {} },
    }
end

function GetDutyConfig(callback)
    callback(dutyConfig())
end

--- What the client needs with te_staff:dutyToggle. The outfit only goes along when the client puts it on.
function DutyClientConfig(cfg, session, active, extra)
    local clientCfg = {
        dutyRequired           = session.permissions['dutyRequired'] == true,
        dutyOutfitEnabled      = cfg.dutyOutfitEnabled,
        dutyEndsWhenOutfitLost = cfg.dutyEndsWhenOutfitLost,
        dutyFreezeNeeds        = cfg.dutyFreezeNeeds,
        dutyOutfits            = (active and cfg.dutyOutfitEnabled) and cfg.dutyOutfits or nil,
    }
    for key, value in pairs(extra or {}) do clientCfg[key] = value end
    return clientCfg
end

function IsDutyActive(discordId)
    return dutyPlayers[tostring(discordId)] ~= nil
end

-- The duty state also sits in the server-side state bag `teStaffDuty` of the player (not replicated: the clients
-- would learn which admins are on duty). Other server resources read Player(src).state.teStaffDuty without an export.
local DUTY_BAG = 'teStaffDuty'

local function setDutyBag(playerId, active)
    playerId = tonumber(playerId)
    if not playerId or not GetPlayerName(playerId) then return end
    Player(playerId).state:set(DUTY_BAG, active or nil, false)
end

--- Export isAdminDutyActive: GPS scripts leave admins on duty out of their lists. By server ID, because that is
--- what they know; read from the state bag.
function IsStaffDutyActiveBySource(src)
    src = tonumber(src)
    if not src or not GetPlayerName(src) then return false end
    return Player(src).state[DUTY_BAG] == true
end

function SetPlayerDuty(discordId, playerId, active)
    discordId = tostring(discordId)
    if active then
        dutyPlayers[discordId] = { playerId = playerId, onDutyAt = os.time() }
    else
        dutyPlayers[discordId] = nil
    end
    setDutyBag(playerId, active)
    debugPrint("[Duty] player %s (discord:%s) is %s", playerId, discordId, active and "ON DUTY" or "OFF DUTY")
    Bridge:notifyStaffDuty(discordId, active)
    -- tools of other resources may count IC rights, which follow duty: the bar has to follow too
    if StaffAdminTools then StaffAdminTools.pushToSessions() end
end

AddEventHandler('playerDropped', function()
    local discordId = getDiscordId(source)
    if discordId and dutyPlayers[tostring(discordId)] then
        dutyPlayers[tostring(discordId)] = nil
        debugPrint("[Duty] duty ended by disconnect for discord:%s", discordId)
        Bridge:notifyStaffDuty(discordId, false)
    end
end)

-- The single reports miss e.g. a restart of te_staff (dutyPlayers is empty afterwards without anyone being signed
-- off). So the whole list goes to the panel right after the start and every few minutes; it closes missing
-- sessions and opens new ones.
Citizen.CreateThread(function()
    Citizen.Wait(SYNC_START_DELAY)
    while true do
        local ids = {}
        for discordId in pairs(dutyPlayers) do ids[#ids + 1] = tostring(discordId) end
        table.sort(ids)
        Bridge:syncStaffDuty(ids)
        Citizen.Wait(DUTY_SYNC_MS)
    end
end)

AddEventHandler('onResourceStop', function(resourceName)
    if resourceName ~= GetCurrentResourceName() then return end
    for _, entry in pairs(dutyPlayers) do
        if entry.playerId then
            TriggerClientEvent('te_staff:dutyReset', entry.playerId)
            setDutyBag(entry.playerId, false)
        end
    end
    dutyPlayers = {}
    consolePrint("[Duty] every duty state reset (resource stop)")
end)
