-- Chat suggestions of the te_ commands (TE.command, imports/lib.lua): description and parameters per player. The help
-- is kept here and sent when the player's chat can take it, not when a command is registered: a client that is still
-- joining runs no chat yet, and a chat that restarts has lost what it was told. The client half is
-- client/commandhelp.lua.

local commands = {}   -- [resource] = { [English name in lower case] = { names, help, params, ace } }
local clients = {}    -- [src] = rights the player had when the list was last sent, false before the first one

-- One answer for a burst of resource starts, and later than the bare names the cfx chat sends itself.
local SEND_DELAY_MS = 1000
-- FXServer has no event for a changed ACE. This is the net under refreshCommandHelp (te_staff calls it).
local RIGHTS_CHECK_MS = 30000
-- A chat tells the server that its page can take suggestions: the cfx chat and its forks, te_hud.
local CHAT_READY_EVENTS = { "chat:init", "te_hud:chat:init" }

CommandHelp = {}

local function cleanParams(params)
    local out = {}
    for _, param in ipairs(type(params) == "table" and params or {}) do
        if type(param) == "table" and param.name ~= nil then
            out[#out + 1] = { name = tostring(param.name), help = tostring(param.help or "") }
        end
    end
    return out
end

local function eachCommand(fn)
    for _, list in pairs(commands) do
        for english, entry in pairs(list) do fn(english, entry) end
    end
end

--- The answers for every ACE in use: { [ace] = boolean } and the same as one text to compare.
local function rightsOf(src)
    local rights, allowed = {}, {}
    eachCommand(function(_, entry)
        if entry.ace and rights[entry.ace] == nil then
            rights[entry.ace] = TE.aceAllowed(src, entry.ace)
            if rights[entry.ace] then allowed[#allowed + 1] = entry.ace end
        end
    end)
    table.sort(allowed)
    return rights, table.concat(allowed, "|")
end

--- list = the suggestions of this player; hidden = spellings of commands the player may not run. FXServer grants those
--- to everyone (only the English name is registered restricted), so the cfx chat would list them.
function CommandHelp.listFor(rights)
    local list, hidden, visible = {}, {}, {}
    eachCommand(function(_, entry)
        if entry.ace and not rights[entry.ace] then return end
        for _, name in ipairs(entry.names) do
            visible[name:lower()] = true
            list[#list + 1] = { name = "/" .. name, help = entry.help, params = entry.params }
        end
    end)
    eachCommand(function(english, entry)
        if not entry.ace or rights[entry.ace] then return end
        for _, name in ipairs(entry.names) do
            if name:lower() ~= english and not visible[name:lower()] then hidden[#hidden + 1] = "/" .. name end
        end
    end)
    table.sort(list, function(a, b) return a.name < b.name end)
    table.sort(hidden)
    return list, hidden
end

local function send(src, chatReady)
    local rights, key = rightsOf(src)
    local before = clients[src]
    clients[src] = key
    local list, hidden = CommandHelp.listFor(rights)
    TriggerClientEvent("te_bridge:commandHelp", src, list, hidden, chatReady == true)
    if before and before ~= key then TriggerEvent("te_bridge:commandRightsChanged", src) end
end

local waiting = {}    -- [src] = true when the chat has to get everything again, false for a changed list

local function sendSoon(src, chatReady)
    if waiting[src] ~= nil then
        waiting[src] = waiting[src] or chatReady
        return
    end
    waiting[src] = chatReady
    SetTimeout(SEND_DELAY_MS, function()
        local ready = waiting[src]
        waiting[src] = nil
        if ready ~= nil and GetPlayerName(src) then send(src, ready) end
    end)
end

local function sendAllSoon()
    for src in pairs(clients) do sendSoon(src, false) end
end

local function checkRights()
    for src in pairs(clients) do
        local _, key = rightsOf(src)
        if clients[src] and clients[src] ~= key then sendSoon(src, false) end
    end
end

--- name = the English name, names = every spelling registered, params = { { name, help } }, ace = the right a
--- restricted command needs, nil for one everyone may run. A second report of the resource for the same command replaces the first.
exports("reportCommandHelp", function(name, names, help, params, ace)
    if type(name) ~= "string" or name == "" or type(names) ~= "table" then return false end
    local resource = GetInvokingResource() or GetCurrentResourceName()
    commands[resource] = commands[resource] or {}
    commands[resource][name:lower()] = {
        names = names, help = tostring(help or ""), params = cleanParams(params),
        ace = type(ace) == "string" and ace or nil,
    }
    sendAllSoon()
    return true
end)

local checkPending = false

--- For a script that gives or takes ACEs while the server runs: compares the rights of every player shortly after.
exports("refreshCommandHelp", function()
    if checkPending then return true end
    checkPending = true
    SetTimeout(SEND_DELAY_MS, function()
        checkPending = false
        checkRights()
    end)
    return true
end)

local function onClientReady()
    local src = source
    if clients[src] == nil then clients[src] = false end
    sendSoon(src, true)
end

RegisterNetEvent("te_bridge:commandHelp:request", onClientReady)
for _, event in ipairs(CHAT_READY_EVENTS) do RegisterNetEvent(event, onClientReady) end

AddEventHandler("onResourceStop", function(resource)
    if not commands[resource] then return end
    commands[resource] = nil
    sendAllSoon()
end)

AddEventHandler("playerDropped", function()
    clients[source] = nil
    waiting[source] = nil
end)

CreateThread(function()
    while true do
        Wait(RIGHTS_CHECK_MS)
        checkRights()
    end
end)
