-- What every inventory can do (exports in server/api/inventory.lua). Fallback: the item functions of the
-- framework adapter.
--   getItems()        -> { [name] = { label, weight, stack, image } }; image = address the NUI can load
--   getInventory(src) -> { { slot, name, label, count, weight, metadata } }
-- Stashes (optional, all of them or none): registerStash(stash), clearStash(name) on the server,
-- openStash(name) on the client; a provider that opens on the server (qb-inventory, qs-inventory) has openStashFor(src,
-- stash, owner) too. Item hooks (optional): registerHook(event, fn) -> id, removeHook(id),
-- getInventoryItems(inventory), setItemMetadata(inventory, slot, metadata), getItemDefinition(name).
-- More (optional): addVehicleItem(vehicle, item, amount, metadata), getVehicleItemCount(vehicle, item) and
-- removeVehicleItem(vehicle, item, amount) work on the trunk of a vehicle (server entity), dropItems(coords, items, label) leaves { { item, amount } } on the ground, setBusy(busy) on
-- the client keeps the player from opening the inventory and from the weapon wheel (an arena, a minigame).
-- Stash contents (optional, te_housing): addStashItem(name, item, amount, metadata), removeStashItem(name, item,
-- amount, metadata, slot), setStashSlots(name, slots), createTemporaryStash({ label, slots, maxWeight, items }) -> id
-- (gone with unloadInventory), forceOpenStash(src, name) on the server; close() on the client closes the open inventory.
-- unloadInventory(id) drops a loaded inventory (trunk, glovebox, stash) from memory, so nobody works in it
-- any more and the next opening loads the saved state (te_garage after parking a vehicle).

Integrations.area("inventory", {
    side = "server",
    required = { "addItem", "removeItem", "getItemCount" },
    optional = { "canCarryItem", "getItemLabel", "clearInventory", "getItems", "getInventory",
                 "registerStash", "openStash", "openStashFor", "clearStash",
                 "registerHook", "removeHook", "getInventoryItems", "setItemMetadata", "getItemDefinition",
                 "addVehicleItem", "getVehicleItemCount", "removeVehicleItem", "dropItems", "setBusy",
                 "addStashItem", "removeStashItem", "setStashSlots", "createTemporaryStash",
                 "forceOpenStash", "close", "unloadInventory" },
    fallback = "framework",
})

--- Image address of an item for the NUI: a full URL as it is, a file name below `folder` of `resource`.
local function imageAddress(resource, folder, file)
    if type(file) ~= "string" or file == "" then return nil end
    if file:match("^https?://") or file:match("^nui://") then return file end
    return ("nui://%s/%s/%s"):format(resource, folder, file)
end

--- A stash as the facade hands it to a provider. Global for the tests.
---   { name, label, slots, maxWeight, personal = one compartment per character,
---     groups = { [job] = minimum grade } | nil (everybody) }
function Inventory_cleanStash(stash)
    if type(stash) ~= "table" or type(stash.name) ~= "string" or not stash.name:match("^[%w_%-]+$") then return nil end
    local groups
    if type(stash.groups) == "table" then
        for job, grade in pairs(stash.groups) do
            if type(job) == "string" then
                groups = groups or {}
                groups[job] = math.tointeger(tonumber(grade)) or 0
            end
        end
    end
    return {
        name = stash.name,
        label = type(stash.label) == "string" and stash.label ~= "" and stash.label or stash.name,
        slots = math.tointeger(tonumber(stash.slots)) or 50,
        maxWeight = math.tointeger(tonumber(stash.maxWeight)) or 100000,
        personal = stash.personal == true,
        groups = groups,
    }
end

--- May a player with `job` ({ name, grade }) open the stash? Global for the tests.
function Inventory_stashAllows(stash, job)
    if not stash.groups then return true end
    local minGrade = job and stash.groups[job.name]
    return minGrade ~= nil and (tonumber(job.grade) or 0) >= minGrade
end

--- What the inventory in use can do beyond items: { stashes, hooks }. Global for the tests.
function Inventory_features(provider)
    local function has(fn) return provider ~= nil and type(provider[fn]) == "function" end
    return {
        stashes = has("registerStash") and has("openStash") and has("clearStash"),
        hooks = has("registerHook") and has("removeHook") and has("getInventoryItems") and has("setItemMetadata")
            and has("getItemDefinition"),
    }
end

--- The trunk of a vehicle in ox_inventory (created on first access), nil without plate.
function Inventory_oxTrunk(vehicle)
    local plate = GetVehicleNumberPlateText(vehicle)
    if not plate or plate == "" then return nil end
    local inventory = exports.ox_inventory:GetInventory({ id = "trunk" .. plate, type = "trunk",
        netid = NetworkGetNetworkIdFromEntity(vehicle) })
    return inventory and inventory.id or nil
end

--- The item functions of the framework adapter (ESX, QBCore; not Qbox).
local function frameworkInventory(fn)
    return function(...)
        local adapter = Framework and Framework.get()
        local impl = adapter and adapter.inventory
        if not impl then error("the framework has no item functions", 0) end
        if not impl[fn] then error(("the framework has no %s"):format(fn), 0) end
        return impl[fn](...)
    end
end

Integrations.provide("inventory", {
    id = "ox_inventory",
    resources = { "ox_inventory" },
    addItem = function(src, item, amount, metadata)
        local ok, response = exports.ox_inventory:AddItem(src, item, amount, metadata)
        return ok == true, not ok and tostring(response) or nil
    end,
    removeItem = function(src, item, amount, metadata, slot)
        return exports.ox_inventory:RemoveItem(src, item, amount, metadata, slot) == true
    end,
    getItemCount = function(src, item)
        return tonumber(exports.ox_inventory:GetItemCount(src, item)) or 0
    end,
    canCarryItem = function(src, item, amount, metadata)
        return exports.ox_inventory:CanCarryItem(src, item, amount, metadata) == true
    end,
    getItemLabel = function(item)
        local def = exports.ox_inventory:Items(item)
        return def and def.label or nil
    end,
    clearInventory = function(src)
        exports.ox_inventory:ClearInventory(src)
        return true
    end,
    getItems = function()
        local list = {}
        for name, def in pairs(exports.ox_inventory:Items() or {}) do
            if type(def) == "table" then
                local client = type(def.client) == "table" and def.client or {}
                list[name] = {
                    label = def.label or name, weight = tonumber(def.weight) or 0, stack = def.stack ~= false,
                    image = imageAddress("ox_inventory", "web/images", client.image or (name .. ".png")),
                }
            end
        end
        return list
    end,
    getInventory = function(src)
        local inv = exports.ox_inventory:GetInventory(src)
        if type(inv) ~= "table" then return nil end
        local list = {}
        for slot, item in pairs(inv.items or {}) do
            if type(item) == "table" and item.name then
                list[#list + 1] = {
                    slot = tonumber(item.slot) or tonumber(slot), name = item.name, label = item.label or item.name,
                    count = tonumber(item.count) or 1, weight = tonumber(item.weight) or 0, metadata = item.metadata or {},
                }
            end
        end
        return list
    end,
    -- personal = ox_inventory keeps one compartment per character (`owner`); groups are checked by
    -- ox_inventory itself when the client opens the stash.
    registerStash = function(stash)
        exports.ox_inventory:RegisterStash(stash.name, stash.label, stash.slots, stash.maxWeight, stash.personal,
            stash.groups)
        return true
    end,
    openStash = function(name)
        exports.ox_inventory:openInventory("stash", name)
        return true
    end,
    -- Every row of the stash (shared and personal, any owner); then the loaded shared stash in memory,
    -- otherwise ox_inventory would write it back at its next save.
    clearStash = function(name)
        Db.await("DELETE FROM ox_inventory WHERE name = ?", { name })
        pcall(function() exports.ox_inventory:ClearInventory(name) end)
        return true
    end,
    registerHook = function(event, fn) return exports.ox_inventory:registerHook(event, fn, {}) end,
    removeHook = function(id) exports.ox_inventory:removeHooks(id) end,
    unloadInventory = function(id) exports.ox_inventory:RemoveInventory(id) return true end,
    getInventoryItems = function(inventory) return exports.ox_inventory:GetInventoryItems(inventory) end,
    setItemMetadata = function(inventory, slot, metadata)
        exports.ox_inventory:SetMetadata(inventory, slot, metadata)
        return true
    end,
    getItemDefinition = function(name) return exports.ox_inventory:Items(name) end,
    addVehicleItem = function(vehicle, item, amount, metadata)
        local trunk = Inventory_oxTrunk(vehicle)
        return trunk ~= nil and exports.ox_inventory:AddItem(trunk, item, amount, metadata) == true
    end,
    getVehicleItemCount = function(vehicle, item)
        local trunk = Inventory_oxTrunk(vehicle)
        return trunk and tonumber(exports.ox_inventory:GetItemCount(trunk, item)) or 0
    end,
    removeVehicleItem = function(vehicle, item, amount)
        local trunk = Inventory_oxTrunk(vehicle)
        return trunk ~= nil and exports.ox_inventory:RemoveItem(trunk, item, amount) == true
    end,
    dropItems = function(coords, items, label)
        local list = {}
        for _, entry in ipairs(items) do list[#list + 1] = { entry[1], entry[2] } end
        exports.ox_inventory:CustomDrop(label, list, coords)
        return true
    end,
    setBusy = function(busy)
        if busy then TriggerEvent("ox_inventory:disarm", true) end
        exports.ox_inventory:weaponWheel(busy)
        LocalPlayer.state:set("invBusy", busy, false)
        return true
    end,
    addStashItem = function(name, item, amount, metadata)
        return exports.ox_inventory:AddItem(name, item, amount, metadata) == true
    end,
    removeStashItem = function(name, item, amount, metadata, slot)
        return exports.ox_inventory:RemoveItem(name, item, amount, metadata, slot) == true
    end,
    setStashSlots = function(name, slots)
        exports.ox_inventory:SetSlotCount(name, slots)
        return true
    end,
    createTemporaryStash = function(stash)
        return exports.ox_inventory:CreateTemporaryStash({ label = stash.label, slots = stash.slots,
            maxWeight = stash.maxWeight, items = stash.items })
    end,
    forceOpenStash = function(src, name)
        exports.ox_inventory:forceOpenInventory(src, "stash", name)
        return true
    end,
    close = function()
        exports.ox_inventory:closeInventory()
        return true
    end,
})

Integrations.provide("inventory", {
    id = "qb-inventory",
    resources = { "qb-inventory" },
    setBusy = function(busy)
        LocalPlayer.state:set("inv_busy", busy, true)
        return true
    end,
    addItem = function(src, item, amount, metadata)
        return exports["qb-inventory"]:AddItem(src, item, amount, false, metadata, "te_bridge") == true
    end,
    removeItem = function(src, item, amount, _, slot)
        return exports["qb-inventory"]:RemoveItem(src, item, amount, slot or false, "te_bridge") == true
    end,
    getItemCount = function(src, item)
        return tonumber(exports["qb-inventory"]:GetItemCount(src, item)) or 0
    end,
    canCarryItem = function(src, item, amount)
        return exports["qb-inventory"]:CanAddItem(src, item, amount) == true
    end,
    clearInventory = function(src)
        exports["qb-inventory"]:ClearInventory(src)
        return true
    end,
    -- qb-inventory keeps catalog and items in qb-core, with its own images
    getItems = function()
        local list = frameworkInventory("getItems")()
        for name, item in pairs(list or {}) do
            item.image = imageAddress("qb-inventory", "html/images", item.image or (name .. ".png"))
        end
        return list
    end,
    getInventory = frameworkInventory("getInventory"),
    -- qb-inventory creates a stash when it is opened on the server; te_bridge keeps the definition and
    -- checks the job (server/api/inventory.lua). A personal stash is one per character.
    registerStash = function() return true end,
    openStash = function(name)
        TriggerServerEvent("te_bridge:openStash", name)
        return true
    end,
    openStashFor = function(src, stash, owner)
        local id = stash.personal and owner and (stash.name .. ":" .. owner) or stash.name
        exports["qb-inventory"]:OpenInventory(src, id, { label = stash.label, maxweight = stash.maxWeight, slots = stash.slots })
        return true
    end,
    clearStash = function(name)
        pcall(function() exports["qb-inventory"]:ClearStash(name) end)
        Db.await("DELETE FROM inventories WHERE identifier = ? OR identifier LIKE ?", { name, name .. ":%" })
        return true
    end,
})

--- qs-inventory stores a stash opened with RegisterStash(src, id, …) as "Stash_<id>"; a personal compartment
--- is "<name>:<owner>". Globals for the tests.
function Inventory_qsStashId(stash, owner)
    return stash.personal and owner and (stash.name .. ":" .. owner) or stash.name
end

--- One slot of qs-inventory's GetInventory(src) in the shape of getInventory (qb style: amount/info).
function Inventory_qsSlot(slot, item)
    if type(item) ~= "table" or not item.name then return nil end
    return {
        slot = tonumber(item.slot) or tonumber(slot), name = item.name, label = item.label or item.name,
        count = tonumber(item.amount or item.count) or 1, weight = tonumber(item.weight) or 0,
        metadata = item.info or item.metadata or {},
    }
end

-- Columns of the table inventory_stash are not documented: clearStash deletes rows only when the
-- column `stash` exists (checked once).
local qsStashColumn

-- qs-inventory (Quasar Store, docs: quasar-store.com/docs/inventory/commands-and-exports). It answers
-- ox_inventory/qb-inventory export names too, so it is tried before them under auto. Item hooks: qs-inventory
-- has only buyItem/swapItems and they cannot cancel, so none here.
Integrations.provide("inventory", {
    id = "qs-inventory",
    resources = { "qs-inventory" },
    priority = 50,
    addItem = function(src, item, amount, metadata)
        return exports["qs-inventory"]:AddItem(src, item, amount, nil, metadata) == true
    end,
    removeItem = function(src, item, amount, metadata, slot)
        return exports["qs-inventory"]:RemoveItem(src, item, amount, slot, metadata) == true
    end,
    getItemCount = function(src, item)
        return tonumber(exports["qs-inventory"]:GetItemTotalAmount(src, item)) or 0
    end,
    canCarryItem = function(src, item, amount)
        return exports["qs-inventory"]:CanCarryItem(src, item, amount) == true
    end,
    getItemLabel = function(item)
        return exports["qs-inventory"]:GetItemLabel(item)
    end,
    clearInventory = function(src)
        exports["qs-inventory"]:ClearInventory(src, {})
        return true
    end,
    -- No server export for the catalog: the framework's list, images from qs-inventory/web/dist/images
    getItems = function()
        local list = frameworkInventory("getItems")()
        for name, item in pairs(list or {}) do
            item.image = imageAddress("qs-inventory", "web/dist/images", item.image or (name .. ".png"))
        end
        return list
    end,
    getInventory = function(src)
        local inv = exports["qs-inventory"]:GetInventory(src)
        if type(inv) ~= "table" then return nil end
        local list = {}
        for slot, item in pairs(inv) do list[#list + 1] = Inventory_qsSlot(slot, item) end
        return list
    end,
    -- The server export RegisterStash(src, …) opens the stash for that player: te_bridge keeps the
    -- definition and checks the job (server/api/inventory.lua), like for qb-inventory.
    registerStash = function() return true end,
    openStash = function(name)
        TriggerServerEvent("te_bridge:openStash", name)
        return true
    end,
    openStashFor = function(src, stash, owner)
        exports["qs-inventory"]:RegisterStash(src, Inventory_qsStashId(stash, owner), stash.slots, stash.maxWeight,
            stash.label)
        return true
    end,
    -- The loaded shared stash through the export; stored compartments (personal ones too) from the table.
    clearStash = function(name)
        pcall(function() exports["qs-inventory"]:ClearOtherInventory("stash", "Stash_" .. name) end)
        if qsStashColumn == nil then
            local rows = Db.await([[SELECT COUNT(*) AS n FROM information_schema.COLUMNS
                WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'inventory_stash' AND COLUMN_NAME = 'stash']], {})
            if type(rows) ~= "table" then return true end   -- unknown for now, ask again next time
            qsStashColumn = (tonumber(rows[1] and rows[1].n) or 0) > 0
        end
        if qsStashColumn then
            local pattern = (("Stash_" .. name):gsub("_", "\\_")) .. ":%"   -- _ is a LIKE wildcard
            Db.await("DELETE FROM inventory_stash WHERE stash = ? OR stash LIKE ?", { "Stash_" .. name, pattern })
        end
        return true
    end,
})

Integrations.provide("inventory", {
    id = "framework",
    addItem = frameworkInventory("addItem"),
    removeItem = frameworkInventory("removeItem"),
    getItemCount = frameworkInventory("getItemCount"),
    canCarryItem = frameworkInventory("canCarryItem"),
    getItemLabel = frameworkInventory("getItemLabel"),
    clearInventory = frameworkInventory("clearInventory"),
    getItems = frameworkInventory("getItems"),
    getInventory = frameworkInventory("getInventory"),
})

if Integrations.IS_SERVER then
    --- Puts an item into the trunk of a vehicle (server entity); false when the inventory has no trunks or it
    --- does not fit.
    exports("addVehicleItem", function(vehicle, item, amount, metadata)
        vehicle, amount = tonumber(vehicle), math.tointeger(tonumber(amount)) or 1
        if not vehicle or not DoesEntityExist(vehicle) or type(item) ~= "string" or amount < 1 then return false end
        local ok, added = Integrations.call("inventory", "addVehicleItem", vehicle, item, amount, metadata)
        return ok and added == true
    end)

    exports("getVehicleItemCount", function(vehicle, item)
        vehicle = tonumber(vehicle)
        if not vehicle or not DoesEntityExist(vehicle) or type(item) ~= "string" then return 0 end
        local ok, amount = Integrations.call("inventory", "getVehicleItemCount", vehicle, item)
        return ok and tonumber(amount) or 0
    end)

    exports("removeVehicleItem", function(vehicle, item, amount)
        vehicle, amount = tonumber(vehicle), math.tointeger(tonumber(amount)) or 1
        if not vehicle or not DoesEntityExist(vehicle) or type(item) ~= "string" or amount < 1 then return false end
        local ok, removed = Integrations.call("inventory", "removeVehicleItem", vehicle, item, amount)
        return ok and removed == true
    end)

    --- Leaves items on the ground at coords; false when the inventory has no ground drops.
    exports("dropItems", function(coords, items, label)
        if not coords or type(items) ~= "table" then return false end
        local list = {}
        for _, entry in ipairs(items) do
            local item = entry.item or entry[1]
            local amount = math.tointeger(tonumber(entry.amount or entry[2]))
            if type(item) == "string" and amount and amount > 0 then list[#list + 1] = { item, amount } end
        end
        if #list == 0 then return true end
        local ok, dropped = Integrations.call("inventory", "dropItems", vector3(coords.x, coords.y, coords.z), list,
            type(label) == "string" and label or "Drop")
        return ok and dropped == true
    end)
else
    --- Keeps the local player out of the inventory and the weapon wheel while busy; false when the inventory
    --- cannot (the caller's own control blocking still works).
    exports("closeInventory", function()
        return (Integrations.call("inventory", "close")) == true
    end)

    exports("setInventoryBusy", function(busy)
        local ok, done = Integrations.call("inventory", "setBusy", busy == true)
        return ok and done == true
    end)

    --- Opens a stash registered on the server (registerStash) for the local player; false without an
    --- inventory that has stashes.
    exports("openStash", function(name)
        if type(name) ~= "string" or name == "" then return false end
        local ok, opened = Integrations.call("inventory", "openStash", name)
        return ok and opened ~= false
    end)
end
