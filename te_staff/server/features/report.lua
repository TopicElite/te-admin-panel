-- /report <topic> for EVERY player: captures everyone nearby (same dimension) with a screenshot and lets the panel
-- open a support ticket with an internal thread.
--   1. pre-check here (panel settings cached, spam guard, cooldown in memory); the panel decides, the values here only
--      save screenshots that would be thrown away
--   2. snapshot AT ONCE (positions, vehicle, weapon count for the moment of the command)
--   3. screenshots requested in parallel (screenshot-basic, on the server, no upload link at the client); what is done
--      before the panel answers waits in memory
--   4. te_bridge reportCreate → answer with reportId and the text for the reporter
--   5. every screenshot goes on its own to te_bridge reportScreenshot; when the panel refuses, all images are dropped
-- No client code: there is no input field (without a topic comes a hint), and the vehicle is type + model hash +
-- plate, not its display name. The captured players get no notice unless the panel's switch says so.

local SPAM_MS          = 5000    -- double enter / spam, apart from the panel cooldown
local SHOT_TIMEOUT_MS  = 15000
local SHOT_QUALITY     = 0.6     -- jpg, 1080p ~150-450 KB
local CONFIG_REFRESH_MS = 10 * 60 * 1000
local TOPIC_MIN, TOPIC_MAX = 5, 200

-- settings of the panel (GET /api/fivem/report/config); off until the first answer
local reportCfg = { enabled = false, radius = 30, maxPlayers = 15, cooldownSeconds = 600, screenshots = true, screenshotStaff = true }

local function loadReportConfig()
    Bridge:fetchReportConfig(function(data)
        if type(data) ~= 'table' then return end
        reportCfg.enabled         = data.enabled == true
        reportCfg.radius          = tonumber(data.radius) or reportCfg.radius
        reportCfg.maxPlayers      = tonumber(data.maxPlayers) or reportCfg.maxPlayers
        reportCfg.cooldownSeconds = tonumber(data.cooldownSeconds) or reportCfg.cooldownSeconds
        reportCfg.screenshots     = data.screenshots ~= false
        reportCfg.screenshotStaff = data.screenshotStaff ~= false
        debugPrint('[Report] settings: on=%s, radius=%s, max=%s', tostring(reportCfg.enabled), reportCfg.radius, reportCfg.maxPlayers)
    end)
end

CreateThread(function()
    Wait(5000)
    while true do
        loadReportConfig()
        Wait(CONFIG_REFRESH_MS)
    end
end)

--- Export for te_bridge (/v1/report/config/reload): the panel calls it after saving.
function reportConfigReload(_)
    loadReportConfig()
    return json.encode({ success = true })
end

-- spam guard and cooldown (only the pre-check)
local lastAttempt = {}   -- [src] = GetGameTimer() of the last try
local lastAccepted = {}  -- [src] = GetGameTimer() of the last accepted report
local inFlight = {}      -- [src] = true while the panel has not answered

AddEventHandler('playerDropped', function()
    lastAttempt[source] = nil
    lastAccepted[source] = nil
    inFlight[source] = nil
end)

-- screenshot-basic is optional: without it reports go out without images ('skipped' = "not requested" in the
-- panel), with one console line per server start instead of an error per player.
local shotsMissingLogged = false
local function screenshotsAvailable()
    if GetResourceState('screenshot-basic') == 'started' then return true end
    if not shotsMissingLogged then
        shotsMissingLogged = true
        consolePrint('[Report] screenshot-basic is not running, reports go out without screenshots')
    end
    return false
end

local function notify(src, description, ntype)
    Bridge:notify(src, {
        title    = 'Report',
        text     = description,
        kind     = ntype or 'info',
        duration = 8000,
    })
end

-- Weapon names: GetSelectedPedWeapon only gives the hash, ox_inventory knows a label for every WEAPON_*. Hashes are
-- always compared as unsigned 32 bit (joaat and the native give signed values depending on the way).
local UNARMED = joaat('WEAPON_UNARMED') & 0xFFFFFFFF
local weaponLabels

local function u32(h)
    h = math.tointeger(h) or 0
    return h & 0xFFFFFFFF
end

local function weaponLabel(hash)
    local h = u32(hash)
    if h == 0 or h == UNARMED then return nil end
    if not weaponLabels then
        weaponLabels = {}
        local ok, items = pcall(function() return exports.ox_inventory:Items() end)
        if ok and type(items) == 'table' then
            for name, item in pairs(items) do
                if type(name) == 'string' and name:sub(1, 7) == 'WEAPON_' then
                    weaponLabels[u32(joaat(name))] = (type(item) == 'table' and item.label) or name
                end
            end
        end
    end
    return weaponLabels[h] or T('report.weapon', { hash = ('0x%08X'):format(h) })
end

local VEHICLE_TYPES = {
    automobile = true, bike = true, boat = true, heli = true, plane = true, submarine = true, trailer = true, train = true,
}

-- Discord ID as TEXT: 18-19 digits would leave json.encode as a float as a number.
local function discordIdOf(id)
    for _, ident in ipairs(GetPlayerIdentifiers(id)) do
        if ident:sub(1, 8) == 'discord:' then return ident:sub(9) end
    end
    return nil
end

local function round1(v) return math.floor((tonumber(v) or 0) * 10 + 0.5) / 10 end

local function playerInfo(id, origin, isReporter)
    local ped = GetPlayerPed(id)
    if not ped or ped == 0 or not DoesEntityExist(ped) then return nil end
    local c = GetEntityCoords(ped)
    local discord = discordIdOf(id)

    local info = {
        serverId  = id,
        discordId = discord,
        fivemName = GetPlayerName(id) or '',
        charName  = '',
        identifier = '',
        job       = '',
        jobGrade  = '',
        x = round1(c.x), y = round1(c.y), z = round1(c.z),
        distance   = isReporter and 0 or round1(#(c - origin)),
        heightDiff = isReporter and 0 or round1(c.z - origin.z),
        health    = GetEntityHealth(ped),
        armour    = GetPedArmour(ped),
        dead      = false,
        onDuty    = discord ~= nil and IsDutyActive(discord) or false,
        reporter  = isReporter,
        weapon    = weaponLabel(GetSelectedPedWeapon(ped)),
    }

    -- down in any state of the medical script (te_bridge getDownState, server/menu/players.lua)
    info.dead = GetPlayerDeathStage(id) ~= nil

    local character = Bridge:getCharacter(id)
    if character then
        info.charName   = character.name or ''
        info.identifier = character.id or ''
        local job = Bridge:getJob(id)
        if job then
            info.job      = job.label or job.name or ''
            info.jobGrade = job.gradeLabel or ''
        end
    end

    local veh = GetVehiclePedIsIn(ped, false)
    if veh and veh ~= 0 and DoesEntityExist(veh) then
        for seat = -1, 14 do
            if GetPedInVehicleSeat(veh, seat) == ped then info.vehicleSeat = seat break end
        end
        info.vehicleSeat  = info.vehicleSeat or 0
        info.vehiclePlate = (GetVehicleNumberPlateText(veh) or ''):gsub('^%s+', ''):gsub('%s+$', '')
        local kind = GetVehicleType(veh) or ''
        local vtype = T(VEHICLE_TYPES[kind] and ('report.vehicle.' .. kind) or 'report.vehicle.other')
        info.vehicleModel = ('%s (0x%08X)'):format(vtype, u32(GetEntityModel(veh)))
    end
    return info
end

--- The reporter and everyone nearby (same routing bucket), the nearest first.
local function snapshot(src)
    local ped = GetPlayerPed(src)
    if not ped or ped == 0 or not DoesEntityExist(ped) then return nil end
    local origin = GetEntityCoords(ped)
    local bucket = GetPlayerRoutingBucket(src)
    local radius = reportCfg.radius

    local near = {}
    for _, sid in ipairs(GetPlayers()) do
        local id = tonumber(sid)
        if id and id ~= src and GetPlayerRoutingBucket(id) == bucket then
            local p = GetPlayerPed(id)
            if p and p ~= 0 and DoesEntityExist(p) then
                local d = #(GetEntityCoords(p) - origin)
                if d <= radius then near[#near + 1] = { id = id, d = d } end
            end
        end
    end
    table.sort(near, function(a, b) return a.d < b.d end)

    local maxOthers = math.max(0, reportCfg.maxPlayers - 1)
    local players = { playerInfo(src, origin, true) }
    if not players[1] then return nil end
    for i = 1, math.min(#near, maxOthers) do
        local info = playerInfo(near[i].id, origin, false)
        if info then players[#players + 1] = info end
    end

    local shots = reportCfg.screenshots and screenshotsAvailable()
    for _, p in ipairs(players) do
        local want = shots and (reportCfg.screenshotStaff or not p.onDuty)
        p.screenshot = want and 'pending' or 'skipped'
    end

    return {
        reporterServerId  = src,
        reporterDiscordId = discordIdOf(src),
        bucket  = bucket,
        radius  = radius,
        omitted = math.max(0, #near - maxOthers),
        x = round1(origin.x), y = round1(origin.y), z = round1(origin.z),
        players = players,
    }
end

--- cb(image, err): image = data: URI, err = 'timeout' | 'failed'. Calls cb exactly once.
local function requestShot(id, cb)
    local done = false
    local function finish(image, err)
        if done then return end
        done = true
        cb(image, err)
    end
    local ok, e = pcall(function()
        exports['screenshot-basic']:requestClientScreenshot(id, { encoding = 'jpg', quality = SHOT_QUALITY }, function(err, data)
            if err or type(data) ~= 'string' or data == '' then
                debugPrint('[Report] screenshot of %s failed: %s', id, tostring(err))
                finish(nil, 'failed')
            else
                finish(data, nil)
            end
        end)
    end)
    if not ok then
        errorPrint('[Report] screenshot-basic not available: %s', tostring(e))
        finish(nil, 'failed')
        return
    end
    SetTimeout(SHOT_TIMEOUT_MS, function() finish(nil, 'timeout') end)
end

local function startReport(src, rawTopic)
    local topic = tostring(rawTopic or ''):gsub('%s+', ' '):gsub('^%s+', ''):gsub('%s+$', '')

    if not reportCfg.enabled then
        notify(src, T('report.disabled'), 'error')
        return
    end
    -- count characters, not bytes (umlauts), and never cut inside a UTF-8 character: the panel would refuse the body
    local length = utf8.len(topic) or #topic
    if length < TOPIC_MIN then
        notify(src, T('report.topic_missing', { command = TE.commandName('report') }), 'warning')
        return
    end
    if length > TOPIC_MAX then
        local cut = utf8.offset(topic, TOPIC_MAX + 1)
        topic = cut and topic:sub(1, cut - 1) or topic:sub(1, TOPIC_MAX)
    end

    local now = GetGameTimer()
    if inFlight[src] then
        notify(src, T('report.in_progress'), 'warning')
        return
    end
    if lastAttempt[src] and (now - lastAttempt[src]) < SPAM_MS then return end
    lastAttempt[src] = now
    local cooldownMs = reportCfg.cooldownSeconds * 1000
    if lastAccepted[src] and (now - lastAccepted[src]) < cooldownMs then
        local minutes = math.ceil((cooldownMs - (now - lastAccepted[src])) / 60000)
        notify(src, T(minutes == 1 and 'report.cooldown_one' or 'report.cooldown', { minutes = minutes }), 'error')
        return
    end

    local snap = snapshot(src)
    if not snap then
        notify(src, T('report.snapshot_failed'), 'error')
        return
    end
    snap.topic = topic
    inFlight[src] = true

    -- images done before the panel's answer wait here
    local reportId, rejected = nil, false
    local waiting = {}
    local function deliver(id, image, err)
        Bridge:reportScreenshot(reportId, id, image, err)
    end
    for _, p in ipairs(snap.players) do
        if p.screenshot == 'pending' then
            local id = p.serverId
            requestShot(id, function(image, err)
                if rejected then return end
                if reportId then deliver(id, image, err) else waiting[id] = { image = image, err = err } end
            end)
        end
    end

    Bridge:reportCreate(snap, function(res)
        inFlight[src] = nil
        if type(res) ~= 'table' then
            rejected, waiting = true, {}
            notify(src, T('report.create_failed'), 'error')
            return
        end
        if res.accepted and res.reportId then
            reportId = res.reportId
            lastAccepted[src] = GetGameTimer()
            notify(src, res.message or T('report.created'), 'success')
            -- Owner switch "notify captured players" (panel): the text comes with the answer and names nobody.
            if type(res.capturedNotice) == 'string' and res.capturedNotice ~= '' then
                for _, p in ipairs(snap.players) do
                    if tonumber(p.serverId) ~= tonumber(src) then notify(p.serverId, res.capturedNotice, 'info') end
                end
            end
            for id, r in pairs(waiting) do deliver(id, r.image, r.err) end
            waiting = {}
        else
            rejected, waiting = true, {}
            notify(src, res.message or T('report.refused'), 'error')
        end
        consolePrint('[Report] %s (%s): %s -> %s', GetPlayerName(src) or '?', src, topic, res.accepted and ('#' .. tostring(res.reportId)) or 'refused')
    end)
end

-- every player with a character; the whole topic is one argument, numbers in it included
RegisterPlayerCommand('report', T('report.command_help'), T('report.param_name'), T('report.param_help'), startReport)
