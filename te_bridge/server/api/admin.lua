-- Command teadmin and the hub's clicks (area admin, integrations/areas/admin.lua). The command is open to everybody:
-- the list only holds what the player's rights allow, and every click is checked again.

local OPEN_GAP_MS = 750
local lastOpen = {}

TE.command("teadmin", { text = CommandText }, function(source)
    if source == 0 then
        local list = AdminTools.visibleFor(nil)
        print(("[te_bridge] %d admin tool(s) registered"):format(#list))
        for _, t in ipairs(list) do
            local tool = AdminTools.get(t.key)
            print(("  %-40s ace %s%s"):format(t.key, tool.ace, tool.staffRight and (", te_staff " .. tool.staffRight) or ""))
        end
        return
    end
    AdminTools.openEntry(source)
end)

RegisterNetEvent("te_bridge:admin:open", function(key)
    local src = source
    local now = GetGameTimer()
    if lastOpen[src] and now - lastOpen[src] < OPEN_GAP_MS then return end
    lastOpen[src] = now
    local ok, why = AdminTools.open(src, key, AdminTools.deps)
    if not ok then debugPrint("[admin] %s could not open %s: %s", GetPlayerName(src) or src, tostring(key), tostring(why)) end
    TriggerClientEvent("te_bridge:admin:opened", src, ok == true, why)
end)

AddEventHandler("playerDropped", function()
    lastOpen[source] = nil
end)
