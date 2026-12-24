-- Licenses of a character (server): hunting, fishing, weapons … issued and revoked by a license script.
--   hasLicense(owner, type)    -> true | false, nil when no script answers
--   getLicenses(owner)         -> { { type, issuedAt?, expiresAt?, issuedByName?, soon? } }, nil = unknown
--   getLicenseHolders(type)    -> { { identifier, name?, expiresAt?, soon? } }, nil = unknown
--   grantLicense(owner, type), revokeLicense(owner, type)   (since 1.2.0)
--                              -> true, or false and why: invalid | unsupported | offline | refused
-- owner = server id of an online player or the character id (identifier). Times are Unix seconds.
-- Known: esx_license, the metadata `licences` of QBCore/Qbox. No fallback: without one nobody holds a license
-- as far as the bridge knows (nil). Holders of a license (holders) only from a provider in custom/.

Integrations.area("licenses", {
    side = "server",
    required = { "has" },
    optional = { "list", "holders", "grant", "revoke" },
    custom = "has",
})

-- QBCore and Qbox keep licenses as flags in the metadata `licences` of a character (online only).
local function qbPlayer(owner)
    local src = tonumber(owner) or exports[GetCurrentResourceName()]:getSourceByCharacterId(owner)
    if not src then return nil end
    if GetResourceState("qbx_core") == "started" then return exports.qbx_core:GetPlayer(src) end
    return FrameworkObject.get("qb").Functions.GetPlayer(src)
end

local function qbLicences(owner)
    local player = qbPlayer(owner)
    local metadata = player and player.PlayerData and player.PlayerData.metadata
    return metadata and metadata.licences or nil
end

--- The other licenses of the character stay as they are.
local function qbSet(owner, kind, held)
    local player = qbPlayer(owner)
    if not player or not player.PlayerData then return false, "offline" end
    local licences = {}
    for name, value in pairs((player.PlayerData.metadata or {}).licences or {}) do licences[name] = value end
    licences[kind] = held
    player.Functions.SetMetaData("licences", licences)
    return true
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
    grant = function(owner, kind) return qbSet(owner, kind, true) end,
    revoke = function(owner, kind) return qbSet(owner, kind, false) end,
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

--- esx_license stays silent about a type its table `licenses` does not have, so the result is read back.
local function esxSet(owner, kind, held)
    local src = onlineSource(owner)
    if not src then return false, "offline" end
    if (esxAwait("esx_license:checkLicense", src, kind) == true) == held then return true end
    esxAwait(held and "esx_license:addLicense" or "esx_license:removeLicense", src, kind)
    if (esxAwait("esx_license:checkLicense", src, kind) == true) == held then return true end
    return false, "refused"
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
    grant = function(owner, kind) return esxSet(owner, kind, true) end,
    revoke = function(owner, kind) return esxSet(owner, kind, false) end,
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

    local function change(fn, owner, kind)
        if not validOwner(owner) or type(kind) ~= "string" or kind == "" then return false, "invalid" end
        local provider = Integrations.get("licenses")
        if not provider or type(provider[fn]) ~= "function" then return false, "unsupported" end
        local ok, done, why = Integrations.call("licenses", fn, owner, kind)
        if ok and done == true then return true end
        return false, ok and why or "refused"
    end

    exports("grantLicense", function(owner, kind) return change("grant", owner, kind) end)
    exports("revokeLicense", function(owner, kind) return change("revoke", owner, kind) end)
end
