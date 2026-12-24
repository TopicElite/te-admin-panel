-- Command suggestions of every script since the player joined. Most scripts send theirs once (qb-core all of them at
-- the login), so a chat resource that restarts would lose them; it reads them here again (TE.chatSuggestions()).
-- Only what the scripts sent, nothing is added: a command without help stays without help.

-- Of the local player, not replicated: it outlives a restart of te_bridge and is gone with the connection.
local STATE_KEY = "teChatSuggestions"

local suggestions = {}   -- ["/name"] = { name, help, params }

local function text(value)
    local kind = type(value)
    if kind == "string" then return value end
    if kind == "number" or kind == "boolean" then return tostring(value) end
    return nil
end

local function slashed(name)
    if type(name) ~= "string" or name == "" then return nil end
    return name:sub(1, 1) == "/" and name or "/" .. name
end

local function add(name, help, params)
    name = slashed(name)
    if not name then return end
    local list = {}
    for _, param in ipairs(type(params) == "table" and params or {}) do
        if type(param) == "table" and text(param.name) then
            list[#list + 1] = { name = text(param.name), help = text(param.help) or "" }
        end
    end
    suggestions[name] = { name = name, help = text(help) or "", params = list }
end

local function asList()
    local list = {}
    for _, entry in pairs(suggestions) do list[#list + 1] = entry end
    table.sort(list, function(a, b) return a.name < b.name end)
    return list
end

local function addAll(list)
    for _, entry in ipairs(type(list) == "table" and list or {}) do
        if type(entry) == "table" then add(entry.name, entry.help, entry.params) end
    end
end

addAll(LocalPlayer.state[STATE_KEY])

-- the events of the cfx chat; RegisterNetEvent also covers TriggerEvent of other client scripts
RegisterNetEvent("chat:addSuggestion", add)
RegisterNetEvent("chat:addSuggestions", addAll)
RegisterNetEvent("chat:removeSuggestion", function(name)
    name = slashed(name)
    if name then suggestions[name] = nil end
end)

--- { { name = "/cmd", help, params = { { name, help } } } } sorted by name, each command once with its last text.
exports("getChatSuggestions", asList)

AddEventHandler("onClientResourceStop", function(resource)
    if resource == GetCurrentResourceName() then LocalPlayer.state:set(STATE_KEY, asList(), false) end
end)
