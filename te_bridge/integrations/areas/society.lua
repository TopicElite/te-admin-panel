-- Business accounts of jobs (server): the money of a company or faction, apart from its members.
--   addSocietyMoney(job, amount) → true when booked
--   removeSocietyMoney(job, amount) → true when the account had enough and it was booked
--   getSocietyMoney(job) → balance, nil when unknown
-- A provider gets (job, amount) / (job); a banking script of your own can stand in with export:/event:
-- for adding. Without a script nothing is booked (false / nil): the caller tells the player.

Integrations.area("society", {
    side = "server",
    required = { "add" },
    optional = { "remove", "get" },
    custom = "add",
})

--- The amount as providers get it, nil when it is not a positive whole number. Global for the tests.
function Society_amount(amount)
    amount = math.tointeger(tonumber(amount))
    return amount and amount > 0 and amount or nil
end

Integrations.provide("society", {
    id = "Renewed-Banking",
    resources = { "Renewed-Banking" },
    add = function(job, amount) return exports["Renewed-Banking"]:addAccountMoney(job, amount) ~= false end,
    remove = function(job, amount) return exports["Renewed-Banking"]:removeAccountMoney(job, amount) == true end,
    get = function(job) return tonumber(exports["Renewed-Banking"]:getAccountMoney(job)) end,
})

Integrations.provide("society", {
    id = "qb-management",
    resources = { "qb-management" },
    add = function(job, amount) return exports["qb-management"]:AddMoney(job, amount) ~= false end,
    remove = function(job, amount) return exports["qb-management"]:RemoveMoney(job, amount) == true end,
    get = function(job) return tonumber(exports["qb-management"]:GetAccount(job)) end,
})

--- esx_addonaccount keeps the account of a job as shared account "society_<job>".
local function sharedAccount(job)
    local p = promise.new()
    TriggerEvent("esx_addonaccount:getSharedAccount", "society_" .. job, function(account) p:resolve(account or false) end)
    SetTimeout(2000, function() p:resolve(false) end)
    return Citizen.Await(p) or nil
end

Integrations.provide("society", {
    id = "esx_addonaccount",
    resources = { "esx_addonaccount" },
    add = function(job, amount)
        local account = sharedAccount(job)
        if not account then return false end
        account.addMoney(amount)
        return true
    end,
    remove = function(job, amount)
        local account = sharedAccount(job)
        if not account or (tonumber(account.money) or 0) < amount then return false end
        account.removeMoney(amount)
        return true
    end,
    get = function(job)
        local account = sharedAccount(job)
        return account and tonumber(account.money) or nil
    end,
})

if Integrations.IS_SERVER then
    exports("addSocietyMoney", function(job, amount)
        amount = Society_amount(amount)
        if type(job) ~= "string" or job == "" or not amount then return false end
        local ok, booked = Integrations.call("society", "add", job, amount)
        return ok and booked ~= false
    end)
    exports("removeSocietyMoney", function(job, amount)
        amount = Society_amount(amount)
        if type(job) ~= "string" or job == "" or not amount then return false end
        local ok, booked = Integrations.call("society", "remove", job, amount)
        return ok and booked == true
    end)
    exports("getSocietyMoney", function(job)
        if type(job) ~= "string" or job == "" then return nil end
        local ok, balance = Integrations.call("society", "get", job)
        return ok and tonumber(balance) or nil
    end)
end
