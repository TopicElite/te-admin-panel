-- Bundle item `te_bundle`, for every player.
--
-- A bundle is ONE inventory item whose content only lives in its metadata: no stash, no container, so nothing can
-- be put in. Only the character it was made for (`owner`) may open it.
--
-- Metadata (BuildBundleMetadataFrom; for OFFLINE characters the panel builds the same in CharBundleService.kt and
-- writes users.inventory directly):
--   owner, ownerName, contents = { { name, count, label, weight }, ... },
--   createdBy, createdByDiscordId, createdAt, bundleId, weight, description
--
-- `weight` is the sum of the contents. ox_inventory adds `metadata.weight` to the item weight, so a bundle weighs
-- exactly what it holds and is no weight trick.
--
-- In:  server/features/itemgive.lua (tab "Items", mode "As bundle"; export bundleGrant for the web panel); offline
--      the panel writes users.inventory itself
-- Out: ox_inventory calls the export bundleUse → window at the player → net event te_staff:bundleAction
--      (take / takeAll / destroy / refresh)
--
-- This path deliberately has NO admin token: the window is for normal players. The check is narrow and entirely on
-- the server: read the slot fresh, bundleId, owner, carrying capacity.

BUNDLE_ITEM = 'te_bundle'

local MAX_DESCRIPTION = 300
local MAX_MESSAGE     = 400
local MAX_SLOT        = 1000
local MAX_ID_LENGTH   = 64
local MAX_NAME_LENGTH = 60
local HOOK_RETRY_MS   = 1000

-- reasons of takeEntry → text for the player
local REASON_KEYS = {
    tooheavy = 'bundle.reason_tooheavy',
    noslot   = 'bundle.reason_noslot',
    unknown  = 'bundle.reason_unknown',
    ox       = 'bundle.reason_ox',
    error    = 'bundle.reason_error',
}

local busy = {}   -- [src] = true while a bundle action runs
local bundleSeq = 0

local function reasonText(reason)
    return T(REASON_KEYS[reason] or 'bundle.reason_error')
end

--- Discord ID as TEXT: getDiscordId() gives a number, and 18/19-digit IDs above 2^53 lose their last digits.
local function discordIdText(src)
    for _, id in ipairs(GetPlayerIdentifiers(src) or {}) do
        if id:sub(1, 8) == 'discord:' then return id:sub(9) end
    end
    return nil
end

local function notify(src, key, kind)
    Bridge:notify(src, { title = 'Bundle', text = T(key), kind = kind or 'error' })
end

local function newBundleId()
    bundleSeq = bundleSeq + 1
    return ('%x-%x-%x'):format(os.time(), bundleSeq, math.random(0, 0xFFFFFF))
end

--- `contents`, read defensively: only entries with a name and a whole count >= 1.
local function readContents(meta)
    local list = {}
    if type(meta) ~= 'table' or type(meta.contents) ~= 'table' then return list end
    for _, e in ipairs(meta.contents) do
        if type(e) == 'table' and type(e.name) == 'string' and e.name ~= '' then
            local count = math.tointeger(tonumber(e.count))
            if count and count >= 1 then
                list[#list + 1] = {
                    name   = e.name,
                    count  = count,
                    label  = tostring(e.label or e.name),
                    weight = tonumber(e.weight) or 0,
                }
            end
        end
    end
    return list
end

local function contentsWeight(contents)
    local weight = 0
    for _, e in ipairs(contents) do weight = weight + e.weight * e.count end
    return weight
end

local function contentsText(contents)
    local parts = {}
    for _, e in ipairs(contents) do parts[#parts + 1] = e.name .. ' x' .. e.count end
    return table.concat(parts, ', ')
end

--- Tooltip in ox_inventory (renders metadata.description as markdown). Part of the metadata contract with
--- CharBundleService.kt, which writes the same German text for offline characters: change both together.
local function description(ownerName, contents)
    local parts = {}
    for _, e in ipairs(contents) do parts[#parts + 1] = e.count .. 'x ' .. e.label end
    local text = ('Für %s\n\n%s'):format(ownerName or '?', table.concat(parts, ', '))
    return MenuShared.utf8Cut(text, MAX_DESCRIPTION)
end

--- true when `id` has the format of newBundleId() (`<hex>-<hex>-<hex>`). The web panel makes the ID itself in the
--- same format, so its log line, the metadata and the log script carry the same key.
function IsValidBundleId(id)
    return type(id) == 'string' and #id <= MAX_ID_LENGTH and id:match('^%x+%-%x+%-%x+$') ~= nil
end

--- Metadata of a new bundle from finished creator data. `contents` = { { name, count, label, weight }, ... },
--- already checked against the catalog (itemgive.lua). `creator` = { name, discordId, bundleId? }; without a valid
--- bundleId a new one is made.
---
--- CONTRACT with the panel: CharBundleService.kt builds the same metadata for OFFLINE characters. Field names,
--- formats (createdAt = Unix seconds, Discord ID as text, description at most 300 characters) and the arithmetic
--- must stay the same on both sides.
function BuildBundleMetadataFrom(owner, ownerName, contents, creator)
    creator = type(creator) == 'table' and creator or {}
    local entries = {}
    for i, e in ipairs(contents) do
        entries[i] = { name = e.name, count = e.count, label = e.label, weight = e.weight }
    end
    return {
        owner              = owner,
        ownerName          = ownerName,
        contents           = entries,
        createdBy          = creator.name or 'Admin',
        createdByDiscordId = creator.discordId,
        createdAt          = os.time(),
        bundleId           = IsValidBundleId(creator.bundleId) and creator.bundleId or newBundleId(),
        weight             = contentsWeight(entries),
        description        = description(ownerName, entries),
    }
end

--- Metadata of a bundle an admin hands out in the game: creator from the admin's FiveM name and Discord ID.
function BuildBundleMetadata(owner, ownerName, contents, adminSrc)
    return BuildBundleMetadataFrom(owner, ownerName, contents, {
        name      = GetPlayerName(adminSrc) or 'Admin',
        discordId = discordIdText(adminSrc),
    })
end

-- Bundle actions go to the log script and, as team actions of the category bundle, into the panel (te_bridge
-- TeamLog): not to the panel's logAction, the admin log wants an admin Discord ID and here a normal player acts.
-- bundleId and bundleCreatedByDiscordId tie the entry to the admin's itemgive log.
local function bundleLog(src, action, meta, extra)
    local m = type(meta) == 'table' and meta or {}
    local data = {
        menuAction               = action,
        playerServerId           = src,
        playerName               = GetPlayerName(src),
        playerCharName           = MenuShared.getCharName(src),
        playerDiscordId          = discordIdText(src),
        playerIdentifier         = Bridge:getCharacterId(src),
        bundleId                 = m.bundleId,
        bundleOwner              = m.owner,
        bundleOwnerName          = m.ownerName,
        bundleCreatedBy          = m.createdBy,
        bundleCreatedByDiscordId = m.createdByDiscordId,
    }
    for k, v in pairs(extra or {}) do data[k] = v end
    staffLog('ic_admin_bundle', 'info', src, data, { team = { category = 'bundle' } })
end

--- Reads the bundle FRESH from its slot: item, meta, or nil and 'ox' | 'gone'. With bundleId it must also be the
--- same bundle (moved or replaced = 'gone').
local function readSlot(src, slot, bundleId)
    local ok, item = pcall(function() return exports.ox_inventory:GetSlot(src, slot) end)
    if not ok then return nil, 'ox' end
    if type(item) ~= 'table' or item.name ~= BUNDLE_ITEM then return nil, 'gone' end
    local meta = type(item.metadata) == 'table' and item.metadata or {}
    if bundleId and meta.bundleId ~= bundleId then return nil, 'gone' end
    return item, meta
end

local function isOwner(src, meta)
    local characterId = Bridge:getCharacterId(src)
    return characterId ~= nil and type(meta.owner) == 'string' and meta.owner ~= '' and meta.owner == characterId
end

local function removeBundle(src, slot)
    local ok, removed = pcall(function() return exports.ox_inventory:RemoveItem(src, BUNDLE_ITEM, 1, nil, slot) end)
    return ok and removed == true
end

local function view(slot, meta, contents)
    local entries = {}
    for i, e in ipairs(contents) do
        local reachable, def = MenuItems.lookup(e.name)
        entries[i] = {
            name    = e.name,
            label   = def and tostring(def.label or e.label) or e.label,
            count   = e.count,
            missing = reachable and def == nil,
        }
    end
    return {
        slot      = slot,
        bundleId  = meta.bundleId,
        ownerName = meta.ownerName,
        createdBy = meta.createdBy,
        createdAt = tonumber(meta.createdAt),
        contents  = entries,
    }
end

-- kind = ox_lib type: 'success' | 'error' | 'warning' | 'inform'
local function send(src, data, message, kind)
    data.message, data.messageType = message, kind
    TriggerClientEvent('te_staff:bundleData', src, data)
end

local function close(src, message, kind)
    TriggerClientEvent('te_staff:bundleData', src, { closed = true, message = message, messageType = kind or 'error' })
end

local function openBundle(src, slot)
    if not checkRateLimit(src, 'bundleOpen') then return end
    local item, meta = readSlot(src, slot, nil)
    if not item then
        if meta == 'ox' then notify(src, 'bundle.inventory_unreachable') end
        return
    end
    -- Empty or broken: cleared away instead of an empty window. Before the owner check: an empty bundle is worth
    -- nothing to anyone, the owner included.
    local contents = readContents(meta)
    if #contents == 0 then
        if removeBundle(src, slot) then
            notify(src, 'bundle.empty_removed', 'inform')
            bundleLog(src, 'bundle_remove_empty', meta, { slot = slot, trigger = 'open' })
        end
        return
    end
    if not isOwner(src, meta) then return notify(src, 'bundle.not_yours') end
    send(src, view(slot, meta, contents))
end

--- Use callback of ox_inventory (`server = { export = 'te_staff.bundleUse' }`). Always returns false: ox_inventory
--- then cancels the use (no animation, nothing used up). Opened outside the callback, ox locks the slot meanwhile.
function BundleUse(event, item, inventory, slot, data)
    if event == 'usingItem' then
        local src    = type(inventory) == 'table' and math.tointeger(tonumber(inventory.id)) or nil
        local slotId = math.tointeger(tonumber(slot))
        if src and slotId then
            Citizen.CreateThread(function() openBundle(src, slotId) end)
        end
    end
    return false
end

--- Free slots the item needs, and whether the player's inventory has room for them.
local function hasRoom(inv, def, name, count, emptyAfter)
    local occupied, hasStack = 0, false
    for _, s in pairs(inv.items or {}) do
        if type(s) == 'table' and s.name then
            occupied = occupied + 1
            if def.stack ~= false and s.name == name and (type(s.metadata) ~= 'table' or next(s.metadata) == nil) then
                hasStack = true
            end
        end
    end
    local free   = (tonumber(inv.slots) or 0) - occupied + (emptyAfter and 1 or 0)
    local needed = def.stack == false and count or (hasStack and 0 or 1)
    return needed <= free
end

--- The last item: the bundle's slot may be needed, so the bundle goes first, the item is given, and on failure the
--- bundle goes back into the same slot. Nothing is lost.
local function takeLast(src, slot, meta, contents, entry, count)
    if not removeBundle(src, slot) then return false, 'error' end
    local okAdd, added = pcall(function() return exports.ox_inventory:AddItem(src, entry.name, count) end)
    if okAdd and added then return true, nil end
    local okBack, back = pcall(function() return exports.ox_inventory:AddItem(src, BUNDLE_ITEM, 1, meta, slot) end)
    if not (okBack and back) then
        errorPrint('[Bundle] restoring failed: player %s, bundle %s, content: %s',
            tostring(src), tostring(meta.bundleId), contentsText(contents))
        bundleLog(src, 'bundle_restore_failed', meta, { slot = slot, contents = contentsText(contents) })
    end
    return false, okAdd and 'noslot' or 'ox'
end

local function withoutTaken(contents, idx, remaining)
    local list = {}
    for i, e in ipairs(contents) do
        if i ~= idx then
            list[#list + 1] = e
        elseif remaining > 0 then
            list[#list + 1] = { name = e.name, count = remaining, label = e.label, weight = e.weight }
        end
    end
    return list
end

--- Takes `count` from entry `idx`. Weight and slots are checked BEFORE: AddItem checks no weight and puts
--- non-stackable items only partly if need be.
--- Returns true, newMeta | true, nil (bundle empty and removed) | false, reason
local function takeEntry(src, slot, meta, contents, idx, count)
    local entry = contents[idx]
    local reachable, def = MenuItems.lookup(entry.name)
    if not reachable then return false, 'ox' end
    if not def then return false, 'unknown' end

    local okInv, inv = pcall(function() return exports.ox_inventory:GetInventory(src) end)
    if not okInv or type(inv) ~= 'table' or not inv.slots then return false, 'ox' end

    local remaining  = entry.count - count
    local emptyAfter = remaining == 0 and #contents == 1

    -- The bundle gets lighter by the stored weight, the item brings its current one: only when the definition got
    -- heavier since, weight is added.
    local delta = ((tonumber(def.weight) or 0) - entry.weight) * count
    if delta > 0 and (tonumber(inv.weight) or 0) + delta > (tonumber(inv.maxWeight) or 0) then
        return false, 'tooheavy'
    end
    if not hasRoom(inv, def, entry.name, count, emptyAfter) then return false, 'noslot' end

    if emptyAfter then return takeLast(src, slot, meta, contents, entry, count) end

    local okAdd, added = pcall(function() return exports.ox_inventory:AddItem(src, entry.name, count) end)
    if not okAdd then return false, 'ox' end
    if not added then return false, 'noslot' end

    local newContents = withoutTaken(contents, idx, remaining)
    local newMeta = {}
    for k, v in pairs(meta) do newMeta[k] = v end
    newMeta.contents    = newContents
    newMeta.weight      = contentsWeight(newContents)
    newMeta.description = description(meta.ownerName, newContents)

    local okMeta, metaErr = pcall(function() exports.ox_inventory:SetMetadata(src, slot, newMeta) end)
    if not okMeta then
        -- the rest was not written back: take the given items again, otherwise they would exist twice
        pcall(function() exports.ox_inventory:RemoveItem(src, entry.name, count) end)
        errorPrint('[Bundle] SetMetadata failed: player %s, bundle %s: %s', tostring(src), tostring(meta.bundleId), tostring(metaErr))
        return false, 'error'
    end
    return true, newMeta
end

local function findEntry(contents, name)
    for i, e in ipairs(contents) do
        if e.name == name then return i end
    end
    return nil
end

local function destroy(b)
    if not removeBundle(b.src, b.slot) then
        return send(b.src, view(b.slot, b.meta, b.contents), T('bundle.destroy_failed'), 'error')
    end
    bundleLog(b.src, 'bundle_destroy', b.meta, { slot = b.slot, contents = contentsText(b.contents) })
    close(b.src, T('bundle.destroyed'), 'success')
end

local function take(b, name, count)
    local idx = findEntry(b.contents, name)
    if not idx then return send(b.src, view(b.slot, b.meta, b.contents), T('bundle.item_gone'), 'error') end
    local entry  = b.contents[idx]
    local wanted = math.tointeger(tonumber(count)) or 0
    if wanted < 1 then return send(b.src, view(b.slot, b.meta, b.contents), T('bundle.amount_invalid'), 'error') end
    wanted = math.min(wanted, entry.count)

    local ok, result = takeEntry(b.src, b.slot, b.meta, b.contents, idx, wanted)
    if not ok then
        return send(b.src, view(b.slot, b.meta, b.contents), ('%s: %s.'):format(entry.label, reasonText(result)), 'error')
    end
    local rest = result and readContents(result) or {}
    bundleLog(b.src, 'bundle_take', b.meta, {
        slot = b.slot, item = entry.name, count = wanted, remaining = contentsText(rest), emptied = result == nil,
    })
    local vars = { count = wanted, label = entry.label }
    if result == nil then
        close(b.src, T('bundle.taken_emptied', vars), 'success')
    else
        send(b.src, view(b.slot, result, rest), T('bundle.taken', vars), 'success')
    end
end

local function takeAllSummary(taken, failed)
    if #taken == 0 then
        return T('bundle.taken_none', { failed = table.concat(failed, ', ') }), 'error'
    end
    return T('bundle.taken_some', { taken = table.concat(taken, ', '), failed = table.concat(failed, ', ') }), 'warning'
end

--- Entry by entry. One that does not fit stays in the bundle and the others are still tried: a small item may
--- still fit where a big one does not.
local function takeAll(b)
    local current, currentContents = b.meta, b.contents
    local names, taken, takenLog, failed = {}, {}, {}, {}
    for i, e in ipairs(b.contents) do names[i] = e.name end
    for _, entryName in ipairs(names) do
        local idx = findEntry(currentContents, entryName)
        if idx then
            local entry = currentContents[idx]
            local ok, result = takeEntry(b.src, b.slot, current, currentContents, idx, entry.count)
            if ok then
                taken[#taken + 1]       = entry.count .. 'x ' .. entry.label
                takenLog[#takenLog + 1] = entry.name .. ' x' .. entry.count
                if result == nil then
                    current, currentContents = nil, {}
                    break
                end
                current, currentContents = result, readContents(result)
            else
                failed[#failed + 1] = entry.label .. ' (' .. reasonText(result) .. ')'
            end
        end
    end

    if #taken > 0 then
        bundleLog(b.src, 'bundle_take_all', b.meta, {
            slot = b.slot, taken = table.concat(takenLog, ', '),
            remaining = contentsText(currentContents), emptied = current == nil,
        })
    end
    if current == nil then return close(b.src, T('bundle.all_taken'), 'success') end
    local message, kind = takeAllSummary(taken, failed)
    send(b.src, view(b.slot, current, currentContents), MenuShared.utf8Cut(message, MAX_MESSAGE), kind)
end

--- The bundle of an action, checked: { src, slot, meta, contents } or nil after closing the window.
local function loadBundle(src, slot, bundleId, action)
    local item, meta = readSlot(src, slot, bundleId)
    if not item then
        return close(src, T(meta == 'ox' and 'bundle.inventory_unreachable' or 'bundle.moved'))
    end
    if not isOwner(src, meta) then return close(src, T('bundle.not_yours')) end
    local contents = readContents(meta)
    if #contents == 0 then
        if removeBundle(src, slot) then
            bundleLog(src, 'bundle_remove_empty', meta, { slot = slot, trigger = action })
        end
        return close(src, T('bundle.empty_removed'), 'inform')
    end
    return { src = src, slot = slot, meta = meta, contents = contents }
end

local ACTIONS = {
    refresh = function(b) send(b.src, view(b.slot, b.meta, b.contents)) end,
    destroy = destroy,
    take    = take,
    takeAll = takeAll,
}

local function handleAction(src, slot, bundleId, action, name, count)
    local b = loadBundle(src, slot, bundleId, action)
    if b then ACTIONS[action](b, name, count) end
end

RegisterNetEvent('te_staff:bundleAction', function(slot, bundleId, action, name, count)
    local src = source
    if not checkRateLimit(src, 'bundleAction') then return end
    slot = math.tointeger(tonumber(slot))
    if not slot or slot < 1 or slot > MAX_SLOT then return end
    if type(bundleId) ~= 'string' or bundleId == '' or #bundleId > MAX_ID_LENGTH then return end
    if not ACTIONS[action] then return end
    if action == 'take' and (type(name) ~= 'string' or #name > MAX_NAME_LENGTH) then return end
    -- One at a time per player: two quick clicks must not take the same rest twice. The handler does not yield (the
    -- ox exports are synchronous); the lock covers it should that ever change.
    if busy[src] then return end
    busy[src] = true
    local ok, err = pcall(handleAction, src, slot, bundleId, action, name, count)
    busy[src] = nil
    if not ok then
        errorPrint('[Bundle] action %s of player %s failed: %s', tostring(action), tostring(src), tostring(err))
        close(src, T('bundle.action_failed'))
    end
end)

AddEventHandler('playerDropped', function()
    busy[source] = nil
end)

-- The bundle stays in the player's inventory. ox_inventory reports every move as hook `swapItems`: dropping
-- (toInventory 'newdrop'), giving to a near player (action 'give'), trunk, glovebox, stash, container and taking
-- out of another player's inventory. The itemFilter hits as soon as the bundle is on EITHER side (also as the swap
-- partner). Only sorting within the same inventory is allowed.
-- NOT reachable by hooks: throwing (throwItem, an extension without a hook),
-- CreateDropFromPlayer/CustomDrop of other resources, admin commands like /clearinv. The owner check on opening is
-- the second guard.

local hookId = nil

local function swapHook(payload)
    if type(payload) ~= 'table' then return end
    if payload.fromInventory ~= nil and tostring(payload.fromInventory) == tostring(payload.toInventory) then
        return true
    end
    local src = math.tointeger(tonumber(payload.source))
    if src then notify(src, 'bundle.cannot_leave') end
    return false
end

local function registerHooks()
    if GetResourceState('ox_inventory') ~= 'started' then return end
    if hookId then
        pcall(function() exports.ox_inventory:removeHooks(hookId) end)
        hookId = nil
    end
    local ok, id = pcall(function()
        return exports.ox_inventory:registerHook('swapItems', swapHook, { itemFilter = { [BUNDLE_ITEM] = true } })
    end)
    if ok and id then
        hookId = id
        consolePrint('[Bundle] swapItems hook registered (%s)', tostring(id))
    else
        errorPrint('[Bundle] swapItems hook NOT registered, bundles can leave the inventory: %s', tostring(id))
    end
end

-- At once when ox_inventory runs, otherwise when it starts. A restart of ox_inventory drops all its hooks, so they
-- are registered again then too.
Citizen.CreateThread(registerHooks)

AddEventHandler('onResourceStart', function(resource)
    if resource ~= 'ox_inventory' then return end
    hookId = nil
    Citizen.SetTimeout(HOOK_RETRY_MS, registerHooks)
end)
