-- removeMoney and removeItem of te_bridge take only what is there, on ESX, QBCore and Qbox, with the real adapters and
-- player objects that behave like the frameworks: ESX lets an account go below zero and answers nothing, QBCore lets the
-- bank go below zero. Start from the repository root: lua5.3 src/test/lua/bridge_funds_test.lua

local failures = 0
local function check(ok, what)
    io.write((ok and "ok   " or "FAIL ") .. what .. "\n")
    if not ok then failures = failures + 1 end
end

local exported, adapters, active = {}, {}, nil
IsDuplicityVersion = function() return true end
AddEventHandler = function() end
RegisterNetEvent = function() end
GetGameTimer = function() return 0 end
GetResourceState = function() return "started" end
GetInvokingResource = function() return "te_jobs" end
consolePrint = function() end
local qbPlayers, esxPlayers = {}, {}
exports = setmetatable({}, {
    __call = function(_, name, fn) exported[name] = fn end,
    __index = function(_, resource)
        return setmetatable({}, { __index = function(_, name)
            return function(_, ...)
                if resource == "qbx_core" and name == "GetPlayer" then return qbPlayers[...] end
                error(("No such export %s in resource %s"):format(name, resource), 0)
            end
        end })
    end,
})
FrameworkObject = { get = function(kind)
    if kind == "esx" then return { GetPlayerFromId = function(src) return esxPlayers[src] end } end
    return { Functions = { GetPlayer = function(src) return qbPlayers[src] end }, Shared = {} }
end, watch = function() end, reset = function() end }
CharacterKey = { slot = function() return 1 end }
JobRemap = { cases = function() end }
Db = { await = function() return nil end }
Framework = {
    register = function(adapter) adapters[adapter.name] = adapter end,
    isActive = function() return true end,
    get = function() return active end,
    call = function(fn, ...) return active and active[fn] and active[fn](...) or nil end,
    characterLoaded = function() end, characterUnloaded = function() end, jobChanged = function() end,
}

dofile("te_bridge/server/framework/esx.lua")
dofile("te_bridge/server/framework/qb.lua")
dofile("te_bridge/server/framework/qbox.lua")
dofile("te_bridge/server/api/players.lua")

--- es_extended: removeAccountMoney takes any amount and returns nothing, removeInventoryItem refuses silently.
local function esxPlayer(money, items, broken)
    local accounts = { money = money.cash, bank = money.bank, black_money = money.black }
    return {
        identifier = "char1:abc",
        getAccount = function(name) return accounts[name] and { money = accounts[name] } or nil end,
        removeAccountMoney = function(name, amount) if not broken then accounts[name] = accounts[name] - amount end end,
        addAccountMoney = function(name, amount) accounts[name] = accounts[name] + amount end,
        getInventoryItem = function(name) return { count = items[name] or 0 } end,
        removeInventoryItem = function(name, count)
            if broken or (items[name] or 0) < count then return end
            items[name] = items[name] - count
        end,
    }
end

--- qb-core: RemoveMoney refuses cash below zero, lets the bank go below zero.
local function qbPlayer(money)
    local p = { PlayerData = { citizenid = "CIT1", money = { cash = money.cash, bank = money.bank } } }
    p.Functions = {
        RemoveMoney = function(account, amount)
            if account == "cash" and p.PlayerData.money.cash < amount then return false end
            p.PlayerData.money[account] = p.PlayerData.money[account] - amount
            return true
        end,
        AddMoney = function(account, amount) p.PlayerData.money[account] = p.PlayerData.money[account] + amount return true end,
    }
    return p
end

local B = exported

-- ---- ESX ----
active = adapters.esx
local items = { lockpick = 2 }
esxPlayers[1] = esxPlayer({ cash = 100, bank = 50, black = 10 }, items)
for _, account in ipairs({ "cash", "bank", "black" }) do
    local balance = B.getMoney(1)[account]
    local ok, reason = B.removeMoney(1, account, balance + 1, "deposit")
    check(ok == false and reason == "not enough money" and B.getMoney(1)[account] == balance,
        "esx " .. account .. ": more than the balance is refused, nothing taken")
    check(B.removeMoney(1, account, balance, "deposit") == true and B.getMoney(1)[account] == 0,
        "esx " .. account .. ": the whole balance can be paid")
    check(B.removeMoney(1, account, 1) == false and B.getMoney(1)[account] == 0,
        "esx " .. account .. ": a second call on the same money is refused")
end
check(B.removeMoney(1, "money", 0) == true, "esx: the ESX name of an account and zero still work")
check(select(2, B.removeMoney(2, "cash", 1)) == "character not loaded", "esx: a player without character is refused")
esxPlayers[3] = esxPlayer({ cash = 100, bank = 0, black = 0 }, {}, true)
check(B.removeMoney(3, "cash", 10) == false and B.getMoney(3).cash == 100, "esx: a framework that took nothing is no success")
local ok, reason

local inventory = adapters.esx.inventory
ok, reason = inventory.removeItem(1, "lockpick", 3)
check(ok == false and reason == "not enough items" and items.lockpick == 2, "esx items: more than carried is refused")
check(inventory.removeItem(1, "lockpick", 2) == true and items.lockpick == 0, "esx items: what is carried is removed")
check(inventory.removeItem(1, "lockpick", 1) == false, "esx items: a second removal of the same pieces is refused")
esxPlayers[3] = esxPlayer({ cash = 0, bank = 0, black = 0 }, { lockpick = 5 }, true)
check(inventory.removeItem(3, "lockpick", 1) == false, "esx items: an inventory that removed nothing is no success")

-- ---- QBCore and Qbox ----
for _, name in ipairs({ "qbcore", "qbox" }) do
    active = adapters[name]
    qbPlayers[1] = qbPlayer({ cash = 20, bank = 50 })
    ok, reason = B.removeMoney(1, "bank", 80, "deposit")
    check(ok == false and reason == "not enough money" and B.getMoney(1).bank == 50,
        name .. " bank: no debit below zero")
    check(B.removeMoney(1, "bank", 50) == true and B.getMoney(1).bank == 0, name .. " bank: the balance can be paid")
    check(B.removeMoney(1, "cash", 21) == false and B.removeMoney(1, "cash", 20) == true, name .. " cash: as much as there is")
    check(select(2, B.removeMoney(1, "black", 1)) == "unknown account", name .. ": no black money account")
end

-- ---- the framework reports the change by its own event while the call runs ----
do
    active = adapters.qbcore
    local seen
    local player = qbPlayer({ cash = 20, bank = 50 })
    local add = player.Functions.AddMoney
    player.Functions.AddMoney = function(...) seen = MoneyCaller and (MoneyCaller.source .. MoneyCaller.resource) return add(...) end
    qbPlayers[1] = player
    check(B.addMoney(1, "bank", 5, "x") == true and seen == "1te_jobs" and MoneyCaller == nil,
        "the event can name the script behind the change, only during the call")
    local why
    player.Functions.AddMoney = function(account, amount, reason) why = reason return add(account, amount, reason) end
    B.addMoney(1, "bank", 5)
    local bare = why
    B.addMoney(1, "bank", 5, "Creator code reward")
    check(bare == "te_jobs" and why == "Creator code reward", "a change without a reason names the script that asked: " .. tostring(bare))
end

-- ---- QBCore items without an inventory te_bridge knows: several stacks of one item ----
--- `slots` = { [slot] = { amount, info } }. GetPlayer hands out a copy, as across resources. mode: nil = an inventory that
--- takes from one stack only when no slot is named, "all" = over every stack, "liar" = says yes and takes nothing,
--- "part" = takes the first stack and says no, "stuck" = never gives slot 3.
local function qbCarrier(slots, mode)
    local state = { slots = slots, calls = 0 }
    local function take(slot, amount)
        slots[slot].amount = slots[slot].amount - amount
        if slots[slot].amount == 0 then slots[slot] = nil end
        return true
    end
    local functions = {
        RemoveItem = function(_, amount, slot)
            state.calls = state.calls + 1
            if mode == "liar" then return true end
            if slot then
                if mode == "stuck" and slot == 3 or not slots[slot] or slots[slot].amount < amount then return false end
                return take(slot, amount)
            end
            if mode == "part" then take(1, slots[1].amount) return false end
            for n = 1, 9 do
                if slots[n] and mode == "all" then
                    local piece = math.min(amount, slots[n].amount)
                    take(n, piece)
                    amount = amount - piece
                    if amount == 0 then return true end
                elseif slots[n] and slots[n].amount >= amount then
                    return take(n, amount)
                end
            end
            return false
        end,
        AddItem = function(_, amount, slot, info)
            slots[slot] = slots[slot] or { amount = 0, info = info }
            slots[slot].amount = slots[slot].amount + amount
            return true
        end,
    }
    state.player = function()
        local copy = {}
        for slot, s in pairs(slots) do copy[slot] = { name = "iron", slot = slot, amount = s.amount, info = s.info } end
        return { PlayerData = { citizenid = "CIT1", items = copy }, Functions = functions }
    end
    return state
end

active = adapters.qbcore
local qbItems = adapters.qbcore.inventory
local realGet = FrameworkObject.get
local carrier
FrameworkObject.get = function() return { Functions = { GetPlayer = function(src) return src == 1 and carrier.player() or nil end }, Shared = {} } end
local function twoStacks(mode)
    carrier = qbCarrier({ [1] = { amount = 3, info = { q = 1 } }, [3] = { amount = 3, info = { q = 2 } } }, mode)
end

for _, mode in ipairs({ "one stack", "all", "part" }) do
    twoStacks(mode)
    check(qbItems.getItemCount(1, "iron") == 6 and qbItems.getItemCount(1, "IRON") == 6, "qb items, " .. mode .. ": two stacks count together")
    check(qbItems.removeItem(1, "iron", 5) == true and qbItems.getItemCount(1, "iron") == 1, "qb items, " .. mode .. ": two stacks of 3 pay for 5")
    ok, reason = qbItems.removeItem(1, "iron", 2)
    check(ok == false and reason == "not enough items" and qbItems.getItemCount(1, "iron") == 1,
        "qb items, " .. mode .. ": more than carried is refused, nothing taken")
end
twoStacks("one stack")
check(qbItems.removeItem(1, "iron", 2) == true and carrier.calls == 1, "qb items: one stack is enough, one call")
for _, mode in ipairs({ "stuck", "liar" }) do
    twoStacks(mode)
    check(qbItems.removeItem(1, "iron", 5) == false and carrier.slots[1].amount == 3 and carrier.slots[1].info.q == 1
        and carrier.slots[3].amount == 3 and carrier.slots[3].info.q == 2, "qb items, " .. mode .. ": refused as a whole, the stacks as before")
end
check(carrier.calls == 1, "qb items, liar: not asked a second time")
check(select(2, qbItems.removeItem(2, "iron", 1)) == "character not loaded" and qbItems.getItemCount(2, "iron") == 0,
    "qb items: a player without character has nothing")
FrameworkObject.get = realGet

io.write(failures == 0 and "all passed\n" or (failures .. " failed\n"))
os.exit(failures == 0 and 0 or 1)
