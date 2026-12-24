-- Stashes of ox_inventory for the panel. The panel shows stashes from the table `ox_inventory` and can remove items. But
-- ox_inventory keeps an opened stash in memory and writes it back on its next save, so an UPDATE past the game would
-- be undone, and no column tells whether a stash is loaded. So the panel asks here:
--   200 loaded = true   the stash was in memory, the item was removed here
--   200 loaded = false  not in memory, the panel writes the table itself
--   409                 refused; the panel must not take it for "not loaded" and write anyway

local function fail(err)
    return { success = false, error = err }
end

--- Removes `count` pieces from `slot` of a stash.
--- p: name, owner (empty for shared stashes), slot, count, item (the item expected in the slot).
local function removeItem(p)
    local name, owner, item = p.name, p.owner or '', p.item
    local slot, count = math.tointeger(tonumber(p.slot)), math.tointeger(tonumber(p.count))

    if not slot or not count or slot < 1 or count < 1 then
        return fail("slot and count must be whole numbers above 0")
    end

    -- ox_inventory reads names with these prefixes as glovebox/trunk and would create a vehicle inventory for the
    -- "plate" behind them when looking up. This route leaves such stashes alone.
    if name:find('^glove') or name:find('^trunk') then
        return fail("stashes whose name starts with 'glove' or 'trunk' cannot be changed through the panel")
    end

    -- without ox_inventory nothing is in memory
    if GetResourceState('ox_inventory') ~= 'started' then
        return { success = true, loaded = false }
    end

    -- Personal stashes are `name:owner` in ox_inventory; the table form resolves that. A registered stash is loaded
    -- from the database by this call, and RemoveItem is the right way then anyway. Unregistered stashes that are not
    -- loaded give false/nil.
    local lookup = owner ~= '' and { id = name, owner = owner } or name
    local okInv, inv = pcall(function() return exports.ox_inventory:GetInventory(lookup) end)
    if not okInv then
        errorPrint("[STASH] GetInventory failed (%s / %s): %s", name, owner, tostring(inv))
        return fail("ox_inventory not available")
    end
    if type(inv) ~= 'table' or inv.id == nil then
        return { success = true, loaded = false }
    end

    local invId = inv.id
    local okSlot, slotItem = pcall(function() return exports.ox_inventory:GetSlot(invId, slot) end)
    if not okSlot then
        errorPrint("[STASH] GetSlot failed (%s, slot %d): %s", tostring(invId), slot, tostring(slotItem))
        return fail("ox_inventory not available")
    end

    -- The panel shows the last STORED state; in the game the slot may hold something else by now. Without this check
    -- RemoveItem would take the item from some other slot.
    if type(slotItem) ~= 'table' or slotItem.name ~= item then
        local found = type(slotItem) == 'table' and tostring(slotItem.name) or 'nothing'
        return fail(("slot %d now holds %s instead of %s in the game, nothing removed"):format(slot, found, item))
    end

    local have = tonumber(slotItem.count) or 0
    if count > have then count = have end
    if count < 1 then return fail("the slot is empty") end

    local okRem, removed, reason = pcall(function()
        return exports.ox_inventory:RemoveItem(invId, item, count, nil, slot)
    end)
    if not okRem or removed ~= true then
        errorPrint("[STASH] RemoveItem failed (%s, slot %d, %dx %s): %s",
            tostring(invId), slot, count, item, tostring(okRem and reason or removed))
        return fail("ox_inventory refused the removal")
    end

    consolePrint("[STASH] %dx %s removed from stash %s (slot %d) by the web panel", count, item, tostring(invId), slot)
    return { success = true, loaded = true, removed = count }
end

Http.route("GET", "^/v1/stash/remove%-item", function(request, response)
    local p = Routes.params(request.path)
    -- `owner` is optional (shared stashes)
    local missing = Routes.firstMissing(p, { "name", "slot", "count", "item" })
    if missing then return Routes.refuseMissing(response, missing) end
    local answer = removeItem(p)
    if not answer.success then return Http.sendJson(response, 409, { error = answer.error }) end
    Http.sendJson(response, 200, answer)
end)
