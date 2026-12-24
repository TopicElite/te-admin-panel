-- Admin tools of other resources (price catalogue, HUD presets …). A resource registers its tool here and keeps its
-- own UI, command and right; an entry point only lists the tools a player may use and opens them. Entry points are
-- the providers of this area: te_staff while it runs (its menu), else the hub of te_bridge (command teadmin).
-- Resources never talk to te_staff: it must never be required, so everything a resource needs is in te_bridge.
--
-- Server exports:
--   registerAdminTool(tool) → key | false, problem     tool = { id, label, description?, icon?, group?, order?,
--                                                        ace, staffRight?, open = { event | export | server },
--                                                        page?, placement?, hidden?, of? }   page = an HTML file of
--                                                        the resource that an entry point may show inside its own
--                                                        window; placement = "<area>.<spot>" where an entry point
--                                                        puts it; hidden + of = "<id>": a second right that also
--                                                        reaches the tool <id> of the same resource
--   removeAdminTool(id) → true | false                  only tools of the calling resource
--   getAdminTools(src) → { { key, id, resource, label, description, icon, group, page, placement } }   what src may use
--                                                        (nil = all); page = https://cfx-nui-<resource>/<file> or nil
--   canUseAdminTool(src, id) → true | false             id of the calling resource, or a full key "<resource>:<id>"
--   openAdminTool(src, key) → true | false, why         checks the right again, then opens the tool's own UI
--   openAdminHub(src) → true                            the entry point of the provider (te_staff or the hub)

Integrations.area("admin", {
    side = "server",
    required = { "open" },
    optional = { "hasRight", "hasTool" },
    custom = "open",
    fallback = "hub",
})

AdminTools = {}

local MAX_PER_RESOURCE = 20
local ID_PATTERN = "^[%w_%-%.]+$"
local ACE_PATTERN = "^[%w_%.%-:]+$"
local NAME_PATTERN = "^[%w_%-%.:]+$"
local STAFF_PATTERN = "^[%w_]+$"
local PAGE_PATTERN = "^[%w_%-%./]+%.html$"
local PLACEMENT_PATTERN = "^[%l_]+%.[%l_]+$"

local tools = {}      -- key → tool
local sequence = 0

function AdminTools.key(resource, id)
    return tostring(resource) .. ":" .. tostring(id)
end

local function text(value, max)
    if type(value) ~= "string" then return nil end
    value = value:gsub("^%s+", ""):gsub("%s+$", "")
    if value == "" or #value > max then return nil end
    return value
end

--- A label: a text, or one text per language ({ en = "…", de = "…" }). Always returned as a table with `en`, so an
--- entry point never has to guess.
local function labels(value, max)
    if type(value) == "string" then
        local t = text(value, max)
        return t and { en = t } or nil
    end
    if type(value) ~= "table" then return nil end
    local out, first = {}, nil
    for lang, v in pairs(value) do
        local t = text(v, max)
        if type(lang) == "string" and lang:match("^%a%a$") and t then
            out[lang:lower()] = t
            first = first or t
        end
    end
    if not first then return nil end
    out.en = out.en or first
    return out
end

local function cleanOpen(open)
    if type(open) ~= "table" then return nil end
    local found = {}
    for _, kind in ipairs({ "event", "export", "server" }) do
        if open[kind] ~= nil then
            local name = text(open[kind], 96)
            if not name or not name:match(NAME_PATTERN) then return nil end
            found[#found + 1] = { kind = kind, name = name }
        end
    end
    if #found ~= 1 then return nil end
    return found[1]
end

--- A page inside the resource: a relative path to an .html file, without query, `..` or a leading slash, so the
--- address an entry point builds can only ever point into the registering resource.
local function cleanPage(page)
    local path = text(page, 128)
    if not path or not path:match(PAGE_PATTERN) then return nil end
    if path:sub(1, 1) == "/" or path:find("..", 1, true) or path:find("//", 1, true) then return nil end
    return path
end

function AdminTools.pageUrl(resource, path)
    if not path then return nil end
    return "https://cfx-nui-" .. resource .. "/" .. path
end

--- The checked copy of a tool, or nil and the problem.
function AdminTools.clean(tool, resource)
    if type(resource) ~= "string" or resource == "" then return nil, "no resource" end
    if type(tool) ~= "table" then return nil, "tool must be a table" end
    local id = text(tool.id, 48)
    if not id or not id:match(ID_PATTERN) then return nil, "id must be letters, digits, _ - . (at most 48)" end
    local label = labels(tool.label, 64)
    if not label then return nil, "label missing" end
    local ace = text(tool.ace, 96)
    if not ace or not ace:match(ACE_PATTERN) then return nil, "ace missing or invalid" end
    local open = cleanOpen(tool.open)
    if not open then return nil, "open needs exactly one of event, export, server" end
    local staffRight = nil
    if tool.staffRight ~= nil then
        staffRight = text(tool.staffRight, 48)
        if not staffRight or not (staffRight == "*" or staffRight:match(STAFF_PATTERN)) then
            return nil, "staffRight invalid"
        end
    end
    local page = nil
    if tool.page ~= nil then
        page = cleanPage(tool.page)
        if not page then return nil, "page must be a relative path to an .html file of the resource" end
    end
    -- Only a hint for an entry point: a malformed one is dropped instead of refusing the tool, so it still shows.
    local placement = text(tool.placement, 48)
    if placement and not placement:match(PLACEMENT_PATTERN) then placement = nil end
    local icon = text(tool.icon, 64)
    return {
        key = AdminTools.key(resource, id),
        id = id,
        resource = resource,
        label = label,
        description = tool.description ~= nil and labels(tool.description, 160) or nil,
        icon = icon,
        group = text(tool.group, 32) or resource,
        order = tonumber(tool.order) or 100,
        ace = ace,
        staffRight = staffRight,
        hidden = tool.hidden == true,
        of = tool.hidden == true and text(tool.of, 48) or nil,
        open = open,
        page = page,
        placement = placement,
    }
end

local function countOf(resource)
    local n = 0
    for _, t in pairs(tools) do
        if t.resource == resource then n = n + 1 end
    end
    return n
end

--- Registers (or replaces, same id of the same resource) a tool. → key | false, problem
function AdminTools.register(tool, resource)
    local clean, problem = AdminTools.clean(tool, resource)
    if not clean then return false, problem end
    local existing = tools[clean.key]
    if not existing and countOf(resource) >= MAX_PER_RESOURCE then
        return false, ("at most %d tools per resource"):format(MAX_PER_RESOURCE)
    end
    sequence = sequence + 1
    clean.sequence = existing and existing.sequence or sequence
    tools[clean.key] = clean
    return clean.key
end

function AdminTools.unregister(id, resource)
    local key = AdminTools.key(resource, id)
    if not tools[key] then return false end
    tools[key] = nil
    return true
end

--- Removes every tool of a resource (it stopped). → how many
function AdminTools.dropResource(resource)
    local n = 0
    for key, t in pairs(tools) do
        if t.resource == resource then
            tools[key] = nil
            n = n + 1
        end
    end
    return n
end

function AdminTools.get(key)
    return tools[key]
end

--- Resolves an id of `resource` or a full key.
function AdminTools.find(idOrKey, resource)
    if type(idOrKey) ~= "string" then return nil end
    if idOrKey:find(":", 1, true) then return tools[idOrKey] end
    return resource and tools[AdminTools.key(resource, idOrKey)] or nil
end

local function sorted()
    local list = {}
    for _, t in pairs(tools) do list[#list + 1] = t end
    table.sort(list, function(a, b)
        if a.group ~= b.group then return a.group < b.group end
        if a.order ~= b.order then return a.order < b.order end
        return a.sequence < b.sequence
    end)
    return list
end

--- deps = { ace = fn(src, ace) → bool, staff = fn(src, right) → bool, tool = fn(src, key) → bool }. The resource's ACE always counts; the
--- staff right only for a tool that names one, and only while a provider answers for it. A provider that already had
--- a right for exactly this tool (deps.tool, by key) may let it count without the tool naming it.
function AdminTools.allowed(tool, src, deps)
    if not tool or not src or tonumber(src) == nil or tonumber(src) <= 0 then return false end
    if deps.ace and deps.ace(src, tool.ace) == true then return true end
    if tool.staffRight and deps.staff and deps.staff(src, tool.staffRight) == true then return true end
    return deps.tool ~= nil and deps.tool(src, tool.key) == true
end

local function view(t)
    return { key = t.key, id = t.id, resource = t.resource, label = t.label, description = t.description,
        icon = t.icon, group = t.group, page = AdminTools.pageUrl(t.resource, t.page),
        placement = t.placement }
end

--- Whether src reaches a tool: its own right, or the right of a hidden tool of the same resource that names it in
--- `of`. One entry then serves people with either right (te_jobs: full and edit), the resource's own UI tells the
--- levels apart through canUseAdminTool.
function AdminTools.reachable(tool, src, deps)
    if AdminTools.allowed(tool, src, deps) then return true end
    if not tool or tool.hidden then return false end
    for _, t in pairs(tools) do
        if t.hidden and t.of == tool.id and t.resource == tool.resource and AdminTools.allowed(t, src, deps) then
            return true
        end
    end
    return false
end

--- The tools src may use, as plain tables for an entry point; src nil = all of them (console). A hidden tool has no
--- entry of its own there (it only carries a second right for the UI of another tool) but can be asked for and opened.
function AdminTools.visibleFor(src, deps)
    local list = {}
    for _, t in ipairs(sorted()) do
        if src == nil or (not t.hidden and AdminTools.reachable(t, src, deps)) then list[#list + 1] = view(t) end
    end
    return list
end

--- Checks the right again and opens the tool. deps.running(resource) → bool, deps.trigger(tool, src).
--- → true | false, why (unknown, denied, stopped)
function AdminTools.open(src, key, deps)
    local tool = type(key) == "string" and tools[key] or nil
    if not tool then return false, "unknown" end
    if not AdminTools.reachable(tool, src, deps) then return false, "denied" end
    if deps.running and not deps.running(tool.resource) then return false, "stopped" end
    deps.trigger(tool, src)
    return true
end

function AdminTools.reset()
    tools, sequence = {}, 0
end

AdminTools.MAX_PER_RESOURCE = MAX_PER_RESOURCE

-- ---- providers: where a player finds the tools ----

-- te_staff shows the tools in its menu and may let a staff right count. Its export answers false for a player
-- without a staff session; then the hub opens instead.
Integrations.provide("admin", {
    id = "te_staff",
    resources = { "te_staff" },
    priority = 10,
    open = function(src) return exports.te_staff:openAdminTools(src) == true end,
    hasRight = function(src, right) return exports.te_staff:adminToolRight(src, right) == true end,
    -- the rights te_staff had for an editor of its own before the resource brought one (canEditworld)
    hasTool = function(src, key) return exports.te_staff:adminToolAllowed(src, key) == true end,
})

local hub = {
    id = "hub",
    open = function(src)
        TriggerClientEvent("te_bridge:admin:hub", src, AdminTools.visibleFor(src, AdminTools.deps))
        return true
    end,
}
Integrations.provide("admin", hub)

if not Integrations.IS_SERVER then return end

AdminTools.deps = {
    -- refuses an ACE every player holds (TE.aceAllowed in imports/lib.lua)
    ace = function(src, ace) return TE.aceAllowed(src, ace) end,
    staff = function(src, right)
        local ok, allowed = Integrations.call("admin", "hasRight", src, right)
        return ok and allowed == true
    end,
    tool = function(src, key)
        local ok, allowed = Integrations.call("admin", "hasTool", src, key)
        return ok and allowed == true
    end,
    running = function(resource) return GetResourceState(resource) == "started" end,
    trigger = function(tool, src)
        local open = tool.open
        if open.kind == "event" then
            TriggerClientEvent(open.name, src)
        elseif open.kind == "export" then
            TriggerClientEvent("te_bridge:admin:openExport", src, tool.resource, open.name)
        else
            TriggerEvent(open.name, src)
        end
    end,
}

local function changed()
    TriggerEvent("te_bridge:adminToolsChanged")
end

exports("registerAdminTool", function(tool)
    local resource = GetInvokingResource() or GetCurrentResourceName()
    local key, problem = AdminTools.register(tool, resource)
    if not key then
        print(("^3[te_bridge] admin tool of %s refused: %s^0"):format(resource, problem))
        return false, problem
    end
    changed()
    return key
end)

exports("removeAdminTool", function(id)
    local resource = GetInvokingResource() or GetCurrentResourceName()
    local removed = AdminTools.unregister(id, resource)
    if removed then changed() end
    return removed
end)

exports("getAdminTools", function(src)
    return AdminTools.visibleFor(src, AdminTools.deps)
end)

exports("canUseAdminTool", function(src, idOrKey)
    local tool = AdminTools.find(idOrKey, GetInvokingResource())
    return AdminTools.allowed(tool, src, AdminTools.deps)
end)

exports("openAdminTool", function(src, key)
    return AdminTools.open(src, key, AdminTools.deps)
end)

--- The entry point of the provider; the hub when the provider cannot show one to this player.
function AdminTools.openEntry(src)
    local ok, shown = Integrations.call("admin", "open", src)
    if ok and shown then return true end
    return hub.open(src)
end

exports("openAdminHub", function(src)
    return AdminTools.openEntry(src)
end)

AddEventHandler("onResourceStop", function(resource)
    if AdminTools.dropResource(resource) > 0 then changed() end
end)
