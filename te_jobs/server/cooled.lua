-- Cooled stashes. Items with `degrade` (minutes, ox_inventory) keep their durability as a point in time. In a stash
-- marked "cooled" the time stops: the item keeps the seconds it had left (`metadata.cooled`) and
-- shows them as percent; taken out, it runs again from that rest. Points in time are rounded up to the
-- full hour (STEP), so equal items still stack.
--
-- Needs item hooks of the inventory through te_bridge (getInventoryFeatures().hooks, today only
-- ox_inventory); without them this file does nothing and says so once in the console.

TeJobs = TeJobs or {}

local STEP = 3600
-- A loaded character's own inventory is brought up to date once, after the inventory has loaded it.
local CHARACTER_LOADED_DELAY_MS = 5000

local Cooled = {}
local Degrade = {}

local bridge = TeJobs.bridge

local function inventoryRunning()
    local features = bridge('getInventoryFeatures')
    return type(features) == 'table' and features.hooks == true
end

local function roundUp(t)
    return math.ceil(t / STEP) * STEP
end

local function stashOf(inv)
    inv = tostring(inv)
    return inv:match('^(.-):') or inv
end

local function isCooled(inv)
    return inv ~= nil and Cooled[stashOf(inv)] == true
end

local function degradeOf(slot)
    if type(slot) ~= 'table' or not slot.name then return nil end
    local m = slot.metadata
    if type(m) == 'table' and tonumber(m.degrade) then return tonumber(m.degrade) end
    local cached = Degrade[slot.name]
    if cached == nil then
        local item = bridge('getItemDefinition', slot.name)
        cached = item and tonumber(item.degrade) or false
        Degrade[slot.name] = cached
    end
    return cached or nil
end

local function shallowCopy(t)
    local out = {}
    for k, v in pairs(t) do out[k] = v end
    return out
end

local function frozen(m, seconds, degrade)
    m.cooled = math.max(0, math.floor(seconds))
    m.durability = math.max(1, math.min(100, math.ceil(seconds * 100 / (degrade * 60))))
    return m
end

local function fixSlot(slot, cooled, now)
    local degrade = degradeOf(slot)
    if not degrade then return nil end
    local m = type(slot.metadata) == 'table' and slot.metadata or {}

    if not m.degrade then
        local new = shallowCopy(m)
        new.degrade = degrade
        if cooled then return frozen(new, degrade * 60, degrade) end
        new.cooled = nil
        new.durability = roundUp(now + degrade * 60)
        return new
    end

    local durability = tonumber(m.durability)

    if m.cooled then
        if cooled then return nil end
        local new = shallowCopy(m)
        new.durability = roundUp(now + tonumber(m.cooled))
        new.cooled = nil
        return new
    end

    if cooled and durability and durability > 100 then
        local new = shallowCopy(m)
        local left = durability - now
        if left <= 0 then
            new.durability = 0
            return new
        end
        return frozen(new, roundUp(left), degrade)
    end
end

local function normalize(inv)
    if inv == nil then return end
    local items = bridge('getInventoryItems', inv)
    if type(items) ~= 'table' then return end
    local cooled = isCooled(inv)
    local now = os.time()
    for _, slot in pairs(items) do
        local new = fixSlot(slot, cooled, now)
        if new then bridge('setItemMetadata', inv, slot.slot, new) end
    end
end

TeJobs.SetCooled = function(stashName, on)
    if not inventoryRunning() then return end
    if not stashName then return end
    local was = Cooled[stashName] == true
    Cooled[stashName] = on == true or nil
    if was ~= (on == true) then normalize(stashName) end
end

TeJobs.IsCooled = isCooled

--- Waits for an inventory with item hooks (it may start after te_jobs); says once that there is none.
local function awaitHooks()
    if inventoryRunning() then return end
    print('^3[te_jobs] the inventory has no item hooks (te_bridge): cooled stashes keep no items fresh until one runs^0')
    repeat Wait(1000) until inventoryRunning()
end

CreateThread(function()
    awaitHooks()
    bridge('registerInventoryHook', 'createItem', function(payload)
        local m = payload.metadata
        if type(m) ~= 'table' or not tonumber(m.degrade) or not tonumber(m.durability) or m.durability <= 100 then return end
        if isCooled(payload.inventoryId) then
            return frozen(m, roundUp(m.durability - os.time()), tonumber(m.degrade))
        end
        m.durability = roundUp(m.durability)
        return m
    end)

    -- swapItems and openInventory run BEFORE the action (false would cancel it): allow it and bring
    -- both inventories up to date right after.
    bridge('registerInventoryHook', 'swapItems', function(payload)
        local from, to = payload.fromInventory, payload.toInventory
        if isCooled(from) or isCooled(to) or degradeOf(payload.fromSlot) or degradeOf(payload.toSlot) then
            SetTimeout(0, function()
                normalize(from)
                if to ~= from then normalize(to) end
            end)
        end
        return true
    end)

    bridge('registerInventoryHook', 'openInventory', function(payload)
        SetTimeout(0, function()
            normalize(payload.inventoryId)
            if payload.source then normalize(payload.source) end
        end)
        return true
    end)
end)

AddEventHandler('te_bridge:characterLoaded', function(src)
    if not inventoryRunning() then return end
    SetTimeout(CHARACTER_LOADED_DELAY_MS, function() normalize(src) end)
end)
