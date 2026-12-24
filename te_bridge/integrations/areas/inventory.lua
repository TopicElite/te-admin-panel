-- What every inventory can do (exports in server/api/inventory.lua). Fallback: the item functions of the
-- framework adapter.
--   getItems()        -> { [name] = { label, weight, stack, image } }; image = address the NUI can load
--   getInventory(src) -> { { slot, name, label, count, weight, metadata } }
-- Stashes (optional, all of them or none): registerStash(stash), clearStash(name) on the server,
-- openStash(name) on the client; a provider that opens on the server (qb-inventory, qs-inventory) has openStashFor(src,
-- stash, owner) too. Item hooks (optional): registerHook(event, fn) -> id | nil, removeHook(id),
-- getInventoryItems(inventory), setItemMetadata(inventory, slot, metadata), getItemDefinition(name).
-- More (optional): addVehicleItem(vehicle, item, amount, metadata), getVehicleItemCount(vehicle, item) and
-- removeVehicleItem(vehicle, item, amount) work on the trunk of a vehicle (server entity), dropItems(coords, items, label) leaves { { item, amount } } on the ground, setBusy(busy) on
-- the client keeps the player from opening the inventory and from the weapon wheel (an arena, a minigame).
-- Stash contents (optional): getInventoryItems(id) -> list | nil, reason; addStashItem(id, item, amount, metadata) and
-- removeStashItem(id, item, amount, metadata, slot) -> true | false, reason, all or nothing;
-- canCarryStashItem(id, item, amount, metadata) -> bool, reason. id is the name of the stash, "<name>:<character>" for
-- a personal compartment. stashContents() -> true | false, reason tells whether the running version can do that (without
-- it: yes, when the functions are there). setStashSlots(name, slots), createTemporaryStash({ label, slots, maxWeight,
-- items }) -> id (gone with unloadInventory), forceOpenStash(src, name) on the server (without it: openStashFor);
-- close() on the client closes the open inventory; closeStashFor(src, id) on the server closes that stash for a player who
-- has it open and keeps him from moving items until he opens it again (true = he has no access any more). guardsStashes() -> true | false tells whether a client is really kept
-- out of a server-only stash (registerStash with serverOnly).
-- unloadInventory(id) drops a loaded inventory (trunk, glovebox, stash) from memory, so nobody works in it
-- any more and the next opening loads the saved state (te_garage after parking a vehicle).

Integrations.area("inventory", {
    side = "server",
    required = { "addItem", "removeItem", "getItemCount" },
    optional = { "canCarryItem", "getItemLabel", "clearInventory", "getItems", "getInventory",
                 "registerStash", "openStash", "openStashFor", "clearStash",
                 "registerHook", "removeHook", "getInventoryItems", "setItemMetadata", "getItemDefinition",
                 "addVehicleItem", "getVehicleItemCount", "removeVehicleItem", "dropItems", "setBusy",
                 "addStashItem", "removeStashItem", "canCarryStashItem", "stashContents", "setStashSlots", "createTemporaryStash",
                 "forceOpenStash", "close", "closeStashFor", "unloadInventory", "guardsStashes" },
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
---     groups = { [job] = minimum grade } | nil (everybody),
---     serverOnly = only openStashForPlayer opens it, after the owning resource checked the player }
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
        serverOnly = stash.serverOnly and true or false,
    }
end

-- Server-only stashes: openStashForPlayer leaves a pass for one opening; an inventory that lets the client open a
-- stash by name (ox_inventory hook, the legacy qb events) lets it through only with that pass.
local PASS_MS = 5000
local passes = {}   -- ["<src>|<stash>"] = expiry

--- The server-only stash an inventory id belongs to; a personal compartment is "<name>:<owner>" in every inventory.
function Inventory_serverOnlyStash(id)
    if type(id) ~= "string" then return nil end
    local stashes = InventorySlots.stashes
    local stash = stashes[id]
    if not stash then
        stash = stashes[id:match("^([%w_%-]+):") or ""]
        if stash and not stash.personal then return nil end
    end
    return stash and stash.serverOnly and stash or nil
end

Inventory_pass = {
    grant = function(src, name) passes[tostring(src) .. "|" .. name] = GetGameTimer() + PASS_MS end,
    --- true once per grant, within PASS_MS
    take = function(src, name)
        local key = tostring(src) .. "|" .. name
        local expiry = passes[key]
        passes[key] = nil
        return expiry ~= nil and GetGameTimer() <= expiry
    end,
}

local warned = {}

--- One warning per player and stash: a client asked to open a stash only the server opens.
function Inventory_refuseClientOpen(src, name)
    local key = tostring(src) .. "|" .. tostring(name)
    if warned[key] then return end
    warned[key] = true
    consolePrint("^3[INVENTORY] Player %s tried to open the server-only stash %s from the client; refused.^0",
        tostring(src), tostring(name))
end

--- May a player with `job` ({ name, grade }) open the stash? Global for the tests.
function Inventory_stashAllows(stash, job)
    if not stash.groups then return true end
    local minGrade = job and stash.groups[job.name]
    return minGrade ~= nil and (tonumber(job.grade) or 0) >= minGrade
end

--- What the inventory in use can do beyond items: { stashes, contents, hooks, serverOnly }. serverOnly: true = a client
--- cannot open a server-only stash, false = the inventory lets it (te_bridge can at most close it again), nil = unknown.
--- Global for the tests.
function Inventory_features(provider)
    local function has(fn) return provider ~= nil and type(provider[fn]) == "function" end
    local contents = has("getInventoryItems") and has("addStashItem") and has("removeStashItem")
    if contents and has("stashContents") then
        local ok, able = pcall(provider.stashContents)
        contents = ok and able == true
    end
    local serverOnly
    if has("guardsStashes") then
        local ok, guards = pcall(provider.guardsStashes)
        if ok then serverOnly = guards == true end
    end
    return {
        serverOnly = serverOnly,
        stashes = has("registerStash") and has("openStash") and has("clearStash"),
        contents = contents,
        hooks = has("registerHook") and has("removeHook") and has("getInventoryItems") and has("setItemMetadata")
            and has("getItemDefinition"),
    }
end

--- The definition of an item: the inventory's own (getItemDefinition, ox_inventory) or, for inventories without one
--- (qb-inventory, qs-inventory, the framework), the entry of its item list. definition(name) and items() are the calls
--- of the provider in use, nil when it lacks them. Global for the tests.
function Inventory_definition(name, definition, items)
    if type(name) ~= "string" or name == "" then return nil end
    local def = definition and definition(name)
    if def ~= nil then return def end
    local list = items and items()
    return type(list) == "table" and list[name] or nil
end

--- The trunk of a vehicle in ox_inventory (created on first access), nil without plate.
function Inventory_oxTrunk(vehicle)
    local plate = GetVehicleNumberPlateText(vehicle)
    if not plate or plate == "" then return nil end
    local inventory = exports.ox_inventory:GetInventory({ id = "trunk" .. plate, type = "trunk",
        netid = NetworkGetNetworkIdFromEntity(vehicle) })
    return inventory and inventory.id or nil
end

--- How ox_inventory takes a stash id: the compartment of a character as { id, owner }, so one that is not loaded yet
--- is loaded.
local function oxStash(id)
    local name, owner = tostring(id):match("^([%w_%-]+):(.+)$")
    local stash = name and InventorySlots.stashes[name]
    if stash and stash.personal then return { id = name, owner = owner } end
    return id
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

local oxHook, oxHookWarned

-- A stash closed for a player from the server ("<src>|<stash>"). ox_inventory only offers to ask the client for that, so
-- moves are refused here until the stash is opened again.
local oxClosed, oxMoveHook = {}, nil

local function oxRefuseMoves()
    if oxMoveHook then return end
    local ok, id = pcall(function()
        return exports.ox_inventory:registerHook("swapItems", function(payload)
            if type(payload) ~= "table" or not next(oxClosed) then return true end
            local src = tostring(payload.source)
            for _, side in ipairs({ payload.fromInventory, payload.toInventory }) do
                if oxClosed[src .. "|" .. tostring(side)] then return false end
            end
            return true
        end, {})
    end)
    if ok then oxMoveHook = id end
end

local function oxServerOnlyHook()
    if oxHook then return end
    local ok, id = pcall(function()
        return exports.ox_inventory:registerHook("openInventory", function(payload)
            -- a temporary stash has its own type, so the id decides
            if type(payload) ~= "table" or type(payload.inventoryId) ~= "string" then return true end
            local stash = Inventory_serverOnlyStash(payload.inventoryId)
            if not stash or Inventory_pass.take(payload.source, stash.name) then
                oxClosed[tostring(payload.source) .. "|" .. payload.inventoryId] = nil
                return true
            end
            Inventory_refuseClientOpen(payload.source, stash.name)
            return false
        end, {})
    end)
    if ok and id then oxHook = id return end
    if not oxHookWarned then
        oxHookWarned = true
        consolePrint("^1[INVENTORY] ox_inventory refused the openInventory hook (%s): server-only stashes such as house "
            .. "storage can be opened by any client. Update ox_inventory.^0", tostring(id))
    end
end

if Integrations.IS_SERVER then
    -- a restart of ox_inventory drops its hooks
    AddEventHandler("onResourceStop", function(resource)
        if resource == "ox_inventory" then oxHook, oxMoveHook, oxClosed = nil, nil, {} end
    end)
    AddEventHandler("playerDropped", function()
        local prefix = tostring(source) .. "|"
        for key in pairs(oxClosed) do if key:sub(1, #prefix) == prefix then oxClosed[key] = nil end end
    end)
    AddEventHandler("onResourceStart", function(resource)
        if resource ~= "ox_inventory" then return end
        for _, stash in pairs(InventorySlots.stashes) do
            if stash.serverOnly then oxServerOnlyHook() return end
        end
    end)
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
    -- A server-only stash: the openInventory hook refuses every opening without the pass of openStashForPlayer,
    -- forceOpenInventory included. Its groups stay real, ox_inventory may check them while items move.
    registerStash = function(stash)
        if stash.serverOnly then oxServerOnlyHook() end
        exports.ox_inventory:RegisterStash(stash.name, stash.label, stash.slots, stash.maxWeight, stash.personal,
            stash.groups)
        return true
    end,
    guardsStashes = function() return not oxHookWarned end,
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
    unloadInventory = function(id)
        local known = InventorySlots.stashes[id]
        if known and known.temporary then InventorySlots.stashes[id] = nil end
        exports.ox_inventory:RemoveInventory(id)
        return true
    end,
    getInventoryItems = function(inventory)
        if type(inventory) == "string" then inventory = oxStash(inventory) end
        local items = exports.ox_inventory:GetInventoryItems(inventory)
        if type(items) ~= "table" then return nil, "unknown_stash" end
        return items
    end,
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
    addStashItem = function(id, item, amount, metadata)
        local ok, response = exports.ox_inventory:AddItem(oxStash(id), item, amount, metadata)
        return ok == true, ok ~= true and tostring(response) or nil
    end,
    removeStashItem = function(id, item, amount, metadata, slot)
        local ok, response = exports.ox_inventory:RemoveItem(oxStash(id), item, amount, metadata, slot)
        return ok == true, ok ~= true and tostring(response) or nil
    end,
    canCarryStashItem = function(id, item, amount, metadata)
        return exports.ox_inventory:CanCarryItem(oxStash(id), item, amount, metadata) == true
    end,
    setStashSlots = function(name, slots)
        exports.ox_inventory:SetSlotCount(name, slots)
        return true
    end,
    -- Only the resource that made it knows who may see the loot: server-only like a registered one.
    createTemporaryStash = function(stash)
        local id = exports.ox_inventory:CreateTemporaryStash({ label = stash.label, slots = stash.slots,
            maxWeight = stash.maxWeight, items = stash.items })
        if type(id) == "string" then
            oxServerOnlyHook()
            InventorySlots.stashes[id] = { name = id, label = stash.label, slots = stash.slots,
                maxWeight = stash.maxWeight, personal = false, serverOnly = true, temporary = true }
        end
        return id
    end,
    forceOpenStash = function(src, name)
        exports.ox_inventory:forceOpenInventory(src, "stash", name)
        return true
    end,
    close = function()
        exports.ox_inventory:closeInventory()
        return true
    end,
    closeStashFor = function(src, id)
        local inv = exports.ox_inventory:GetInventory(src)
        if type(inv) ~= "table" or inv.open ~= id then return true end
        -- only a server-only stash tells when it is opened again, any other would stay refused
        if Inventory_serverOnlyStash(id) then
            oxClosed[tostring(src) .. "|" .. id] = true
            oxRefuseMoves()
        end
        TriggerClientEvent("ox_inventory:closeInventory", src)
        return true
    end,
})

-- ---- qb-inventory and its relatives (stashes: inventory/qb.lua) ----

--- Pieces of an item a player carries, over every stack.
local function countInSlots(src, item)
    local total, wanted = 0, tostring(item):lower()
    for _, entry in ipairs(frameworkInventory("getInventory")(src) or {}) do
        if tostring(entry.name):lower() == wanted then total = total + entry.count end
    end
    return total
end

local stackWarned = {}

--- qb-style inventories stack an item that is not `unique` by name and drop the metadata of the new piece: a player
--- buys one kind and holds another. Nothing the caller could notice, so the console says it, once per item.
local function warnStackedMetadata(item, metadata)
    if type(metadata) ~= "table" or next(metadata) == nil or stackWarned[item] then return end
    -- a framework without that function (ESX) says nothing
    local ok, stacks = pcall(frameworkInventory("stacksByName"), item)
    if not ok or stacks ~= true then return end
    stackWarned[item] = true
    consolePrint("^3[INVENTORY] %s was given with metadata but is not unique in qb-core/shared/items.lua: the inventory stacks it by "
        .. "name and the metadata gets lost. Set unique = true for it.^0", tostring(item))
end

--- What all of them share, added to `provider` ({ id, resources }). stash() = the stash functions of the running version.
local function qbProvider(provider, stash)
    local resource = provider.id
    local function inv() return exports[resource] end
    local shared = {
        setBusy = function(busy)
            LocalPlayer.state:set("inv_busy", busy, true)
            return true
        end,
        addItem = function(src, item, amount, metadata)
            warnStackedMetadata(item, metadata)
            return inv():AddItem(src, item, amount, false, metadata, "te_bridge") == true
        end,
        removeItem = function(src, item, amount, _, slot)
            return inv():RemoveItem(src, item, amount, slot or false, "te_bridge") == true
        end,
        getItemCount = countInSlots,
        canCarryItem = frameworkInventory("canCarryItem"),
        getItemLabel = frameworkInventory("getItemLabel"),
        clearInventory = function(src)
            inv():ClearInventory(src)
            return true
        end,
        -- catalog and items of a player are in qb-core, the images in the inventory
        getItems = function()
            local list = frameworkInventory("getItems")()
            for name, item in pairs(list or {}) do
                item.image = imageAddress(resource, "html/images", item.image or (name .. ".png"))
            end
            return list
        end,
        getInventory = frameworkInventory("getInventory"),
        -- The inventory learns of a stash when it is used for the first time: creating every registered one at the start
        -- would run into the inventory loading its table.
        registerStash = function() return true end,
        openStash = function(name)
            TriggerServerEvent("te_bridge:openStash", name)
            return true
        end,
        openStashFor = function(src, definition, owner)
            local id = definition.personal and owner and (definition.name .. ":" .. owner) or definition.name
            return stash().open(src, id, definition)
        end,
        clearStash = function(name) return stash().clear(name) end,
        getInventoryItems = function(inventory)
            if type(inventory) == "number" then return frameworkInventory("getInventory")(inventory) end
            return stash().items(inventory)
        end,
        setItemMetadata = function(inventory, slot, metadata)
            if type(inventory) ~= "number" then return false end
            return QbStash.setPlayerMetadata(resource, inventory, slot, metadata)
        end,
        addStashItem = function(...) return stash().add(...) end,
        removeStashItem = function(...) return stash().remove(...) end,
        canCarryStashItem = function(...) return stash().canCarry(...) end,
        setStashSlots = function() return true end,   -- applied with the definition at the next use
        createTemporaryStash = function(definition)
            return InventorySlots.createTemporary(definition, stash().add)
        end,
        unloadInventory = function(id) return stash().unload(id) end,
        closeStashFor = function(src, id) return stash().closeFor(src, id) end,
        close = function()
            -- 1.x and its relatives write the event in small letters, 2.x with a capital I
            for _, event in ipairs({ resource .. ":client:closeInv", resource .. ":client:closeinv" }) do TriggerEvent(event) end
            if resource ~= "qb-inventory" then TriggerEvent("qb-inventory:client:closeinv") end
            return true
        end,
    }
    for name, fn in pairs(shared) do provider[name] = provider[name] or fn end
    return provider
end

local legacyQb = QbStash.legacy("qb-inventory", "inventory")
local function legacyVersion() return QbStash.generation() == "legacy" end

--- The trunk of a vehicle in qb-inventory 2.x; its size comes from the vehicle class when a player opens it.
local function qbTrunk(vehicle)
    local plate = GetVehicleNumberPlateText(vehicle)
    if legacyVersion() or not plate or plate == "" then return nil end
    local id = "trunk-" .. plate
    local inventory = exports["qb-inventory"]:GetInventory(id)
    local sized = inventory and inventory.slots and inventory.maxweight
    InventorySlots.stashes[id] = not sized
        and { name = id, label = id, slots = 35, maxWeight = 60000, personal = false } or nil
    return id
end
Integrations.provide("inventory", qbProvider({
    id = "qb-inventory",
    resources = { "qb-inventory" },
    getItemCount = function(src, item)
        if legacyVersion() then return countInSlots(src, item) end
        return tonumber(exports["qb-inventory"]:GetItemCount(src, item)) or 0
    end,
    canCarryItem = function(src, item, amount)
        if legacyVersion() then return frameworkInventory("canCarryItem")(src, item, amount) end
        return exports["qb-inventory"]:CanAddItem(src, item, amount) == true
    end,
    stashContents = function()
        if QbStash.generation() == "outdated" then return false, "this qb-inventory is too old, update it" end
        return true
    end,
    -- 2.x opens a stash only through a server export
    guardsStashes = function() return not legacyVersion() end,
    registerHook = QbStash.registerHook,
    removeHook = QbStash.removeHook,
    addVehicleItem = function(vehicle, item, amount, metadata)
        local id = qbTrunk(vehicle)
        return id ~= nil and QbStash.current.add(id, item, amount, metadata) == true
    end,
    getVehicleItemCount = function(vehicle, item)
        local id, total = qbTrunk(vehicle), 0
        for _, entry in ipairs(id and QbStash.current.items(id) or {}) do
            if entry.name == item then total = total + entry.count end
        end
        return total
    end,
    removeVehicleItem = function(vehicle, item, amount)
        local id = qbTrunk(vehicle)
        return id ~= nil and QbStash.current.remove(id, item, amount) == true
    end,
}, function() return legacyVersion() and legacyQb or QbStash.current end))

local ljStash = QbStash.legacy("lj-inventory", "inventory")
local psStash = QbStash.legacy("ps-inventory", "ps-inventory")

-- lj-inventory is often installed under the name qb-inventory; then the provider above answers.
Integrations.provide("inventory", qbProvider({
    id = "lj-inventory",
    resources = { "lj-inventory" },
    guardsStashes = function() return false end,
}, function() return ljStash end))

Integrations.provide("inventory", qbProvider({
    id = "ps-inventory",
    resources = { "ps-inventory" },
    guardsStashes = function() return false end,
}, function() return psStash end))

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

--- The stash as qs-inventory reports it; slots keyed like qb-inventory. nil, reason when it cannot tell.
local function qsSlots(id)
    local items = exports["qs-inventory"]:GetStashItems("Stash_" .. id)
    if type(items) ~= "table" then
        if not InventorySlots.definition(id) then return nil, "unknown_stash" end
        items = {}
    end
    return (InventorySlots.read(items))
end

local function qsTotal(id, item)
    local total = 0
    for _, entry in pairs(qsSlots(id) or {}) do
        if entry.name:lower() == item:lower() then total = total + entry.count end
    end
    return total
end

--- The documentation does not say what the stash exports answer, so the stock before and after decides.
local function qsBooked(id, item, delta, fn)
    local before = qsTotal(id, item)
    return fn() ~= false and qsTotal(id, item) == before + delta
end

local function qsPut(id, item, amount, metadata)
    local size = InventorySlots.definition(id) or {}
    return qsBooked(id, item, amount, function()
        return exports["qs-inventory"]:AddItemIntoStash("Stash_" .. id, item, amount, nil, metadata or {}, size.slots,
            size.maxWeight)
    end)
end

local function qsAdd(id, item, amount, metadata)
    if not InventorySlots.definition(id) then return false, "unknown_stash" end
    if exports["qs-inventory"]:StashCanCarryItem("Stash_" .. id, item, amount) == false then return false, "no_space" end
    if qsPut(id, item, amount, metadata) then return true end
    return false, "refused"
end

local function qsRemove(id, item, amount, metadata, slot)
    local slots, reason = qsSlots(id)
    if not slots then return false, reason end
    local plan, why = InventorySlots.planRemove(slots, item, amount, metadata, slot)
    if not plan then return false, why end
    local size = InventorySlots.definition(id) or {}
    return InventorySlots.apply(plan, function(part)
        return qsBooked(id, item, -part.count, function()
            return exports["qs-inventory"]:RemoveItemIntoStash("Stash_" .. id, item, part.count, part.slot, size.slots,
                size.maxWeight)
        end)
    end, function(part) qsPut(id, item, part.count, part.metadata) end)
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
    guardsStashes = function() return false end,   -- client events of its own, invisible to te_bridge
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
            local pattern = InventorySlots.compartments("Stash_" .. name)
            Db.await("DELETE FROM inventory_stash WHERE stash = ? OR stash LIKE ?", { "Stash_" .. name, pattern })
        end
        return true
    end,
    getInventoryItems = function(inventory)
        local slots, reason
        if type(inventory) == "number" then
            slots = InventorySlots.read(exports["qs-inventory"]:GetInventory(inventory))
        else
            slots, reason = qsSlots(inventory)
        end
        if not slots then return nil, reason end
        return InventorySlots.list(slots)
    end,
    setItemMetadata = function(inventory, slot, metadata)
        if type(inventory) ~= "number" then return false end
        exports["qs-inventory"]:SetItemMetadata(inventory, slot, metadata)
        return true
    end,
    addStashItem = qsAdd,
    removeStashItem = qsRemove,
    canCarryStashItem = function(id, item, amount)
        return exports["qs-inventory"]:StashCanCarryItem("Stash_" .. id, item, amount) ~= false
    end,
    setStashSlots = function() return true end,   -- every opening and booking passes the size
    createTemporaryStash = function(definition) return InventorySlots.createTemporary(definition, qsAdd) end,
    unloadInventory = function(id)
        if not InventorySlots.isTemporary(id) then return false end
        InventorySlots.stashes[id] = nil
        return Integrations.get("inventory").clearStash(id)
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
    getInventoryItems = function(inventory)
        if type(inventory) == "number" then return frameworkInventory("getInventory")(inventory) end
        return nil, "not_supported"
    end,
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
    local function closeInventory()
        local ok, closed = Integrations.call("inventory", "close")
        return ok and closed == true
    end
    exports("closeInventory", closeInventory)
    RegisterNetEvent("te_bridge:closeInventory", closeInventory)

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
