-- Stashes of the QBCore inventories. Two public generations:
--   current  qb-inventory 2.x (May 2024 on, table `inventories`): every inventory lives in its memory, read once at its
--            start; AddItem/RemoveItem take a stash id. Up to 2.2.0 a stash changed while closed was not saved, a stash
--            loaded from the table had no size (AddItem failed) and one never opened did not exist.
--   legacy   qb-inventory 1.x, lj-inventory, ps-inventory (table `stashitems`): no export reads or changes a stash. A
--            closed one is only the row of the table (each opening reads it again), an open one only their memory.

QbStash = {}

local RESOURCE = "qb-inventory"
local LOAD_WAIT_MS, LOAD_STEP_MS = 10000, 100

local function qb() return exports[RESOURCE] end

local function itemDefinition(name)
    local core = FrameworkObject.get("qb")
    local items = core and core.Shared and core.Shared.Items
    return type(name) == "string" and items and items[name:lower()] or nil
end

-- ---- which generation runs ----

local generation

--- "current" | "legacy" | "outdated" (the first weeks of 2.0, without CreateInventory)
function QbStash.generation()
    if not generation then
        -- both answer nothing for nil; a missing export throws
        if not pcall(function() return qb():GetInventory(nil) end) then
            generation = "legacy"
        elseif not pcall(function() return qb():CreateInventory(nil) end) then
            generation = "outdated"
        else
            generation = "current"
        end
    end
    return generation
end

local function savesItself()
    local major, minor, patch = tostring(GetResourceMetadata(RESOURCE, "version", 0) or ""):match("(%d+)%.(%d+)%.?(%d*)")
    if not major then return false end
    return tonumber(major) * 10000 + tonumber(minor) * 100 + (tonumber(patch) or 0) >= 20201
end

-- ---- current: the inventory's memory ----

local function inventoryOf(id)
    local inventory = qb():GetInventory(id)
    return type(inventory) == "table" and inventory or nil
end

local saving = {}

--- Saves a stash changed while closed; one save at a time per stash, so an older state never lands last. An open one is
--- saved by the inventory when it closes.
local function save(id)
    if savesItself() then return end
    if saving[id] then saving[id] = "again" return end
    saving[id] = "running"
    CreateThread(function()
        repeat
            saving[id] = "running"
            local inventory = inventoryOf(id)
            if inventory and not inventory.isOpen then
                local items = json.encode(inventory.items)
                Db.await("INSERT INTO inventories (identifier, items) VALUES (?, ?) ON DUPLICATE KEY UPDATE items = ?",
                    { id, items, items })
            end
        until saving[id] ~= "again"
        saving[id] = nil
    end)
end

--- After a booking: into the table, or to the player who has it open. The inventory books in its memory and saves that
--- on closing, so nothing comes back or gets lost; but a player moving items by an outdated view could lose a swap (2.0).
local function booked(id)
    local inventory = inventoryOf(id)
    local viewer = inventory and tonumber(inventory.isOpen)
    if viewer then
        TriggerClientEvent("qb-inventory:client:updateInventory", viewer, "player", id, nil, inventory.items)
    else
        save(id)
    end
end

local function create(id, stash, items)
    qb():CreateInventory(id, { label = stash.label, maxweight = stash.maxWeight, slots = stash.slots })
    if items then qb():SetInventory(id, items, "te_bridge") end
end

--- The stash in memory with its size and numeric keys → inventory, slots, tidy | nil, reason. May wait for the database
--- the first time; what it returns is read after the last wait.
local function ready(id)
    if QbStash.generation() ~= "current" then return nil, "not_supported" end
    local stash = InventorySlots.definition(id)
    local inventory = inventoryOf(id)
    if not inventory then
        -- The inventory fills its memory from the table a moment after its start. Creating the stash before that
        -- would be overwritten, or would save an empty stash over the stored one.
        local rows = Db.await("SELECT items FROM inventories WHERE identifier = ?", { id })
        if type(rows) ~= "table" then return nil, "database" end
        inventory = inventoryOf(id)
        local waited = 0
        while rows[1] and not inventory and waited < LOAD_WAIT_MS do
            Wait(LOAD_STEP_MS)
            waited = waited + LOAD_STEP_MS
            inventory = inventoryOf(id)
        end
        if not inventory then
            if not stash then return nil, "unknown_stash" end
            create(id, stash, rows[1] and InventorySlots.raw((InventorySlots.read(json.decode(rows[1].items or "[]")))))
            inventory = inventoryOf(id)
            if not inventory then return nil, "unknown_stash" end
        end
    end

    local slots, tidy = InventorySlots.read(inventory.items)
    -- An open stash got its size when it was opened, and its viewer holds the slots as they are.
    if inventory.isOpen then return inventory, slots, tidy end
    local function sized()
        return not stash or (inventory.maxweight == stash.maxWeight and inventory.slots == stash.slots)
    end
    if not sized() then
        create(id, stash)   -- up to 2.1 this leaves an existing inventory alone
        inventory = inventoryOf(id)
        if not sized() then
            qb():RemoveInventory(id)
            create(id, stash, InventorySlots.raw(slots))
            inventory = inventoryOf(id)
            tidy = true
        end
    end
    if not tidy then
        qb():SetInventory(id, InventorySlots.raw(slots), "te_bridge")
        inventory, tidy = inventoryOf(id), true
    end
    return inventory, slots, tidy
end

local current = {}

function current.items(id)
    local inventory, slots = ready(id)
    if not inventory then return nil, slots end
    return InventorySlots.list(slots)
end

local function placement(id, item, amount, metadata)
    local definition = itemDefinition(item)
    if not definition then return nil, "unknown_item" end
    local inventory, slots, tidy = ready(id)
    if not inventory then return nil, slots end
    local size = { slots = tonumber(inventory.slots), maxWeight = tonumber(inventory.maxweight) }
    if not size.slots or not size.maxWeight then return nil, "unknown_stash" end
    return InventorySlots.planAdd(slots, { name = item, weight = definition.weight, unique = definition.unique }, amount,
        metadata, size, tidy)
end

function current.canCarry(id, item, amount, metadata)
    local plan, reason = placement(id, item, amount, metadata)
    return plan ~= nil, reason
end

local function put(id, item, count, slot, metadata)
    return qb():AddItem(id, item, count, slot, metadata or {}, "te_bridge") == true
end
local function take(id, item, count, slot)
    return qb():RemoveItem(id, item, count, slot, "te_bridge") == true
end

function current.add(id, item, amount, metadata)
    local plan, reason = placement(id, item, amount, metadata)
    if not plan then return false, reason end
    local ok, refused = InventorySlots.apply(plan,
        function(part) return put(id, item, part.count, part.slot, metadata) end,
        function(part) take(id, item, part.count, part.slot) end)
    booked(id)
    return ok, refused
end

function current.remove(id, item, amount, metadata, slot)
    local inventory, slots = ready(id)
    if not inventory then return false, slots end
    local plan, reason = InventorySlots.planRemove(slots, item, amount, metadata, slot)
    if not plan then return false, reason end
    local ok, refused = InventorySlots.apply(plan,
        function(part) return take(id, item, part.count, part.slot) end,
        function(part) put(id, item, part.count, part.slot, part.metadata) end)
    booked(id)
    return ok, refused
end

function current.open(src, id, stash)
    if QbStash.generation() == "current" and not ready(id) then return false end
    qb():OpenInventory(src, id, { label = stash.label, maxweight = stash.maxWeight, slots = stash.slots })
    return true
end

local function closeViewer(id)
    local inventory = inventoryOf(id)
    if inventory and tonumber(inventory.isOpen) then
        pcall(function() qb():CloseInventory(tonumber(inventory.isOpen), id) end)
    end
end

--- The inventory lets a player move items as long as it counts the stash as open for him, whatever his window shows.
function current.closeFor(src, id)
    local inventory = inventoryOf(id)
    if not inventory or tonumber(inventory.isOpen) ~= src then return true end
    closeViewer(id)
    inventory = inventoryOf(id)
    return not inventory or tonumber(inventory.isOpen) ~= src
end

function current.clear(name)
    local pattern = InventorySlots.compartments(name)
    local rows = Db.await("SELECT identifier FROM inventories WHERE identifier LIKE ?", { pattern })
    local ids = { name }
    for _, row in ipairs(type(rows) == "table" and rows or {}) do ids[#ids + 1] = row.identifier end
    for _, id in ipairs(ids) do
        pcall(closeViewer, id)
        pcall(function() qb():ClearStash(id) end)
    end
    Db.await("DELETE FROM inventories WHERE identifier = ? OR identifier LIKE ?", { name, pattern })
    return true
end

--- Only for temporary stashes: the inventory reads its table once at its start, so a stash dropped from memory would
--- come back empty.
function current.unload(id)
    if not InventorySlots.isTemporary(id) then return false end
    pcall(closeViewer, id)
    InventorySlots.stashes[id] = nil
    qb():RemoveInventory(id)
    Db.await("DELETE FROM inventories WHERE identifier = ?", { id })
    return true
end

-- ---- legacy: the table, while nobody has the stash open ----

-- The client reports the closing and the inventory then writes the row without telling anybody.
local CLOSE_WRITE_MS = 1500
-- An opening te_bridge asked the client for that never arrived.
local OPENING_MS = 5000
local CLOSE_WAIT_MS = 3000

local viewers, busy = {}, {}   -- [resource] = { [stash] = { src, at, since } } / [stash] = true

local function viewer(resource, id)
    local list = viewers[resource] or {}
    local entry = list[id]
    if entry and entry.free and GetGameTimer() >= entry.free then list[id], entry = nil, nil end
    return entry
end

local function setViewer(resource, id, src, freeInMs)
    viewers[resource] = viewers[resource] or {}
    viewers[resource][id] = { src = src, free = freeInMs and GetGameTimer() + freeInMs or nil }
end

--- Runs fn alone for this stash, not while a player has it open.
local function alone(resource, id, fn)
    local waited = 0
    while busy[id] do
        if waited >= CLOSE_WAIT_MS then return false, "busy" end
        Wait(50)
        waited = waited + 50
    end
    if viewer(resource, id) then return false, "open" end
    busy[id] = true
    local results = table.pack(pcall(fn))
    busy[id] = nil
    if not results[1] then error(results[2], 0) end
    return table.unpack(results, 2, results.n)
end

local function storedSlots(id)
    local rows = Db.await("SELECT items FROM stashitems WHERE stash = ?", { id })
    if type(rows) ~= "table" then return nil, "database" end
    local stored = rows[1] and rows[1].items
    local slots = InventorySlots.read(stored and json.decode(stored) or {})
    for _, entry in pairs(slots) do
        local definition = itemDefinition(entry.name)
        if definition then
            entry.unitWeight, entry.label = tonumber(definition.weight) or 0, definition.label or entry.name
        end
    end
    return slots, stored
end

--- Writes only over the state that was read, so a write of the inventory in between is never lost.
local function store(id, slots, previous)
    local list = {}
    for _, entry in pairs(slots) do
        entry.raw.slot, entry.raw.amount = entry.slot, entry.count
        list[#list + 1] = entry.raw
    end
    local items = json.encode(list)
    local result
    if previous then
        result = Db.await("UPDATE stashitems SET items = ? WHERE stash = ? AND items = ?", { items, id, previous })
    else
        result = Db.await("INSERT IGNORE INTO stashitems (stash, items) VALUES (?, ?)", { id, items })
    end
    if type(result) ~= "table" then return false, "database" end
    if (tonumber(result.affectedRows) or 0) < 1 then return false, "changed" end
    return true
end

--- The stash functions of one legacy inventory; events is the prefix of its net events.
function QbStash.legacy(resource, events)
    local stash = {}

    function stash.items(id)
        if viewer(resource, id) then return nil, "open" end
        local slots, reason = storedSlots(id)
        if not slots then return nil, reason end
        return InventorySlots.list(slots)
    end

    local function placementIn(slots, id, item, amount, metadata)
        local definition, size = itemDefinition(item), InventorySlots.definition(id)
        if not definition then return nil, "unknown_item" end
        if not size then return nil, "unknown_stash" end
        return InventorySlots.planAdd(slots, { name = item, weight = definition.weight, unique = definition.unique },
            amount, metadata, size)
    end

    function stash.canCarry(id, item, amount, metadata)
        if viewer(resource, id) then return false, "open" end
        local slots, reason = storedSlots(id)
        if not slots then return false, reason end
        local plan, why = placementIn(slots, id, item, amount, metadata)
        return plan ~= nil, not plan and why or nil
    end

    function stash.add(id, item, amount, metadata)
        return alone(resource, id, function()
            local slots, stored = storedSlots(id)
            if not slots then return false, stored end
            local plan, why = placementIn(slots, id, item, amount, metadata)
            if not plan then return false, why end
            for _, part in ipairs(plan) do
                local entry = slots[part.slot]
                if entry then
                    entry.count = entry.count + part.count
                else
                    slots[part.slot] = { slot = part.slot, count = part.count, raw = { name = item:lower(),
                        info = metadata or {}, type = itemDefinition(item).type, created = os.time() } }
                end
            end
            return store(id, slots, stored)
        end)
    end

    function stash.remove(id, item, amount, metadata, slot)
        return alone(resource, id, function()
            local slots, stored = storedSlots(id)
            if not slots then return false, stored end
            local plan, reason = InventorySlots.planRemove(slots, item, amount, metadata, slot)
            if not plan then return false, reason end
            for _, part in ipairs(plan) do
                local entry = slots[part.slot]
                entry.count = entry.count - part.count
                if entry.count <= 0 then slots[part.slot] = nil end
            end
            return store(id, slots, stored)
        end)
    end

    --- Their net event opens it, and only the client can send that.
    function stash.open(src, id, definition)
        return alone(resource, id, function()
            setViewer(resource, id, src, OPENING_MS)
            local serverOnly = Inventory_serverOnlyStash and Inventory_serverOnlyStash(id)
            if serverOnly then Inventory_pass.grant(src, serverOnly.name) end
            TriggerClientEvent("te_bridge:openLegacyStash", src, events, id,
                { maxweight = definition.maxWeight, slots = definition.slots })
            return true
        end)
    end

    local function askToClose(src)
        for _, event in ipairs({ resource .. ":client:closeinv", "qb-inventory:client:closeinv" }) do
            TriggerClientEvent(event, src)
        end
    end

    --- These inventories have no way to close a stash on the server: true once the client reported it.
    function stash.closeFor(src, id)
        local function has() local open = viewer(resource, id) return open ~= nil and open.src == src and not open.free end
        if not has() then return true end
        askToClose(src)
        local waited = 0
        while has() and waited < CLOSE_WAIT_MS do
            Wait(100)
            waited = waited + 100
        end
        return not has()
    end

    function stash.clear(name)
        local pattern = InventorySlots.compartments(name)
        for id, entry in pairs(viewers[resource] or {}) do
            if id == name or id:sub(1, #name + 1) == name .. ":" then
                askToClose(entry.src)
            end
        end
        local waited = 0
        while next(viewers[resource] or {}) and viewer(resource, name) and waited < CLOSE_WAIT_MS do
            Wait(100)
            waited = waited + 100
        end
        Db.await("DELETE FROM stashitems WHERE stash = ? OR stash LIKE ?", { name, pattern })
        return true
    end

    function stash.unload(id)
        if not InventorySlots.isTemporary(id) then return false end
        stash.clear(id)
        InventorySlots.stashes[id] = nil
        return true
    end

    if IsDuplicityVersion() then
        RegisterNetEvent(events .. ":server:OpenInventory", function(kind, id)
            if kind ~= "stash" or type(id) ~= "string" then return end
            if Player(source).state.inv_busy then return end   -- the inventory refuses that player
            -- These inventories open any stash a client names and te_bridge cannot stop their handler: a server-only
            -- stash opened without a pass is closed again at once. qb-inventory 1.x and lj-inventory share the event
            -- name, so only the running one answers.
            local serverOnly = GetResourceState(resource) == "started" and Inventory_serverOnlyStash
                and Inventory_serverOnlyStash(id)
            if serverOnly and not Inventory_pass.take(source, serverOnly.name) then
                Inventory_refuseClientOpen(source, serverOnly.name)
                askToClose(source)
                return
            end
            local open = viewer(resource, id)
            -- a second player is refused by the inventory while the first one has it
            if open and open.src ~= source and not open.free then return end
            setViewer(resource, id, source)
        end)
        local function closed(kind, id)
            local open = kind == "stash" and type(id) == "string" and viewer(resource, id)
            if open and open.src == source then setViewer(resource, id, source, CLOSE_WRITE_MS) end
        end
        RegisterNetEvent(events .. ":server:SaveInventory", closed)
        AddEventHandler("playerDropped", function()
            for id, entry in pairs(viewers[resource] or {}) do
                if entry.src == source then setViewer(resource, id, source, CLOSE_WRITE_MS) end
            end
        end)
    end
    return stash
end

-- ---- what the providers use ----

QbStash.current = current

if IsDuplicityVersion() then
    -- a restart may bring another version
    local function forget(resource)
        if resource == RESOURCE then generation = nil end
        viewers[resource] = nil
    end
    AddEventHandler("onResourceStart", forget)
    AddEventHandler("onResourceStop", forget)
else
    RegisterNetEvent("te_bridge:openLegacyStash", function(events, id, size)
        TriggerServerEvent(events .. ":server:OpenInventory", "stash", id, size)
        TriggerEvent(events .. ":client:SetCurrentStash", id)
    end)
end

--- Metadata of an item a player carries (`info`), same exports in every generation.
function QbStash.setPlayerMetadata(resource, src, slot, metadata)
    local core = FrameworkObject.get("qb")
    local player = core and core.Functions.GetPlayer(src)
    local slots = player and InventorySlots.read(player.PlayerData.items)
    local entry = slots and slots[math.tointeger(tonumber(slot))]
    if not entry then return false end
    entry.raw.info = metadata or {}
    exports[resource]:SetInventory(src, InventorySlots.raw(slots))
    return true
end

--- The hook swapItems with the fields of ox_inventory te_bridge documents; qb-inventory has hooks since 2.1.
function QbStash.registerHook(event, fn)
    if event ~= "swapItems" then return nil end
    local function side(kind, id) return kind == "player" and tonumber(id) or id end
    local function item(inventory, slot)
        local entry = inventory and InventorySlots.read(inventory.items)[tonumber(slot)]
        return entry and { slot = entry.slot, name = entry.name, label = entry.label, count = entry.count,
            weight = entry.unitWeight * entry.count, metadata = entry.metadata or {} } or nil
    end
    local id = qb():AddHook("ItemMoved", function(data)
        local from, to = side(data.fromType, data.fromId), side(data.toType, data.toId)
        local target = item(data.toInventory, data.toSlot)
        local source = item(data.fromInventory, data.fromSlot)
        if not source then return end
        return fn({
            source = type(from) == "number" and from or type(to) == "number" and to or nil,
            fromInventory = from, toInventory = to, fromType = data.fromType, toType = data.toType,
            fromSlot = source, toSlot = target or tonumber(data.toSlot), count = tonumber(data.amount),
            action = not target and "move" or target.name == source.name and "stack" or "swap",
        })
    end)
    return id and { event = "ItemMoved", id = id } or nil
end

function QbStash.removeHook(hook) qb():RemoveHook(hook.event, hook.id) end
