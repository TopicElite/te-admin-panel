-- Player data of the menu: list rows, detail, money, vehicles, the live health poll and joins/leaves.

MenuPlayers = {}

-- Reading handlers (health, player details) only make sense together with one of these actions. Without the gate
-- every small rank would see server-wide who is down right now.
MenuPlayers.INTEL_PERMS = {
    'revive', 'heal', 'spectate', 'goto', 'bring', 'markplayer', 'kick', 'ban', 'setdimension',
}

local JOIN_PUSH_DELAY_MS = 500

--- Down state from the medical script (te_bridge, area revive): 'downed' | 'unconscious' | 'cardiac_arrest' | 'dead';
--- nil while the player stands. Without a medical script that tells, a ped without health counts as 'dead'.
function GetPlayerDeathStage(p)
    local ok, stage = pcall(function() return Bridge:getDownState(p) end)
    if not ok or type(stage) ~= 'string' then return nil end
    return stage
end

--- { health, armor, isDead, isLastStand, deathStage } or nil without a ped. isLastStand = down but conscious
--- ('downed'), isDead = every worse stage.
function MenuPlayers.healthState(p)
    local ped = GetPlayerPed(p)
    if not ped or not DoesEntityExist(ped) then return nil end
    local stage = GetPlayerDeathStage(p)
    local isLastStand = stage == 'downed'
    return {
        health      = GetEntityHealth(ped),
        armor       = GetPedArmour(ped),
        isDead      = stage ~= nil and not isLastStand,
        isLastStand = isLastStand,
        deathStage  = stage,
    }
end

local function inVehicle(p)
    local ped = GetPlayerPed(p)
    if not ped or not DoesEntityExist(ped) then return false end
    return GetVehiclePedIsIn(ped, false) ~= 0
end

--- Position for the distance in the menu: only x and y, cut to whole metres (the client computes in 2D with its own
--- z). Without OneSync GetPlayerPed is 0 for OTHER players on the server: then no coordinates and no distance
--- rather than a wrong one, like txAdmin's sv_playerlist.lua.
local function coords(p)
    local ped = GetPlayerPed(p)
    if not ped or ped == 0 or not DoesEntityExist(ped) then return nil, nil end
    local c = GetEntityCoords(ped)
    return math.floor(c.x), math.floor(c.y)
end

--- Name, label and grade label of the player's job, or nils.
function MenuPlayers.jobFields(targetId)
    local job = Bridge:getJob(targetId)
    if not job then return nil, nil, nil end
    return job.name, job.label, job.gradeLabel
end

local function withHealth(row, p)
    local health = MenuPlayers.healthState(p) or {}
    row.health, row.armor = health.health, health.armor
    row.isDead, row.isLastStand, row.deathStage = health.isDead or false, health.isLastStand or false, health.deathStage
    return row
end

--- Row of the player list. withJob: also job and the fields the panel fills in later (observed, group colour).
function MenuPlayers.row(p, withJob)
    local ids = getIdentifier(p)
    local row = {
        id       = p, name = GetPlayerName(p), charName = MenuShared.getCharName(p),
        discord  = ids.discordId, ping = GetPlayerPing(p),
        license  = ids.license1Id, license2 = ids.license2Id,
        steam    = ids.steamId, xbl = ids.xblId, live = ids.liveId,
        inVehicle = inVehicle(p),
    }
    if withJob then
        row.isObserved, row.groupColor = false, nil
        row.jobName, row.jobLabel, row.grade = MenuPlayers.jobFields(p)
        -- no source for crime factions, the NUI shows nothing
        row.gangLabel = nil
    end
    return withHealth(row, p)
end

--- Cash, bank and black money for the money tab; nil fields = the framework has no such account (QB has no black
--- money). The NUI expects the ESX names; hasBlack = false hides the card.
local function moneyData(targetId)
    local money = Bridge:getMoney(targetId)
    if not money then return { cash = nil, bank = nil, black_money = nil } end
    return { cash = money.cash, bank = money.bank, black_money = money.black, hasBlack = money.black ~= nil }
end

function MenuPlayers.sendMoney(adminSrc, targetId)
    TriggerClientEvent('te_staff:moneyData', adminSrc, moneyData(targetId))
end

function MenuPlayers.eachSession(fn)
    for _, session in pairs(activeSessions) do fn(session.playerId) end
end

RegisterNetEvent('te_staff:requestStaffCenter', function(token)
    local src = source
    if not MenuShared.session(src, token, 'requestStaffCenter') then return end
    TriggerClientEvent('te_staff:staffCenterData', src, GetStaffCenterData(src))
end)

RegisterNetEvent('te_staff:requestVehicles', function(token, targetId)
    local src = source
    local session = MenuShared.session(src, token, 'requestVehicles')
    if not session then return end
    if not HasAnyPermission(session, { 'givevehicle', 'givevehicledb' }) then return end
    targetId = targetId ~= nil and math.tointeger(tonumber(targetId)) or nil
    if not targetId then return end
    MenuVehicles.ownedBy(targetId, function(vehicles)
        TriggerClientEvent('te_staff:vehicleData', src, vehicles)
    end)
end)

RegisterNetEvent('te_staff:requestMoney', function(token, targetId)
    local src = source
    local session = MenuShared.session(src, token, 'requestMoney')
    if not session or not HasPermission(session, 'changemoney') then return end
    targetId = targetId and math.tointeger(tonumber(targetId))
    if not targetId then return end
    if not Bridge:getCharacterId(targetId) then
        debugPrint("[Money] no character loaded for player %s", tostring(targetId))
    end
    MenuPlayers.sendMoney(src, targetId)
end)

--- Faction ban (te_jobs) for the detail, only with `changejob` (the same right sets and lifts it).
--- frakBan = false (none) | date as text (until, UTC) | nil (no te_jobs, faction bans off or no right);
--- frakBanDays = { max, default } from the settings of te_jobs.
local function factionBan(session, p)
    local banSettings = p and HasPermission(session, 'changejob') and TeJobsFactionBanSettings()
    if not banSettings then return nil, nil end
    local characterId = Bridge:getCharacterId(p)
    if not characterId then return nil, nil end
    local ok, ban = pcall(function() return exports['te_jobs']:GetFactionBan(characterId) end)
    if not ok or type(ban) ~= 'table' then return nil, nil end
    return ban.active and (ban['until'] or T('menu.unknown')) or false,
        { max = banSettings.maxDays, default = banSettings.defaultDays }
end

RegisterNetEvent('te_staff:requestPlayerDetail', function(token, targetId)
    local src = source
    local session = MenuShared.session(src, token, 'requestPlayerDetail')
    if not session or not HasAnyPermission(session, MenuPlayers.INTEL_PERMS) then return end
    local p = tonumber(targetId)
    local jobName, jobLabel, grade = MenuPlayers.jobFields(p)
    -- The dimension only goes along when the session may set it; it would otherwise tell that a player is in an
    -- instance right now (apartment, character creation, event).
    local dimension = nil
    if p and GetPlayerName(p) and HasPermission(session, 'setdimension') then
        dimension = GetPlayerRoutingBucket(p)
    end
    local frakBan, frakBanDays = factionBan(session, p)
    local detail = withHealth({
        id = p, jobName = jobName, jobLabel = jobLabel, grade = grade, gangLabel = nil,
        dimension = dimension, frakBan = frakBan, frakBanDays = frakBanDays,
    }, p)
    TriggerClientEvent('te_staff:playerDetail', src, detail)
end)

RegisterNetEvent('te_staff:requestAllHealthData', function(token)
    local src = source
    local session = MenuShared.session(src, token, 'requestAllHealthData')
    if not session or not HasAnyPermission(session, MenuPlayers.INTEL_PERMS) then return end
    local healthData = {}
    for _, pid in ipairs(GetPlayers()) do
        local p = tonumber(pid)
        local health = MenuPlayers.healthState(p)
        if health then
            local x, y = coords(p)
            healthData[#healthData + 1] = {
                id = p, health = health.health, armor = health.armor,
                isDead = health.isDead, isLastStand = health.isLastStand, deathStage = health.deathStage,
                ping = GetPlayerPing(p),
                inVehicle = inVehicle(p),
                -- raw coordinates that never reach the NUI: the client turns them into a distance and drops them
                x = x, y = y,
            }
        end
    end
    TriggerClientEvent('te_staff:allHealthData', src, healthData)
end)

AddEventHandler('playerJoining', function()
    local src = source
    Citizen.SetTimeout(JOIN_PUSH_DELAY_MS, function()
        local row = MenuPlayers.row(src, false)
        MenuPlayers.eachSession(function(adminSrc) TriggerClientEvent('te_staff:playerJoined', adminSrc, row) end)
    end)
end)

AddEventHandler('playerDropped', function()
    local src = source
    MenuPlayers.eachSession(function(adminSrc) TriggerClientEvent('te_staff:playerLeft', adminSrc, src) end)
    ClearStaffHiddenModes(src)
end)
