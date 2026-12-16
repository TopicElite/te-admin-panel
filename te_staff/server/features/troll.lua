-- Troll menu on the server: rights, protection of staff on duty, running effects and their end. The catalog is
-- config/shared/troll.lua; actions troll, trollstop, trollstopall of te_staff:action.

local MAX_ACTIVE   = 3
local MIN_GAP_MS   = 1000
local SLAP_RANGE   = 3.0
local KICK_RANGE   = 8.0
local SLAP_PUSH    = 15.0
local SLAP_UP      = 25.0
local KICK_PUSH    = 60.0
local KICK_UP      = 25.0
local HOP_UP       = 15.0

local TROLL_RIGHTS = {}
for _, group in ipairs(TrollGroups) do TROLL_RIGHTS[#TROLL_RIGHTS + 1] = group.right end

local activeTrolls = {}
local lastStart = {}
local nextNonce = 0

local function _fail(src, key, vars)
    TriggerClientEvent('te_staff:actionError', src, 'troll', T(key, vars))
end

local function _ok(src, key, vars)
    TriggerClientEvent('te_staff:actionSuccess', src, 'troll', T(key, vars))
end

local function _log(session, targetId, effect, def, state, duration, note)
    local label = TrollEffectLabel(effect)
    local reason = duration and ('%s, %d s'):format(label, duration) or label
    if note then reason = reason .. ' (' .. note .. ')' end
    MenuShared.logAction(session, 'troll', targetId, reason, {
        effect = effect, group = def.group, duration = duration, state = state,
    })
end

local function _pushState()
    local list, now = {}, GetGameTimer()
    for targetId, effects in pairs(activeTrolls) do
        for effect, entry in pairs(effects) do
            list[#list + 1] = {
                target    = targetId,
                effect    = effect,
                remaining = math.max(0, math.ceil((entry.endsAt - now) / 1000)),
            }
        end
    end
    for _, session in pairs(activeSessions) do
        if HasAnyPermission(session, TROLL_RIGHTS) then
            TriggerClientEvent('te_staff:trollState', session.playerId, list)
        end
    end
end

local function _remove(targetId, effect)
    local effects = activeTrolls[targetId]
    if not effects then return end
    effects[effect] = nil
    if not next(effects) then activeTrolls[targetId] = nil end
end

local function _isProtected(adminSrc, targetId)
    if targetId == adminSrc then return false end
    local discordId = getDiscordId(targetId)
    return discordId ~= nil and IsDutyActive(discordId)
end

local function _nearestPlayer(src, range)
    local coords = GetEntityCoords(GetPlayerPed(src))
    local bucket = GetPlayerRoutingBucket(src)
    local best, bestDist = nil, range + 0.1
    for _, id in ipairs(GetPlayers()) do
        local candidate = tonumber(id)
        if candidate ~= src and GetPlayerRoutingBucket(candidate) == bucket then
            local dist = #(GetEntityCoords(GetPlayerPed(candidate)) - coords)
            if dist < bestDist then best, bestDist = candidate, dist end
        end
    end
    return best
end

local function _vehicleOf(targetId)
    local ped = GetPlayerPed(targetId)
    local veh = (ped and ped ~= 0) and GetVehiclePedIsIn(ped, false) or 0
    return veh, ped
end

local function _checkPosition(def, targetId)
    local veh, ped = _vehicleOf(targetId)
    if def.foot and veh ~= 0 then return 'troll.in_vehicle' end
    if def.vehicle == 'inside' and veh == 0 then return 'troll.not_in_vehicle' end
    if def.vehicle == 'driver' and (veh == 0 or GetPedInVehicleSeat(veh, -1) ~= ped) then
        return 'troll.not_driving'
    end
    return nil
end

local function _duration(def, requested)
    local value = tonumber(requested)
    if not value or value ~= value then return def.default end
    return math.max(1, math.min(def.max, math.floor(value)))
end

local function _forwardFrom(src)
    local rad = math.rad(GetEntityHeading(GetPlayerPed(src)))
    return -math.sin(rad), math.cos(rad)
end

local function _vehicleForce(veh, fallback, x, y, z)
    local owner = NetworkGetEntityOwner(veh)
    if not owner or owner <= 0 then owner = fallback end
    TriggerClientEvent('te_staff:trollVehicleForce', owner, NetworkGetNetworkIdFromEntity(veh), x, y, z)
end

local function _resolveKick(src, targetId, netId)
    if netId == nil then
        local veh = _vehicleOf(targetId)
        if veh == 0 then return nil, nil, 'troll.not_in_vehicle' end
        return veh, targetId
    end
    local id  = math.tointeger(tonumber(netId))
    local veh = id and NetworkGetEntityFromNetworkId(id) or 0
    if not veh or veh == 0 or not DoesEntityExist(veh) or GetEntityType(veh) ~= 2 then
        return nil, nil, 'troll.vehicle_gone'
    end
    if #(GetEntityCoords(veh) - GetEntityCoords(GetPlayerPed(src))) > KICK_RANGE then
        return nil, nil, 'troll.vehicle_far'
    end
    local driver = GetPedInVehicleSeat(veh, -1)
    if driver and driver ~= 0 and IsPedAPlayer(driver) then
        return veh, NetworkGetEntityOwner(driver)
    end
    return veh, nil
end

local function _startInstant(src, session, targetId, effect, def, payload)
    if effect == 'slap' then
        local fx, fy = _forwardFrom(src)
        TriggerClientEvent('te_staff:trollStart', targetId, effect, 0, 0, { x = fx * SLAP_PUSH, y = fy * SLAP_PUSH, z = SLAP_UP })
    elseif def.up then
        TriggerClientEvent('te_staff:trollStart', targetId, effect, 0, 0, { z = def.up })
    elseif effect == 'carkick' then
        local veh, kickTarget, err = _resolveKick(src, targetId, payload.netId)
        if not veh then
            _fail(src, err)
            return false
        end
        if kickTarget and _isProtected(src, kickTarget) then
            _fail(src, 'troll.protected')
            return false
        end
        local fx, fy = _forwardFrom(src)
        _vehicleForce(veh, src, fx * KICK_PUSH, fy * KICK_PUSH, KICK_UP)
        _log(session, kickTarget, effect, def, 'start')
        return true, true
    elseif effect == 'carhop' then
        local veh = _vehicleOf(targetId)
        _vehicleForce(veh, targetId, 0.0, 0.0, HOP_UP)
    else
        TriggerClientEvent('te_staff:trollStart', targetId, effect, 0, 0)
    end
    return true
end

local function trollStart(src, session, targetId, payload)
    local effect = payload.effect
    local def    = type(effect) == 'string' and TrollEffects[effect] or nil
    local nearby = payload.nearest == true or payload.netId ~= nil
    if not def then return _fail(src, 'troll.unknown_effect') end
    if not HasPermission(session, def.right) then return _fail(src, 'troll.no_right') end

    if payload.nearest == true then
        targetId = _nearestPlayer(src, SLAP_RANGE)
        if not targetId then return _fail(src, 'troll.nobody_near') end
    end
    if _isProtected(src, targetId) then return _fail(src, 'troll.protected') end
    local positionError = _checkPosition(def, targetId)
    if positionError then return _fail(src, positionError) end

    local effects = activeTrolls[targetId]
    if not def.instant and effects then
        if effects[effect] then return _fail(src, 'troll.already_running') end
        local count = 0
        for other in pairs(effects) do
            count = count + 1
            if def.slot and TrollEffects[other].slot == def.slot then
                return _fail(src, 'troll.slot_busy', { effect = TrollEffectLabel(other) })
            end
        end
        if count >= MAX_ACTIVE then
            return _fail(src, 'troll.max_active', { max = MAX_ACTIVE })
        end
    end

    local gapKey = src .. ':' .. targetId
    local now    = GetGameTimer()
    if lastStart[gapKey] and now - lastStart[gapKey] < MIN_GAP_MS then
        return _fail(src, 'troll.wait')
    end
    lastStart[gapKey] = now

    if def.instant then
        local ok, logged = _startInstant(src, session, targetId, effect, def, payload)
        if not ok then return end
        if nearby then TriggerClientEvent('te_staff:trollAnim', src, effect) end
        if not logged then _log(session, targetId, effect, def, 'start') end
        _ok(src, 'troll.triggered', { effect = TrollEffectLabel(effect) })
        return
    end

    local duration = _duration(def, payload.duration)
    nextNonce = nextNonce + 1
    local nonce = nextNonce
    activeTrolls[targetId] = effects or {}
    activeTrolls[targetId][effect] = {
        by = src, session = session, nonce = nonce, duration = duration, endsAt = now + duration * 1000,
    }
    TriggerClientEvent('te_staff:trollStart', targetId, effect, duration, nonce)
    _log(session, targetId, effect, def, 'start', duration)
    _ok(src, 'troll.running', { effect = TrollEffectLabel(effect), seconds = duration })
    _pushState()

    Citizen.SetTimeout(duration * 1000, function()
        local current = activeTrolls[targetId] and activeTrolls[targetId][effect]
        if not current or current.nonce ~= nonce then return end
        _remove(targetId, effect)
        TriggerClientEvent('te_staff:trollStop', targetId, effect)
        _log(current.session, targetId, effect, def, 'expired', duration)
        _pushState()
    end)
end

local function trollStop(src, session, targetId, payload)
    if not HasAnyPermission(session, TROLL_RIGHTS) then return end
    local effect  = payload.effect
    local entry   = type(effect) == 'string' and activeTrolls[targetId] and activeTrolls[targetId][effect] or nil
    if not entry then return _fail(src, 'troll.not_running') end
    _remove(targetId, effect)
    TriggerClientEvent('te_staff:trollStop', targetId, effect)
    _log(session, targetId, effect, TrollEffects[effect], 'stop', entry.duration)
    _ok(src, 'troll.stopped', { effect = TrollEffectLabel(effect) })
    _pushState()
end

local function _stopEverything(targetId, session, note)
    local effects = activeTrolls[targetId]
    if not effects then return 0 end
    activeTrolls[targetId] = nil
    local count = 0
    for effect, entry in pairs(effects) do
        TriggerClientEvent('te_staff:trollStop', targetId, effect)
        _log(session or entry.session, targetId, effect, TrollEffects[effect], 'stop', entry.duration, note)
        count = count + 1
    end
    _pushState()
    return count
end

local function trollStopAll(src, session, targetId)
    if not HasAnyPermission(session, TROLL_RIGHTS) then return end
    local count = _stopEverything(targetId, session)
    if count > 0 then _ok(src, 'troll.stopped_count', { count = count }) else _ok(src, 'troll.none_running') end
end

MenuActions.register('troll',        { target = true, run = function(ctx) trollStart(ctx.src, ctx.session, ctx.targetId, ctx.payload) end })
MenuActions.register('trollstop',    { target = true, run = function(ctx) trollStop(ctx.src, ctx.session, ctx.targetId, ctx.payload) end })
MenuActions.register('trollstopall', { target = true, run = function(ctx) trollStopAll(ctx.src, ctx.session, ctx.targetId) end })

function TrollClearTarget(targetId, note)
    targetId = tonumber(targetId)
    if targetId then _stopEverything(targetId, nil, note) end
end

AddEventHandler('playerDropped', function()
    local src = source
    TrollClearTarget(src, 'target disconnected')
    for key in pairs(lastStart) do
        if key:find('^' .. src .. ':') or key:find(':' .. src .. '$') then lastStart[key] = nil end
    end
end)

AddEventHandler('onResourceStop', function(resourceName)
    if resourceName ~= GetCurrentResourceName() then return end
    for targetId in pairs(activeTrolls) do
        TrollClearTarget(targetId, 'resource stopped')
    end
end)
