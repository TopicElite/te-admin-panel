-- ox_inventory/data/items.lua — stub of te_bridge (docs/items.md)
--
-- Rename your own ox_inventory/data/items.lua to data/te_own_items.lua, then copy this file to
-- data/items.lua. Your items keep working unchanged from te_own_items.lua; items you add by hand
-- later (for example with client functions) go into that file or into the table at the bottom.
-- The items of the panel come from two generated files, both written by the panel or te_bridge only:
--   te_bridge/generated/ox_items.lua  database route (te_bridge, table te_items)
--   data/te_panel_items.lua           file route (the panel writes it over the file access of the server)
-- A name defined by hand (here or in te_own_items.lua) and in a generated file keeps the hand-made
-- definition; the panel shows it as a conflict. Here wins over te_own_items.lua.
--
-- Start te_bridge before ox_inventory (server.cfg): the clients read the file of te_bridge from its
-- package, which the server builds when te_bridge starts. New items therefore need a server restart.
--
-- The table at the bottom stays the last thing in this file: with ESX, ox_inventory appends items
-- of the ESX table `items` it does not know by replacing the final `}` (modules/items/server.lua).

local function bridgeItems()
    local file = 'generated/ox_items.lua'
    local text = LoadResourceFile('te_bridge', file)
    if not text then
        if GetResourceState('te_bridge') ~= 'started' then
            print('^1[te_bridge] te_bridge is not started before ox_inventory, the items of the database are missing^0')
        end
        return nil
    end
    local chunk, err = load(text, '@@te_bridge/' .. file, 't', _ENV)
    if not chunk then
        print(('^1[te_bridge] %s does not load: %s^0'):format(file, tostring(err)))
        return nil
    end
    local ok, list = pcall(chunk)
    if not ok then
        print(('^1[te_bridge] %s does not load: %s^0'):format(file, tostring(list)))
        return nil
    end
    return list
end

local function merge(items)
    local function add(file, list, quiet)
        if type(list) ~= 'table' then return end
        for name, item in pairs(list) do
            if items[name] == nil then
                items[name] = item
            elseif not quiet then
                print(('^3[te_bridge] item "%s" is made by hand and in %s; the hand-made one wins^0'):format(name, file))
            end
        end
    end
    -- the former data/items.lua, renamed: hand-made like the table below, which wins over it
    local own, ownList = pcall(lib.load, 'data.te_own_items')
    if own then add('data/te_own_items.lua', ownList, true) end
    add('te_bridge/generated/ox_items.lua', bridgeItems())
    local ok, list = pcall(lib.load, 'data.te_panel_items')
    if ok then add('data/te_panel_items.lua', list) end
    return items
end

return merge {
}
