-- Item catalog of the inventory (te_bridge getItems: ox_inventory, qb-inventory, framework): the list of the item
-- picker and the name check of giveitem/deleteitem/giveitemself. Kept for CATALOG_TTL seconds, so the whole item
-- list does not cross the export boundary every time the window opens.

MenuItems = {}

local CATALOG_TTL      = 600
local MAX_NAME_LENGTH  = 60
local LATENT_BYTES_SEC = 500000

local defs, defsAt = nil, 0
local catalog, catalogAt = nil, 0

--- { [name] = { label, weight, stack, image } } or nil when the inventory does not answer.
function MenuItems.definitions()
    local now = os.time()
    if defs and (now - defsAt) < CATALOG_TTL then return defs end
    local ok, result = pcall(function() return Bridge:getItems() end)
    if not ok or type(result) ~= 'table' then return nil end
    defs, defsAt = result, now
    return defs
end

--- (reachable, itemDef). reachable = false: the inventory did not answer, which is not the same as an unknown name
--- and gets its own message. A brand-new item (items from the database, QBCore live) is missing from the cached
--- catalog: then it is loaded once more.
function MenuItems.lookup(name)
    if type(name) ~= 'string' or name == '' then return true, nil end
    local all = MenuItems.definitions()
    if not all then return false, nil end
    if all[name] == nil and defsAt > 0 then
        defsAt = 0
        all = MenuItems.definitions()
        if not all then return false, nil end
    end
    return true, all[name]
end

local function catalogEntry(name, def)
    return {
        name   = name,
        label  = tostring(def.label or name),
        weight = tonumber(def.weight) or 0,
        stack  = def.stack ~= false,
        image  = type(def.image) == 'string' and def.image or nil,   -- address of the inventory (nui://…)
    }
end

local function getCatalog()
    local now = os.time()
    if catalog and (now - catalogAt) < CATALOG_TTL then return catalog end
    defsAt = 0
    local all = MenuItems.definitions()
    if not all then return nil end
    local list = {}
    for name, def in pairs(all) do
        if type(name) == 'string' and type(def) == 'table' then list[#list + 1] = catalogEntry(name, def) end
    end
    table.sort(list, function(a, b) return a.label:lower() < b.label:lower() end)
    catalog, catalogAt = list, now
    return list
end

--- Item and amount of a menu payload, the name checked against the catalog: item, count, label. nil on error, the
--- admin then already has the message.
function MenuItems.readPayload(ctx)
    local item  = tostring(ctx.payload.item or ''):sub(1, MAX_NAME_LENGTH)
    local count = math.tointeger(tonumber(ctx.payload.count)) or 0
    if item == '' or count < 1 then return ctx:fail('menu.item_invalid') end
    local reachable, def = MenuItems.lookup(item)
    if not reachable then return ctx:fail('menu.inventory_unavailable') end
    if not def then return ctx:fail('menu.item_unknown', { item = item }) end
    return item, MenuShared.clampCount(count, 1), tostring(def.label or item)
end

local function ownedCounts(inventory)
    local owned = {}
    for _, it in ipairs(inventory) do
        if it and it.name then owned[it.name] = (owned[it.name] or 0) + (tonumber(it.count) or 1) end
    end
    return owned
end

-- Always answered as te_staff:itemListData, also on errors, so the NUI shows a real message instead of waiting for
-- its watchdog. The amounts of the target only go to sessions with `deleteitem`: who may remove must see what is
-- there; `openinventory` is deliberately not needed. The catalog only comes along when the NUI lacks it.
RegisterNetEvent('te_staff:requestItemList', function(token, targetId, withCatalog)
    local src = source
    local session = MenuShared.session(src, token, 'requestItemList')
    if not session then return end
    local function reply(data) TriggerClientEvent('te_staff:itemListData', src, data) end

    if not HasAnyPermission(session, { 'giveitem', 'deleteitem' }) then
        if IsDutyMissing(session, { 'giveitem', 'deleteitem' }) then
            return reply({ error = T('menu.not_on_duty'), noDuty = true })
        end
        return reply({ error = T('menu.items_no_right') })
    end

    local response = {}
    if withCatalog ~= false then
        response.items = getCatalog()
        if not response.items then return reply({ error = T('menu.items_list_failed') }) end
    end

    targetId = targetId ~= nil and math.tointeger(tonumber(targetId)) or nil
    if targetId and HasPermission(session, 'deleteitem') then
        local ok, inventory = pcall(function() return Bridge:getInventory(targetId) end)
        if not ok or type(inventory) ~= 'table' then
            return reply({ error = T('menu.items_inventory_failed'), targetId = targetId })
        end
        response.owned    = ownedCounts(inventory)
        response.targetId = targetId
    end

    if response.items then
        -- the catalog has a few hundred entries: latent, so it does not clog the player's channel
        TriggerLatentClientEvent('te_staff:itemListData', src, LATENT_BYTES_SEC, response)
    else
        reply(response)
    end
end)
