-- Quick menu: a small list menu driven by keys (F7), with pages main / players / actions / troll / servertools /
-- devtools. Every action goes through the server (te_staff:action), which checks right and duty and logs.

local qmPage           = 'main'
local qmSelectedIdx    = 1
local qmSelectedPlayer = nil
local qmToken          = nil
local qmRank           = nil
-- name and colour for the full menu: character sessions always have rank 'char'
local qmGroupName      = nil
local qmGroupColor     = nil
local qmPermissions    = {}

-- Main page. `options` are ids, their text is qm.opt.<id>; each option has the right it needs.
local menuDef = {
    { id = 'playermode', options = { 'noclip', 'godmode', 'superjump', 'invisible' }, optIdx = 1 },
    -- waypoint/coords/back hang on `teleport`, copy is the dev tool "Copy Vector4" with its right `copyvector`
    { id = 'tp',         options = { 'waypoint', 'coords', 'back', 'copy' }, optIdx = 1 },
    { id = 'vehicle',    options = { 'spawn', 'repair', 'delete' }, optIdx = 1 },
    { id = 'heal',       options = { 'heal', 'revive' }, optIdx = 1 },
    { id = 'playerids',  toggle = true, needsPerms = { 'playerids' } },
    { id = 'duty',       toggle = true, needsPerms = { 'duty' } },
    -- opens the item picker of the NUI; server action `giveitemself`, right `giveitem`
    { id = 'selfitem',   needsPerms = { 'giveitem' }, sub = 'qm.sub.choose' },
    { id = 'troll',      options = { 'slap', 'carkick' }, optIdx = 1 },
    { id = 'announce',   needsPerms = { 'announcement' } },
    { id = 'servertools', hasSubmenu = true, needsPerms = { 'cleararea' }, sub = 'qm.sub.tools' },
    { id = 'devtools',   hasSubmenu = true, needsPerms = { 'showcoords', 'devlaser', 'copyvector', 'copyheading' }, sub = 'qm.sub.tools' },
    { id = 'players',    hasSubmenu = true },
}

local OPTION_RIGHTS = {
    noclip = 'noclip', godmode = 'godmode', superjump = 'superjump', invisible = 'invisible',
    waypoint = 'teleport', coords = 'teleport', back = 'teleport', copy = 'copyvector',
    spawn = 'givevehicle', repair = 'repairvehicle', delete = 'deletevehicle',
    heal = 'heal', revive = 'revive',
    slap = 'trollphysical', carkick = 'trollphysical',
}

local function can(perm)
    return qmPermissions[perm] == true
end

local function canAny(perms)
    for _, p in ipairs(perms) do
        if can(p) then return true end
    end
    return false
end

local function getMenuDefById(id)
    for _, def in ipairs(menuDef) do
        if def.id == id then return def end
    end
    return nil
end

function isDutyBlocked()
    if cachedPermissions['dutyRequired'] ~= true then return false end
    if cachedPermissions['dutyexempt'] == true then return false end
    return not IsDutyActiveClient()
end

--- The options of an entry the admin may use (ids).
local function allowedOptions(def)
    local opts = {}
    for _, opt in ipairs(def.options) do
        if can(OPTION_RIGHTS[opt]) then opts[#opts + 1] = opt end
    end
    return opts
end

local function selectedOption(def)
    return allowedOptions(def)[def.optIdx]
end

local function nuiError(key)
    SendNUIMessage({ action = 'actionError', message = T(key) })
end

local PLAYERMODE_ACTIVE = {
    noclip    = function() return noclipEnabled end,
    godmode   = function() return godmodeActive end,
    superjump = function() return superJumpActive end,
    invisible = function() return invisibleActive end,
}

local function mainItem(def)
    local item = {
        id         = def.id,
        label      = T('qm.item.' .. def.id),
        toggle     = def.toggle,
        hasSubmenu = def.hasSubmenu,
        sub        = def.sub and T(def.sub) or nil,
    }
    if def.options then
        local opts = allowedOptions(def)
        if def.optIdx > #opts then def.optIdx = 1 end
        item.options, item.optIdx = {}, def.optIdx
        for i, opt in ipairs(opts) do item.options[i] = T('qm.opt.' .. opt) end
        item.optionLabel = item.options[def.optIdx] or ''
        local isActive = def.id == 'playermode' and PLAYERMODE_ACTIVE[opts[def.optIdx]]
        item.optionActive = isActive and isActive() or false
    end
    if def.id == 'playerids' then item.active = playerIdsActive end
    if def.id == 'duty'      then item.active = IsDutyActiveClient() end
    if def.id == 'players'   then item.sub = T('qm.sub.online', { count = #qmPlayers }) end
    return item
end

local function visible(def)
    if def.options then return #allowedOptions(def) > 0 end
    return not def.needsPerms or canAny(def.needsPerms)
end

local function getMainItems()
    local items = {}
    for _, def in ipairs(menuDef) do
        if visible(def) then items[#items + 1] = mainItem(def) end
    end
    return items
end

local function noPermsItem()
    return { id = '__noperms', label = T('qm.no_permissions'), sub = '', disabled = true }
end

--- Items of a sub page: { id, right, label key, sub key | toggle state }.
local function listItems(defs)
    local items = {}
    for _, d in ipairs(defs) do
        if can(d.right) then
            items[#items + 1] = {
                id = d.id, label = T(d.label), sub = d.sub and T(d.sub) or nil,
                toggle = d.toggle, active = d.active and d.active() or nil, hasSubmenu = d.hasSubmenu,
            }
        end
    end
    if #items == 0 then items[1] = noPermsItem() end
    return items
end

local SERVER_TOOLS = {
    { id = 'clearprops_10', right = 'cleararea', label = 'qm.clearprops', sub = 'qm.radius_10' },
    { id = 'clearprops_50', right = 'cleararea', label = 'qm.clearprops', sub = 'qm.radius_50' },
}

local DEV_TOOLS = {
    { id = 'copyvec3',    right = 'copyvector',  label = 'qm.dev.copyvec3',    sub = 'qm.dev.copyvec3_sub' },
    { id = 'copyvec4',    right = 'copyvector',  label = 'qm.dev.copyvec4',    sub = 'qm.dev.copyvec4_sub' },
    { id = 'copyheading', right = 'copyheading', label = 'qm.dev.copyheading', sub = 'qm.dev.copyheading_sub' },
    { id = 'showcoords',  right = 'showcoords',  label = 'qm.dev.showcoords',  toggle = true, active = function() return showCoordsActive end },
    { id = 'devlaser',    right = 'devlaser',    label = 'qm.dev.devlaser',    toggle = true, active = function() return devLaserActive end },
    -- the prop editor shares the right of the dev laser (no IC right of its own)
    { id = 'propeditor',  right = 'devlaser',    label = 'qm.dev.propeditor',  toggle = true, active = function() return propEditorActive == true end },
}

local PLAYER_ACTIONS = {
    { id = 'revive',       right = 'revive',       label = 'qm.act.revive',       sub = 'qm.act.revive_sub' },
    { id = 'heal',         right = 'heal',         label = 'qm.act.heal',         sub = 'qm.act.heal_sub' },
    { id = 'freeze',       right = 'freeze',       label = 'qm.act.freeze',       sub = 'qm.act.freeze_sub' },
    { id = 'unfreeze',     right = 'freeze',       label = 'qm.act.unfreeze',     sub = 'qm.act.unfreeze_sub' },
    { id = 'goto',         right = 'goto',         label = 'qm.act.goto',         sub = 'qm.act.goto_sub' },
    { id = 'bring',        right = 'bring',        label = 'qm.act.bring',        sub = 'qm.act.bring_sub' },
    { id = 'spectate',     right = 'spectate',     label = 'qm.act.spectate',     sub = 'qm.act.spectate_sub' },
    { id = 'setdimension', right = 'setdimension', label = 'qm.act.setdimension', sub = 'qm.act.setdimension_sub' },
    { id = 'kill',         right = 'kill',         label = 'qm.act.kill',         sub = 'qm.act.kill_sub' },
    { id = 'kick',         right = 'kick',         label = 'qm.act.kick',         sub = 'qm.act.with_reason' },
    { id = 'ban',          right = 'ban',          label = 'qm.act.ban',          sub = 'qm.act.with_reason' },
}

local function getActionsItems()
    local items = listItems(PLAYER_ACTIONS)
    if items[1].id == '__noperms' then items = {} end
    if can('trollvisual') or can('trollphysical') or can('trollcontrol') then
        items[#items + 1] = { id = 'troll', label = T('qm.item.troll'), sub = T('qm.act.troll_sub'), hasSubmenu = true }
    end
    if #items == 0 then items[1] = noPermsItem() end
    return items
end

local function getPlayersItems()
    if #qmPlayers == 0 then
        return { { id = '__empty', label = T('qm.no_players'), sub = '', disabled = true } }
    end
    local sorted = {}
    for _, p in ipairs(qmPlayers) do sorted[#sorted + 1] = p end
    table.sort(sorted, function(a, b) return a.id < b.id end)
    local items = {}
    for _, p in ipairs(sorted) do
        items[#items + 1] = {
            id       = 'player_' .. p.id,
            label    = p.charName or p.name,
            sub      = 'ID: ' .. p.id .. ' | ' .. p.name,
            playerId = p.id,
        }
    end
    return items
end

local function getTrollItems()
    local items, running = {}, {}
    local targetId = qmSelectedPlayer and qmSelectedPlayer.id
    for _, entry in ipairs(trollActiveList) do
        if entry.target == targetId then running[entry.effect] = true end
    end
    for _, id in ipairs(TrollOrder) do
        local def = TrollEffects[id]
        if def and can(def.right) then
            items[#items + 1] = {
                id     = 'troll_' .. id,
                effect = id,
                label  = TrollEffectLabel(id),
                sub    = def.instant and T('qm.instant') or (def.default .. ' s'),
                toggle = not def.instant,
                active = running[id] == true,
            }
        end
    end
    if next(running) then
        items[#items + 1] = { id = 'trollstopall', label = T('qm.troll_stop_all'), sub = T('qm.instant') }
    end
    if #items == 0 then items[1] = noPermsItem() end
    return items
end

local PAGES = {
    main        = getMainItems,
    players     = getPlayersItems,
    actions     = getActionsItems,
    troll       = getTrollItems,
    servertools = function() return listItems(SERVER_TOOLS) end,
    devtools    = function() return listItems(DEV_TOOLS) end,
}

local function getCurrentItems()
    local page = PAGES[qmPage]
    return page and page() or {}
end

local BREADCRUMBS = {
    players     = { 'qm.crumb.players' },
    servertools = { 'qm.crumb.servertools' },
    devtools    = { 'qm.crumb.devtools' },
    actions     = { 'qm.crumb.actions' },
    troll       = { 'qm.crumb.actions', 'qm.crumb.troll' },
}

local function getBreadcrumb()
    local parts = { 'TE ADMIN' }
    for _, key in ipairs(BREADCRUMBS[qmPage] or {}) do parts[#parts + 1] = T(key) end
    return table.concat(parts, ' › ')
end

local function onPlayerPage()
    return qmPage == 'actions' or qmPage == 'troll'
end

function sendQmUpdate()
    local items = getCurrentItems()
    if qmSelectedIdx < 1      then qmSelectedIdx = #items end
    if qmSelectedIdx > #items then qmSelectedIdx = 1      end
    StaffNui.send({
        action          = 'quickMenuUpdate',
        breadcrumb      = getBreadcrumb(),
        items           = items,
        selectedIndex   = qmSelectedIdx,
        -- the selected player, highlighted on the action pages
        selectedPlayer  = (onPlayerPage() and qmSelectedPlayer) and { id = qmSelectedPlayer.id, name = qmSelectedPlayer.name } or nil,
        isActionsPage   = onPlayerPage(),
    })
end

local function goTo(page)
    qmPage = page
    qmSelectedIdx = 1
    sendQmUpdate()
end

local function openQmModal(kind, titleKey, placeholderKey, targetId, vars)
    qmModalType     = kind
    qmModalTargetId = targetId
    StaffNui.open({
        action      = 'openQmModal',
        type        = kind,
        title       = T(titleKey, vars),
        placeholder = placeholderKey and T(placeholderKey) or '',
    })
end

--- Rights without opening the menu (after te_staff:autoToken).
function setAutoTokenData(data)
    qmToken           = data.token
    qmRank            = data.rank
    qmPermissions     = data.permissions or {}
    cachedToken       = data.token
    cachedPermissions = data.permissions or {}
    cachedRank        = data.rank
end

--- character change
function resetQmAuthData()
    qmToken       = nil
    qmRank        = nil
    qmPermissions = {}
end

-- without a design from the panel the operator theme applies (corners nil, accent 'panel')
local function designOf(perms)
    return {
        theme   = perms['_designTheme']   or 'pure_black',
        corners = perms['_designCorners'],
        accent  = perms['_designAccent']  or 'panel',
    }
end

function openQuickMenu(data)
    quickMenuOpen     = true
    qmToken           = data.token
    qmRank            = data.rank
    qmGroupName       = data.groupName
    qmGroupColor      = data.groupColor
    qmPermissions     = data.permissions or {}
    qmPlayers         = data.players     or {}
    qmPage            = 'main'
    qmSelectedIdx     = 1
    qmSelectedPlayer  = nil
    cachedToken       = data.token
    cachedPermissions = data.permissions or {}
    cachedRank        = data.rank
    -- theme and design come along, otherwise the quick menu stays unstyled when the full menu was not open before;
    -- the quick menu takes no focus, so it waits for the page through send alone
    SendUiTheme()
    StaffNui.send({ action = 'openQuickMenu', design = designOf(data.permissions or {}), locale = Locale.current() })
    sendQmUpdate()
end

function closeQuickMenu()
    if not quickMenuOpen then return end
    quickMenuOpen = false
    SendNUIMessage({ action = 'closeQuickMenu' })
end

local function switchToFullPanel()
    closeQuickMenu()
    panelOpen = true
    StaffNui.open({
        action      = 'openPanel',
        token       = qmToken,
        rank        = qmRank,
        groupName   = qmGroupName,
        groupColor  = qmGroupColor,
        permissions = qmPermissions,
        players     = qmPlayers,
        features    = PanelFeatures(),
        teamChats   = cachedTeamChats,
        locale      = Locale.current(),
        design      = designOf(qmPermissions or {}),
    }, { onTimeout = function() panelOpen = false end })
end

local function serverAction(name, targetId, payload)
    TriggerServerEvent('te_staff:action', qmToken, name, targetId, payload or {})
end

local function selfId()
    return GetPlayerServerId(PlayerId())
end

local PLAYERMODE_ACTIONS = {
    noclip    = function() serverAction('noclip',    nil, { active = not noclipEnabled }) end,
    godmode   = function() serverAction('godmode',   nil, { active = not godmodeActive }) end,
    superjump = function() serverAction('superjump', nil, { active = not superJumpActive }) end,
    invisible = function() serverAction('invisible', nil, { active = not invisibleActive }) end,
}

-- The client only sends the coordinates it alone knows; right and log on the server.
local TELEPORT_ACTIONS = {
    waypoint = function()
        local blip = GetFirstBlipInfoId(8)
        if not DoesBlipExist(blip) then return nuiError('qm.no_waypoint') end
        local c = GetBlipInfoIdCoord(blip)
        serverAction('teleport', nil, { mode = 'waypoint', x = c.x, y = c.y, z = 0.0 })
    end,
    coords = function() openQmModal('tp_coords', 'qm.modal.coords', 'qm.modal.coords_hint') end,
    back = function()
        if lastPosBeforeNoclip then
            serverAction('teleport', nil, { mode = 'back', x = lastPosBeforeNoclip.x, y = lastPosBeforeNoclip.y, z = lastPosBeforeNoclip.z })
        end
    end,
    copy = function() serverAction('copyvector', nil, { with4d = true }) end,
}

local function ownVehicleAction(mode)
    local veh = GetVehiclePedIsIn(PlayerPedId(), false)
    if veh == 0 then return nuiError('vehicles.not_in_vehicle') end
    serverAction('selfvehicle', nil, { mode = mode, plate = GetVehicleNumberPlateText(veh) })
end

local VEHICLE_ACTIONS = {
    spawn  = function() openQmModal('vehicle_spawn', 'qm.modal.vehicle', 'qm.modal.vehicle_hint') end,
    repair = function() ownVehicleAction('repair') end,
    delete = function() ownVehicleAction('delete') end,
}

local HEAL_ACTIONS = {
    heal   = function() serverAction('heal', selfId(), {}) end,
    revive = function() serverAction('revive', selfId(), {}) end,
}

local TROLL_ACTIONS = {
    slap    = function() trollSlapNearest() end,
    carkick = function() trollKickFront() end,
}

--- Entry with options: runs the selected option. dutyKey: message when duty is required but missing.
local function optionEntry(actions, dutyKey)
    return function(def)
        if dutyKey and isDutyBlocked() then return nuiError(dutyKey) end
        local run = actions[selectedOption(def)]
        if run then run() end
    end
end

local MAIN_ACTIONS = {
    playermode = function(def)
        optionEntry(PLAYERMODE_ACTIONS, 'qm.duty_required')(def)
        sendQmUpdate()
    end,
    tp      = optionEntry(TELEPORT_ACTIONS, 'qm.duty_required_tp'),
    vehicle = optionEntry(VEHICLE_ACTIONS),
    heal    = optionEntry(HEAL_ACTIONS, 'qm.duty_required'),
    troll   = optionEntry(TROLL_ACTIONS),
    selfitem = function()
        if isDutyBlocked() then return nuiError('qm.duty_required') end
        -- picker in the NUI; the callback itemPickerClosed gives the focus back
        StaffNui.open({ action = 'openItemPicker', mode = 'self' })
    end,
    playerids = function()
        if isDutyBlocked() then return nuiError('qm.duty_required_ids') end
        serverAction('playerids', nil, { active = not playerIdsActive })
    end,
    duty = function()
        if can('duty') then serverAction('duty', selfId(), {}) end
    end,
    announce    = function() openQmModal('announce', 'qm.modal.announce', 'qm.modal.announce_hint') end,
    servertools = function() goTo('servertools') end,
    devtools    = function() goTo('devtools') end,
    players     = function() goTo('players') end,
    openpanel   = function() switchToFullPanel() end,
}

local SERVER_TOOL_ACTIONS = {
    clearprops_10 = function() serverAction('clearprops', nil, { radius = 10.0 }) end,
    clearprops_50 = function() serverAction('clearprops', nil, { radius = 50.0 }) end,
}

local DEV_TOOL_ACTIONS = {
    copyvec3    = function() serverAction('copyvector', nil, { with4d = false }) end,
    copyvec4    = function() serverAction('copyvector', nil, { with4d = true }) end,
    copyheading = function() serverAction('copyheading', nil, {}) end,
    showcoords  = function()
        showCoordsActive = not showCoordsActive
        serverAction('showcoords', nil, { active = showCoordsActive })
        sendQmUpdate()
    end,
    devlaser = function()
        devLaserActive = not devLaserActive
        serverAction('devlaser', nil, { active = devLaserActive })
        sendQmUpdate()
    end,
    propeditor = function()
        if propEditorActive then
            serverAction('propeditor', nil, { active = false })
        else
            openQmModal('propeditor_model', 'qm.modal.propeditor', 'qm.modal.propeditor_hint')
        end
    end,
}

-- dialogs on the action page: kind, title key, placeholder key
local PLAYER_MODALS = {
    kick         = { 'kick', 'qm.modal.kick', 'qm.modal.reason_hint' },
    ban          = { 'ban', 'qm.modal.ban', 'qm.modal.reason_hint' },
    setdimension = { 'setdimension', 'qm.modal.dimension', 'qm.modal.dimension_hint' },
}

local function playerAction(id)
    local tid = qmSelectedPlayer.id
    if id == 'troll' then return goTo('troll') end
    if id == 'freeze'   then return serverAction('freeze', tid, { freeze = true }) end
    if id == 'unfreeze' then return serverAction('freeze', tid, { freeze = false }) end
    local modal = PLAYER_MODALS[id]
    if modal then return openQmModal(modal[1], modal[2], modal[3], tid, { name = qmSelectedPlayer.name }) end
    -- spectate keeps the quick menu open (there is no menu to close)
    serverAction(id, tid, {})
end

local function trollAction(item)
    local tid = qmSelectedPlayer.id
    if item.id == 'trollstopall' then return serverAction('trollstopall', tid, {}) end
    if item.effect then serverAction(item.active == true and 'trollstop' or 'troll', tid, { effect = item.effect }) end
end

local function doQmAction(item)
    if item.disabled then return end
    local id = item.id
    if qmPage == 'main' then
        local run = MAIN_ACTIONS[id]
        if run then run(getMenuDefById(id)) end
    elseif qmPage == 'servertools' then
        if SERVER_TOOL_ACTIONS[id] then SERVER_TOOL_ACTIONS[id]() end
    elseif qmPage == 'devtools' then
        if DEV_TOOL_ACTIONS[id] then DEV_TOOL_ACTIONS[id]() end
    elseif qmPage == 'players' then
        if item.playerId then
            qmSelectedPlayer = { id = item.playerId, name = item.label }
            goTo('actions')
        end
    elseif qmPage == 'troll' and qmSelectedPlayer then
        trollAction(item)
    elseif qmPage == 'actions' and qmSelectedPlayer then
        playerAction(id)
    end
end

-- player list live; kept current also with the menu closed (the player ID tags need character and job)
AddEventHandler('te_qm:playerJoined', function(playerData)
    for _, p in ipairs(qmPlayers) do if p.id == playerData.id then return end end
    qmPlayers[#qmPlayers + 1] = playerData
    if quickMenuOpen and (qmPage == 'players' or qmPage == 'main') then sendQmUpdate() end
end)

AddEventHandler('te_qm:playerLeft', function(playerId)
    for i, p in ipairs(qmPlayers) do
        if p.id == playerId then table.remove(qmPlayers, i); break end
    end
    if not quickMenuOpen then return end
    if qmSelectedPlayer and qmSelectedPlayer.id == playerId then
        qmSelectedPlayer = nil; qmPage = 'players'
    end
    if qmPage == 'players' or qmPage == 'main' or onPlayerPage() then sendQmUpdate() end
end)

local function moveSelection(delta)
    if not quickMenuOpen then return end
    local items = getCurrentItems()
    qmSelectedIdx = qmSelectedIdx + delta
    if qmSelectedIdx < 1 then qmSelectedIdx = #items end
    if qmSelectedIdx > #items then qmSelectedIdx = 1 end
    sendQmUpdate()
end

local function moveOption(delta)
    if not quickMenuOpen or qmPage ~= 'main' then return end
    local item = getCurrentItems()[qmSelectedIdx]
    local def = item and getMenuDefById(item.id)
    if not (def and def.options) then return end
    local count = #allowedOptions(def)
    def.optIdx = def.optIdx + delta
    if def.optIdx < 1 then def.optIdx = count end
    if def.optIdx > count then def.optIdx = 1 end
    sendQmUpdate()
end

local BACK_PAGES = { actions = 'players', troll = 'actions' }

-- Default keys clear of FiveM (F8 = client console) and common resources (F7 = esx_billing, F1-F6 job and
-- radial menus, F11 = pma-voice). The full panel has no default key: F10 and its neighbours are taken by many admin
-- menus (esx_adminmenu among them); it opens with Tab from the quick menu, the command, or a key the player binds.
-- Every player can (re)bind them under Settings -> Key Bindings -> FiveM.
Locale.command('te_quickmenu', { keymap = { description = T('keys.quickmenu'), key = 'F9' } }, function()
    if panelOpen then return end
    if quickMenuOpen then return closeQuickMenu() end
    pendingOpenMode = 'quickmenu'
    TriggerServerEvent('te_staff:requestOpen')
end)

Locale.command('te_fullpanel', { keymap = { description = T('keys.fullpanel'), key = '' } }, function()
    if quickMenuOpen then closeQuickMenu() end
    if panelOpen then return closePanel() end
    pendingOpenMode = 'panel'
    TriggerServerEvent('te_staff:requestOpen')
end)

TE.keybind('te_qm_up', { description = T('keys.qm_up'), key = 'UP', press = function() moveSelection(-1) end })

TE.keybind('te_qm_down', { description = T('keys.qm_down'), key = 'DOWN', press = function() moveSelection(1) end })

TE.keybind('te_qm_left', { description = T('keys.qm_left'), key = 'LEFT', press = function() moveOption(-1) end })

TE.keybind('te_qm_right', { description = T('keys.qm_right'), key = 'RIGHT', press = function() moveOption(1) end })

TE.keybind('te_qm_select', { description = T('keys.qm_select'), key = 'RETURN', press = function()
    if not quickMenuOpen then return end
    local item = getCurrentItems()[qmSelectedIdx]
    if item then doQmAction(item) end
end })

TE.keybind('te_qm_backspace', { description = T('keys.qm_back'), key = 'BACK', press = function()
    if not quickMenuOpen then return end
    if qmPage == 'main' then return closeQuickMenu() end
    goTo(BACK_PAGES[qmPage] or 'main')
end })

TE.keybind('te_qm_tab', { description = T('keys.qm_tab'), key = 'TAB', press = function()
    if not quickMenuOpen then return end
    switchToFullPanel()
end })

Locale.command('te_duty_toggle', { keymap = { description = T('keys.duty'), key = '' } }, function()
    if not qmToken then return end
    if panelOpen or quickMenuOpen then return end
    serverAction('duty', selfId(), {})
end)
