-- Admin tools of other resources (te_bridge area admin). Resources register them with te_bridge only and never know
-- te_staff; te_staff is the provider of the area: every tool is an item of its bottom bar or stands at the place it
-- names (StaffAdminTools.PLACES), a tool with a page shows it inside the menu, one without opens through te_bridge,
-- which checks the right again. te_staff may let a staff right count. An older te_bridge lacks these exports: the calls are wrapped, the bar then has no tools.

StaffAdminTools = {}

--- The staff session of a player, nil without one.
function StaffAdminTools.sessionOf(src)
    for _, session in pairs(activeSessions) do
        if session.playerId == src then return session end
    end
    return nil
end

--- Whether a session holds the staff right a tool names: an IC right (duty rules of HasPermission included) or '*'
--- for the panel's group with all IC rights.
function StaffAdminTools.sessionAllows(session, right)
    if not session or type(right) ~= 'string' or right == '' then return false end
    if right == '*' then return session.permissions._allRights == true end
    return HasPermission(session, right)
end

function AdminToolRight(src, right)
    return StaffAdminTools.sessionAllows(StaffAdminTools.sessionOf(tonumber(src)), right)
end

-- Tools that replaced an editor of te_staff: its IC right goes on opening them, without a setting in the resource.
local TOOL_RIGHTS = { ['te_world:world'] = 'editworld' }

--- Whether the session holds the staff right that belongs to a tool of TOOL_RIGHTS (duty rules included).
function StaffAdminTools.sessionAllowsTool(session, key)
    local right = TOOL_RIGHTS[key]
    return right ~= nil and StaffAdminTools.sessionAllows(session, right)
end

function AdminToolAllowed(src, key)
    return StaffAdminTools.sessionAllowsTool(StaffAdminTools.sessionOf(tonumber(src)), key)
end

--- Entry point for te_bridge (command teadmin): the Staff Center of the full menu. false without a staff session, so
--- te_bridge opens its own hub for the player.
function OpenAdminTools(src)
    src = tonumber(src)
    if not src or not StaffAdminTools.sessionOf(src) then return false end
    TriggerClientEvent('te_staff:openAdminTools', src)
    return true
end

--- Places in the menu where a tool may ask to stand instead of an own item of the bottom bar. The NUI keeps the same
--- list (PLACES in html/js/admin-tools.js); te_staff_admin_tools.test.js compares both.
StaffAdminTools.PLACES = {
    ['vehicles.tuning'] = true,   -- Vehicles tab, action cards, next to Full tune
}

--- A place te_staff does not offer must never hide a tool: it becomes an own item again, with one line per tool.
local warnedPlaces = {}
function StaffAdminTools.place(tool)
    local placement = type(tool) == 'table' and tool.placement or nil
    if placement == nil or StaffAdminTools.PLACES[placement] then return placement end
    local key = tostring(tool.key)
    if not warnedPlaces[key] then
        warnedPlaces[key] = true
        consolePrint('[AdminTools] %s asks for the place "%s", which te_staff does not offer; shown in the bottom bar',
            key, tostring(placement))
    end
    return nil
end

--- The tools src may use, for the bottom bar and the places.
function StaffAdminTools.listFor(src)
    local ok, list = pcall(function() return Bridge:getAdminTools(src) end)
    if not ok or type(list) ~= 'table' then return {} end
    for _, tool in ipairs(list) do
        if type(tool) == 'table' then tool.placement = StaffAdminTools.place(tool) end
    end
    return list
end

RegisterNetEvent('te_staff:openAdminTool', function(token, key)
    local src = source
    if not MenuShared.session(src, token, 'openAdminTool') then return end
    if type(key) ~= 'string' then return end
    local ok, opened, why = pcall(function() return Bridge:openAdminTool(src, key) end)
    if not ok or not opened then
        TriggerClientEvent('te_staff:actionError', src, 'openAdminTool', T('menu.admin_tool_refused'))
        debugPrint('[AdminTools] %s could not open %s: %s', GetPlayerName(src) or src, key, tostring(ok and why or opened))
    end
end)

-- The list changes while menus are open (a resource registers or stops, te_bridge restarts): every open session gets
-- its own list again. Bundled, because a start of te_bridge brings one change per registering resource.
local pushPending = false
local function pushToSessions()
    if pushPending then return end
    pushPending = true
    SetTimeout(500, function()
        pushPending = false
        local seen = {}
        for _, session in pairs(activeSessions) do
            local src = session.playerId
            if src and not seen[src] then
                seen[src] = true
                TriggerClientEvent('te_staff:adminTools', src, StaffAdminTools.listFor(src))
            end
        end
    end)
end
StaffAdminTools.pushToSessions = pushToSessions

AddEventHandler('te_bridge:adminToolsChanged', pushToSessions)
AddEventHandler('onResourceStop', function(resource)
    if resource == 'te_bridge' then pushToSessions() end
end)
