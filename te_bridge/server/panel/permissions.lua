-- Rights of the team: groups, ACEs, ranks, character rights and the admin log.

local DEFAULT_DESIGN = { theme = "pure_black", corners = "sharp", accent = "crimson" }

local function fetchUserConfig(discordId, callback)
    Panel.request("GET", "/api/internal/admin/user-config/" .. discordId, nil, function(status, data)
        callback(status == 200 and data or { groups = {}, aces = {} })
    end)
end

--- Groups with priority, default flag and parent, for the sync at start. callback(nil) means the panel is
--- unreachable and the caller retries; an empty list means there are no groups.
local function fetchGroupSync(callback)
    Panel.request("GET", "/api/internal/admin/group-sync", nil, function(status, data)
        if status == Panel.MODULE_OFF then return callback({}) end
        if status == 200 and data then return callback(data) end
        Panel.failed("fetchGroupSync", status)
        callback(nil)
    end)
end

--- The resolved primary group of a player with all groups and ACEs. charIdentifier is optional: it is
--- not known before the character is chosen.
local function fetchResolvedGroup(discordId, charIdentifier, callback)
    local path = "/api/internal/admin/resolve-group?discordId=" .. tostring(discordId)
    if charIdentifier and charIdentifier ~= "" then
        path = path .. "&charIdentifier=" .. Panel.encodeId(charIdentifier)
    end
    Panel.request("GET", path, nil, function(status, data)
        if status == Panel.MODULE_OFF then return callback(nil) end
        if status == 200 and data and data.group then return callback(data) end
        Panel.failed("fetchResolvedGroup", status)
        callback(nil)
    end)
end

local function fetchGroupAces(callback)
    Panel.request("GET", "/api/internal/admin/group-aces", nil, function(status, data)
        callback(status == 200 and data or {})
    end)
end

local function fetchIcGroup(discordId, callback)
    Panel.request("GET", "/api/internal/admin/ic-group/" .. discordId, nil, function(status, data)
        callback(status == 200 and data and data.group or "none")
    end)
end

--- callback(data) on 200, callback(nil) on 204 (no character rights), callback(nil, status) on an error.
--- te_staff keeps its cached rights on an error instead of taking them away.
local function fetchCharConfig(charIdentifier, callback)
    Panel.request("GET", "/api/internal/admin/char-config?charIdentifier=" .. Panel.encodeId(charIdentifier), nil, function(status, data)
        if status == 200 then return callback(data) end
        if status == 204 then return callback(nil) end
        Panel.failed("fetchCharConfig", status)
        callback(nil, status or 0)
    end)
end

--- callback(rank, permissions, groupName, groupColor). The design of the in-game menu rides along in
--- the permissions under keys starting with `_`, so it reaches the NUI without another callback chain.
local function loadAdminRank(discordId, callback)
    Panel.request("GET", "/api/internal/admin/rank/" .. discordId, nil, function(status, data)
        if status ~= 200 or not data or not data.rank then return callback(nil, nil) end
        local permissions = data.permissions or {}
        permissions.dutyRequired = data.dutyRequired == true
        -- every IC right (panel setting "FiveM group with all IC rights"); an older panel sends nothing
        if type(data.allRights) == "boolean" then permissions._allRights = data.allRights end
        permissions._designTheme   = data.designTheme   or DEFAULT_DESIGN.theme
        permissions._designCorners = data.designCorners or DEFAULT_DESIGN.corners
        permissions._designAccent  = data.designAccent  or DEFAULT_DESIGN.accent
        callback(data.rank, permissions, data.groupName, data.groupColor)
    end)
end

local function persistentAction(action, body, callback)
    Panel.request("POST", "/api/internal/admin/" .. action, body, function(status, data)
        callback(status, data or {})
    end)
end

local function logAction(body)
    EventQueue.push("/api/internal/admin/log", "AdminLog", body)
end

exports("fetchUserConfig",    fetchUserConfig)
exports("fetchGroupSync",     fetchGroupSync)
exports("fetchResolvedGroup", fetchResolvedGroup)
exports("fetchGroupAces",     fetchGroupAces)
exports("fetchIcGroup",       fetchIcGroup)
exports("fetchCharConfig",    fetchCharConfig)
exports("loadAdminRank",      loadAdminRank)
exports("persistentAction",   persistentAction)
exports("logAction",          logAction)
