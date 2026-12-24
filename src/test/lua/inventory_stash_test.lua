-- Stashes of te_bridge on every inventory, against stubs that behave like the real ones (read from their public source,
-- qs-inventory from its documentation): exports hand out copies, items carry amount/info, keys turn into strings in the
-- database, a stash never opened is unknown, RemoveItem looks at one stack only, AddItem merges by name.
-- Start from the repository root: lua5.3 src/test/lua/inventory_stash_test.lua

local fx = dofile("src/test/lua/fx_exports.lua")   -- calls between resources lose what FiveM loses
local failures = 0
local function check(ok, what)
    io.write((ok and "ok   " or "FAIL ") .. what .. "\n")
    if not ok then failures = failures + 1 end
end

local function copy(value)
    if type(value) ~= "table" then return value end
    local out = {}
    for k, v in pairs(value) do out[k] = copy(v) end
    return out
end

-- ---- a scheduler: threads, Wait, the database answers one step later ----
local clock, threads = 0, {}
local function spawn(fn, ...)
    local args = table.pack(...)
    local thread = { co = coroutine.create(function() fn(table.unpack(args, 1, args.n)) end), at = clock }
    threads[#threads + 1] = thread
end
local function run(ms)
    local stop = clock + (ms or 20000)
    while true do
        local nextThread
        for i, t in ipairs(threads) do
            if t.at <= stop and (not nextThread or t.at < threads[nextThread].at) then nextThread = i end
        end
        if not nextThread then break end
        local t = table.remove(threads, nextThread)
        clock = math.max(clock, t.at)
        local ok, wait = coroutine.resume(t.co)
        if not ok then error(tostring(wait) .. "\n" .. debug.traceback(t.co)) end
        if coroutine.status(t.co) ~= "dead" then
            t.at = clock + (wait or 0)
            threads[#threads + 1] = t
        end
    end
    clock = stop
end
function Wait(ms) coroutine.yield(ms) end
CreateThread = spawn
GetGameTimer = function() return clock end

--- Runs an export in a thread, like an event handler does, and returns its answer.
local function ask(fn, ...)
    local answer
    local args = table.pack(...)
    spawn(function() answer = table.pack(fn(table.unpack(args, 1, args.n))) end)
    run()
    return table.unpack(answer, 1, answer.n)
end

-- ---- JSON as FiveM stores it: a table with holes becomes an object, its keys strings ----
json = {}
local stored = {}
function json.encode(value)
    local text = "json:" .. (#stored + 1)
    local isArray = true
    for k in pairs(value) do if type(k) ~= "number" or k > #value then isArray = false end end
    local out = {}
    for k, v in pairs(value) do out[isArray and k or tostring(k)] = copy(v) end
    stored[#stored + 1] = out
    return text
end
function json.decode(text)
    if text == "[]" then return {} end
    return copy(stored[tonumber(text:match("%d+"))])
end

-- ---- the tables of the inventories ----
local tables = { inventories = {}, stashitems = {}, inventory_stash = {} }
local function rows(name, key, column)
    local value = tables[name][key]
    return value and { { [column] = value } } or {}
end
local function deleteLike(name, exact, pattern)
    local prefix = pattern:gsub("\\_", "_"):gsub("%%$", "")
    for id in pairs(tables[name]) do
        if id == exact or id:sub(1, #prefix) == prefix then tables[name][id] = nil end
    end
end
Db = { down = false }
function Db.await(query, p)
    Wait(5)
    if Db.down then return nil end
    if query:find("^SELECT items FROM inventories") then return rows("inventories", p[1], "items") end
    if query:find("^SELECT identifier FROM inventories") then
        local list, prefix = {}, p[1]:gsub("\\_", "_"):gsub("%%$", "")
        for id in pairs(tables.inventories) do
            if id:sub(1, #prefix) == prefix then list[#list + 1] = { identifier = id } end
        end
        return list
    end
    if query:find("^INSERT INTO inventories") then tables.inventories[p[1]] = p[2] return { affectedRows = 1 } end
    if query:find("^DELETE FROM inventories") then deleteLike("inventories", p[1], p[2] or "\0") return {} end
    if query:find("^SELECT items FROM stashitems") then return rows("stashitems", p[1], "items") end
    if query:find("^UPDATE stashitems") then
        if tables.stashitems[p[2]] ~= p[3] then return { affectedRows = 0 } end
        tables.stashitems[p[2]] = p[1]
        return { affectedRows = 1 }
    end
    if query:find("^INSERT IGNORE INTO stashitems") then
        if tables.stashitems[p[1]] then return { affectedRows = 0 } end
        tables.stashitems[p[1]] = p[2]
        return { affectedRows = 1 }
    end
    if query:find("^DELETE FROM stashitems") then deleteLike("stashitems", p[1], p[2]) return {} end
    if query:find("information_schema") then return { { n = 0 } } end
    error("unexpected query: " .. query)
end

-- ---- natives ----
local started, resources, metadataOf, registered, handlers, toClient, printed = {}, {}, {}, {}, {}, {}, {}
GetCurrentResourceName = function() return "te_bridge" end
GetInvokingResource = function() return "te_mechanic" end
GetResourceState = function(name) return started[name] and "started" or "missing" end
GetResourceMetadata = function(name) return metadataOf[name] end
IsDuplicityVersion = function() return true end
RegisterNetEvent = function(name, fn) handlers[name] = handlers[name] or {} table.insert(handlers[name], fn) end
AddEventHandler = RegisterNetEvent
TriggerEvent = function() end
local function fire(name, src, ...)
    source = src
    for _, fn in ipairs(handlers[name] or {}) do fn(...) end
end
local busyPlayers = {}
Player = function(src) return { state = { inv_busy = busyPlayers[src] == true } } end
TriggerClientEvent = function(name, src, ...) toClient[#toClient + 1] = { name = name, src = src, args = { ... } } end
consolePrint = function(fmt, ...) printed[#printed + 1] = fmt:format(...) end
print = consolePrint
DoesEntityExist = function() return true end
GetVehicleNumberPlateText = function() return "ABC 123" end
exports = fx.exports(setmetatable({}, {
    __call = function(_, name, fn) registered[name] = fx.cross(fn) end,
    __index = function(_, resource)
        return setmetatable({}, { __index = function(_, name)
            return function(_, ...)
                if resource == "te_bridge" then return registered[name](...) end
                local fn = resources[resource] and resources[resource][name]
                if not fn then error(("No such export %s in resource %s"):format(name, resource), 0) end
                return fn(...)
            end
        end })
    end,
}))
registered.getCharacterId = function(src) return "CIT" .. src end

local ITEMS = {
    mech_bumper = { name = "mech_bumper", label = "Bumper", weight = 1000 },
    wax = { name = "wax", label = "Wax", weight = 100 },
    phone = { name = "phone", label = "Phone", weight = 200, unique = true },
}
local players = {}
FrameworkObject = { get = function()
    return { Shared = { Items = copy(ITEMS) }, Functions = { GetPlayer = function(src)
        return players[src] and { PlayerData = { items = copy(players[src]) } } or nil
    end } }
end }
Framework = {
    get = function() return { name = "qb", inventory = {
        addItem = function() return true end, removeItem = function() return true end,
        getItemCount = function() return 1 end,
        stacksByName = function(item) return ITEMS[item] ~= nil and not ITEMS[item].unique end,
        getInventory = function(src)
            local list = {}
            for _, item in pairs(players[src] or {}) do
                list[#list + 1] = { slot = item.slot, name = item.name, count = item.amount, weight = 200, metadata = item.info }
            end
            return list
        end,
    } } end,
    call = function() return { name = "mechanic", grade = 1 } end,
}

-- ---- qb-inventory 2.x (qbcore-framework/qb-inventory, server/functions.lua). old = 2.0/2.1 ----
local function qbInventory(old)
    local inv, memory = {}, {}
    inv.memory = memory
    function inv.load()   -- its start: every row, keys as JSON gave them back, no size
        for id, items in pairs(tables.inventories) do memory[id] = { items = json.decode(items), isOpen = false } end
    end
    local function save(id) tables.inventories[id] = json.encode(memory[id].items) end
    local function set(id, data)
        local i = memory[id] or { items = {}, isOpen = false }
        memory[id] = i
        i.label = data and data.label or i.label or id
        i.maxweight = data and data.maxweight or i.maxweight or 1000000
        i.slots = data and data.slots or i.slots or 100
    end
    local function firstSlot(items, item)
        for slot, entry in pairs(items) do if entry.name:lower() == item:lower() then return tonumber(slot) end end
    end
    inv.api = {
        GetInventory = function(id) return id and memory[id] or nil end,
        CreateInventory = function(id, data)
            if type(id) ~= "string" or old and memory[id] then return end
            set(id, data)
        end,
        RemoveInventory = function(id) memory[id] = nil end,
        SetInventory = function(id, items)
            if players[id] then players[id] = items elseif memory[id] then memory[id].items = items end
        end,
        ClearStash = function(id)
            if memory[id] then memory[id].items = {} end
            if tables.inventories[id] then tables.inventories[id] = json.encode({}) end
        end,
        CloseInventory = function(_, id) if memory[id] then memory[id].isOpen = false end end,
        OpenInventory = function(src, id, data)
            if memory[id] and memory[id].isOpen then return end
            set(id, data)
            memory[id].isOpen = src
        end,
        GetItemCount = function() return 0 end,
        CanAddItem = function() return true end,
        AddItem = function(id, item, amount, slot, info)
            local definition, i = ITEMS[item:lower()], memory[id]
            if not definition or not i then return false end
            local weight = definition.weight * amount
            for _, entry in pairs(i.items) do weight = weight + entry.weight * entry.amount end
            if weight > i.maxweight then return false end   -- throws without a size, like the real one up to 2.1
            if not definition.unique then slot = slot or firstSlot(i.items, item) end
            local entry = slot and i.items[slot]
            if not slot then
                for n = 1, i.slots do if i.items[n] == nil then slot = n break end end
            end
            if not slot then return false end
            if entry then
                entry.amount = entry.amount + amount
            else
                i.items[slot] = { name = item, amount = amount, info = info or {}, label = definition.label,
                    weight = definition.weight, slot = slot }
            end
            if not old and not i.isOpen then save(id) end
            return true
        end,
        RemoveItem = function(id, item, amount, slot)
            local i = memory[id]
            if inv.refuse and inv.refuse(id, item, amount, slot) then return false end
            if not i then return false end
            slot = tonumber(slot) or firstSlot(i.items, item)
            for key, entry in pairs(i.items) do
                if entry.slot == slot then
                    if entry.name ~= item or entry.amount < amount then return false end
                    entry.amount = entry.amount - amount
                    if entry.amount <= 0 then i.items[key] = nil end
                    if not old and not i.isOpen then save(id) end
                    return true
                end
            end
            return false
        end,
        AddHook = function(event, fn) inv.hook = { event = event, fn = fn } return 3 end,
        RemoveHook = function(event, id) inv.removed = event .. id end,
    }
    if old then inv.api.AddHook = nil end
    function inv.close(id) memory[id].isOpen = false save(id) end
    return inv
end

-- ---- qb-inventory 1.x, lj-inventory, ps-inventory: the row while closed, their memory while open ----
local function legacyInventory(resource, events)
    local inv, stashes, current = {}, {}, {}
    inv.api = { AddItem = function() return true end, RemoveItem = function() return true end, HasItem = function() return true end,
        SetInventory = function(src, items) players[src] = items end }
    function inv.event(name, src, ...) fire(events .. ":server:" .. name, src, ...) end
    function inv.open(src, id)   -- what the client sends, and what the inventory does with it
        if stashes[id] and stashes[id].isOpen then return false end
        inv.event("OpenInventory", src, "stash", id, {})
        local row = tables.stashitems[id]
        local items = {}
        for _, item in pairs(row and json.decode(row) or {}) do items[item.slot] = item end
        stashes[id] = { items = items, isOpen = src }
        current[src] = id
        return true
    end
    function inv.items(id) return stashes[id].items end
    function inv.close(src)
        local id = current[src]
        inv.event("SaveInventory", src, "stash", id)
        spawn(function()
            local items = json.encode(stashes[id].items)
            Wait(20)
            tables.stashitems[id] = items
            stashes[id].isOpen = false
        end)
    end
    return inv, resource
end

-- ---- qs-inventory, from the documented exports ----
local function qsInventory()
    local inv, memory = {}, {}
    inv.memory = memory
    inv.api = {
        AddItem = function() return true end, RemoveItem = function() return true end,
        GetItemTotalAmount = function() return 0 end, GetInventory = function(src) return players[src] end,
        SetItemMetadata = function(src, slot, info) players[src][slot].info = info end,
        GetStashItems = function(id) return memory[id] or {} end,
        StashCanCarryItem = function(_, _, amount) return amount < 100 end,
        AddItemIntoStash = function(id, item, amount, slot, info, slots, weight)
            assert(slots and weight, "the size goes along")
            memory[id] = memory[id] or {}
            local at = slot
            for n = 1, slots do if not at and memory[id][n] == nil then at = n end end
            memory[id][at] = { name = item, amount = amount, info = info, slot = at, weight = 100 }
        end,
        RemoveItemIntoStash = function(id, _, amount, slot)
            local entry = memory[id][slot]
            entry.amount = entry.amount - amount
            if entry.amount <= 0 then memory[id][slot] = nil end
        end,
        ClearOtherInventory = function(_, id) memory[id] = nil end,
        RegisterStash = function(_, id) inv.opened = id end,
    }
    return inv
end

-- ---- ox_inventory ----
local function oxInventory()
    local inv, memory, registeredStashes = {}, {}, {}
    inv.memory = memory
    local function get(ref)
        local id, owner = ref, nil
        if type(ref) == "table" then id, owner = ref.id, ref.owner end
        local stash = registeredStashes[id]
        local key = owner and stash and stash.personal and id .. ":" .. owner or id
        if not memory[key] and stash then memory[key] = { items = {} } end
        return memory[key]
    end
    inv.api = {
        RegisterStash = function(name, _, _, _, personal) registeredStashes[name] = { personal = personal } end,
        GetInventoryItems = function(ref) local i = get(ref) return i and i.items end,
        AddItem = function(ref, item, amount, metadata)
            local i = get(ref)
            if not i then return false, "invalid_inventory" end
            for _, e in ipairs(i.items) do
                if e.name == item then e.count = e.count + amount return true, e end
            end
            i.items[#i.items + 1] = { slot = #i.items + 1, name = item, count = amount, metadata = metadata or {}, weight = 1 }
            return true, i.items[#i.items]
        end,
        RemoveItem = function(ref, item, amount)
            local i = get(ref)
            local entry = i and i.items[1]
            if not entry or entry.name ~= item or entry.count < amount then return false, "not_enough_items" end
            entry.count = entry.count - amount
            if entry.count == 0 then table.remove(i.items, 1) end
            return true
        end,
        CanCarryItem = function(ref) return get(ref) ~= nil end,
        ClearInventory = function(ref) memory[ref] = nil end,
        -- every opening runs the openInventory hooks, forceOpenInventory too
        registerHook = function(event, fn) inv.hooks[#inv.hooks + 1] = { event = event, fn = fn } return #inv.hooks end,
        forceOpenInventory = function(src, kind, id) return inv.open(src, kind, id) end,
        RemoveInventory = function(id) memory[id] = nil end,
        GetInventory = function(id) return { open = inv.opened and inv.opened.src == id and inv.opened.id or false } end,
        CreateTemporaryStash = function() return "temp-1" end,
    }
    inv.hooks = {}
    --- What the client asks for with openInventory('stash', id), and the server side of forceOpenInventory.
    function inv.open(src, kind, id)
        for _, hook in ipairs(inv.hooks) do
            if hook.event == "openInventory" and hook.fn({ source = src, inventoryId = id, inventoryType = kind }) == false then
                return false
            end
        end
        inv.opened = { src = src, id = id }
        return true
    end
    return inv
end

-- ---- boot ----
local function boot(resource, api, version)
    clock, threads, handlers, toClient, printed, players, busyPlayers = clock + 60000, {}, {}, {}, {}, {}, {}
    started = resource and { [resource] = true } or {}
    resources, metadataOf = {}, {}
    if resource then resources[resource], metadataOf[resource] = api, version end
    Config = { integrations = { inventory = "auto" } }
    for _, file in ipairs({ "integrations/registry", "integrations/areas/inventory/slots", "integrations/areas/inventory/qb",
        "integrations/areas/inventory", "server/api/inventory" }) do
        dofile("te_bridge/" .. file .. ".lua")
    end
end

local STASH = { name = "mechanic_mechanic", label = "Storage", slots = 5, maxWeight = 20000, groups = { mechanic = 0 } }
local ID = STASH.name
local function row(id, items) tables.inventories[id] = json.encode(items) end
local function entry(name, amount, slot, info)
    return { name = name, amount = amount, slot = slot, info = info or "", weight = ITEMS[name].weight, label = ITEMS[name].label }
end
local B = registered
local function count(target, item) return ask(B.getItemCount, target, item or "mech_bumper") end

-- ======================================================================
-- the same script for every inventory with stashes
-- ======================================================================

local function commonCases(label)
    B.registerStash(STASH)
    local features = B.getInventoryFeatures()
    check(features.stashes and features.contents, label .. ": stashes and their contents")
    check(count(ID) == 0 and #ask(B.getInventoryItems, ID) == 0, label .. ": a stash never opened is empty, not an error")
    check(ask(B.addItem, ID, "mech_bumper", 3) == true and ask(B.addStashItem, ID, "mech_bumper", 2) == true
        and count(ID) == 5, label .. ": addItem/addStashItem into a stash never opened")
    B.registerStash(STASH)
    check(count(ID) == 5, label .. ": registering again keeps the content")
    do
        local said = #printed
        B.addItem(5, "phone", 1, { number = 1 })
        B.addItem(5, "wax", 1)
        check(#printed == said, label .. ": a unique item with metadata, a plain one without: nothing to say")
        B.addItem(5, "wax", 1, { tier = "titan" })
        B.addItem(5, "wax", 1, { tier = "basic" })
        if label:find("ox_inventory", 1, true) or label:find("qs-inventory", 1, true) then
            check(#printed == said, label .. ": no warning, that rule is of the qb inventories")
        else
            check(#printed == said + 1 and printed[#printed]:find("wax", 1, true) ~= nil,
                label .. ": metadata on an item that stacks by name: one warning")
        end
    end
    local ok, reason = ask(B.removeItem, ID, "mech_bumper", 6)
    check(ok == false and type(reason) == "string" and count(ID) == 5, label .. ": too many asked: false, a reason, nothing gone")
    local first, second
    spawn(function() first = B.removeItem(ID, "mech_bumper", 5) end)
    spawn(function() second = B.removeItem(ID, "mech_bumper", 5) end)
    run()
    check(first ~= second and count(ID) == 0, label .. ": two players at once: exactly one gets the parts")
    check(ask(B.canCarryItem, ID, "mech_bumper", 1) == true, label .. ": canCarryItem of a stash")

    B.registerStash({ name = "locker", label = "Locker", slots = 5, maxWeight = 20000, personal = true })
    check(ask(B.addItem, { name = "locker", owner = "CIT7" }, "wax", 1) == true
        and count({ name = "locker", owner = "CIT7" }, "wax") == 1
        and count({ name = "locker", owner = "CIT8" }, "wax") == 0, label .. ": personal compartments are separate")
    local _, why = count("locker", "wax")
    check(count("locker", "wax") == false and why == "owner_required", label .. ": a personal stash needs its owner")
end

local HOUSE = { name = "house_12", label = "House", slots = 5, maxWeight = 20000, serverOnly = true }

--- A stash only its resource opens: the client event is refused with one warning, the server opens it.
local function serverOnlyCases(label, opened)
    B.registerStash(HOUSE)
    local warnings = #printed
    fire("te_bridge:openStash", 9, HOUSE.name)
    fire("te_bridge:openStash", 9, HOUSE.name)
    run(10)
    check(not opened(9, HOUSE.name) and #printed == warnings + 1 and printed[#printed]:find("house_12", 1, true) ~= nil,
        label .. ": a client cannot open a server-only stash, one warning")
    -- the pass lasts seconds: run only a moment, not the long run of ask()
    local answer
    spawn(function() answer = B.openStashForPlayer(7, HOUSE.name) end)
    run(10)
    check(answer == true, label .. ": the resource opens it for the player")
end

-- ---- slots: pure cases ----
boot("qb-inventory", qbInventory().api, "2.2.3")
do
    local slots, tidy = InventorySlots.read({ ["3"] = entry("wax", 5, 3), [3] = entry("wax", 2, 3) })
    check(not tidy and slots[3].count + slots[1].count == 7, "slots: two entries for one slot are both kept")
    slots = InventorySlots.read({ [1] = entry("wax", 1, 1, { tier = 1 }), [2] = entry("wax", 4, 2, { tier = 2 }) })
    check(InventorySlots.planRemove(slots, "wax", 2, { tier = 2 })[1].slot == 2
        and InventorySlots.planRemove(slots, "wax", 2, { tier = 1 }) == nil
        and #InventorySlots.planRemove(slots, "wax", 5) == 2
        and InventorySlots.planRemove(slots, "wax", 2, nil, 1) == nil, "slots: removing by metadata, slot and over stacks")
    check(select(2, InventorySlots.planAdd(slots, { name = "phone", weight = 0, unique = true }, 2, nil,
        { slots = 3, maxWeight = 100 })) == "too_heavy"
        and select(2, InventorySlots.planAdd(slots, { name = "phone", weight = 0, unique = true }, 2, nil,
        { slots = 3, maxWeight = 1000 })) == "no_space", "slots: too heavy and too few slots are told apart")
end

-- ---- qb-inventory ----
for _, version in ipairs({ "2.2.3", "2.0.0" }) do
    local label = "qb-inventory " .. version
    local old = version == "2.0.0"
    tables.inventories = {}
    local inv = qbInventory(old)
    boot("qb-inventory", inv.api, version)
    commonCases(label)

    -- after a restart: only the row, loaded without a size and with string keys
    tables.inventories = {}
    row(ID, { [2] = entry("mech_bumper", 3, 2), [4] = entry("mech_bumper", 2, 4), [5] = entry("wax", 1, 5, { tier = 1 }) })
    inv = qbInventory(old)
    inv.load()
    boot("qb-inventory", inv.api, version)
    B.registerStash(STASH)
    check(count(ID) == 5, label .. ": a stash from the table after a restart")
    check(ask(B.removeItem, ID, "mech_bumper", 4) == true and count(ID) == 1, label .. ": remove over two stacks")
    check(ask(B.addItem, ID, "wax", 1, { tier = 2 }) == true and #ask(B.getInventoryItems, ID) == 3,
        label .. ": another tier stays its own stack")
    check(ask(B.addItem, ID, "mech_bumper", 1) == true and count(ID) == 2, label .. ": a loaded stack grows, no second entry")
    local saved = InventorySlots.read(json.decode(tables.inventories[ID]))
    local total = 0
    for _, e in pairs(saved) do if e.name == "mech_bumper" then total = total + e.count end end
    check(total == 2, label .. ": a change of a closed stash is in the table")
    check(select(2, ask(B.addItem, ID, "mech_bumper", 50)) == "too_heavy" and select(2, ask(B.addItem, ID, "ghost", 1)) == "unknown_item",
        label .. ": too heavy and unknown item have a reason")

    -- the inventory still loads its table when the first booking comes
    inv = qbInventory(old)
    boot("qb-inventory", inv.api, version)
    B.registerStash(STASH)
    spawn(function() Wait(300) inv.load() end)
    check(ask(B.addItem, ID, "mech_bumper", 1) == true and count(ID) == 3, label .. ": a booking waits for the stored content")

    -- open by a player
    inv.api.OpenInventory(7, ID, { maxweight = 20000, slots = 5, label = "Storage" })
    check(ask(B.removeItem, ID, "mech_bumper", 1) == true and count(ID) == 2, label .. ": a booking while a player has it open")
    check(ask(B.addItem, ID, "wax", 1) == true and toClient[#toClient].name == "qb-inventory:client:updateInventory"
        and toClient[#toClient].src == 7, label .. ": the player who has it open sees the booking")
    inv.close(ID)
    check(count(ID) == 2 and inv.memory[ID].isOpen == false, label .. ": closing keeps the booking")
    check(ask(B.openStashForPlayer, 7, ID) == true and inv.memory[ID].isOpen == 7 and inv.memory[ID].slots == 5,
        label .. ": opened from the server with its size")
    inv.close(ID)
    serverOnlyCases(label, function(src, id) return inv.memory[id] ~= nil and inv.memory[id].isOpen == src end)
    check(B.getInventoryFeatures().serverOnly == true, label .. ": keeps clients out of a server-only stash")
    check(inv.memory[HOUSE.name].isOpen == 7, label .. ": server-only stash open for the player the resource chose")
    -- the player loses the right: only the inventory itself can stop his moves
    check(ask(B.closeStashForPlayer, 9, HOUSE.name) == true and inv.memory[HOUSE.name].isOpen == 7,
        label .. ": closing for somebody else leaves the one alone who has it open")
    check(ask(B.closeStashForPlayer, 7, HOUSE.name) == true and inv.memory[HOUSE.name].isOpen == false,
        label .. ": closed for the player on the server, not only in his window")
    check(ask(B.closeStashForPlayer, 7, "never_opened") == true, label .. ": a stash nobody opened needs no closing")

    -- a refusal in the middle
    row(ID, { [1] = entry("mech_bumper", 1, 1), [2] = entry("mech_bumper", 1, 2) })
    inv = qbInventory(old)
    inv.load()
    boot("qb-inventory", inv.api, version)
    B.registerStash(STASH)
    inv.refuse = function(_, _, _, slot) return slot == 2 end
    check(ask(B.removeItem, ID, "mech_bumper", 2) == false and count(ID) == 2, label .. ": half a removal is undone")
    inv.refuse = nil

    B.setStashSlots(ID, 9)
    check(count(ID) == 2 and inv.memory[ID].slots == 9, label .. ": setStashSlots keeps the content")

    -- temporary stash (burglary)
    local temp = ask(B.createTemporaryStash, { label = "Loot", slots = 5, maxWeight = 5000, items = { { "wax", 3 }, { "ghost", 1 } } })
    check(type(temp) == "string" and count(temp, "wax") == 3, label .. ": temporary stash with items, unknown ones left out")
    check(ask(B.unloadInventory, temp) == true and inv.memory[temp] == nil and tables.inventories[temp] == nil
        and select(2, ask(B.getInventoryItems, temp)) == "unknown_stash", label .. ": unloading removes the temporary stash")
    check(ask(B.unloadInventory, ID) == false and count(ID) == 2, label .. ": a normal stash is never dropped from memory")

    -- clearing: personal compartments too, a similar name not
    B.registerStash({ name = "a_b", personal = true })
    ask(B.addItem, { name = "a_b", owner = "CIT1" }, "wax", 1)
    row("aXb:CIT1", { entry("wax", 1, 1) })
    ask(B.clearStash, "a_b")
    B.registerStash({ name = "a_b", personal = true })
    check(count({ name = "a_b", owner = "CIT1" }, "wax") == 0 and tables.inventories["aXb:CIT1"] ~= nil,
        label .. ": clearStash empties every compartment and no other stash")

    -- the trunk of a vehicle
    check(ask(B.addVehicleItem, 5, "wax", 2) == true and ask(B.getVehicleItemCount, 5, "wax") == 2
        and ask(B.removeVehicleItem, 5, "wax", 3) == false and ask(B.removeVehicleItem, 5, "wax", 2) == true
        and inv.memory["trunk-ABC 123"] ~= nil, label .. ": items in the trunk")

    -- a player: slots and metadata (te_phone)
    players[7] = { [2] = entry("phone", 1, 2) }
    check(ask(B.setItemMetadata, 7, 2, { number = "555" }) == true
        and ask(B.getInventoryItems, 7)[1].metadata.number == "555", label .. ": metadata of a carried item")

    Db.down = true
    local answer, reason = ask(B.getInventoryItems, "never_seen")
    check(answer == false and reason == "database", label .. ": without the database no made-up empty stash")
    Db.down = false
end

do   -- the hook swapItems
    local inv = qbInventory()
    boot("qb-inventory", inv.api, "2.2.3")
    local seen
    check(B.getInventoryFeatures().hooks == false and B.registerInventoryHook("openInventory", function() end) == nil,
        "qb-inventory: hooks it cannot serve are nil")
    check(B.registerInventoryHook("swapItems", function(payload) seen = payload end) ~= nil, "qb-inventory: swapItems is served")
    inv.hook.fn({ fromType = "player", fromId = 7, toType = "stash", toId = ID, fromSlot = 1, toSlot = 2, amount = 3,
        fromInventory = { items = { entry("wax", 5, 1) } }, toInventory = { items = {} } })
    check(seen.source == 7 and seen.toInventory == ID and seen.fromSlot.name == "wax" and seen.count == 3 and seen.action == "move",
        "qb-inventory: the payload looks like that of ox_inventory")
end

do   -- the first weeks of 2.0
    local inv = qbInventory(true)
    inv.api.CreateInventory = nil
    boot("qb-inventory", inv.api, "2.0.0")
    B.registerStash(STASH)
    local items, reason = ask(B.getInventoryItems, ID)
    check(items == false and reason == "not_supported" and B.getInventoryFeatures().contents == false and #printed == 1
        and printed[1]:find("too old", 1, true) ~= nil, "qb-inventory without CreateInventory: not supported, one warning")
end

-- ---- legacy inventories ----
for _, case in ipairs({ { "qb-inventory", "inventory", "1.2.4" }, { "lj-inventory", "inventory", "1.1" },
    { "ps-inventory", "ps-inventory", "1.1.0" } }) do
    local label = case[1] .. " " .. case[3]
    tables.stashitems = {}
    local inv = legacyInventory(case[1], case[2])
    boot(case[1], inv.api, case[3])
    check(B.getInventorySystem() == case[1], label .. ": found")
    commonCases(label)
    ask(B.addItem, ID, "mech_bumper", 4)

    source = 7
    fire("te_bridge:openStash", 7, ID)
    run(10)
    check(#toClient == 1 and toClient[1].name == "te_bridge:openLegacyStash" and toClient[1].args[1] == case[2]
        and toClient[1].args[3].slots == 5, label .. ": the client is asked to open it")
    check(ask(function() return B.removeItem(ID, "mech_bumper", 1) end) ~= nil and inv.open(7, ID), label .. ": opened")
    local before = inv.items(ID)[1].amount
    local ok, reason = ask(B.removeItem, ID, "mech_bumper", 1)
    local items, why = ask(B.getInventoryItems, ID)
    check(ok == false and reason == "open" and items == false and why == "open" and inv.items(ID)[1].amount == before,
        label .. ": while a player has it open nothing is booked or read")
    inv.items(ID)[1].amount = before + 5
    inv.close(7)
    run(100)
    check(select(2, B.getInventoryItems(ID)) == "open", label .. ": still closed off until the inventory has written")
    run(3000)
    check(count(ID) == before + 5 and ask(B.removeItem, ID, "mech_bumper", 1) == true and count(ID) == before + 4,
        label .. ": afterwards the player's changes count")
    busyPlayers[8] = true
    fire(case[2] .. ":server:OpenInventory", 8, "stash", ID)
    check(count(ID) == before + 4, label .. ": an opening the inventory refuses does not lock the stash")
    ask(B.clearStash, ID)
    check(tables.stashitems[ID] == nil, label .. ": clearStash")

    -- server-only: their own event opens any stash a client names, te_bridge closes it again without a pass
    toClient = {}
    serverOnlyCases(label, function() return false end)
    check(B.getInventoryFeatures().serverOnly == false, label .. ": cannot keep clients out")
    local asked = toClient[#toClient]
    check(asked.name == "te_bridge:openLegacyStash" and asked.src == 7, label .. ": server-only stash, client asked to open")
    toClient = {}
    check(inv.open(7, HOUSE.name) and #toClient == 0, label .. ": the opening with the pass stays open")
    check(ask(B.closeStashForPlayer, 7, HOUSE.name) == false and toClient[1].name:find(":client:closeinv", 1, true) ~= nil,
        label .. ": closing asks the client, a client that keeps it open is no success")
    inv.close(7)
    run(100)
    check(ask(B.closeStashForPlayer, 7, HOUSE.name) == true, label .. ": closed once the client reported it")
    toClient = {}
    run(3000)
    local warnings = #printed
    inv.open(10, HOUSE.name)
    check(toClient[1] and toClient[1].name:find(":client:closeinv", 1, true) and toClient[1].src == 10
        and #printed == warnings + 1, label .. ": a client opening it on its own is closed again, one warning")
    inv.close(10)
    run(3000)
    toClient = {}
    inv.open(7, HOUSE.name)
    check(toClient[1] and toClient[1].name:find(":client:closeinv", 1, true) and toClient[1].src == 7,
        label .. ": a pass counts once")
    inv.close(7)
    run(3000)
end

-- ---- qs-inventory ----
do
    local inv = qsInventory()
    boot("qs-inventory", inv.api, "3.0")
    commonCases("qs-inventory")
    ask(B.addItem, ID, "wax", 1, { tier = 1 })
    ask(B.addItem, ID, "wax", 1, { tier = 2 })
    check(ask(B.removeItem, ID, "wax", 1, { tier = 2 }) == true
        and ask(B.getInventoryItems, ID)[1].metadata.tier == 1, "qs-inventory: removed by metadata")
    check(ask(B.openStashForPlayer, 7, ID) == true and inv.opened == ID, "qs-inventory: opened from the server")
    check(B.getInventoryFeatures().serverOnly == false, "qs-inventory: cannot keep clients out")
    serverOnlyCases("qs-inventory", function(_, id) return inv.opened == id end)
    check(inv.opened == HOUSE.name, "qs-inventory: server-only stash opened by the server")
    inv.api.AddItemIntoStash = function() end
    local ok, reason = ask(B.addItem, ID, "wax", 1)
    check(ok == false and reason == "refused", "qs-inventory: an add that changed nothing is no success")
    players[7] = { [2] = entry("phone", 1, 2) }
    ask(B.setItemMetadata, 7, 2, { number = "555" })
    check(ask(B.getInventoryItems, 7)[1].metadata.number == "555", "qs-inventory: metadata of a carried item")
end

-- ---- ox_inventory ----
do
    local inv = oxInventory()
    boot("ox_inventory", inv.api, "2.44.0")
    commonCases("ox_inventory")
    local items, reason = ask(B.getInventoryItems, "nobody_knows")
    check(items == false and reason == "unknown_stash", "ox_inventory: an unknown stash is false, not empty")

    inv.opened = nil
    check(inv.open(9, "stash", ID) == true, "ox_inventory: a stash without the flag opens from the client as before")
    serverOnlyCases("ox_inventory", function(src, id) return inv.opened and inv.opened.src == src and inv.opened.id == id end)
    check(inv.opened.src == 7 and inv.opened.id == HOUSE.name, "ox_inventory: forceOpenInventory passes the hook with the pass")
    local warnings = #printed
    check(inv.open(7, "stash", HOUSE.name) == false and #printed == warnings + 1,
        "ox_inventory: the client's own openInventory is refused, the pass counted once")
    check(inv.open(7, "stash", HOUSE.name) == false and #printed == warnings + 1, "ox_inventory: no second warning")
    local temp = ask(B.createTemporaryStash, { label = "Loot", slots = 5, maxWeight = 1000, items = {} })
    check(temp == "temp-1" and inv.open(9, "temp", temp) == false and ask(B.openStashForPlayer, 7, temp) == true,
        "ox_inventory: a temporary stash opens only from the server")
    -- personal compartments: "<name>:<owner>", and names that start alike
    B.registerStash({ name = "police_1", personal = true, serverOnly = true })
    B.registerStash({ name = "police_12", personal = true, serverOnly = true })
    B.registerStash({ name = "locker_2", personal = true })
    check(Inventory_serverOnlyStash("police_12:CIT7").name == "police_12" and Inventory_serverOnlyStash("police_1:2").name == "police_1",
        "server-only: a compartment belongs to its own stash, not to one with a shorter name")
    check(inv.open(9, "stash", "police_12:CIT9") == false, "server-only: a personal compartment is refused too")
    check(inv.open(9, "stash", "police_10") == true and inv.open(9, "stash", "locker_2:CIT9") == true,
        "server-only: stashes of others stay as they are")
    check(B.getInventoryFeatures().serverOnly == true, "ox_inventory: keeps clients out of a server-only stash")
    -- the player loses the right while he has it open
    local function move(src, from, to)
        for _, hook in ipairs(inv.hooks) do
            if hook.event == "swapItems" and hook.fn({ source = src, fromInventory = from, toInventory = to }) == false then return false end
        end
        return true
    end
    check(ask(B.closeStashForPlayer, 7, HOUSE.name) == true and move(7, HOUSE.name, 7), "ox_inventory: not open, nothing to refuse")
    ask(B.openStashForPlayer, 7, HOUSE.name)
    check(ask(B.closeStashForPlayer, 7, HOUSE.name) == true and toClient[#toClient].name == "ox_inventory:closeInventory"
        and toClient[#toClient].src == 7, "ox_inventory: the player's window closes")
    check(not move(7, HOUSE.name, 7) and not move(7, 7, HOUSE.name) and move(7, 7, "glove-1") and move(8, HOUSE.name, 8),
        "ox_inventory: his moves with this stash are refused, everything else goes on")
    ask(B.openStashForPlayer, 7, HOUSE.name)
    check(move(7, HOUSE.name, 7), "ox_inventory: opened again by the resource: allowed again")

    ask(B.unloadInventory, temp)
    check(inv.open(9, "temp", temp) == true, "ox_inventory: an unloaded temporary stash is forgotten")
end

-- ---- no inventory with stashes ----
do
    boot(nil)
    players[7] = { [2] = entry("phone", 1, 2) }
    check(B.registerStash(STASH) == false and count(ID) == false and ask(B.removeItem, ID, "wax", 1) == false
        and select(2, ask(B.getInventoryItems, ID)) == "not_supported", "framework: a stash is not supported, no zero")
    check(#printed == 1 and printed[1]:find("te_mechanic", 1, true) ~= nil, "framework: one warning, naming who asked")
    check(#ask(B.getInventoryItems, 7) == 1, "framework: the slots of a player work")
    local ok, reason = ask(B.removeItem, 7, "wax", 2)
    check(ok == false and reason == "not enough items" and ask(B.removeItem, 7, "wax", 1) == true,
        "framework: removeItem refuses more pieces than the player carries, the rest works")
end

io.write(failures == 0 and "all passed\n" or (failures .. " failed\n"))
os.exit(failures == 0 and 0 or 1)
