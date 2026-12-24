-- NUI callbacks of the menu that only pass on to the server, and the answers coming back. Most loading paths have
-- two steps: the callback only acknowledges, the data come as a net event of their own.

local function action(name, targetId, payload)
    TriggerServerEvent('te_staff:action', cachedToken, name, targetId, payload or {})
end

--- Passes a net event from the server unchanged on as a NUI message { action = name, [field] = data }.
local function relay(event, nuiAction, field)
    RegisterNetEvent(event, function(data)
        SendNUIMessage({ action = nuiAction, [field or 'data'] = data })
    end)
end

RegisterNUICallback('closePanel', function(_, cb)
    closePanel()
    cb({})
end)

-- The page of an admin tool steps aside for a moment (walking to a spot) and comes back: the menu stays open, only
-- the focus goes to the game and back.
RegisterNUICallback('toolHide', function(_, cb)
    if panelOpen then SetNuiFocus(false, false) end
    cb({})
end)

RegisterNUICallback('toolShow', function(_, cb)
    if panelOpen then SetNuiFocus(true, true) end
    cb({})
end)

-- A message from the NUI while no menu is open (actionError, noclip speed). Only shows at the own player, so no
-- token; the length is capped anyway.
local HUD_KINDS = { success = true, error = true, warning = true, info = true }

RegisterNUICallback('hudNotify', function(data, cb)
    cb({})
    if type(data) ~= 'table' or type(data.text) ~= 'string' then return end
    local id = type(data.id) == 'string' and data.id:sub(1, 9) == 'te_staff:' and data.id or nil
    hudNotify(
        type(data.title) == 'string' and data.title:sub(1, 60) or nil,
        data.text:sub(1, 300),
        HUD_KINDS[data.kind] and data.kind or 'info',
        math.max(1000, math.min(20000, tonumber(data.duration) or 4000)),
        id,
        data.sound ~= false
    )
end)

RegisterNUICallback('enterQmPositionMode', function(_, cb)
    cb({})
    closePanel()
    Citizen.SetTimeout(100, function()
        StaffNui.open({ action = 'openQmPositionMode' })
    end)
end)

RegisterNUICallback('exitQmPositionMode', function(_, cb)
    cb({})
    SetNuiFocus(false, false)
    SendNUIMessage({ action = 'closeQuickMenu' })
end)

RegisterNUICallback('doAction', function(data, cb)
    TriggerServerEvent('te_staff:action', data.token, data.action, data.targetId, data.payload)
    cb({})
end)

RegisterNUICallback('playerIdsSettings', function(data, cb)
    playerIdsSettings = {
        showCharName  = data.showCharName  ~= false,
        showFivemName = data.showFivemName == true,
        showHealth    = data.showHealth    == true,
        showArmor     = data.showArmor     == true,
        showJob       = data.showJob       == true,
    }
    cb({})
end)

RegisterNUICallback('noclipSettings', function(data, cb)
    local speed = tonumber(data.startSpeed)
    if speed then noclipDefaultSpeed = math.max(0.25, math.min(10.0, speed)) end
    cb({})
end)

-- Dialogs of the quick menu: right check and logging on the server (te_staff:action) for all of them.
local function coordsOf(text)
    local coords = {}
    for n in text:gmatch('%-?%d+%.?%d*') do coords[#coords + 1] = tonumber(n) end
    return coords
end

local MODAL_SUBMIT = {
    announce = function(val, data)
        action('qmAnnounce', nil, { message = val, duration = tonumber(data.duration) or 20 })
    end,
    kick = function(val) action('kick', qmModalTargetId, { reason = val }) end,
    ban  = function(val) action('ban', qmModalTargetId, { reason = val }) end,
    -- only plain digits go out; the server checks range and answers with the error for everything else
    setdimension = function(val) action('setdimension', qmModalTargetId, { bucket = val:match('^%s*(%d+)%s*$') }) end,
    tp_coords = function(val)
        local coords = coordsOf(val)
        if #coords >= 3 then action('teleport', nil, { mode = 'coords', x = coords[1], y = coords[2], z = coords[3] }) end
    end,
    -- the same way as the vehicle spawner: the server checks givevehicle and logs, then doSelfVehicle
    vehicle_spawn = function(val) action('selfvehicle', nil, { mode = 'spawn', model = val }) end,
    cleararea_radius = function(val)
        action('cleararea', GetPlayerServerId(PlayerId()), { radius = tonumber(val) or 50.0 })
    end,
    propeditor_model = function(val) action('propeditor', nil, { active = true, model = val }) end,
    kickall_confirm = function(val)
        if val:lower() == 'kickall' then action('kickall', nil, {}) end
    end,
}

RegisterNUICallback('qmModalSubmit', function(data, cb)
    SetNuiFocus(false, false)
    cb({})
    local submit = MODAL_SUBMIT[qmModalType]
    if submit then submit(data.value or '', data) end
    qmModalType     = nil
    qmModalTargetId = nil
end)

RegisterNUICallback('qmModalCancel', function(_, cb)
    SetNuiFocus(false, false)
    qmModalType     = nil
    qmModalTargetId = nil
    cb({})
end)

relay('te_staff:staffCenterData', 'staffCenterData')
relay('te_staff:vehicleData', 'vehicleData', 'vehicles')

RegisterNetEvent('te_staff:moneyData', function(data)
    SendNUIMessage({ action = 'moneyData', cash = data.cash, bank = data.bank, black_money = data.black_money, hasBlack = data.hasBlack })
end)

RegisterNUICallback('toggleShowCoords', function(data, cb)
    action('showcoords', nil, { active = data.active })
    cb({})
end)

RegisterNUICallback('toggleDevLaser', function(data, cb)
    action('devlaser', nil, { active = data.active })
    cb({})
end)

RegisterNUICallback('copyVector', function(data, cb)
    action('copyvector', nil, { with4d = data.with4d })
    cb({})
end)

RegisterNUICallback('copyHeading', function(_, cb)
    action('copyheading', nil, {})
    cb({})
end)

-- The other propEditor* callbacks live in client/tools/propeditor.lua, they work on its state directly.
RegisterNUICallback('togglePropEditor', function(data, cb)
    action('propeditor', nil, { active = data.active == true, model = data.model })
    cb({})
end)

-- An admin tool of another resource (te_bridge area admin): the menu closes so the tool's own UI gets the focus;
-- te_bridge checks the right again before it opens it.
RegisterNUICallback('openAdminTool', function(data, cb)
    cb({})
    if type(data) ~= 'table' or type(data.key) ~= 'string' then return end
    closePanel()
    TriggerServerEvent('te_staff:openAdminTool', cachedToken, data.key)
end)

RegisterNUICallback('requestStaffCenter', function(_, cb)
    TriggerServerEvent('te_staff:requestStaffCenter', cachedToken)
    cb({})
end)

RegisterNUICallback('requestPedList', function(_, cb)
    cb({ peds = Config and Config.Peds or {} })
end)

RegisterNUICallback('requestPlayerDetail', function(data, cb)
    TriggerServerEvent('te_staff:requestPlayerDetail', data.token, data.targetId)
    cb({})
end)

relay('te_staff:playerDetail', 'playerDetail', 'detail')

RegisterNUICallback('requestVehicles', function(data, cb)
    TriggerServerEvent('te_staff:requestVehicles', cachedToken, data.targetId)
    cb({})
end)

RegisterNUICallback('requestMoney', function(data, cb)
    TriggerServerEvent('te_staff:requestMoney', cachedToken, data.targetId)
    cb({})
end)

RegisterNUICallback('requestInventory', function(data, cb)
    action('showinventory', data.targetId, {})
    cb({})
end)

relay('te_staff:inventoryData', 'inventoryData')

-- item picker (give / remove / give to me)
RegisterNUICallback('requestItemList', function(data, cb)
    TriggerServerEvent('te_staff:requestItemList', cachedToken, data.targetId, data.withCatalog ~= false)
    cb({})
end)

relay('te_staff:itemListData', 'itemListData')

-- job picker (change job), right changejob
RegisterNUICallback('requestJobPicker', function(data, cb)
    TriggerServerEvent('te_staff:requestJobPicker', cachedToken, data.targetId)
    cb({})
end)

relay('te_staff:jobPickerData', 'jobPickerData')

-- quick menu → "give item (self)", right giveitem
RegisterNUICallback('giveItemSelf', function(data, cb)
    cb({})
    action('giveitemself', nil, { item = data.item, count = data.count })
end)

-- Opened from the quick menu the window holds the NUI focus; without the menu open it is given back here. With the
-- menu open it stays, or the menu could not be used any more.
RegisterNUICallback('itemPickerClosed', function(_, cb)
    cb({})
    if not panelOpen then SetNuiFocus(false, false) end
end)

-- Tab "Items" (server/features/itemgive.lua): right, duty, names, amounts and recipients only the server checks.
RegisterNUICallback('requestItemGiveTargets', function(_, cb)
    TriggerServerEvent('te_staff:requestItemGiveTargets', cachedToken)
    cb({})
end)

relay('te_staff:itemGiveTargets', 'itemGiveTargets')

RegisterNUICallback('itemGiveStart', function(data, cb)
    cb({})
    if type(data) ~= 'table' then return end
    TriggerServerEvent('te_staff:itemGive', cachedToken, {
        runId      = data.runId,
        mode       = data.mode,
        recipients = data.recipients,
        items      = data.items,
        targets    = data.targets,
        radius     = data.radius,
    })
end)

relay('te_staff:itemGiveProgress', 'itemGiveProgress')

-- what duty switches on by itself (set by the NUI, used by client/modes/duty.lua)
dutyAutoSettings = dutyAutoSettings or {}

RegisterNUICallback('setDutyAutoSettings', function(data, cb)
    dutyAutoSettings = {
        noclip    = data.noclip    == true,
        godmode   = data.godmode   == true,
        superjump = data.superjump == true,
        invisible = data.invisible == true,
        playerids = data.playerids == true,
    }
    cb({})
end)

RegisterNUICallback('setWaypoint', function(data, cb)
    if data.x and data.y then SetNewWaypoint(tonumber(data.x), tonumber(data.y)) end
    cb({})
end)

RegisterNUICallback('requestAllHealthData', function(_, cb)
    if cachedToken then TriggerServerEvent('te_staff:requestAllHealthData', cachedToken) end
    cb({})
end)

--- Turns the raw coordinates into a distance in metres and removes them: the NUI never sees positions, it needs a
--- number, not a map, and what is not passed on cannot be read from an open menu.
--- Computed in 2D: the OWN z is put in for the other point, so somebody a floor above is two metres away and not
--- twenty; interiors lie far below the map in GTA, a real 3D distance would be useless there (txAdmin does the
--- same in cl_playerlist.lua). Without coordinates (no OneSync, no ped) `dist` stays empty and no distance shows.
local function withDistance(list)
    local myCoords = GetEntityCoords(PlayerPedId())
    local myId     = GetPlayerServerId(PlayerId())
    for _, entry in ipairs(list) do
        if entry.id == myId then
            entry.dist = 0
        elseif entry.x and entry.y then
            entry.dist = math.floor(#(myCoords - vector3(entry.x + 0.0, entry.y + 0.0, myCoords.z)))
        end
        entry.x, entry.y = nil, nil
    end
    return list
end

RegisterNetEvent('te_staff:allHealthData', function(data)
    SendNUIMessage({ action = 'allHealthData', data = withDistance(data) })
end)
