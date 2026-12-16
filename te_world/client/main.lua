-- Client: data of this client. The server sends everything (`te_world:client:all`) at its own start, when the character is
-- loaded and on request (`te_world:server:requestAll`), afterwards every changed record on its own
-- (`te_world:client:set`, nil = deleted). The modules (blips/npcs/elevators) register with
-- World.on(kind, fn(id, value|nil)).

World = { data = { blip = {}, npc = {}, elevator = {} } }

local handlers = { blip = {}, npc = {}, elevator = {} }

function World.on(kind, fn) handlers[kind][#handlers[kind] + 1] = fn end

local function apply(kind, id, value)
    id = tonumber(id)
    if not id or not handlers[kind] then return end
    World.data[kind][id] = value
    for _, fn in ipairs(handlers[kind]) do
        local ok, err = pcall(fn, id, value)
        if not ok then print(('[te_world] %s %d: %s'):format(kind, id, err)) end
    end
end

local function applyAll(all)
    for kind, list in pairs(all or {}) do
        -- Remove records that are gone, then set everything again
        for id in pairs(World.data[kind] or {}) do
            if not list[id] and not list[tostring(id)] then apply(kind, id, nil) end
        end
        for id, value in pairs(list) do apply(kind, id, value) end
    end
end

-- The handlers call exports of te_bridge (interaction points of the elevators). After `restart te_bridge` this
-- client may start te_world before te_bridge: until te_bridge runs here, nothing is applied and the full list is
-- asked for afterwards.
local bridgeReady = false

RegisterNetEvent('te_world:client:all', function(all)
    if bridgeReady then applyAll(all) end
end)
RegisterNetEvent('te_world:client:set', function(kind, id, value)
    if bridgeReady then apply(kind, id, value) end
end)

-- Ask when the resource starts (e.g. after a restart of te_world). On connect the server sends on its
-- own once the character is loaded. Without lib.lua on this client: wait here, at most 15 s.
CreateThread(function()
    local deadline = GetGameTimer() + 15000
    while GetResourceState('te_bridge') ~= 'started' and GetGameTimer() < deadline do Wait(100) end
    bridgeReady = true
    TriggerServerEvent('te_world:server:requestAll')
end)
