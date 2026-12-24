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

local function features()
    return Inventory_features(Integrations.get("inventory"))
end

-- ---- players and stashes ----
-- Item functions take a player (server id) or a stash: its name, or { name = , owner = character id } for one
-- compartment of a personal stash.

--- The server id of a player as a number, nil when `target` means a stash.
local function playerId(target)
    if type(target) == "table" then return nil end
    return math.tointeger(tonumber(target))
end

--- The id of a stash as the providers take it → id | nil, reason
local function stashId(target)
    local name, owner = target, nil
    if type(target) == "table" then name, owner = target.name, target.owner end
    if type(name) ~= "string" or name == "" then return nil, "unknown_stash" end
    if owner ~= nil and tostring(owner) ~= "" then return name .. ":" .. tostring(owner) end
    local stash = InventorySlots.stashes[name]
    if stash and stash.personal then return nil, "owner_required" end
    return name
end

local unsupportedSaid = {}

--- Once per inventory: what is missing, instead of an empty stash nobody can explain.
local function unsupported()
    local provider = Integrations.get("inventory")
    local id = provider and (provider.id == "framework" and (system() or "framework") or provider.id) or "none"
    if not unsupportedSaid[id] then
        unsupportedSaid[id] = true
        local why
        if provider and provider.stashContents then
            local ok, _, reason = pcall(provider.stashContents)
            why = ok and reason or nil
        end
        consolePrint("^3[INVENTORY] The inventory in use (%s) gives te_bridge no access to the contents of a stash%s: %s asked for it. "
            .. "What needs a stash (workshop storage, burglary loot) stays off; docs/bridge-api.md lists the inventories that work.^0",
            id, why and (", " .. why) or "", GetInvokingResource() or "te_bridge")
    end
    return "not_supported"
end

--- Calls a function on the contents of a stash → its answer, or false and the reason. Never nil and a reason: an export
--- loses everything from the first nil on (FiveM packs the results without holes).
local function contents(fn, target, ...)
    local id, reason = stashId(target)
    if not id then return false, reason or "unknown_stash" end
    if not features().contents then return false, unsupported() end
    local ok, answer, why = Integrations.call("inventory", fn, id, ...)
    if not ok then return false, "not_supported" end
    return answer or false, why
end

local function stashCount(target, item)
    local items, reason = contents("getInventoryItems", target)
    if type(items) ~= "table" then return false, reason end
    local total = 0
    for _, entry in pairs(items) do
        if type(entry) == "table" and entry.name == item then total = total + (tonumber(entry.count) or 0) end
    end
    return total
end

exports("addItem", function(target, item, amount, metadata)
    amount = count(amount)
    if not amount then return false, "invalid amount" end
    local src = playerId(target)
    if not src then return contents("addStashItem", target, item, amount, metadata) end
    return call("addItem", false, src, item, amount, metadata)
end)

exports("removeItem", function(target, item, amount, metadata, slot)
    amount = count(amount)
    if not amount then return false, "invalid amount" end
    local src = playerId(target)
    if not src then return contents("removeStashItem", target, item, amount, metadata, slot) end
    -- Not every inventory refuses a removal of pieces the player does not have; a caller would then hand out its
    -- goods for nothing. The count and the removal run without a yield in between.
    if (tonumber(call("getItemCount", 0, src, item)) or 0) < amount then return false, "not enough items" end
    local ok, reason = call("removeItem", false, src, item, amount, metadata, slot)
    if ok ~= true then return false, reason or "refused" end
    return true
end)

--- Pieces of an item; for a stash false plus a reason when it cannot be read.
exports("getItemCount", function(target, item)
    local src = playerId(target)
    if not src then return stashCount(target, item) end
    return call("getItemCount", 0, src, item)
end)

exports("canCarryItem", function(target, item, amount, metadata)
    amount = count(amount)
    if not amount then return false, "invalid amount" end
    local src = playerId(target)
    if not src then return contents("canCarryStashItem", target, item, amount, metadata) end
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

local stashes = InventorySlots.stashes
local hooks = {}     -- [resource] = { { provider, id } }, removed when that resource stops

--- { stashes = bool, contents = bool, hooks = bool, serverOnly = bool | nil }
exports("getInventoryFeatures", features)

--- stash = { name, label, slots, maxWeight, personal, groups = { [job] = minimum grade } | nil, serverOnly }
exports("registerStash", function(stash)
    stash = Inventory_cleanStash(stash)
    if not stash then return false, "invalid stash" end
    if not features().stashes then return false, unsupported() end
    stashes[stash.name] = stash
    return call("registerStash", false, stash)
end)

--- Empties every compartment of the stash (shared and personal).
exports("clearStash", function(name)
    if type(name) ~= "string" or name == "" or not features().stashes then return false end
    stashes[name] = nil
    return call("clearStash", false, name)
end)

--- The character whose compartment of a personal stash opens.
local function stashOwner(stash, src)
    return stash.personal and exports[GetCurrentResourceName()]:getCharacterId(src) or nil
end

-- A client asks to open a stash (inventories that open on the server): only a registered one, only with the job it
-- is locked to, and never a server-only one (its resource opens it through openStashForPlayer after its own check).
RegisterNetEvent("te_bridge:openStash", function(name)
    local src = source
    local stash = type(name) == "string" and stashes[name]
    if not stash then return end
    if stash.serverOnly then return Inventory_refuseClientOpen(src, name) end
    if not Inventory_stashAllows(stash, Framework.call("getJob", src)) then return end
    call("openStashFor", false, src, stash, stashOwner(stash, src))
end)

--- Item hook of the inventory (ox_inventory: createItem, swapItems, openInventory …). → id | nil
--- The hook is removed when the calling resource stops.
exports("registerInventoryHook", function(event, fn)
    local provider = Integrations.get("inventory")
    if not provider or not provider.registerHook or not provider.removeHook then return nil end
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

--- { { slot, name, label, count, weight = of the stack, metadata } } of a player or a stash (the keys are not the
--- slots); {} = empty, false plus a reason when it cannot be read ("not_supported", "unknown_stash", "open" …).
exports("getInventoryItems", function(inventory)
    local src = playerId(inventory)
    if src then
        local items = call("getInventoryItems", nil, src)
        if type(items) ~= "table" then return false, "not_supported" end
        return items
    end
    return contents("getInventoryItems", inventory)
end)

--- Drops a loaded inventory (id as the inventory names it) from memory; false without the function.
exports("unloadInventory", function(id)
    if type(id) ~= "string" or id == "" then return false end
    return call("unloadInventory", false, id) == true
end)

exports("setItemMetadata", function(inventory, slot, metadata)
    return call("setItemMetadata", false, inventory, slot, metadata)
end)

-- Stash contents under their own names: like addItem/removeItem with a stash.

local function stashName(name) return type(name) == "string" and name ~= "" and name or nil end

exports("addStashItem", function(name, item, amount, metadata)
    amount = count(amount)
    if not amount then return false, "invalid amount" end
    return contents("addStashItem", name, item, amount, metadata)
end)

exports("removeStashItem", function(name, item, amount, metadata, slot)
    amount = count(amount)
    if not amount then return false, "invalid amount" end
    return contents("removeStashItem", name, item, amount, metadata, slot)
end)

--- Changes the slots of a stash that is loaded already (registerStash alone does not).
exports("setStashSlots", function(name, slots)
    name, slots = stashName(name), count(slots)
    if not name or not slots then return false end
    if stashes[name] then stashes[name].slots = slots end
    return call("setStashSlots", false, name, slots) == true
end)

--- stash = { label, slots, maxWeight, items = { { item, amount }, … } } → name of the stash | false, reason. It lives in
--- memory until unloadInventory or a restart of the inventory.
exports("createTemporaryStash", function(stash)
    if type(stash) ~= "table" then return false, "invalid stash" end
    if not features().contents then return false, unsupported() end
    local name = call("createTemporaryStash", nil, {
        label = tostring(stash.label or ""), slots = count(stash.slots) or 10,
        maxWeight = count(stash.maxWeight) or 100000, items = type(stash.items) == "table" and stash.items or {},
    })
    return name or false, not name and "refused" or nil
end)

--- Opens a stash for a player from the server (no job check: the caller checked).
exports("openStashForPlayer", function(src, name)
    src, name = tonumber(src), stashName(name)
    if not src or not name then return false end
    local provider = Integrations.get("inventory")
    local stash = stashes[name]
    if stash and stash.serverOnly then Inventory_pass.grant(src, name) end
    if provider and provider.forceOpenStash then return call("forceOpenStash", false, src, name) == true end
    if not stash or not provider or not provider.openStashFor then return false end
    return call("openStashFor", false, src, stash, stashOwner(stash, src)) == true
end)

-- For a provider without closeStashFor: the client closes what is open (client half in integrations/areas/inventory.lua).
local CLOSE_EVENT = "te_bridge:closeInventory"

--- Closes a stash for a player who has it open, after he lost the right to it: the inventory itself asks only when it is
--- opened. → true when he has no access to it any more, false when his client was only asked to close it.
exports("closeStashForPlayer", function(src, target)
    src = tonumber(src)
    local id = stashId(target)
    if not src or not id then return false end
    local provider = Integrations.get("inventory")
    if provider and provider.closeStashFor then return call("closeStashFor", false, src, id) == true end
    TriggerClientEvent(CLOSE_EVENT, src)
    return false
end)

--- The inventory's own definition of an item (ox_inventory: degrade, weight …), else its entry in the item list
--- ({ label, weight, stack, image }); nil when unknown.
exports("getItemDefinition", function(name)
    return Inventory_definition(name,
        function(n) return call("getItemDefinition", nil, n) end,
        function() return call("getItems", nil) end)
end)
