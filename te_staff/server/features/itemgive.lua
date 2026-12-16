-- Tab "Items": several items to several players, single or as a bundle; and the export bundleGrant for the web panel.
--
-- Right: only `giveitem`, also for "all players" and "nearby" (deliberately no right of its own).
-- Duty required applies through HasPermission.
--
-- Flow: NUI itemGiveStart → te_staff:itemGive(token, payload). The server checks items and amounts against the
-- catalog, resolves the recipients ITSELF (nearby by the admin's position on the server, never by client
-- coordinates) and works through them one by one in a thread. Every step goes back as te_staff:itemGiveProgress.

local MAX_GIVE_ITEMS   = 20    -- different items per run (NUI: ITEM_GIVE_MAX_ITEMS)
local MAX_GIVE_TARGETS = 128   -- selected players per run
local MAX_GIVE_RADIUS  = 300   -- metres (NUI: ITEM_GIVE_MAX_RADIUS)
local GIVE_STEP_MS     = 200   -- pause between two recipients
local MAX_NAME_LENGTH  = 60
local NOTIFY_MS        = 8000
local MAX_NOTIFY_TEXT  = 400
local MAX_DETAIL       = 200
local MAX_LOG_REASON   = 500

local RECIPIENTS = { self = true, players = true, all = true, radius = true }
local STATUS_KEYS = { given = true, offline = true, noslot = true, tooheavy = true, error = true }

local running = {}   -- [adminSrc] = true: at most one run per admin

--- Amount check. Without maxCount (tab "Items") clamped to 1..10000; with maxCount (refund from the web panel) a
--- larger amount is REFUSED instead of cut: the panel records the requested amount, a silent cut would make record
--- and bundle differ.
local function limitCount(count, label, maxCount)
    if not maxCount then return MenuShared.clampCount(count, 1) end
    if count > maxCount then return nil, T('itemgive.amount_range', { label = label, max = maxCount }) end
    return count
end

local function catalogItem(name, count, maxCount)
    local reachable, def = MenuItems.lookup(name)
    if not reachable then return nil, T('menu.inventory_unavailable') end
    if not def then return nil, T('menu.item_unknown', { item = name }) end
    local label = tostring(def.label or name)
    local limited, err = limitCount(count, label, maxCount)
    if not limited then return nil, err end
    return { name = name, count = limited, label = label, weight = tonumber(def.weight) or 0, stack = def.stack ~= false }
end

--- Items of the payload: names checked against the catalog, the same name added up. List, or nil and the error.
local function readItems(list, maxCount)
    if type(list) ~= 'table' then return nil, T('itemgive.no_items') end
    local tooMany = T('itemgive.too_many_items', { max = MAX_GIVE_ITEMS })
    local items, byName, seen = {}, {}, 0
    for _, entry in ipairs(list) do
        seen = seen + 1
        if seen > MAX_GIVE_ITEMS * 2 then return nil, tooMany end
        local name  = type(entry) == 'table' and tostring(entry.name or ''):sub(1, MAX_NAME_LENGTH) or ''
        local count = type(entry) == 'table' and math.tointeger(tonumber(entry.count)) or 0
        if name ~= '' and count >= 1 then
            if name == BUNDLE_ITEM then return nil, T('itemgive.bundle_in_bundle') end
            local existing = byName[name]
            if existing then
                local sum, err = limitCount(existing.count + count, existing.label, maxCount)
                if not sum then return nil, err end
                existing.count = sum
            else
                if #items >= MAX_GIVE_ITEMS then return nil, tooMany end
                local item, err = catalogItem(name, count, maxCount)
                if not item then return nil, err end
                items[#items + 1] = item
                byName[name] = item
            end
        end
    end
    if #items == 0 then return nil, T('itemgive.no_items') end
    return items
end

local function selectedPlayers(payload)
    if type(payload.targets) ~= 'table' then return nil, T('itemgive.no_players') end
    local list, seen = {}, {}
    for _, raw in ipairs(payload.targets) do
        local id = math.tointeger(tonumber(raw))
        if id and id > 0 and not seen[id] then
            if #list >= MAX_GIVE_TARGETS then return nil, T('itemgive.too_many_players', { max = MAX_GIVE_TARGETS }) end
            seen[id] = true
            list[#list + 1] = id
        end
    end
    if #list == 0 then return nil, T('itemgive.no_players') end
    table.sort(list)
    return list
end

local function everyoneElse(src)
    local list = {}
    for _, pid in ipairs(GetPlayers()) do
        local id = tonumber(pid)
        if id and id ~= src then list[#list + 1] = id end
    end
    if #list == 0 then return nil, T('itemgive.nobody_else') end
    table.sort(list)
    return list
end

local function playersNearby(src, payload)
    local radius = tonumber(payload.radius)
    if not radius or radius ~= radius or radius < 1 then return nil, T('itemgive.radius_invalid') end
    radius = math.min(MAX_GIVE_RADIUS, radius)
    local adminPed = GetPlayerPed(src)
    if not adminPed or adminPed == 0 then return nil, T('itemgive.position_unknown') end
    local origin = GetEntityCoords(adminPed)
    -- only the same instance: at the same coordinates in another routing bucket nobody stands "next to" the admin
    local bucket = GetPlayerRoutingBucket(src)
    local list = {}
    for _, pid in ipairs(GetPlayers()) do
        local id = tonumber(pid)
        if id and id ~= src and GetPlayerRoutingBucket(id) == bucket then
            local ped = GetPlayerPed(id)
            if ped and ped ~= 0 and #(origin - GetEntityCoords(ped)) <= radius then list[#list + 1] = id end
        end
    end
    if #list == 0 then return nil, T('itemgive.nobody_nearby', { radius = math.floor(radius) }) end
    table.sort(list)
    return list, radius
end

--- Recipient IDs: list[, radius] or nil and the error. "All" and "nearby" leave the admin out; that is "myself".
local function resolveTargets(src, recipients, payload)
    if recipients == 'self' then return { src } end
    if recipients == 'players' then return selectedPlayers(payload) end
    if recipients == 'all' then return everyoneElse(src) end
    return playersNearby(src, payload)
end

--- Free slots, carrying capacity left and existing stacks from ONE GetInventory (ox_inventory). Other inventories
--- (qb-inventory, ESX) have no common API for slots and weight: { unknown = true }, no pre-check, every item tells
--- itself whether it arrived.
local function roomOf(target)
    if GetResourceState('ox_inventory') ~= 'started' then return { unknown = true } end
    local ok, inv = pcall(function() return exports.ox_inventory:GetInventory(target) end)
    if not ok or type(inv) ~= 'table' or not inv.slots then return nil end
    local occupied, stacks = 0, {}
    for _, s in pairs(inv.items or {}) do
        if type(s) == 'table' and s.name then
            occupied = occupied + 1
            -- only a stack without metadata takes a fresh AddItem without metadata
            if type(s.metadata) ~= 'table' or next(s.metadata) == nil then stacks[s.name] = true end
        end
    end
    return {
        free       = (tonumber(inv.slots) or 0) - occupied,
        weightLeft = (tonumber(inv.maxWeight) or 0) - (tonumber(inv.weight) or 0),
        stacks     = stacks,
    }
end

--- Puts ONE finished bundle into a loaded player's inventory: the common way of the tab and the web panel.
--- Returns status, detail?, slot?   status = given | noslot | tooheavy | error
local function giveBundle(target, room, meta, titleKey, textKey)
    local _, bundleDef = MenuItems.lookup(BUNDLE_ITEM)
    local weight = (bundleDef and tonumber(bundleDef.weight) or 0) + meta.weight
    if room.free < 1 then return 'noslot' end
    if weight > room.weightLeft then return 'tooheavy' end
    -- AddItem gives `success, response`; on success response is the slot it used
    local ok, added, response = pcall(function() return exports.ox_inventory:AddItem(target, BUNDLE_ITEM, 1, meta) end)
    if not ok then return 'error', T('itemgive.ox_unreachable') end
    if not added then return 'noslot' end
    TriggerClientEvent('te_staff:showNotification', target, T(titleKey), T(textKey), 'info', NOTIFY_MS)
    local slot = type(response) == 'table' and math.tointeger(tonumber(response.slot)) or nil
    return 'given', nil, slot
end

--- Checked BEFORE: AddItem checks no weight and puts non-stackable items only partly if need be; without the check a
--- player would get half a package.
local function fitsSingleItems(room, items)
    if room.unknown then return nil end
    local weight, needed = 0, 0
    for _, it in ipairs(items) do
        weight = weight + it.weight * it.count
        if not it.stack then
            needed = needed + it.count
        elseif not room.stacks[it.name] then
            needed = needed + 1
        end
    end
    if weight > room.weightLeft then return 'tooheavy' end
    if needed > room.free then return 'noslot' end
    return nil
end

local function giveSingleItems(target, items)
    local given, missing = {}, {}
    for _, it in ipairs(items) do
        local ok, added = pcall(function() return Bridge:addItem(target, it.name, it.count) end)
        if ok and added then
            given[#given + 1] = it.count .. 'x ' .. it.label
        else
            missing[#missing + 1] = it.label
        end
    end
    if #given > 0 then
        TriggerClientEvent('te_staff:showNotification', target, T('itemgive.received_title'),
            MenuShared.utf8Cut(T('itemgive.received_text', { items = table.concat(given, ', ') }), MAX_NOTIFY_TEXT), 'info', NOTIFY_MS)
    end
    if #given == 0 then return 'error', T('itemgive.nothing_given') end
    if #missing > 0 then
        return 'error', MenuShared.utf8Cut(T('itemgive.not_given', { items = table.concat(missing, ', ') }), MAX_DETAIL)
    end
    return 'given'
end

--- Returns status, detail?, bundleId?   status = given | offline | noslot | tooheavy | error
local function giveTo(adminSrc, target, items, mode)
    if not GetPlayerName(target) then return 'offline' end
    local characterId = Bridge:getCharacterId(target)
    if not characterId then return 'error', T('itemgive.no_character') end
    local room = roomOf(target)
    if not room then return 'error', T('itemgive.inventory_unreachable') end

    if mode == 'bundle' then
        if room.unknown then return 'error', T('itemgive.bundle_ox_only') end
        local charName = MenuShared.getCharName(target) or GetPlayerName(target)
        local meta = BuildBundleMetadata(characterId, charName, items, adminSrc)
        local status, detail = giveBundle(target, room, meta, 'itemgive.bundle_received_title', 'itemgive.bundle_received_text')
        if status ~= 'given' then return status, detail end
        return 'given', nil, meta.bundleId
    end

    local refusal = fitsSingleItems(room, items)
    if refusal then return refusal end
    return giveSingleItems(target, items)
end

local function itemsText(items)
    local parts = {}
    for _, it in ipairs(items) do parts[#parts + 1] = it.name .. ' x' .. it.count end
    return table.concat(parts, ', ')
end

local function logRun(session, mode, recipients, targets, radius, items, summary, bundleIds)
    local text = itemsText(items)
    local resultText = ('%d given, %d offline, %d no slot, %d too heavy, %d failed'):format(
        summary.given, summary.offline, summary.noslot, summary.tooheavy, summary.error)
    local reason = ('%s | %s | %s: %d%s | %s'):format(
        mode == 'bundle' and 'bundle' or 'single', text, recipients, #targets,
        radius and (' (' .. math.floor(radius) .. ' m)') or '', resultText)

    MenuShared.logAction(session, 'itemgive', #targets == 1 and targets[1] or nil, MenuShared.utf8Cut(reason, MAX_LOG_REASON), {
        items          = text,
        mode           = mode,
        recipients     = recipients,
        recipientCount = #targets,
        -- the ACTUAL recipients: for "all" and "nearby" only the server works them out
        recipientIds   = recipients ~= 'self' and table.concat(targets, ',') or nil,
        radius         = radius,
        given          = summary.given,
        offline        = summary.offline,
        noSlot         = summary.noslot,
        tooHeavy       = summary.tooheavy,
        failed         = summary.error,
        bundleIds      = #bundleIds > 0 and table.concat(bundleIds, ',') or nil,
        self           = recipients == 'self' or nil,
    })
end

--- nil when bundles can be given, otherwise the reason.
local function bundleUnavailable(withPanelHint)
    if GetResourceState('ox_inventory') ~= 'started' then return T('itemgive.bundle_ox_only') end
    local reachable, def = MenuItems.lookup(BUNDLE_ITEM)
    if not reachable then return T('itemgive.ox_unavailable') end
    if not def then
        return T(withPanelHint and 'itemgive.bundle_item_missing_panel' or 'itemgive.bundle_item_missing', { item = BUNDLE_ITEM })
    end
    return nil
end

local function runGive(src, session, run)
    local summary, bundleIds = { given = 0, offline = 0, noslot = 0, tooheavy = 0, error = 0 }, {}
    local function progress(data)
        data.runId = run.runId
        TriggerClientEvent('te_staff:itemGiveProgress', src, data)
    end
    local okRun, runErr = pcall(function()
        for i, target in ipairs(run.targets) do
            local ok, status, detail, bundleId = pcall(giveTo, src, target, run.items, run.mode)
            if not ok then
                errorPrint('[ItemGive] recipient %s: %s', tostring(target), tostring(status))
                status, detail, bundleId = 'error', T('itemgive.internal_error'), nil
            end
            if not STATUS_KEYS[status] then status = 'error' end
            summary[status] = summary[status] + 1
            if bundleId then bundleIds[#bundleIds + 1] = target .. ':' .. bundleId end
            progress({
                phase  = 'player', index = i, id = target,
                name   = MenuShared.getCharName(target) or GetPlayerName(target) or ('ID ' .. target),
                status = status, detail = detail,
            })
            if i < #run.targets then Citizen.Wait(GIVE_STEP_MS) end
        end
    end)
    if not okRun then errorPrint('[ItemGive] run cancelled: %s', tostring(runErr)) end

    running[src] = nil
    progress({ phase = 'done', summary = summary })
    local okLog, logErr = pcall(logRun, session, run.mode, run.recipients, run.targets, run.radius, run.items, summary, bundleIds)
    if not okLog then errorPrint('[ItemGive] log failed: %s', tostring(logErr)) end
end

RegisterNetEvent('te_staff:itemGive', function(token, payload)
    local src = source
    local session = MenuShared.session(src, token, 'itemGive')
    if not session then return end

    payload = type(payload) == 'table' and payload or {}
    local runId = tostring(payload.runId or ''):sub(1, 40)
    local function fail(message)
        TriggerClientEvent('te_staff:itemGiveProgress', src, { phase = 'error', runId = runId, message = message })
    end

    if not HasPermission(session, 'giveitem') then return fail(T('itemgive.no_right')) end
    if running[src] then return fail(T('itemgive.already_running')) end

    local mode       = payload.mode == 'bundle' and 'bundle' or 'single'
    local recipients = RECIPIENTS[payload.recipients] and payload.recipients or nil
    if not recipients then return fail(T('itemgive.recipients_unknown')) end

    local items, itemErr = readItems(payload.items)
    if not items then return fail(itemErr) end
    if mode == 'bundle' then
        local reason = bundleUnavailable(true)
        if reason then return fail(reason) end
    end

    local targets, extra = resolveTargets(src, recipients, payload)
    if not targets then return fail(extra) end

    running[src] = true
    TriggerClientEvent('te_staff:itemGiveProgress', src, {
        phase = 'start', runId = runId, total = #targets, mode = mode, recipients = recipients,
    })
    local run = {
        runId = runId, targets = targets, items = items, mode = mode, recipients = recipients,
        radius = recipients == 'radius' and extra or nil,
    }
    Citizen.CreateThread(function() runGive(src, session, run) end)
end)

-- Refund from the web panel, export bundleGrant: panel CharBundleService → GET /v1/bundle/grant (te_bridge) → here.
-- No admin token and no IC rights: the panel checks its right (canGiveBundleToFiveMCharacter), the route is guarded
-- by IP and API key.
-- Answer (JSON string):
--   { success = true,  online = false }                 character not loaded → the panel writes users.inventory
--   { success = true,  online = true, slot, bundleId }  delivered
--   { success = false, error }                          refused → HTTP 409, NO offline way in the panel

local GRANT_REASON_MAX = 500
-- Must match CharBundleService.MAX_COUNT in the panel. Not the 10000 of the tab: money refunds are often above it.
local GRANT_MAX_COUNT  = 1000000000
local MAX_IDENTIFIER   = 64
local MAX_CREATOR      = 64

local GRANT_STATUS_KEYS = {
    noslot   = 'itemgive.grant_noslot',
    tooheavy = 'itemgive.grant_tooheavy',
    error    = 'itemgive.grant_failed',
}

local function grantFail(message)
    return json.encode({ success = false, error = message })
end

local function trimmed(value)
    return (tostring(value or ''):match('^%s*(.-)%s*$'))
end

--- The checked request, or nil and the refusal.
local function readGrant(p)
    local identifier = trimmed(p.identifier)
    -- ESX char<n>:<hash>, QB citizenid: only characters both have
    if #identifier == 0 or #identifier > MAX_IDENTIFIER or not identifier:match('^[%w:_%-]+$') then
        return nil, T('itemgive.grant_identifier')
    end
    local createdBy = MenuShared.utf8Cut(trimmed(p.createdBy), MAX_CREATOR)
    if createdBy == '' then return nil, T('itemgive.grant_creator') end
    local bundleId = tostring(p.bundleId or '')
    if not IsValidBundleId(bundleId) then return nil, T('itemgive.grant_bundle_id') end
    local okJson, list = pcall(json.decode, tostring(p.items or ''))
    if not okJson or type(list) ~= 'table' then return nil, T('itemgive.grant_items') end
    local items, itemErr = readItems(list, GRANT_MAX_COUNT)
    if not items then return nil, itemErr end
    return {
        identifier = identifier, createdBy = createdBy, bundleId = bundleId, items = items,
        createdByDiscordId = tostring(p.createdByDiscordId or ''):match('^%d+$'),
        reason = MenuShared.utf8Cut(tostring(p.reason or ''), GRANT_REASON_MAX),
    }
end

local function logGrant(grant, target, charName, meta, slot)
    staffLog('ic_admin_bundle', 'info', nil, {
        menuAction               = 'bundle_grant_panel',
        playerServerId           = target,
        playerName               = GetPlayerName(target),
        playerCharName           = charName,
        playerIdentifier         = grant.identifier,
        bundleId                 = meta.bundleId,
        bundleOwner              = grant.identifier,
        bundleOwnerName          = charName,
        bundleCreatedBy          = grant.createdBy,
        bundleCreatedByDiscordId = grant.createdByDiscordId,
        contents                 = MenuShared.utf8Cut(itemsText(grant.items), GRANT_REASON_MAX),
        slot                     = slot,
        reason                   = grant.reason,
    }, {
        -- team action: the panel user who refunded it acts, the player who got the bundle is the target
        team = {
            category = 'bundle',
            target   = target,
            actor    = { name = grant.createdBy, discordId = grant.createdByDiscordId },
        },
    })
end

function bundleGrant(p)
    local grant, refusal = readGrant(type(p) == 'table' and p or {})
    if not grant then return grantFail(refusal) end
    local unavailable = bundleUnavailable(false)
    if unavailable then return grantFail(unavailable) end

    local okPlayer, target = pcall(function() return Bridge:getSourceByCharacterId(grant.identifier) end)
    if not okPlayer then return grantFail(T('itemgive.grant_bridge')) end
    -- not loaded: the panel puts the bundle into the stored inventory itself
    if not target then return json.encode({ success = true, online = false }) end

    target = tonumber(target)
    local room = target and roomOf(target) or nil
    if not room then return grantFail(T('itemgive.grant_inventory')) end

    local charName = MenuShared.getCharName(target) or GetPlayerName(target)
    local meta = BuildBundleMetadataFrom(grant.identifier, charName, grant.items, {
        name = grant.createdBy, discordId = grant.createdByDiscordId, bundleId = grant.bundleId,
    })
    local status, detail, slot = giveBundle(target, room, meta, 'itemgive.team_bundle_title', 'itemgive.team_bundle_text')
    if status ~= 'given' then
        local text = T(GRANT_STATUS_KEYS[status] or 'itemgive.grant_failed')
        if detail then text = text .. ' (' .. detail .. ')' end
        return grantFail(text)
    end

    logGrant(grant, target, charName, meta, slot)
    debugPrint('[BundleGrant] %s: bundle %s in slot %s', grant.identifier, meta.bundleId, tostring(slot))
    return json.encode({ success = true, online = true, slot = slot, bundleId = meta.bundleId })
end

-- Player list for "selected players": a fetch of its own instead of state.players from opening the menu, so
-- "reload" gets the server's state without opening the whole menu again.
RegisterNetEvent('te_staff:requestItemGiveTargets', function(token)
    local src = source
    local session = MenuShared.session(src, token, 'requestItemGiveTargets')
    if not session then return end
    if not HasPermission(session, 'giveitem') then
        local noDuty = IsDutyMissing(session, 'giveitem')
        TriggerClientEvent('te_staff:itemGiveTargets', src,
            { error = noDuty and T('menu.not_on_duty') or T('itemgive.no_right'), noDuty = noDuty or nil })
        return
    end
    local players = {}
    for _, pid in ipairs(GetPlayers()) do
        local id = tonumber(pid)
        if id then players[#players + 1] = { id = id, name = GetPlayerName(id), charName = MenuShared.getCharName(id) } end
    end
    table.sort(players, function(a, b) return a.id < b.id end)
    TriggerClientEvent('te_staff:itemGiveTargets', src, { players = players })
end)
