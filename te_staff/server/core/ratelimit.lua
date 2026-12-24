-- Minimum time in ms between two calls of the same kind by one player; unlisted kinds use DEFAULT_GAP_MS.

local DEFAULT_GAP_MS = 200

local MIN_GAP_MS = {
    action               = 200,
    devAction            = 200,
    devLaserLog          = 1000,
    requestOpen          = 2000,
    requestMoney         = 500,
    requestVehicles      = 500,
    requestPlayerDetail  = 300,
    requestAllHealthData = 3000,
    requestItemList      = 1000,
    requestJobPicker     = 1000,
    openAdminTool        = 1000,
    itemGive               = 1000,
    requestItemGiveTargets = 1000,
    -- the bundle window is used by every player, not only by staff
    bundleOpen   = 500,
    bundleAction = 250,
}

local lastCall = {}

function checkRateLimit(src, kind)
    local now = GetGameTimer()
    lastCall[src] = lastCall[src] or {}
    local last = lastCall[src][kind] or 0
    if (now - last) < (MIN_GAP_MS[kind] or DEFAULT_GAP_MS) then return false end
    lastCall[src][kind] = now
    return true
end

AddEventHandler('playerDropped', function()
    lastCall[source] = nil
end)
