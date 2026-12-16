-- Item images: their address from the panel (Settings → Item images), fetched at start and every REFRESH_MS through
-- te_bridge (fetchItemImageBase) into GlobalState.teStaffItemImageBase; every client passes it to the NUI
-- (client/menu/itemimages.lua). Without an answer the last address stays; without the panel ox_inventory's default.

local REFRESH_MS       = 5 * 60000
local STARTUP_DELAY_MS = 3000
local RETRY_MS         = 30000

-- only addresses the NUI may load: https:// (panel, web server) or nui:// (a resource on the server)
local function isAllowedBase(base)
    return type(base) == "string" and #base <= 300 and base:sub(-1) == "/"
        and (base:match("^https://[^%s\"'<>]+$") ~= nil or base:match("^nui://[%w_%-]+/[^%s\"'<>]*$") ~= nil)
end

local function refresh(retryOnFailure)
    Bridge:fetchItemImageBase(function(base)
        if isAllowedBase(base) then
            if GlobalState.teStaffItemImageBase ~= base then
                GlobalState:set("teStaffItemImageBase", base, true)
                debugPrint("[ItemImages] address from the panel: %s", base)
            end
        elseif retryOnFailure then
            Citizen.SetTimeout(RETRY_MS, function() refresh(true) end)
        end
    end)
end

Citizen.SetTimeout(STARTUP_DELAY_MS, function() refresh(true) end)

Citizen.CreateThread(function()
    while true do
        Citizen.Wait(REFRESH_MS)
        refresh(false)
    end
end)
