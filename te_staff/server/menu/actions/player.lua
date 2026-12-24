-- Menu actions on another player (revive, move, watch, punish, message).

local register = MenuActions.register

-- Upper bound for `setdimension`. FiveM documents none; 65535 keeps typos (a phone number in the field) out and
-- still allows every instance other resources hand out (usually the server ID or small four-digit numbers).
local MAX_DIMENSION = 65535
local GOTO_DISTANCE = 2.5

-- positions before "bring", for sending the player back
local bringOrigins = {}

AddEventHandler('playerDropped', function()
    bringOrigins[source] = nil
end)

-- through te_bridge (area revive: medical script, own export or native); false = offline or the script failed
local function revive(pid, bySrc)
    return Bridge:revivePlayer(tonumber(pid), { reason = 'te_staff', bySrc = bySrc }) == true
end
MenuActions.revive = revive

register('revive', { permission = 'revive', target = true, run = function(ctx)
    if not revive(ctx.targetId, ctx.src) then return ctx:fail('menu.revive_failed') end
    TriggerClientEvent('te_staff:fillFoodAfterRevive', ctx.targetId)
    ctx:log(ctx.targetId)
end })

register('heal', { permission = 'heal', target = true, run = function(ctx)
    TriggerClientEvent('te_staff:doHeal', ctx.targetId)
    ctx:log(ctx.targetId)
end })

register('freeze', { permission = 'freeze', target = true, run = function(ctx)
    TriggerClientEvent('te_staff:doFreeze', ctx.targetId, ctx.payload.freeze)
    ctx:log(ctx.targetId, nil, { state = ctx.payload.freeze and 'frozen' or 'unfrozen' })
end })

register('kill', { permission = 'kill', target = true, run = function(ctx)
    TriggerClientEvent('te_staff:doKill', ctx.targetId)
    ctx:log(ctx.targetId)
end })

-- a little behind the target, in the direction it looks at
register('goto', { permission = 'goto', target = true, run = function(ctx)
    local targetPed = GetPlayerPed(ctx.targetId)
    if not DoesEntityExist(targetPed) then return ctx:fail('menu.player_not_found') end
    local coords = GetEntityCoords(targetPed)
    local rad    = math.rad(GetEntityHeading(targetPed))
    local behind = vector3(coords.x - math.sin(rad) * GOTO_DISTANCE, coords.y + math.cos(rad) * GOTO_DISTANCE, coords.z)
    TriggerClientEvent('te_staff:doGoto', ctx.src, behind)
    ctx:log(ctx.targetId)
end })

register('bring', { permission = 'bring', target = true, run = function(ctx)
    local adminPed  = GetPlayerPed(ctx.src)
    local targetPed = GetPlayerPed(ctx.targetId)
    if not DoesEntityExist(adminPed) then return end
    if DoesEntityExist(targetPed) then bringOrigins[ctx.targetId] = GetEntityCoords(targetPed) end
    TriggerClientEvent('te_staff:doBring', ctx.targetId, GetEntityCoords(adminPed))
    ctx:log(ctx.targetId)
end })

register('bringReturn', { permission = 'bring', target = true, run = function(ctx)
    local origin = bringOrigins[ctx.targetId]
    if not origin then return ctx:fail('menu.bring_no_origin') end
    TriggerClientEvent('te_staff:doBring', ctx.targetId, origin)
    bringOrigins[ctx.targetId] = nil
    ctx:log(ctx.targetId)
end })

register('spectate', { permission = 'spectate', target = true, run = function(ctx)
    if ctx.src == ctx.targetId then return ctx:fail('menu.spectate_self') end
    Spectate.start(ctx.src, ctx.targetId)
    ctx:log(ctx.targetId)
end })

-- Deliberately without a right: the bucket only comes from an authorised spectate. A gate would strand an admin
-- whose right is taken away while spectating in the other bucket (and muted).
register('stopSpectate', { run = function(ctx)
    RestoreSpectateState(ctx.src)
    TriggerClientEvent('te_staff:stopSpectate', ctx.src)
    ctx:log(nil)
end })

local function readDimension(value)
    local raw = tonumber(value)
    local bucket = raw and math.tointeger(raw) or nil
    if not bucket or bucket < 0 or bucket > MAX_DIMENSION then return nil end
    return bucket
end

--- The driver's vehicle moves along, otherwise it would stay in the old bucket and the player sit in nothing.
--- Passengers deliberately stay: the action is for exactly one player.
local function moveDriverVehicle(targetId, bucket)
    local ped = GetPlayerPed(targetId)
    local vehicle = (ped and ped ~= 0) and GetVehiclePedIsIn(ped, false) or 0
    if vehicle == 0 or GetPedInVehicleSeat(vehicle, -1) ~= ped then return false end
    SetEntityRoutingBucket(vehicle, bucket)
    return true
end

-- Dimension = routing bucket: who stands in different buckets neither sees nor hears the other. 0 is the normal world.
register('setdimension', { permission = 'setdimension', target = true, run = function(ctx)
    local bucket = readDimension(ctx.payload.bucket)
    if not bucket then return ctx:fail('menu.dimension_invalid', { max = MAX_DIMENSION }) end
    local previous = GetPlayerRoutingBucket(ctx.targetId)
    if previous == bucket then return ctx:ok('menu.dimension_same', { bucket = bucket }) end
    local movedVehicle = moveDriverVehicle(ctx.targetId, bucket)
    SetPlayerRoutingBucket(ctx.targetId, bucket)
    ctx:ok(movedVehicle and 'menu.dimension_set_vehicle' or 'menu.dimension_set', { from = previous, to = bucket })
    ctx:log(ctx.targetId, ('Dimension %d → %d'):format(previous, bucket), { from = previous, to = bucket, vehicle = movedVehicle })
end })

register('kick', { permission = 'kick', target = true, run = function(ctx)
    local reason = MenuShared.clampText(ctx.payload.reason, T('menu.kick_default_reason'))
    DropPlayer(ctx.targetId, GameTexts.text('KICK_STAFF', { reason = reason, ['staff.name'] = GetPlayerName(ctx.src) }))
    ctx:log(ctx.targetId, reason)
end })

-- Ban and warning are stored by the panel; its texts are English, so the messages for the admin come from here.
local function persistentAction(ctx)
    local payload = ctx.payload
    local body = {
        adminDiscordId  = ctx.session.discordId,
        targetDiscordId = getDiscordId(ctx.targetId),
        reason          = payload.reason,
        duration        = payload.duration,
        notifyUser      = payload.notifyUser == true,
        verbal          = payload.verbal == true,
    }
    Bridge:persistentAction(ctx.action, body, function(status, data)
        if status ~= 200 or not data.success then
            if status == 403 then return ctx:fail('menu.panel_no_right') end
            return ctx:failText(data.error or T('menu.action_failed'))
        end
        if ctx.action == 'ban' then
            DropPlayer(ctx.targetId, T('menu.banned'))
        elseif ctx.action == 'warn' and body.notifyUser then
            TriggerClientEvent('te_staff:showSanctionPresenter', ctx.targetId, {
                type      = 'warn',
                reason    = payload.reason or '',
                adminName = GetPlayerName(ctx.src) or 'Admin',
            })
        end
        local minutes = ctx.action == 'ban' and tonumber(payload.duration) or nil
        ctx:ok(ctx.action == 'warn' and 'menu.warn_saved' or minutes and 'menu.ban_saved_minutes' or 'menu.ban_saved',
            { minutes = minutes and math.floor(minutes) })
        MenuShared.logLocally(ctx.session, ctx.action, ctx.targetId, payload.reason, { duration = payload.duration })
    end)
end

register('ban',  { permission = 'ban',  target = true, run = persistentAction })
register('warn', { permission = 'warn', target = true, run = persistentAction })

register('sendpm', { permission = 'sendpm', target = true, run = function(ctx)
    local message = MenuShared.clampText(ctx.payload.message)
    TriggerClientEvent('te_staff:showNotification', ctx.targetId,
        T('menu.message_from', { name = GetPlayerName(ctx.src) }), message, 'info', MenuShared.durationMs(ctx.payload.duration))
    ctx:ok('menu.message_sent')
    ctx:log(ctx.targetId, message)
end })

-- goes only to the admin; unmarking a player who left must still work
register('markplayer', { permission = 'markplayer', run = function(ctx)
    if not ctx.targetId then return end
    local mark = ctx.payload.mark ~= false
    TriggerClientEvent('te_staff:doMarkPlayer', ctx.src, ctx.targetId, mark)
    ctx:log(ctx.targetId, nil, { state = mark and 'marked' or 'unmarked' })
end })

register('clothing', { permission = 'clothing', target = true, run = function(ctx)
    TriggerClientEvent('te_staff:doOpenClothing', ctx.targetId)
    ctx:log(ctx.targetId)
end })

register('giveped', { permission = 'giveped', target = true, run = function(ctx)
    local model = ctx.payload.model or ''
    if model == '' then return ctx:fail('menu.ped_missing') end
    if not ctx:modelLoaded(TE.callback.await('te_staff:setPed', ctx.targetId, model), model) then return end
    ctx:ok('menu.ped_set', { model = model })
    ctx:log(ctx.targetId, model, { model = model })
end })

-- "Armour (all)" in the Staff Center sends payload.all: the menu ALWAYS adds the (maybe outdated) selection as
-- targetId, and without the flag "all" hit only the selected player.
register('armor', { run = function(ctx)
    if ctx.payload.all == true or not ctx.targetId then
        if not HasPermission(ctx.session, 'armorall') then return end
        TriggerClientEvent('te_staff:doArmor', -1)
        ctx:ok('menu.armor_all')
        return ctx:log(nil, 'armor: all players')
    end
    if not HasPermission(ctx.session, 'armor') then return end
    -- -1 must not slip through as "all" (that is `armorall`)
    if not ctx.targetOnline then return ctx:fail('menu.player_not_found') end
    TriggerClientEvent('te_staff:doArmor', ctx.targetId)
    ctx:log(ctx.targetId)
end })
