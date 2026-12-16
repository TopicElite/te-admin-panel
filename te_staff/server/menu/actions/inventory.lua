-- Menu actions on inventories and money.

local register = MenuActions.register

register('openinventory', { permission = 'openinventory', target = true, run = function(ctx)
    if GetResourceState('ox_inventory') ~= 'started' then return ctx:fail('menu.inventory_ox_only') end
    exports.ox_inventory:forceOpenInventory(ctx.src, 'player', ctx.targetId)
    ctx:log(ctx.targetId)
end })

-- content through te_bridge (ox_inventory, qb-inventory, framework): { slot, name, label, count, weight, metadata }
register('showinventory', { permission = 'openinventory', target = true, run = function(ctx)
    local ok, items = pcall(function() return Bridge:getInventory(ctx.targetId) end)
    if not ok or type(items) ~= 'table' then return ctx:fail('menu.inventory_load_failed') end
    local defs = MenuItems.definitions() or {}
    for _, item in ipairs(items) do
        local def = defs[item.name]
        item.image = def and type(def.image) == 'string' and def.image or nil
    end
    TriggerClientEvent('te_staff:inventoryData', ctx.src, { targetId = ctx.targetId, items = items })
    ctx:log(ctx.targetId)
end })

register('clearinventory', { permission = 'clearinventory', target = true, run = function(ctx)
    local ok, cleared = pcall(function() return Bridge:clearInventory(ctx.targetId) end)
    if not ok or not cleared then return ctx:fail('menu.inventory_clear_failed') end
    ctx:ok('menu.inventory_cleared')
    ctx:log(ctx.targetId, 'clearinventory')
end })

-- `giveitemself` (quick menu → "Give item (self)") hangs on the same right `giveitem`: a right of its own would need
-- panel code. The log carries the own server ID as target plus `self = true`, so self-service stays visible.
local function giveItem(ctx)
    local isSelf = ctx.action == 'giveitemself'
    local target = isSelf and ctx.src or ctx.targetId
    if not target then return end
    local item, count, label = MenuItems.readPayload(ctx)
    if not item then return end
    local ok, result = pcall(function() return Bridge:addItem(target, item, count) end)
    if not ok then return ctx:fail('menu.inventory_unavailable') end
    if not result then return ctx:fail('menu.item_give_failed', { label = label }) end
    ctx:ok(isSelf and 'menu.item_given_self' or 'menu.item_given', { count = count, label = label })
    ctx:log(target, (isSelf and 'self ' or '') .. item .. ' x' .. count, { item = item, count = count, self = isSelf })
end

register('giveitem',     { permission = 'giveitem', target = true, run = giveItem })
register('giveitemself', { permission = 'giveitem', run = giveItem })

register('deleteitem', { permission = 'deleteitem', target = true, run = function(ctx)
    local item, count, label = MenuItems.readPayload(ctx)
    if not item then return end
    local ok, result = pcall(function() return Bridge:removeItem(ctx.targetId, item, count) end)
    if not ok then return ctx:fail('menu.inventory_unavailable') end
    if not result then return ctx:fail('menu.item_not_enough', { label = label }) end
    ctx:ok('menu.item_removed', { count = count, label = label })
    ctx:log(ctx.targetId, 'remove ' .. item .. ' x' .. count, { item = item, count = count })
end })

-- Money only in whole amounts below this limit. NaN/inf (msgpack float, '1e999') would pass every `== 0`/`< 0` check,
-- and an infinite balance could not be stored any more.
local MONEY_ACCOUNTS = { money = true, bank = true, black_money = true }
local MAX_MONEY      = 1e12

--- amount, account, or nil when invalid
local function readMoney(payload)
    local amount = tonumber(payload.amount)
    if not amount or amount ~= amount or amount >= MAX_MONEY or amount <= -MAX_MONEY then return nil end
    amount = math.tointeger(amount)
    if not amount then return nil end
    local account = tostring(payload.account or 'bank')
    if account == 'cash' then account = 'money' end
    if not MONEY_ACCOUNTS[account] then return nil end
    return amount, account
end

local function frameworkRefusal(ctx, err)
    return ctx:fail('menu.not_possible', { reason = tostring(err or 'Framework') })
end

register('changemoney', { permission = 'changemoney', target = true, run = function(ctx)
    local amount, account = readMoney(ctx.payload)
    if not amount then return ctx:fail('menu.money_invalid') end
    if amount == 0 then return ctx:fail('menu.money_zero') end
    if not ctx:requireCharacter(ctx.targetId) then return end
    local ok, err
    if amount > 0 then ok, err = Bridge:addMoney(ctx.targetId, account, amount)
    else ok, err = Bridge:removeMoney(ctx.targetId, account, math.abs(amount)) end
    if not ok then return frameworkRefusal(ctx, err) end
    local signed = (amount > 0 and '+' or '') .. amount
    ctx:ok(amount > 0 and 'menu.money_given' or 'menu.money_removed', { amount = signed, account = account })
    ctx:log(ctx.targetId, account .. ' ' .. signed, { amount = amount, account = account })
    MenuPlayers.sendMoney(ctx.src, ctx.targetId)
end })

register('setmoney', { permission = 'changemoney', target = true, run = function(ctx)
    local amount, account = readMoney(ctx.payload)
    if not amount then return ctx:fail('menu.money_invalid') end
    if amount < 0 then return ctx:fail('menu.money_negative') end
    if not ctx:requireCharacter(ctx.targetId) then return end
    local ok, err = Bridge:setMoney(ctx.targetId, account, amount)
    if not ok then return frameworkRefusal(ctx, err) end
    ctx:ok('menu.money_set', { amount = amount, account = account })
    ctx:log(ctx.targetId, account .. ' = ' .. amount, { amount = amount, account = account })
    MenuPlayers.sendMoney(ctx.src, ctx.targetId)
end })
