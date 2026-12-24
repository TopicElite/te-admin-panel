-- Chat suggestions of the te_ commands on this client: the commands of the client scripts (reported here) and those of
-- the server (server/api/commandhelp.lua, already without what this player may not run). They go to whatever chat runs
-- through the client events of the cfx chat; te_hud answers to the same ones. Foreign suggestions are never touched.

local own = {}        -- [resource] = { [English name in lower case] = { names, help, params } }
local serverList, hidden = {}, {}
local shown = {}      -- [suggestion name] = what the chat was told last

local PUBLISH_DELAY_MS = 250

local function signature(entry)
    local parts = { entry.help or "" }
    for _, param in ipairs(entry.params or {}) do parts[#parts + 1] = param.name .. "\1" .. (param.help or "") end
    return table.concat(parts, "\2")
end

local function wanted()
    local all = {}
    for _, entry in ipairs(serverList) do all[entry.name] = entry end
    -- a name both sides know runs on the client, so its text wins
    for _, list in pairs(own) do
        for _, entry in pairs(list) do
            for _, name in ipairs(entry.names) do
                all["/" .. name] = { name = "/" .. name, help = entry.help, params = entry.params }
            end
        end
    end
    return all
end

local function hide(all)
    for _, name in ipairs(hidden) do
        if not all[name] then TriggerEvent("chat:removeSuggestion", name) end
    end
end

--- everything = the chat knows nothing yet (it started, or its page loaded): all of it, not only the changes. Chats
--- keep one entry per name, so telling them twice adds none.
local function publish(everything)
    if everything then shown = {} end
    local all, added = wanted(), {}
    for name in pairs(shown) do
        if not all[name] then
            shown[name] = nil
            TriggerEvent("chat:removeSuggestion", name)
        end
    end
    for name, entry in pairs(all) do
        local text = signature(entry)
        if shown[name] ~= text then
            shown[name] = text
            added[#added + 1] = entry
        end
    end
    if #added > 0 then
        table.sort(added, function(a, b) return a.name < b.name end)
        TriggerEvent("chat:addSuggestions", added)
    end
    hide(all)
end

local pending = false

local function publishSoon()
    if pending then return end
    pending = true
    SetTimeout(PUBLISH_DELAY_MS, function()
        pending = false
        publish(false)
    end)
end

--- The same call as on the server; a client command has no ACE.
exports("reportCommandHelp", function(name, names, help, params)
    if type(name) ~= "string" or name == "" or type(names) ~= "table" then return false end
    local resource = GetInvokingResource() or GetCurrentResourceName()
    own[resource] = own[resource] or {}
    own[resource][name:lower()] = {
        names = names, help = tostring(help or ""), params = type(params) == "table" and params or {},
    }
    publishSoon()
    return true
end)

RegisterNetEvent("te_bridge:commandHelp", function(list, hiddenNames, chatReady)
    serverList = type(list) == "table" and list or {}
    hidden = type(hiddenNames) == "table" and hiddenNames or {}
    publish(chatReady == true)
end)

-- The cfx chat lists every command again after each resource start, among them the spellings this player may not run.
-- Those entries have no text; one with a text belongs to another script and stays.
RegisterNetEvent("chat:addSuggestions", function(list)
    if #hidden == 0 or type(list) ~= "table" then return end
    local bare = {}
    for _, entry in ipairs(list) do
        if type(entry) == "table" and type(entry.name) == "string" and (entry.help or "") == "" then bare[entry.name] = true end
    end
    for _, name in ipairs(hidden) do
        if bare[name] then
            -- after the handler of the chat, whichever of the two runs first
            SetTimeout(0, function() hide(wanted()) end)
            return
        end
    end
end)

AddEventHandler("onClientResourceStop", function(resource)
    if resource == GetCurrentResourceName() then
        for name in pairs(shown) do TriggerEvent("chat:removeSuggestion", name) end
        return
    end
    if own[resource] then
        own[resource] = nil
        publishSoon()
    end
end)

TriggerServerEvent("te_bridge:commandHelp:request")
