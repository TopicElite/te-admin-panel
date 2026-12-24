-- Banking (server): the bank account of a character, transfers, its history and the PIN of a banking script,
-- plus the money flow: te_bridge watches bookings of player money and hands each one to other scripts as the
-- local server event te_bridge:transaction(entry) (te_economy writes its money flow statistics from it).
-- Business accounts are the area "society", invoices the area "billing".
--
-- The personal account is the framework's bank money in every case: the built-in banking scripts keep no
-- balance of their own. What a script adds is optional and asked with getBankingFeatures():
--   accountNumber  the number other players transfer to (Renewed-Banking, qb-banking: the citizen id)
--   transactions   the history of the account (Renewed-Banking, okokBanking)
--   pin            check and set a PIN (te_banking; a provider in custom/ can as well)
-- Transfers always work while a framework runs: te_bridge moves the bank money (the receiver must be online)
-- and lets the script write both sides into its history (Renewed-Banking, qb-banking, esx_banking).
--
-- Exports (server):
--   getBankingFeatures() → { provider, accounts, accountNumber, transfer, transactions, pin,
--                            invoices = { provider, create, list, pay } }
--   getBankAccounts(src) → { { id, number?, type = "personal", label, balance } } or nil without a character
--   getBankAccountNumber(src) → string or nil
--   findBankAccount(number) → server id of the online owner of an account number, or nil
--   bankTransfer(src, target, amount, reason?) → true or false, reason
--       target = server id (number) or account number (string); reason codes: amount, self, offline, funds,
--       failed, no_character, no_framework
--   getBankTransactions(src, limit?) → { { id, direction = in|out, amount, reason, counterpart?, time } } or nil
--       when the script keeps no history (time = epoch seconds)
--   checkBankPin(src, pin) → "ok" | "wrong" | "default" (still the start PIN) | "locked" | nil (no PIN)
--   setBankPin(src, pin) → true | false
--
-- Money flow: entry = { source, character, job, account = cash|bank|black, direction = in|out, amount, reason,
--   resource, staff = true|nil, at = os.time() }. Where the bookings come from follows the provider:
--   "qb-core"  the money events of QBCore/Qbox (QBCore:Server:OnMoneyChange), every add/remove of cash and bank
--   "esx"      the money events of ESX Legacy (esx:addAccountMoney / esx:removeAccountMoney)
--   "events"   only what a banking script reports with the export reportTransaction(data)
--   fallback "bridge": only the money changes made through te_bridge's own addMoney/removeMoney/setMoney
--   a banking script (Renewed-Banking, qb-banking, okokBanking, esx_banking) observes the events of the
--   framework it runs on. Exactly one source counts, so a booking is never counted twice.
-- Under "auto" te_banking is found when it runs, otherwise only "qb-core", by the resource qb-core (Qbox provides that name as well); ESX and
-- every banking script stay on the fallback "bridge" until the setting names them (esx, Renewed-Banking …),
-- because they would count every money change of the framework.
-- reportTransaction(data): data = { source (server id), account, direction = "in" | "out" (or a signed
--   amount), amount, reason?, resource? (default: the calling resource), staff? } → true when taken.

Integrations.area("banking", {
    side = "server",
    optional = { "accounts", "accountNumber", "findAccount", "transfer", "record", "transactions", "checkPin", "setPin" },
    fallback = "bridge",
})

--- The origin of bookings of a script that rides on the framework's money: ESX events or QBCore events.
local function frameworkOrigin()
    local adapter = Framework and Framework.get()
    return adapter and adapter.name == "esx" and "esx" or "qb-core"
end

local function characterId(src)
    local character = Framework.call("getCharacter", src)
    return character and character.id or nil
end

--- The online player of a citizen id; Renewed-Banking and qb-banking take it upper case.
local function sourceOfCharacter(id)
    if type(id) ~= "string" or id == "" then return nil end
    return Framework.call("getSourceByCharacterId", id) or Framework.call("getSourceByCharacterId", id:upper())
end

--- A text cut to `length`, nil when empty. Global for the tests.
function Banking_text(value, length)
    return type(value) == "string" and value ~= "" and value:sub(1, length) or nil
end

--- One history entry as the facade hands it out, nil when it is none. Global for the tests.
function Banking_entry(raw)
    if type(raw) ~= "table" then return nil end
    local amount = tonumber(raw.amount)
    if not amount then return nil end
    local direction = raw.direction
    if direction ~= "in" and direction ~= "out" then direction = amount < 0 and "out" or "in" end
    local time = tonumber(raw.time)
    if time and time > 100000000000 then time = math.floor(time / 1000) end  -- milliseconds
    return {
        id = raw.id ~= nil and tostring(raw.id) or nil,
        direction = direction,
        amount = math.abs(amount),
        reason = Banking_text(raw.reason, 100) or "",
        counterpart = Banking_text(raw.counterpart, 100),
        time = time and math.floor(time) or nil,
    }
end

Integrations.provide("banking", { id = "bridge" })
Integrations.provide("banking", { id = "events" })
Integrations.provide("banking", { id = "qb-core", resources = { "qb-core", "qbx_core" }, autoResources = { "qb-core" } })
Integrations.provide("banking", { id = "esx", resources = { "es_extended" }, autoResources = {} })

-- te_banking: its own accounts with account numbers, history, PIN and transfers to any account number (also to
-- offline owners). The personal account stays the framework's bank money, so it observes the framework's events.
Integrations.provide("banking", {
    id = "te_banking",
    resources = { "te_banking" },
    priority = 10,
    observes = frameworkOrigin,
    accounts = function(src) return exports.te_banking:ProviderAccounts(src) end,
    accountNumber = function(src) return exports.te_banking:ProviderAccountNumber(src) end,
    findAccount = function(number) return exports.te_banking:FindAccount(number) end,
    transfer = function(src, target, amount, reason)
        local result = exports.te_banking:ProviderTransfer(src, target, amount, reason)
        if type(result) ~= "table" then return false, "failed" end
        return result.ok == true, result.error
    end,
    transactions = function(src, limit) return exports.te_banking:ProviderTransactions(src, limit) end,
    checkPin = function(src, pin) return exports.te_banking:CheckPin(src, pin) end,
    setPin = function(src, pin) return exports.te_banking:SetPin(src, pin) == true end,
})

-- Renewed-Banking (QBCore, Qbox, ESX): history per citizen id (exports getAccountTransactions/handleTransaction),
-- transfers to the citizen id of an online player like its own app.
Integrations.provide("banking", {
    id = "Renewed-Banking",
    resources = { "Renewed-Banking" },
    autoResources = {},
    priority = 50,
    observes = frameworkOrigin,
    accountNumber = function(src) return characterId(src) end,
    findAccount = sourceOfCharacter,
    record = function(from, to, amount, reason)
        local fromChar, toChar = Framework.call("getCharacter", from), Framework.call("getCharacter", to)
        if not fromChar or not toChar then return false end
        local fromId, toId = fromChar.id, toChar.id
        local fromName, toName = fromChar.name or fromId, toChar.name or toId
        local bank = exports["Renewed-Banking"]
        bank:handleTransaction(fromId, "Bank transfer", amount, reason or "", fromName, toName, "withdraw")
        bank:handleTransaction(toId, "Bank transfer", amount, reason or "", fromName, toName, "deposit")
        return true
    end,
    transactions = function(src, limit)
        local list = exports["Renewed-Banking"]:getAccountTransactions(characterId(src))
        if type(list) ~= "table" then return {} end
        local out = {}
        for _, t in ipairs(list) do
            if #out >= limit then break end
            local incoming = t.trans_type == "deposit"
            out[#out + 1] = {
                id = t.trans_id, direction = incoming and "in" or "out", amount = t.amount,
                reason = Banking_text(t.message, 100) or t.title, time = t.time,
                counterpart = incoming and t.issuer or t.receiver,
            }
        end
        return out
    end,
})

-- qb-banking (QBCore): personal money is qb-core's bank money, account number = citizen id; it has no export
-- that reads the statements, so only the transfer is written into them.
Integrations.provide("banking", {
    id = "qb-banking",
    resources = { "qb-banking" },
    autoResources = {},
    priority = 60,
    observes = "qb-core",
    accountNumber = function(src) return characterId(src) end,
    findAccount = sourceOfCharacter,
    record = function(from, to, amount, reason)
        local text = (reason or "Bank transfer"):sub(1, 50)
        local bank = exports["qb-banking"]
        bank:CreateBankStatement(from, "checking", amount, text, "withdraw", "player")
        bank:CreateBankStatement(to, "checking", amount, text, "deposit", "player")
        return true
    end,
})

-- okokBanking (QBCore, ESX): only the history is read (export GetPlayerTransactions); its IBAN and PIN have no
-- documented export. Field names follow the table of okokBanking (value, type, sender/receiver).
Integrations.provide("banking", {
    id = "okokBanking",
    resources = { "okokBanking" },
    autoResources = {},
    priority = 70,
    observes = frameworkOrigin,
    transactions = function(src, limit)
        local own = characterId(src)
        local list = exports.okokBanking:GetPlayerTransactions(own, limit)
        if type(list) ~= "table" then return {} end
        local out = {}
        for _, t in ipairs(list) do
            local incoming = t.type == "deposit"
            if t.receiver_identifier ~= nil then incoming = t.receiver_identifier == own end
            out[#out + 1] = {
                id = t.id, direction = incoming and "in" or "out", amount = t.value or t.amount,
                reason = t.reason or t.type, time = t.date or t.time,
                counterpart = incoming and t.sender_name or t.receiver_name,
            }
        end
        return out
    end,
})

-- esx_banking (ESX): writes both sides of a transfer into its history (export logTransaction); the history and
-- the PIN have no server export.
Integrations.provide("banking", {
    id = "esx_banking",
    resources = { "esx_banking" },
    autoResources = {},
    priority = 60,
    observes = "esx",
    record = function(from, to, amount, reason)
        local label = reason or "Bank transfer"
        exports.esx_banking:logTransaction(from, label, "TRANSFER", amount)
        exports.esx_banking:logTransaction(to, label, "TRANSFER_RECEIVE", amount)
        return true
    end,
})

local ACCOUNTS = { cash = "cash", money = "cash", bank = "bank", black = "black", black_money = "black" }

--- The entry as other scripts get it, nil when it is not a booking. Global for the tests.
function Banking_clean(data)
    if type(data) ~= "table" then return nil end
    local account = ACCOUNTS[tostring(data.account or "")]
    local amount = math.tointeger(tonumber(data.amount))
    if not account or not amount or amount == 0 then return nil end
    local direction = data.direction
    if direction ~= "in" and direction ~= "out" then direction = amount > 0 and "in" or "out" end
    amount = math.abs(amount)
    return {
        source = tonumber(data.source),
        -- an offline booking has no player, only the character
        character = Banking_text(data.characterId, 64),
        account = account,
        direction = direction,
        amount = amount,
        reason = Banking_text(data.reason, 96) or "unknown",
        resource = Banking_text(data.resource, 64) or "unknown",
        staff = data.staff == true or nil,
    }
end

--- The whole amount of a transfer, nil when it is not a positive whole number. Global for the tests.
function Banking_amount(amount)
    amount = math.tointeger(tonumber(amount))
    return amount and amount > 0 and amount or nil
end

if not Integrations.IS_SERVER then return end

Banking = {}

--- Which origin of bookings counts with the provider (its id unless it observes the framework).
local function origin(provider)
    local observes = provider.observes
    if type(observes) == "function" then observes = observes() end
    return observes or provider.id
end

--- A booking seen by `from` (bridge, events, qb-core, esx); counts only when that is the chosen source.
function Banking.report(from, data)
    local provider = Integrations.get("banking")
    if not provider or origin(provider) ~= from then return false end
    local entry = Banking_clean(data)
    if not entry then return false end
    if entry.source then
        entry.character = characterId(entry.source)
        local job = Framework.call("getJob", entry.source)
        entry.job = job and job.name or nil
    end
    entry.at = os.time()
    TriggerEvent("te_bridge:transaction", entry)
    return true
end

--- Whether the chosen provider has fn.
local function has(fn)
    local provider = Integrations.get("banking")
    return provider ~= nil and type(provider[fn]) == "function"
end

local function bankBalance(src)
    local money = BridgeMoney and BridgeMoney.get(src)
    return money and tonumber(money.bank) or nil
end

--- What the chosen scripts can do; apps show only these parts.
function Banking.features()
    local provider = Integrations.get("banking")
    local billing = Integrations.get("billing")
    local function bill(fn) return billing ~= nil and type(billing[fn]) == "function" end
    local framework = Framework.get() ~= nil
    return {
        provider = provider and provider.id or nil,
        accounts = framework or has("accounts"),
        accountNumber = has("accountNumber"),
        transfer = framework or has("transfer"),
        transactions = has("transactions"),
        pin = has("checkPin") and has("setPin"),
        invoices = { provider = billing and billing.id or nil, create = bill("create"), list = bill("list"), pay = bill("pay") },
    }
end

function Banking.accounts(src)
    src = tonumber(src)
    if not src then return nil end
    if has("accounts") then
        local ok, list = Integrations.call("banking", "accounts", src)
        if ok and type(list) == "table" then return list end
    end
    local character = Framework.call("getCharacter", src)
    local balance = bankBalance(src)
    if not character or not balance then return nil end
    return { {
        id = "personal",
        number = Banking.accountNumber(src),
        type = "personal",
        label = character.name or "Personal account",
        balance = balance,
    } }
end

function Banking.accountNumber(src)
    if not has("accountNumber") then return nil end
    local ok, number = Integrations.call("banking", "accountNumber", tonumber(src))
    return ok and number ~= nil and tostring(number) or nil
end

--- The online player behind a transfer target: a server id, or an account number the provider knows.
local function targetSource(target)
    if type(target) == "number" then return math.tointeger(target) end
    if type(target) ~= "string" or target == "" then return nil end
    if has("findAccount") then
        local ok, src = Integrations.call("banking", "findAccount", target)
        if ok and tonumber(src) then return tonumber(src) end
    end
    return nil
end

function Banking.transfer(src, target, amount, reason)
    src = tonumber(src)
    amount = Banking_amount(amount)
    reason = Banking_text(reason, 100)
    if not amount then return false, "amount" end
    if not Framework.get() and not has("transfer") then return false, "no_framework" end
    if not src or not characterId(src) then return false, "no_character" end
    if has("transfer") then
        local ok, done, why = Integrations.call("banking", "transfer", src, target, amount, reason)
        if ok then return done == true, done ~= true and (why or "failed") or nil end
        return false, "failed"
    end
    local to = targetSource(target)
    if not to or not characterId(to) then return false, "offline" end
    if to == src then return false, "self" end
    if (bankBalance(src) or 0) < amount then return false, "funds" end
    local text = reason or "Bank transfer"
    if not BridgeMoney.remove(src, "bank", amount, text) then return false, "funds" end
    if not BridgeMoney.add(to, "bank", amount, text) then
        BridgeMoney.add(src, "bank", amount, "Bank transfer refund")
        return false, "failed"
    end
    if has("record") then Integrations.call("banking", "record", src, to, amount, reason) end
    return true
end

function Banking.transactions(src, limit)
    src = tonumber(src)
    if not src or not has("transactions") or not characterId(src) then return nil end
    limit = math.max(1, math.min(200, math.tointeger(tonumber(limit)) or 50))
    local ok, list = Integrations.call("banking", "transactions", src, limit)
    if not ok or type(list) ~= "table" then return nil end
    local out = {}
    for _, raw in ipairs(list) do
        local entry = Banking_entry(raw)
        if entry then out[#out + 1] = entry end
        if #out >= limit then break end
    end
    return out
end

local PIN_STATES = { ok = true, wrong = true, default = true, locked = true }

function Banking.checkPin(src, pin)
    if not has("checkPin") or type(pin) ~= "string" then return nil end
    local ok, state = Integrations.call("banking", "checkPin", tonumber(src), pin)
    return ok and PIN_STATES[state] and state or nil
end

function Banking.setPin(src, pin)
    if not has("setPin") or type(pin) ~= "string" or pin == "" then return false end
    local ok, done = Integrations.call("banking", "setPin", tonumber(src), pin)
    return ok and done == true
end

exports("getBankingFeatures", Banking.features)
exports("getBankAccounts", Banking.accounts)
exports("getBankAccountNumber", Banking.accountNumber)
exports("findBankAccount", function(number) return type(number) == "string" and targetSource(number) or nil end)
exports("bankTransfer", Banking.transfer)
exports("getBankTransactions", Banking.transactions)
exports("checkBankPin", Banking.checkPin)
exports("setBankPin", Banking.setPin)

exports("reportTransaction", function(data)
    if type(data) ~= "table" then return false end
    local copy = {}
    for k, v in pairs(data) do copy[k] = v end
    copy.resource = copy.resource or GetInvokingResource()
    return Banking.report("events", copy)
end)

--- Which script is behind a money event of the framework: known when the change came through te_bridge
--- (server/api/players.lua), otherwise only the framework itself.
local function originOf(src, framework)
    return MoneyCaller and MoneyCaller.source == src and MoneyCaller.resource or framework
end

-- QBCore/Qbox: Player.Functions.AddMoney/RemoveMoney fire this with (src, moneytype, amount, action, reason)
AddEventHandler("QBCore:Server:OnMoneyChange", function(src, moneyType, amount, action, reason)
    if action ~= "add" and action ~= "remove" then return end
    Banking.report("qb-core", {
        source = src, account = moneyType, amount = amount, direction = action == "add" and "in" or "out",
        reason = reason, resource = originOf(src, "qb-core"),
    })
end)

-- ESX Legacy: xPlayer.addAccountMoney/removeAccountMoney fire these with (src, account, amount, reason)
AddEventHandler("esx:addAccountMoney", function(src, account, amount, reason)
    Banking.report("esx", { source = src, account = account, amount = amount, direction = "in", reason = reason,
        resource = originOf(src, "es_extended") })
end)
AddEventHandler("esx:removeAccountMoney", function(src, account, amount, reason)
    Banking.report("esx", { source = src, account = account, amount = amount, direction = "out", reason = reason,
        resource = originOf(src, "es_extended") })
end)
