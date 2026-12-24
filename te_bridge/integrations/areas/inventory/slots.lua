-- What the qb-style inventories share for stashes (qb-inventory, lj-inventory, ps-inventory, qs-inventory). They keep
-- items as { name, amount, info, slot, weight }, keyed by slot, and after a restart keyed by the slot as a STRING (JSON).
-- Their own AddItem merges by name alone and their RemoveItem only looks at the first stack, so te_bridge decides here
-- which slots a booking touches. Pure Lua, no inventory is called in this file.

InventorySlots = {}

--- The stashes te_bridge knows, by name (Inventory_cleanStash). A personal compartment is "<name>:<character>".
InventorySlots.stashes = {}

function InventorySlots.definition(id)
    id = tostring(id)
    return InventorySlots.stashes[id] or InventorySlots.stashes[id:match("^([^:]+):") or ""]
end

local function sameValue(a, b)
    if type(a) ~= "table" or type(b) ~= "table" then return a == b end
    for k, v in pairs(a) do if not sameValue(v, b[k]) then return false end end
    for k in pairs(b) do if a[k] == nil then return false end end
    return true
end

--- nil for "no metadata": the inventories store an empty table or an empty string.
local function metadataOf(value)
    return type(value) == "table" and next(value) ~= nil and value or nil
end

function InventorySlots.sameMetadata(a, b)
    return sameValue(metadataOf(a), metadataOf(b))
end

--- Raw items of an inventory → { [slot] = { slot, name, label, count, unitWeight, metadata, raw } }, tidy. tidy is false
--- when the inventory's own keys are not the slots (strings after a restart, two entries for one slot): its code reads
--- items[slot] and would put a second entry beside the first.
function InventorySlots.read(items)
    local slots, waiting, tidy = {}, {}, true
    for key, item in pairs(type(items) == "table" and items or {}) do
        if type(item) == "table" and type(item.name) == "string" then
            local slot = math.tointeger(tonumber(item.slot) or tonumber(key))
            local entry = {
                slot = slot, name = item.name, label = item.label or item.name,
                count = math.tointeger(tonumber(item.amount or item.count)) or 1,
                unitWeight = tonumber(item.weight) or 0, metadata = metadataOf(item.info or item.metadata), raw = item,
            }
            if key ~= slot then tidy = false end
            if slot and not slots[slot] then slots[slot] = entry else waiting[#waiting + 1] = entry end
        end
    end
    for _, entry in ipairs(waiting) do
        local slot = 1
        while slots[slot] do slot = slot + 1 end
        entry.slot, slots[slot] = slot, entry
        tidy = false
    end
    return slots, tidy
end

--- The same items keyed by their slot number, in the inventory's own shape.
function InventorySlots.raw(slots)
    local items = {}
    for slot, entry in pairs(slots) do
        entry.raw.slot, entry.raw.amount = slot, entry.count
        items[slot] = entry.raw
    end
    return items
end

local function ordered(slots)
    local list = {}
    for _, entry in pairs(slots) do list[#list + 1] = entry end
    table.sort(list, function(a, b) return a.slot < b.slot end)
    return list
end

--- For the export getInventoryItems: weight is that of the whole stack, as ox_inventory reports it.
function InventorySlots.list(slots)
    local list = {}
    for i, entry in ipairs(ordered(slots)) do
        list[i] = { slot = entry.slot, name = entry.name, label = entry.label, count = entry.count,
            weight = entry.unitWeight * entry.count, metadata = entry.metadata or {} }
    end
    return list
end

--- Which slots give `amount` pieces: { { slot, count, name, metadata } }, or nil, "not_enough".
function InventorySlots.planRemove(slots, item, amount, metadata, slot)
    local plan, rest = {}, amount
    metadata, slot = metadataOf(metadata), math.tointeger(tonumber(slot))
    for _, entry in ipairs(ordered(slots)) do
        if rest <= 0 then break end
        if entry.name:lower() == item:lower() and (not slot or entry.slot == slot)
            and (not metadata or sameValue(entry.metadata, metadata)) and entry.count > 0 then
            local take = math.min(rest, entry.count)
            plan[#plan + 1] = { slot = entry.slot, count = take, name = entry.name, metadata = entry.metadata }
            rest = rest - take
        end
    end
    if rest > 0 then return nil, "not_enough" end
    return plan
end

--- Where `amount` pieces go: { { slot, count } }, or nil, "too_heavy" | "no_space". item = { name, weight, unique },
--- size = { slots, maxWeight }. merge = false puts them into a free slot only.
function InventorySlots.planAdd(slots, item, amount, metadata, size, merge)
    local weight = (tonumber(item.weight) or 0) * amount
    for _, entry in pairs(slots) do weight = weight + entry.unitWeight * entry.count end
    if weight > size.maxWeight then return nil, "too_heavy" end
    if not item.unique and merge ~= false then
        for _, entry in ipairs(ordered(slots)) do
            if entry.name:lower() == item.name:lower() and InventorySlots.sameMetadata(entry.metadata, metadata) then
                return { { slot = entry.slot, count = amount } }
            end
        end
    end
    local plan, need = {}, item.unique and amount or 1
    for slot = 1, size.slots do
        if not slots[slot] then
            plan[#plan + 1] = { slot = slot, count = item.unique and 1 or amount }
            if #plan == need then return plan end
        end
    end
    return nil, "no_space"
end

--- Runs a plan step by step; when one fails, the ones done before are undone. → true | false, "refused"
function InventorySlots.apply(plan, step, undo)
    for i, part in ipairs(plan) do
        if not step(part) then
            for j = i - 1, 1, -1 do undo(plan[j]) end
            return false, "refused"
        end
    end
    return true
end

-- Temporary stashes of inventories that have none of their own: a normal stash that unloadInventory deletes.
local TEMPORARY = "te_temp_"
local created = 0

function InventorySlots.isTemporary(id)
    return type(id) == "string" and id:sub(1, #TEMPORARY) == TEMPORARY
end

--- Registers and fills one; add(id, item, amount) is the provider's addStashItem. → id | nil
function InventorySlots.createTemporary(stash, add)
    created = created + 1
    local id = ("%s%d_%d"):format(TEMPORARY, os.time(), created)
    -- the id is easy to guess, and only the resource that made it knows who may see the loot
    InventorySlots.stashes[id] = { name = id, label = stash.label, slots = stash.slots, maxWeight = stash.maxWeight,
        personal = false, serverOnly = true }
    for _, entry in ipairs(stash.items) do
        local ok, reason = add(id, entry[1] or entry.item, math.tointeger(tonumber(entry[2] or entry.amount)) or 1)
        if not ok and reason ~= "unknown_item" and reason ~= "no_space" and reason ~= "too_heavy" then
            InventorySlots.stashes[id] = nil
            return nil
        end
    end
    return id
end

--- LIKE pattern for the personal compartments of a stash; "_" would match any character.
function InventorySlots.compartments(name)
    return (name:gsub("_", "\\_")) .. ":%"
end
