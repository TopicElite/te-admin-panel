-- The registry of the integrations (server and client). An area is one job te_bridge hands to another
-- script (framework, inventory, fuel …); its file in integrations/areas/ declares the contract and the
-- known providers. Other scripts only call the facade of an area (setFuel …), never a provider.
--
--   Integrations.area(name, { side = "server" | "client" | "shared",
--                             required = { functions every provider must have },
--                             optional = { functions a provider may have },
--                             custom   = function that export:/event: stand in for (nil = not possible),
--                             fallback = id of the built-in provider when no script handles the area })
--   Integrations.provide(area, { id, resources = { … }, autoResources = { … }, priority = 100, <functions> })
--     resources: the provider runs when one of them is started; none = built in. Lower priority is
--     tried first under "auto". autoResources (default: resources) are the ones "auto" looks for; an
--     empty list means the provider is only used when the setting names it. A provider without a
--     required function is refused. conflicts = { … }: while one of them runs, the provider counts as not
--     running (a resource that `provide`s the provider's name, as pma-voice does for mumble-voip).
--
-- The choice per area comes from Config.integrations[area]. A fixed provider that does not run, an
-- unknown value or a failing call falls back to the area's fallback (message once). Choices are cached
-- until a resource starts or stops.

Integrations = {}

local IS_SERVER = IsDuplicityVersion()
local areas, areaOrder = {}, {}
local providers = {}     -- area -> sorted list
local pending = {}       -- area -> providers registered before their area (custom/ loads after the areas)
local cache = {}
local warned = {}
local sequence = 0

local function warnOnce(key, text, ...)
    if warned[key] then return end
    warned[key] = true
    print(("^3[te_bridge] " .. text .. "^0"):format(...))
end

local function sortProviders(list)
    table.sort(list, function(a, b)
        if a.priority ~= b.priority then return a.priority < b.priority end
        return a.sequence < b.sequence
    end)
end

--- Missing required functions of a provider, nil when it fulfils the contract.
local function missingFunctions(contract, provider)
    local missing = {}
    for _, fn in ipairs(contract.required) do
        if provider[fn] == nil then missing[#missing + 1] = fn end
    end
    return #missing > 0 and missing or nil
end

local function attach(name, provider)
    local contract = areas[name]
    local missing = missingFunctions(contract, provider)
    if missing then
        warnOnce("contract:" .. name .. ":" .. provider.id,
            "integration %s: provider %s lacks %s and is not used", name, provider.id, table.concat(missing, ", "))
        return false
    end
    local list = providers[name]
    for i, existing in ipairs(list) do
        if existing.id == provider.id then table.remove(list, i) break end  -- the later one wins
    end
    list[#list + 1] = provider
    sortProviders(list)
    cache[name] = nil
    return true
end

function Integrations.area(name, contract)
    contract.name = name
    contract.side = contract.side or "shared"
    contract.required = contract.required or {}
    contract.optional = contract.optional or {}
    if not areas[name] then areaOrder[#areaOrder + 1] = name end
    areas[name] = contract
    providers[name] = providers[name] or {}
    for _, provider in ipairs(pending[name] or {}) do attach(name, provider) end
    pending[name] = nil
    cache[name] = nil
end

function Integrations.provide(name, provider)
    if type(provider) ~= "table" or type(provider.id) ~= "string" or provider.id == "" then
        warnOnce("id:" .. tostring(name), "integration %s: a provider without id is not used", tostring(name))
        return false
    end
    sequence = sequence + 1
    provider.sequence = sequence
    provider.priority = tonumber(provider.priority) or 100
    provider.resources = provider.resources or {}
    provider.autoResources = provider.autoResources or provider.resources
    if not areas[name] then
        pending[name] = pending[name] or {}
        table.insert(pending[name], provider)
        return true
    end
    return attach(name, provider)
end

local function runningResource(provider, list)
    for _, resource in ipairs(provider.conflicts or {}) do
        if GetResourceState(resource) == "started" then return nil end
    end
    for _, resource in ipairs(list or provider.resources) do
        if GetResourceState(resource) == "started" then return resource end
    end
    return nil
end

local function findProvider(name, id)
    for _, provider in ipairs(providers[name]) do
        if provider.id == id then return provider end
    end
    return nil
end

local function setting(name)
    local value = Config and Config.integrations and Config.integrations[name]
    if type(value) ~= "string" or value == "" then return "auto" end
    return value
end

local function customProvider(contract, kind, target)
    local provider = { id = kind == "export" and ("export:%s:%s"):format(target.resource, target.fn) or ("event:" .. target) }
    if kind == "export" then
        provider[contract.custom] = function(...)
            if GetResourceState(target.resource) ~= "started" then
                error(("resource %s is not started"):format(target.resource), 0)
            end
            local handle = exports[target.resource]
            return handle[target.fn](handle, ...)
        end
    else
        provider[contract.custom] = function(...)
            TriggerEvent(target, ...)
            return true
        end
    end
    return provider
end

local function fallbackChoice(contract, choice, problem)
    choice.problem = problem
    local fallback = contract.fallback and findProvider(contract.name, contract.fallback)
    if fallback then
        choice.provider = fallback
        choice.fallback = true
    end
    return choice
end

--- What an area uses right now:
---   { area, setting, mode = auto|fixed|custom|none, provider = table|nil, resource = name|nil,
---     fallback = true when the built-in fallback answers, problem = text|nil }
local function resolve(name)
    local contract = areas[name]
    local value = setting(name)
    local choice = { area = name, setting = value }
    if value == "none" then
        choice.mode = "none"
        return fallbackChoice(contract, choice)
    end
    if value == "auto" then
        choice.mode = "auto"
        for _, provider in ipairs(providers[name]) do
            local resource = #provider.autoResources > 0 and runningResource(provider, provider.autoResources)
            if resource then
                choice.provider, choice.resource = provider, resource
                return choice
            end
        end
        return fallbackChoice(contract, choice)
    end
    local resource, fn = value:match("^export:([^:]+):([%w_]+)$")
    local event = value:match("^event:(.+)$")
    if resource or event then
        choice.mode = "custom"
        if not contract.custom then
            return fallbackChoice(contract, choice, "export:/event: is not possible for this area")
        end
        choice.resource = resource
        choice.provider = customProvider(contract, resource and "export" or "event",
            resource and { resource = resource, fn = fn } or event)
        return choice
    end
    choice.mode = "fixed"
    local provider = findProvider(name, value)
    if not provider then
        return fallbackChoice(contract, choice, ("unknown value '%s'"):format(value))
    end
    if #provider.resources > 0 then
        choice.resource = runningResource(provider)
        if not choice.resource then
            return fallbackChoice(contract, choice, ("%s is not started"):format(table.concat(provider.resources, " / ")))
        end
    end
    choice.provider = provider
    return choice
end

--- The current choice of an area (cached), nil for an unknown area.
function Integrations.choice(name)
    if not areas[name] then return nil end
    local choice = cache[name]
    if not choice then
        choice = resolve(name)
        cache[name] = choice
        if choice.problem then
            warnOnce("problem:" .. name .. ":" .. choice.problem, "integration %s = %s: %s%s", name, choice.setting,
                choice.problem, choice.fallback and (", using " .. choice.provider.id) or ", area off")
        end
    end
    return choice
end

--- The provider an area uses right now, nil when none.
function Integrations.get(name)
    local choice = Integrations.choice(name)
    return choice and choice.provider or nil
end

--- Calls fn of the area's provider. Returns true + its results when a provider handled it, false when
--- none did (area off, function missing, or the provider and the fallback failed).
function Integrations.call(name, fn, ...)
    local choice = Integrations.choice(name)
    local provider = choice and choice.provider
    if not provider or type(provider[fn]) ~= "function" then return false end
    local results = table.pack(pcall(provider[fn], ...))
    if results[1] then return true, table.unpack(results, 2, results.n) end
    local contract = areas[name]
    local fallback = contract.fallback and findProvider(name, contract.fallback)
    local useFallback = fallback and fallback ~= provider and type(fallback[fn]) == "function"
    warnOnce("failed:" .. name .. ":" .. provider.id .. ":" .. fn, "integration %s: %s.%s failed (%s)%s", name,
        provider.id, fn, tostring(results[2]), useFallback and (", using " .. fallback.id) or "")
    if not useFallback then return false end
    results = table.pack(pcall(fallback[fn], ...))
    if results[1] then return true, table.unpack(results, 2, results.n) end
    return false
end

function Integrations.invalidate()
    cache = {}
end

--- The optional functions of the area that `provider` has, sorted (the panel reads stash support from it).
local function optionalFunctions(contract, provider)
    local list = {}
    for _, fn in ipairs(contract.optional) do
        if provider and type(provider[fn]) == "function" then list[#list + 1] = fn end
    end
    table.sort(list)
    return list
end

--- All areas with their current choice, for the console command and the health answer.
function Integrations.report()
    local list = {}
    for _, name in ipairs(areaOrder) do
        local contract = areas[name]
        local choice = Integrations.choice(name)
        local provider = choice.provider
        list[#list + 1] = {
            area     = name,
            side     = contract.side,
            setting  = choice.setting,
            mode     = choice.mode,
            provider = provider and provider.id or nil,
            resource = choice.resource,
            version  = choice.resource and GetResourceMetadata(choice.resource, "version", 0) or nil,
            fallback = choice.fallback == true,
            problem  = choice.problem,
            functions = optionalFunctions(contract, provider),
        }
    end
    return list
end

--- Providers whose area does not exist (a typo in custom/); unknown areas in the settings are reported
--- by shared/config.lua.
function Integrations.problems()
    local list = {}
    for name, waiting in pairs(pending) do
        for _, provider in ipairs(waiting) do
            list[#list + 1] = ("provider %s: unknown area '%s'"):format(provider.id, name)
        end
    end
    table.sort(list)
    return list
end

function Integrations.areas()
    return areaOrder
end

Integrations.IS_SERVER = IS_SERVER

-- a resource that starts late or stops changes what auto finds
AddEventHandler("onResourceStart", Integrations.invalidate)
AddEventHandler("onResourceStop", Integrations.invalidate)
if not IS_SERVER then
    AddEventHandler("onClientResourceStart", Integrations.invalidate)
    AddEventHandler("onClientResourceStop", Integrations.invalidate)
end

--- Which provider an area uses right now (provider id or the export:/event: value), nil when none.
exports("getIntegration", function(area)
    local provider = Integrations.get(area)
    return provider and provider.id or nil
end)
