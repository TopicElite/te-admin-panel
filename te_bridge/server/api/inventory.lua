-- Inventory exports: the facade of the area inventory (integrations/areas/inventory.lua).

local function count(value)
    value = math.tointeger(tonumber(value))
    return value and value > 0 and value or nil
end

--- Name of the inventory in use: the provider, or the framework name when its own item functions
--- answer; nil when nothing does.
local function system()
    local choice = Integrations.choice("inventory")
    local provider = choice and choice.provider
    if not provider then return nil end
    if provider.id ~= "framework" then return provider.id end
    local adapter = Framework.get()
    return adapter and adapter.inventory and adapter.name or nil
end

local function call(fn, default, ...)
    local results = table.pack(Integrations.call("inventory", fn, ...))
    if not results[1] then return default end
    return table.unpack(results, 2, results.n)
end

Inventory = { system = system }

exports("getInventorySystem", system)

exports("addItem", function(src, item, amount, metadata)
    amount = count(amount)
    if not amount then return false, "invalid amount" end
    return call("addItem", false, src, item, amount, metadata)
end)

exports("removeItem", function(src, item, amount, metadata, slot)
    amount = count(amount)
    if not amount then return false end
    return call("removeItem", false, src, item, amount, metadata, slot)
end)

exports("getItemCount", function(src, item)
    return call("getItemCount", 0, src, item)
end)

exports("canCarryItem", function(src, item, amount, metadata)
    amount = count(amount)
    if not amount then return false end
    return call("canCarryItem", false, src, item, amount, metadata)
end)

exports("getItemLabel", function(item)
    return call("getItemLabel", nil, item)
end)

exports("clearInventory", function(src)
    return call("clearInventory", false, src)
end)

--- { [name] = { label, weight, stack } } of every item the inventory knows; nil when it cannot tell.
exports("getItems", function()
    return call("getItems", nil)
end)

--- { { slot, name, label, count, weight, metadata } } a player carries; nil when the inventory cannot tell.
exports("getInventory", function(src)
    return call("getInventory", nil, src)
end)

-- Stashes and item hooks: only inventories that have them (Inventory_features); without one the exports
-- answer false / nil and the caller shows the stash as not available.

local stashes = {}   -- [name] = cleaned-up stash, for providers that open on the server
local hooks = {}     -- [resource] = { { provider, id } }, removed when that resource stops

local function features()
    return Inventory_features(Integrations.get("inventory"))
end

--- { stashes = bool, hooks = bool }
exports("getInventoryFeatures", features)

--- stash = { name, label, slots, maxWeight, personal, groups = { [job] = minimum grade } | nil }
exports("registerStash", function(stash)
    stash = Inventory_cleanStash(stash)
    if not stash or not features().stashes then return false end
    stashes[stash.name] = stash
    return call("registerStash", false, stash)
end)

--- Empties every compartment of the stash (shared and personal).
exports("clearStash", function(name)
    if type(name) ~= "string" or name == "" or not features().stashes then return false end
    stashes[name] = nil
    return call("clearStash", false, name)
end)

-- A client asks to open a stash (inventories that open on the server): only a registered one, and only
-- with the job it is locked to.
RegisterNetEvent("te_bridge:openStash", function(name)
    local src = source
    local stash = type(name) == "string" and stashes[name]
    if not stash then return end
    if not Inventory_stashAllows(stash, Framework.call("getJob", src)) then return end
    local owner = stash.personal and exports[GetCurrentResourceName()]:getCharacterId(src) or nil
    call("openStashFor", false, src, stash, owner)
end)

--- Item hook of the inventory (ox_inventory: createItem, swapItems, openInventory …). → id | nil
--- The hook is removed when the calling resource stops.
exports("registerInventoryHook", function(event, fn)
    if not features().hooks then return nil end
    local provider = Integrations.get("inventory")
    local ok, id = pcall(provider.registerHook, event, fn)
    if not ok or id == nil then return nil end
    local resource = GetInvokingResource() or GetCurrentResourceName()
    hooks[resource] = hooks[resource] or {}
    table.insert(hooks[resource], { provider = provider, id = id })
    return id
end)

AddEventHandler("onResourceStop", function(resource)
    for _, hook in ipairs(hooks[resource] or {}) do pcall(hook.provider.removeHook, hook.id) end
    hooks[resource] = nil
end)

--- Slots of an inventory (player id or stash name) as the inventory reports them; nil without hooks.
exports("getInventoryItems", function(inventory)
    return call("getInventoryItems", nil, inventory)
end)

--- Drops a loaded inventory (id as the inventory names it) from memory; false without the function.
exports("unloadInventory", function(id)
    if type(id) ~= "string" or id == "" then return false end
    return call("unloadInventory", false, id) == true
end)

exports("setItemMetadata", function(inventory, slot, metadata)
    return call("setItemMetadata", false, inventory, slot, metadata)
end)

-- Stash contents (te_housing: house stashes, the loot stash of a burglary). Only inventories that have them
-- (ox_inventory); without one the exports answer false / nil.

local function stashName(name) return type(name) == "string" and name ~= "" and name or nil end

exports("addStashItem", function(name, item, amount, metadata)
    name, amount = stashName(name), count(amount)
    if not name or not amount then return false end
    return call("addStashItem", false, name, item, amount, metadata) == true
end)

exports("removeStashItem", function(name, item, amount, metadata, slot)
    name, amount = stashName(name), count(amount)
    if not name or not amount then return false end
    return call("removeStashItem", false, name, item, amount, metadata, slot) == true
end)

--- Changes the slots of a stash that is loaded already (registerStash alone does not).
exports("setStashSlots", function(name, slots)
    name, slots = stashName(name), count(slots)
    if not name or not slots then return false end
    return call("setStashSlots", false, name, slots) == true
end)

--- stash = { label, slots, maxWeight, items = { { item, amount }, … } } → name of the stash | nil. It lives in
--- memory until unloadInventory or a restart of the inventory.
exports("createTemporaryStash", function(stash)
    if type(stash) ~= "table" then return nil end
    return call("createTemporaryStash", nil, {
        label = tostring(stash.label or ""), slots = count(stash.slots) or 10,
        maxWeight = count(stash.maxWeight) or 100000, items = type(stash.items) == "table" and stash.items or {},
    })
end)

--- Opens a stash for a player from the server (no job check: the caller checked).
exports("openStashForPlayer", function(src, name)
    src, name = tonumber(src), stashName(name)
    if not src or not name then return false end
    return call("forceOpenStash", false, src, name) == true
end)

--- The inventory's own definition of an item (ox_inventory: degrade, weight …); nil when unknown.
exports("getItemDefinition", function(name)
    return call("getItemDefinition", nil, name)
end)
