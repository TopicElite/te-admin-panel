-- Licenses of a character (server): hunting, fishing, weapons … issued and revoked by a license script.
--   hasLicense(owner, type)    -> true | false, nil when no script answers
--   getLicenses(owner)         -> { { type, issuedAt?, expiresAt?, issuedByName?, soon? } }, nil = unknown
--   getLicenseHolders(type)    -> { { identifier, name?, expiresAt?, soon? } }, nil = unknown
-- owner = server id of an online player or the character id (identifier). Times are Unix seconds.
-- Known: esx_license, the metadata `licences` of QBCore/Qbox. No fallback: without one nobody holds a license
-- as far as the bridge knows (nil). Holders of a license (holders) only from a provider in custom/.

Integrations.area("licenses", {
    side = "server",
    required = { "has" },
    optional = { "list", "holders" },
    custom = "has",
})

-- QBCore and Qbox keep licenses as flags in the metadata `licences` of a character (online only).
local function qbLicences(owner)
    local src = tonumber(owner) or exports[GetCurrentResourceName()]:getSourceByCharacterId(owner)
    if not src then return nil end
    local player
    if GetResourceState("qbx_core") == "started" then
        player = exports.qbx_core:GetPlayer(src)
    else
        player = FrameworkObject.get("qb").Functions.GetPlayer(src)
    end
    local metadata = player and player.PlayerData and player.PlayerData.metadata
    return metadata and metadata.licences or nil
end

Integrations.provide("licenses", {
    id = "qbcore",
    resources = { "qbx_core", "qb-core" },
    has = function(owner, kind)
        local licences = qbLicences(owner)
        if not licences then return nil end
        return licences[kind] == true
    end,
    list = function(owner)
        local licences = qbLicences(owner)
        if not licences then return nil end
        local list = {}
        for kind, held in pairs(licences) do
            if held == true then list[#list + 1] = { type = kind } end
        end
        return list
    end,
})

--- esx_license answers through a callback and only for online players.
local function esxAwait(event, src, kind)
    local p = promise.new()
    local cb = function(result) p:resolve(result) end
    if kind then TriggerEvent(event, src, kind, cb) else TriggerEvent(event, src, cb) end
    SetTimeout(5000, function() if p.state == 0 then p:resolve(nil) end end)
    return Citizen.Await(p)
end

local function onlineSource(owner)
    local src = tonumber(owner)
    if src then return src end
    return exports[GetCurrentResourceName()]:getSourceByCharacterId(owner)
end

Integrations.provide("licenses", {
    id = "esx_license",
    resources = { "esx_license" },
    has = function(owner, kind)
        local src = onlineSource(owner)
        if not src then return nil end
        return esxAwait("esx_license:checkLicense", src, kind) == true
    end,
    list = function(owner)
        local src = onlineSource(owner)
        if not src then return nil end
        local list = {}
        for _, l in ipairs(esxAwait("esx_license:getLicenses", src) or {}) do list[#list + 1] = { type = l.type } end
        return list
    end,
})

if Integrations.IS_SERVER then
    local function validOwner(owner)
        return (type(owner) == "number") or (type(owner) == "string" and owner ~= "")
    end

    exports("hasLicense", function(owner, kind)
        if not validOwner(owner) or type(kind) ~= "string" then return nil end
        local ok, has = Integrations.call("licenses", "has", owner, kind)
        if not ok or has == nil then return nil end
        return has == true
    end)

    exports("getLicenses", function(owner)
        if not validOwner(owner) then return nil end
        local ok, list = Integrations.call("licenses", "list", owner)
        return ok and type(list) == "table" and list or nil
    end)

    exports("getLicenseHolders", function(kind)
        if type(kind) ~= "string" then return nil end
        local ok, list = Integrations.call("licenses", "holders", kind)
        return ok and type(list) == "table" and list or nil
    end)
end
