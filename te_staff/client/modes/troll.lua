-- Troll menu on the client: the effects themselves, their end, and slap/kick of the quick menu without choosing a
-- player. The catalog is config/shared/troll.lua.

local TIMER_GRACE_MS   = 1000
local LANDING_REASON    = 'troll_landing'
local LANDING_GUARD_MS  = 15000
local LANDING_SETTLE_MS = 1000
local PHANTOM_COUNT    = 8
local PHANTOM_RADIUS   = 5.0
local PHANTOM_RETARGET = 1500
local PHANTOM_LEASH    = 25.0
local PHANTOM_MODELS   = {
    'a_m_y_skater_01', 'a_f_y_tourist_01', 'a_m_m_tourist_01', 'a_f_y_hipster_01',
    'a_m_y_hipster_01', 'a_m_m_business_01', 's_m_y_clown_01', 'a_m_y_runner_01',
}

trollActiveList = {}

local active = {}
local threadRunning = false
local landingRun = 0

local function drivenVehicle(ped)
    local veh = GetVehiclePedIsIn(ped, false)
    if veh ~= 0 and GetPedInVehicleSeat(veh, -1) == ped then return veh end
    return 0
end

local function disableControls(...)
    for _, control in ipairs({ ... }) do
        DisableControlAction(0, control, true)
    end
end

-- swarming NPCs

local phantoms = {}
local phantomRun = 0
local phantomNextMove = 0

local function phantomSpot(center)
    local angle = math.random() * math.pi * 2
    local dist  = 2.0 + math.random() * PHANTOM_RADIUS
    local x, y  = center.x + math.cos(angle) * dist, center.y + math.sin(angle) * dist
    local found, z = GetGroundZFor_3dCoord(x, y, center.z + 2.0, false)
    return x, y, found and z or (center.z - 1.0)
end

local function spawnPhantom(hash, center)
    local x, y, z = phantomSpot(center)
    local npc = CreatePed(4, hash, x, y, z, math.random(0, 359) + 0.0, false, false)
    if npc == 0 then return end
    SetEntityInvincible(npc, true)
    SetBlockingOfNonTemporaryEvents(npc, true)
    SetPedCanBeTargetted(npc, false)
    SetPedCanRagdoll(npc, false)
    SetPedFleeAttributes(npc, 0, false)
    phantoms[#phantoms + 1] = npc
end

local function startPhantoms()
    phantomRun = phantomRun + 1
    local run = phantomRun
    phantomNextMove = 0
    CreateThread(function()
        local models = {}
        for _, name in ipairs(PHANTOM_MODELS) do
            local hash = GetHashKey(name)
            if IsModelInCdimage(hash) then
                RequestModel(hash)
                models[#models + 1] = hash
            end
        end
        local deadline = GetGameTimer() + 5000
        for _, hash in ipairs(models) do
            while not HasModelLoaded(hash) and GetGameTimer() < deadline do Wait(50) end
        end
        if run == phantomRun and #models > 0 then
            local center = GetEntityCoords(PlayerPedId())
            for i = 1, PHANTOM_COUNT do
                local hash = models[(i - 1) % #models + 1]
                if HasModelLoaded(hash) then spawnPhantom(hash, center) end
            end
        end
        for _, hash in ipairs(models) do SetModelAsNoLongerNeeded(hash) end
    end)
end

local function tickPhantoms(ped, now)
    local veh    = GetVehiclePedIsIn(ped, false)
    local center = GetEntityCoords(ped)
    local move   = now >= phantomNextMove
    if move then phantomNextMove = now + PHANTOM_RETARGET end
    for _, npc in ipairs(phantoms) do
        if DoesEntityExist(npc) then
            SetEntityNoCollisionEntity(npc, ped, false)
            if veh ~= 0 then SetEntityNoCollisionEntity(npc, veh, false) end
            if move then
                local x, y, z = phantomSpot(center)
                if #(GetEntityCoords(npc) - center) > PHANTOM_LEASH then
                    SetEntityCoords(npc, x, y, z, false, false, false, false)
                end
                TaskGoStraightToCoord(npc, x, y, z, 1.0 + math.random() * 2.0, -1, 0.0, 0.0)
            end
        end
    end
end

local function stopPhantoms()
    phantomRun = phantomRun + 1
    for _, npc in ipairs(phantoms) do
        if DoesEntityExist(npc) then DeleteEntity(npc) end
    end
    phantoms = {}
end

-- landing protection

local function clearLandingGuard()
    landingRun = landingRun + 1
    setStaffInvincible(LANDING_REASON, false)
end

local function guardLanding()
    landingRun = landingRun + 1
    local run = landingRun
    local ped = PlayerPedId()
    setStaffInvincible(LANDING_REASON, true)
    CreateThread(function()
        local deadline = GetGameTimer() + LANDING_GUARD_MS
        Wait(500)
        while run == landingRun and GetGameTimer() < deadline
            and (IsPedFalling(ped) or IsEntityInAir(ped) or IsPedRagdoll(ped)) do
            Wait(100)
        end
        Wait(LANDING_SETTLE_MS)
        if run == landingRun then clearLandingGuard() end
    end)
end

local launchEffect = {
    start = function(force)
        local ped = PlayerPedId()
        guardLanding()
        SetPedToRagdoll(ped, 3000, 4000, 0, false, false, false)
        ApplyForceToEntity(ped, 1, 0.0, 0.0, force.z + 0.0, 0.0, 0.0, 0.0, 0, false, true, true, false, true)
    end,
}

-- remembered vehicle

local steerVeh, gripVeh, stallVeh, doorsVeh = nil, nil, nil, nil
local quakeNext, swerveNext = 0, 0

-- effects

local handlers = {
    drunkvision = {
        start = function()
            ShakeGameplayCam('DRUNK_SHAKE', 1.0)
            SetTimecycleModifier('spectator5')
            SetTimecycleModifierStrength(0.7)
        end,
        stop = function()
            StopGameplayCamShaking(true)
            ClearTimecycleModifier()
        end,
    },
    drugtrip = {
        start = function()
            AnimpostfxPlay('DrugsMichaelAliensFight', 0, true)
            ShakeGameplayCam('FAMILY5_DRUG_TRIP_SHAKE', 1.0)
        end,
        stop = function()
            AnimpostfxStop('DrugsMichaelAliensFight')
            StopGameplayCamShaking(true)
        end,
    },
    earthquake = {
        start = function() quakeNext = 0 end,
        tick = function(_, now)
            if now < quakeNext then return end
            quakeNext = now + 3000
            ShakeGameplayCam('LARGE_EXPLOSION_SHAKE', 0.4)
        end,
        stop = function() StopGameplayCamShaking(true) end,
    },
    blackout = {
        start = function() DoScreenFadeOut(400) end,
        stop = function() DoScreenFadeIn(400) end,
    },
    noradar = {
        start = function() DisplayRadar(false) end,
        tick = function() DisplayRadar(false) end,
        stop = function() DisplayRadar(true) end,
    },
    selfinvisible = {
        start = function() end,
        tick = function(ped) SetEntityLocallyInvisible(ped) end,
        stop = function() end,
    },
    phantoms = {
        start = startPhantoms,
        tick = tickPhantoms,
        stop = stopPhantoms,
    },

    slap = {
        start = function(force)
            local ped = PlayerPedId()
            guardLanding()
            SetPedToRagdoll(ped, 3000, 3000, 0, false, false, false)
            ApplyForceToEntity(ped, 1, force.x + 0.0, force.y + 0.0, force.z + 0.0, 0.0, 0.0, 0.0, 0, false, true, true, false, true)
        end,
    },
    ragdoll = {
        start = function()
            local ms = math.random(2000, 4000)
            guardLanding()
            SetPedToRagdoll(PlayerPedId(), ms, ms, 0, false, false, false)
        end,
    },
    spin = {
        start = function() end,
        tick = function(ped) SetEntityHeading(ped, (GetEntityHeading(ped) + 12.0) % 360.0) end,
        stop = function() end,
    },
    launch = launchEffect,
    launchmid = launchEffect,
    launchhigh = launchEffect,
    stall = {
        start = function()
            local veh = drivenVehicle(PlayerPedId())
            if veh == 0 then return end
            stallVeh = veh
            SetVehicleEngineOn(veh, false, true, true)
        end,
        stop = function()
            if stallVeh and DoesEntityExist(stallVeh) then
                SetVehicleEngineOn(stallVeh, GetIsVehicleEngineRunning(stallVeh), true, false)
            end
            stallVeh = nil
        end,
    },
    doors = {
        start = function()
            local veh = drivenVehicle(PlayerPedId())
            if veh == 0 then return end
            doorsVeh = veh
            for door = 0, 5 do SetVehicleDoorOpen(veh, door, false, false) end
        end,
        stop = function()
            if doorsVeh and DoesEntityExist(doorsVeh) then SetVehicleDoorsShut(doorsVeh, false) end
            doorsVeh = nil
        end,
    },
    eject = {
        start = function()
            local ped = PlayerPedId()
            local veh = GetVehiclePedIsIn(ped, false)
            if veh ~= 0 then TaskLeaveVehicle(ped, veh, 0) end
        end,
    },

    nomove = {
        start = function() end,
        tick = function() disableControls(30, 31) end,
        stop = function() end,
    },
    invertmove = {
        start = function() end,
        tick = function()
            SetControlNormal(0, 30, GetControlNormal(0, 34) - GetControlNormal(0, 35))
            SetControlNormal(0, 31, GetControlNormal(0, 32) - GetControlNormal(0, 33))
        end,
        stop = function() end,
    },
    invertsteer = {
        start = function() end,
        tick = function(ped)
            local veh = drivenVehicle(ped)
            if steerVeh and steerVeh ~= veh and DoesEntityExist(steerVeh) then SetVehicleSteerBias(steerVeh, 0.0) end
            steerVeh = veh ~= 0 and veh or nil
            disableControls(59)
            if steerVeh then SetVehicleSteerBias(steerVeh, GetDisabledControlNormal(0, 59)) end
        end,
        stop = function()
            if steerVeh and DoesEntityExist(steerVeh) then SetVehicleSteerBias(steerVeh, 0.0) end
            steerVeh = nil
        end,
    },
    drunkdrive = {
        start = function() swerveNext = 0 end,
        tick = function(ped, now)
            if now < swerveNext then return end
            swerveNext = now + math.random(2000, 4000)
            local veh = drivenVehicle(ped)
            if veh ~= 0 then TaskVehicleTempAction(ped, veh, math.random(7, 8), 700) end
        end,
        stop = function() end,
    },
    nosprintjump = {
        start = function() end,
        tick = function() disableControls(21, 22) end,
        stop = function() end,
    },
    noshoot = {
        start = function() end,
        tick = function()
            DisablePlayerFiring(PlayerId(), true)
            disableControls(24, 25)
        end,
        stop = function() end,
    },
    noexit = {
        start = function() end,
        tick = function() disableControls(75) end,
        stop = function() end,
    },
    icegrip = {
        start = function()
            local veh = drivenVehicle(PlayerPedId())
            if veh == 0 then return end
            gripVeh = veh
            SetVehicleReduceGrip(veh, true)
        end,
        stop = function()
            if gripVeh and DoesEntityExist(gripVeh) then SetVehicleReduceGrip(gripVeh, false) end
            gripVeh = nil
        end,
    },
}

-- running and ending

local function stopEffect(effect)
    local entry = active[effect]
    if not entry then return end
    active[effect] = nil
    local ok, err = pcall(entry.handler.stop)
    if not ok then logger.error('troll effect %s: stop failed: %s', effect, tostring(err)) end
end

function trollResetAll()
    for effect in pairs(active) do stopEffect(effect) end
    clearLandingGuard()
end

local function ensureThread()
    if threadRunning then return end
    threadRunning = true
    CreateThread(function()
        while next(active) do
            local ped, now = PlayerPedId(), GetGameTimer()
            if IsEntityDead(ped) then
                trollResetAll()
                break
            end
            local anyTick = false
            for effect, entry in pairs(active) do
                if now >= entry.endsAt then
                    stopEffect(effect)
                elseif entry.handler.tick then
                    anyTick = true
                    local ok, err = pcall(entry.handler.tick, ped, now)
                    if not ok then
                        logger.error('troll effect %s: %s', effect, tostring(err))
                        stopEffect(effect)
                    end
                end
            end
            Wait(anyTick and 0 or 250)
        end
        threadRunning = false
    end)
end

RegisterNetEvent('te_staff:trollStart', function(effect, duration, nonce, data)
    local def, handler = TrollEffects[effect], handlers[effect]
    if not def or not handler or IsEntityDead(PlayerPedId()) then return end
    if def.instant then
        handler.start(data)
        return
    end
    stopEffect(effect)
    local seconds = math.min(tonumber(duration) or def.default, def.max)
    active[effect] = { handler = handler, nonce = nonce, endsAt = GetGameTimer() + seconds * 1000 + TIMER_GRACE_MS }
    handler.start(seconds)
    ensureThread()
end)

RegisterNetEvent('te_staff:trollStop', function(effect)
    stopEffect(effect)
end)

RegisterNetEvent('te_staff:trollVehicleForce', function(netId, x, y, z)
    Wait(500)
    if not NetworkDoesEntityExistWithNetworkId(netId) then return end
    local veh = NetworkGetEntityFromNetworkId(netId)
    if veh == 0 or not DoesEntityExist(veh) then return end
    ApplyForceToEntityCenterOfMass(veh, 1, x + 0.0, y + 0.0, z + 0.0, false, false, true, false)
end)

RegisterNetEvent('te_staff:trollState', function(list)
    trollActiveList = list or {}
    SendNUIMessage({ action = 'trollState', active = trollActiveList })
    if quickMenuOpen then sendQmUpdate() end
end)

AddEventHandler('onResourceStop', function(resourceName)
    if resourceName == GetCurrentResourceName() then trollResetAll() end
end)

RegisterNUICallback('trollCatalog', function(_, cb)
    local effects = {}
    for _, id in ipairs(TrollOrder) do
        local def = TrollEffects[id]
        if def then
            effects[#effects + 1] = {
                id = id, label = TrollEffectLabel(id), group = def.group, instant = def.instant == true,
                default = def.default, max = def.max,
            }
        end
    end
    local groups = {}
    for i, g in ipairs(TrollGroups) do groups[i] = { id = g.id, label = TrollGroupLabel(g.id), right = g.right } end
    cb({ groups = groups, effects = effects })
end)

-- quick menu: slap and vehicle kick without choosing a player

local function requestAnimDict(dict)
    if HasAnimDictLoaded(dict) then return end
    RequestAnimDict(dict)
    local deadline = GetGameTimer() + 5000
    while not HasAnimDictLoaded(dict) and GetGameTimer() < deadline do Wait(10) end
end

local function vehicleInFront(ped, maxDist)
    local from = GetEntityCoords(ped)
    local to   = from + (GetEntityForwardVector(ped) * maxDist)
    local ray  = StartShapeTestCapsule(from.x, from.y, from.z + 0.5, to.x, to.y, to.z + 0.5, 0.75, 10, ped, 7)
    local _, hit, _, _, entity = GetShapeTestResult(ray)
    if hit == 1 and entity ~= 0 and DoesEntityExist(entity) and IsEntityAVehicle(entity) then return entity end

    local guess = GetOffsetFromEntityInWorldCoords(ped, 0.0, 2.0, 0.0)
    local veh   = GetClosestVehicle(guess.x, guess.y, guess.z, 3.0, 0, 70)
    if veh ~= 0 and DoesEntityExist(veh) and IsEntityAVehicle(veh) then return veh end
    return nil
end

function trollSlapNearest()
    TriggerServerEvent('te_staff:action', cachedToken, 'troll', GetPlayerServerId(PlayerId()), { effect = 'slap', nearest = true })
end

function trollKickFront()
    local ped = PlayerPedId()
    local veh = not IsPedInAnyVehicle(ped, false) and vehicleInFront(ped, 3.0) or nil
    local netId = veh and NetworkGetNetworkIdFromEntity(veh) or 0
    if netId == 0 then
        SendNUIMessage({ action = 'actionError', message = T('troll.no_vehicle_ahead') })
        return
    end
    TriggerServerEvent('te_staff:action', cachedToken, 'troll', GetPlayerServerId(PlayerId()), { effect = 'carkick', netId = netId })
end

RegisterNetEvent('te_staff:trollAnim', function(effect)
    local ped = PlayerPedId()
    if effect == 'slap' then
        requestAnimDict('melee@unarmed@streamed_variations')
        TaskPlayAnim(ped, 'melee@unarmed@streamed_variations', 'plyr_takedown_front_slap', 8.0, -8.0, 1500, 0, 0, false, false, false)
    elseif effect == 'carkick' then
        requestAnimDict('missheistdockssetup1ig_13@kick_idle')
        TaskPlayAnim(ped, 'missheistdockssetup1ig_13@kick_idle', 'guard_beatup_kickidle_guard1', 4.0, -4.0, 900, 0, 0.0, false, false, false)
    end
end)
