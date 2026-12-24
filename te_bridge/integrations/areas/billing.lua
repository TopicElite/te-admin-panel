-- Invoices (server): a billing script that sends, lists and pays bills of players. Not every script can do
-- everything from the server; getBankingFeatures().invoices tells what the chosen one can.
--
-- Exports (server):
--   createInvoice(data) → invoice id or false
--       data = { target = server id of the payer, sender = server id or nil (the server),
--                society = job name or nil (the money goes to the business account), label, amount }
--   getInvoices(src) → { { id, label, amount, sender?, society?, status = "pending"|"paid", created? } } or nil
--   payInvoice(src, id) → true | false
-- Provider functions: create(data) (required), list(src), pay(src, id). A script of your own can stand in for
-- creating with export:/event: (gets the cleaned data). Without a script nothing is sent (false / nil).

Integrations.area("billing", {
    side = "server",
    required = { "create" },
    optional = { "list", "pay" },
    custom = "create",
})

--- The invoice as providers get it, nil when it is not one. Global for the tests.
function Billing_clean(data)
    if type(data) ~= "table" then return nil end
    local target = math.tointeger(tonumber(data.target))
    local amount = math.tointeger(tonumber(data.amount))
    if not target or not amount or amount <= 0 then return nil end
    local label = type(data.label) == "string" and data.label ~= "" and data.label:sub(1, 80) or "Invoice"
    local society = type(data.society) == "string" and data.society ~= "" and data.society:gsub("^society_", "") or nil
    return {
        target = target,
        sender = math.tointeger(tonumber(data.sender)),
        society = society,
        label = label,
        amount = amount,
    }
end

-- te_banking: sends, lists and pays invoices (due in 7 days; a society invoice goes to the job's business account).
Integrations.provide("billing", {
    id = "te_banking",
    resources = { "te_banking" },
    priority = 10,
    create = function(data) return exports.te_banking:ProviderInvoice(data) end,
    list = function(src) return exports.te_banking:ProviderInvoices(src) end,
    pay = function(src, id) return exports.te_banking:ProviderPayInvoice(src, id) == true end,
})

-- esx_billing (ESX): only sending has a server export (BillPlayer); its list and payment are callbacks of the
-- player's own client. A bill without society and without sender cannot be paid there, so it is refused.
Integrations.provide("billing", {
    id = "esx_billing",
    resources = { "esx_billing" },
    create = function(data)
        local sender
        if data.sender then
            local character = Framework.call("getCharacter", data.sender)
            sender = character and character.id
            if not sender then return false end
        elseif not data.society then
            return false
        end
        local account = data.society and ("society_" .. data.society) or ""
        local id = exports.esx_billing:BillPlayer(data.target, sender or "server", account, data.label, data.amount)
        return id or false
    end,
})

if Integrations.IS_SERVER then
    exports("createInvoice", function(data)
        local invoice = Billing_clean(data)
        if not invoice then return false end
        local ok, id = Integrations.call("billing", "create", invoice)
        return ok and id ~= nil and id ~= false and id or false
    end)
    exports("getInvoices", function(src)
        src = tonumber(src)
        if not src then return nil end
        local ok, list = Integrations.call("billing", "list", src)
        return ok and type(list) == "table" and list or nil
    end)
    exports("payInvoice", function(src, id)
        src = tonumber(src)
        if not src or id == nil then return false end
        local ok, paid = Integrations.call("billing", "pay", src, id)
        return ok and paid == true
    end)
end
