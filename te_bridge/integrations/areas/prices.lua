-- Prices from a central price catalogue (server). te_economy is built in (it maps these keys onto its own
-- "category.name" keys itself); another catalogue plugs in with export: or as a provider of
-- its own. One provider function serves every caller: price(key, context).
--   key      a service key "<resource>:<name>" (te_banking asks for "te_banking:card") or an item name (te_sellshop)
--   context  { resource, merchant, account, source }: who asks, all fields optional
--   getPrice(key)                → whole number ≥ 0, nil without a price (te_banking then takes its own fee)
--   getItemPrice(item, context)  → number > 0 rounded to cents, nil without a price (the caller keeps its own)
--   seedPrices(entries)          → starting values for keys the catalogue does not have yet (since 1.2.0), only with
--                                  a provider that has seed(entries); entries = { { key, price, label } }. Number of
--                                  entries handed over, 0 without such a provider.

Integrations.area("prices", {
    side = "server",
    required = { "price" },
    optional = { "seed" },
    custom = "price",
})

--- A service price: a whole number from 0, nil otherwise. Global for the tests.
function Prices_whole(value)
    value = math.tointeger(tonumber(value))
    return value and value >= 0 and value or nil
end

--- Starting values for the catalogue: valid { key, price ≥ 0, label } entries, at most 500. Global for the tests.
function Prices_seedEntries(list)
    local out = {}
    if type(list) ~= "table" then return out end
    for _, e in ipairs(list) do
        local price = type(e) == "table" and tonumber(e.price)
        if type(e) == "table" and type(e.key) == "string" and e.key ~= "" and #e.key <= 128 and price and price >= 0
            and price == price and price ~= math.huge then
            out[#out + 1] = { key = e.key, price = math.floor(price * 100 + 0.5) / 100,
                label = type(e.label) == "string" and e.label:sub(1, 128) or e.key }
            if #out >= 500 then break end
        end
    end
    return out
end

--- An item price: a finite number above 0, rounded to cents; nil otherwise. Global for the tests.
function Prices_clean(raw)
    local value = tonumber(raw)
    if not value or value ~= value or value == math.huge or value <= 0 then return nil end
    return math.floor(value * 100 + 0.5) / 100
end

-- te_economy: the price catalogue of te-scripts
Integrations.provide("prices", {
    id = "te_economy",
    resources = { "te_economy" },
    price = function(key, context) return exports.te_economy:BridgePrice(key, context) end,
    seed = function(entries, resource) return exports.te_economy:BridgeSeed(entries, resource) end,
})

if Integrations.IS_SERVER then
    exports("getPrice", function(key)
        if type(key) ~= "string" or key == "" then return nil end
        local ok, price = Integrations.call("prices", "price", key, { resource = GetInvokingResource() })
        return ok and Prices_whole(price) or nil
    end)

    exports("seedPrices", function(entries)
        local list = Prices_seedEntries(entries)
        if #list == 0 then return 0 end
        local ok = Integrations.call("prices", "seed", list, GetInvokingResource())
        return ok and #list or 0
    end)

    exports("getItemPrice", function(item, context)
        if type(item) ~= "string" or item == "" then return nil end
        local ok, raw = Integrations.call("prices", "price", item, type(context) == "table" and context or {})
        if not ok then return nil end
        return Prices_clean(raw)
    end)
end
