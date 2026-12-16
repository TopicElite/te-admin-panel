-- Menu actions on the admin themself: modes, teleport, own vehicle, duty, developer tools.

local register = MenuActions.register
local state = MenuShared.state

-- Switches the client carries out itself; the server checks the right and logs.
local CLIENT_SWITCHES = {
    godmode   = 'te_staff:doGodmode',
    superjump = 'te_staff:doSuperJump',
    playerids = 'te_staff:doPlayerIds',
}
for action, event in pairs(CLIENT_SWITCHES) do
    register(action, { permission = action, run = function(ctx)
        local active = ctx.payload.active == true
        TriggerClientEvent(event, ctx.src, active)
        ctx:log(nil, nil, { state = state(active) })
    end })
end

-- Noclip off was already taken before rate limit, token and duty check (server/menu/actions.lua).
register('noclip', { permission = 'noclip', run = function(ctx)
    local active = ctx.payload.active == true
    HiddenAdmins.setNoclip(ctx.src, active)
    ctx:log(nil, nil, { state = state(active) })
end })

register('invisible', { permission = 'invisible', run = function(ctx)
    local active = ctx.payload.active == true
    HiddenAdmins.setInvisible(ctx.src, active)
    ctx:log(nil, nil, { state = state(active) })
end })

-- Quick menu → teleport. The coordinates come from the client (waypoint, input, last position before noclip); the
-- server does not know them, but checks right and duty and logs.
register('teleport', { permission = 'teleport', run = function(ctx)
    local x, y = tonumber(ctx.payload.x), tonumber(ctx.payload.y)
    if not x or not y then return end
    local z = tonumber(ctx.payload.z) or 0.0
    local mode = (ctx.payload.mode == 'waypoint' or ctx.payload.mode == 'back') and ctx.payload.mode or 'coords'
    TriggerClientEvent('te_staff:doTeleport', ctx.src, x, y, z, mode)
    ctx:log(nil, string.format('%.1f, %.1f, %.1f', x, y, z), { mode = mode })
end })

-- Staff Center → vehicle list: teleport to a vehicle standing outside
register('vehicleteleport', { permission = 'vehicleteleport', run = function(ctx)
    local x, y, z = tonumber(ctx.payload.x), tonumber(ctx.payload.y), tonumber(ctx.payload.z)
    if not x or not y or not z then return end
    local plate = tostring(ctx.payload.plate or ''):sub(1, 12)
    TriggerClientEvent('te_staff:doTeleport', ctx.src, x, y, z, 'vehicle')
    ctx:log(nil, plate ~= '' and plate or nil, { plate = plate })
end })

-- Mode → right. Tuning and repainting have no right of their own: both belong to the vehicle spawner, which hangs on
-- `givevehicle` as a whole.
local SELF_VEHICLE_PERMS = {
    spawn    = 'givevehicle',
    repair   = 'repairvehicle',
    fuel     = 'gastank',
    fulltune = 'givevehicle',
    color    = 'givevehicle',
    delete   = 'deletevehicle',
}

-- The admin's OWN vehicle (vehicle spawner and quick menu): natives on the local vehicle, the right is checked here.
register('selfvehicle', { run = function(ctx)
    local mode = ctx.payload.mode
    local perm = SELF_VEHICLE_PERMS[mode]
    if not perm or not HasPermission(ctx.session, perm) then return end
    local label = tostring(ctx.payload.plate or ctx.payload.label or ctx.payload.model or ''):sub(1, 40)
    TriggerClientEvent('te_staff:doSelfVehicle', ctx.src, mode, ctx.payload)
    ctx:log(nil, label ~= '' and label or nil, { mode = mode }, 'selfVehicle_' .. mode)
end })

-- The prop editor hangs on `devlaser`: there is no IC right of its own for it.
register('propeditor', { run = function(ctx)
    -- logged before the check, because HasPermission returns silently: otherwise "never arrived" and
    -- "right or duty missing" look the same
    debugPrint("[PropEditor] request of %s: model=%s active=%s onDuty=%s", tostring(ctx.src), tostring(ctx.payload.model),
        tostring(ctx.payload.active), tostring(IsDutyActive(tostring(ctx.session.discordId))))
    if not HasPermission(ctx.session, 'devlaser') then
        debugPrint("[PropEditor] refused: right 'devlaser' missing or duty required")
        return
    end
    TriggerClientEvent('te_staff:doPropEditor', ctx.src, ctx.payload.active == true, tostring(ctx.payload.model or ''))
    ctx:log(nil, nil, { state = state(ctx.payload.active), model = ctx.payload.model })
end })

local function sendDutyState(src, session, onDuty, extra)
    GetDutyConfig(function(cfg)
        TriggerClientEvent('te_staff:dutyToggle', src, onDuty, DutyClientConfig(cfg, session, onDuty, extra))
    end)
end

register('duty', { permission = 'duty', run = function(ctx)
    local discordId = tostring(ctx.session.discordId)
    local onDuty = not IsDutyActive(discordId)
    SetPlayerDuty(discordId, ctx.src, onDuty)
    if not onDuty then HiddenAdmins.onDutyEnded(ctx.src, ctx.session) end
    sendDutyState(ctx.src, ctx.session, onDuty)
    ctx:ok(onDuty and 'menu.duty_on' or 'menu.duty_off')
    ctx:log(nil, nil, { state = state(onDuty) })
end })

-- The duty outfit is set on the client and only holds until some clothing script writes the skin again; the admin
-- was then still on duty but looked civil. The client reports the loss here: an event of its own and not the
-- 'duty' action, which toggles and would switch duty ON by mistake after a desync.
RegisterNetEvent('te_staff:dutyClothingLost', function(token)
    local src = source
    local session = MenuShared.session(src, token, 'action')
    if not session then return end
    local discordId = tostring(session.discordId)
    if not IsDutyActive(discordId) then return end
    -- setting dutyEndsWhenOutfitLost off (or no outfit): taking it off does not end duty
    if not (Config.Duty and Config.Duty.endsWhenOutfitLost) then return end

    SetPlayerDuty(discordId, src, false)
    HiddenAdmins.onDutyEnded(src, session)
    -- the admin changed on purpose: keep the new clothes
    sendDutyState(src, session, false, { keepCurrentClothes = true })
    TriggerClientEvent('te_staff:showNotification', src, T('menu.duty_ended_title'), T('menu.duty_ended_clothes'), 'error', 8000)
    consolePrint("[Duty] %s automatically off duty, duty clothes taken off", GetPlayerName(src) or discordId)
    MenuShared.logAction(session, 'duty', nil, 'duty clothes taken off', { state = 'off', auto = true })
end)

-- Developer tools: the same switches from the action (logged in the panel) and from te_staff:devAction (logged only
-- in the log script).
local DEV_TOOLS = {
    showcoords  = function(src, p) TriggerClientEvent('te_staff:doShowCoords', src, p.active == true); return { state = state(p.active) } end,
    devlaser    = function(src, p) TriggerClientEvent('te_staff:doDevLaser', src, p.active == true); return { state = state(p.active) } end,
    copyvector  = function(src, p) TriggerClientEvent('te_staff:doCopyVector', src, p.with4d == true); return { with4d = p.with4d == true } end,
    copyheading = function(src) TriggerClientEvent('te_staff:doCopyHeading', src); return nil end,
}

for action, apply in pairs(DEV_TOOLS) do
    register(action, { permission = action, run = function(ctx)
        ctx:log(nil, nil, apply(ctx.src, ctx.payload))
    end })
end

RegisterNetEvent('te_staff:devAction', function(token, action, payload)
    local src = source
    if type(action) ~= 'string' then return end
    local session = MenuShared.session(src, token, 'devAction')
    if not session then return end
    local apply = DEV_TOOLS[action]
    if not apply or not HasPermission(session, action) then return end
    MenuShared.logLocally(session, action, nil, nil, apply(src, type(payload) == 'table' and payload or {}))
end)

local DEV_LASER_FIELDS = {
    'type', 'modelHash', 'modelName', 'entityId', 'netId', 'owner', 'health', 'heading', 'coords', 'vector3',
    'vector4', 'velocity',
}

RegisterNetEvent('te_staff:devLaserLog', function(token, data)
    local src = source
    if type(data) ~= 'table' then return end
    local session = MenuShared.session(src, token, 'devLaserLog')
    if not session or not HasPermission(session, 'devlaser') then return end
    local entry = { rotation = data.rot }
    for _, field in ipairs(DEV_LASER_FIELDS) do entry[field] = data[field] end
    staffLog('DevLaserUsed', 'info', src, entry, { team = { category = 'devtools' } })
end)
