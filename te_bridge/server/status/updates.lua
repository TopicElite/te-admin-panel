-- Update notice for the public te_ resources (docs/bridge.md#updates): every release of the two public repositories
-- carries a file versions.json with the newest version of each of its resources. te_bridge fetches both files 2 min
-- after its start and then every 12 h (plus up to 30 min, so not every server asks at the same moment) and names each
-- running resource with a newer release once per runtime in the console. Setting updateCheck = false (config) = never.
-- No token, no server identifier: two plain downloads. The result goes to the panel with the health answer (updates)
-- and to te_staff (export getUpdates, notice for admins).

Updates = {}

-- Fixed here, not in the settings: this is no service for other resources.
Updates.REPOS = { "TopicElite/te-admin-panel", "TopicElite/te-scripts" }

local FIRST_CHECK_MS = 2 * 60 * 1000
local INTERVAL_MS = 12 * 60 * 60 * 1000
local JITTER_MS = 30 * 60 * 1000
local TIMEOUT_MS = 10000
local MANUAL_GAP_S = 60
local SAFE_TAG = "^[%w%._%-]+$"

local latest = {}       -- [resource] = { version, tag, bridgeMin, url, repo }, the last state that could be read
local reported = {}     -- [resource .. "@" .. version] = true: each version once per runtime
local lastCheck = 0     -- os.time() of the last check that was started
local checking = false

--- Setting updateCheck of te_bridge's config: on unless it is false.
function Updates.enabled(config)
    return (config or Config).updateCheck ~= false
end

--- Convars carry only secrets and connection data; the switch moved into the config. A convar still set is named once at the start.
function Updates.legacyConvarWarning(getConvar)
    local value = (getConvar or GetConvar)("te_bridge_update_check", "")
    if value == "" then return nil end
    return ("convar te_bridge_update_check (%s) is ignored: set updateCheck = false in te_bridge/config/config.lua"
        .. " instead and remove the line from server.cfg"):format(value)
end

--- A version a release may offer: MAJOR.MINOR.PATCH, no pre-release (never offered, like the panel's notice).
local function releaseVersion(text)
    local v = TE.parseVersion(text)
    return v ~= nil and v.pre == nil
end

--- The decoded versions.json of `repo` → { [resource] = { version, tag, bridgeMin, url, repo } }, or nil and a reason.
--- Entries without a usable version are left out; a file of another repository is refused as a whole.
function Updates.parse(data, repo)
    if type(data) ~= "table" then return nil, "not an object" end
    if data.schema ~= 1 then return nil, "unknown schema " .. tostring(data.schema) end
    if data.repo ~= nil and data.repo ~= repo then return nil, "file of another repository: " .. tostring(data.repo) end
    if type(data.resources) ~= "table" then return nil, "no resources" end
    local out = {}
    for name, entry in pairs(data.resources) do
        if type(name) == "string" and name:match("^[%w_%-]+$") and type(entry) == "table"
            and releaseVersion(entry.version) then
            local tag = type(entry.tag) == "string" and entry.tag:match(SAFE_TAG) and entry.tag or nil
            out[name] = {
                version   = entry.version,
                tag       = tag,
                bridgeMin = TE.parseVersion(entry.bridgeMin) and entry.bridgeMin or nil,
                url       = ("https://github.com/%s/releases%s"):format(repo, tag and ("/tag/" .. tag) or ""),
                repo      = repo,
            }
        end
    end
    return out
end

--- Running resources ({ { name, version }, ... }) against the newest releases → { { name, running, latest, url,
--- bridgeMin }, ... } sorted by name. Ordered by SemVer (TE.compareVersions): a working tree 1.1.0-SNAPSHOT or a
--- release candidate 1.1.0-rc.1 is older than the release 1.1.0 and gets the notice, 1.2.0-SNAPSHOT against 1.1.0 not.
--- An unreadable running version is never compared.
function Updates.compute(running, newest)
    local list = {}
    for _, r in ipairs(running or {}) do
        local release = newest[r.name]
        if release and type(r.version) == "string"
            and TE.compareVersions(r.version, release.version) == -1 then
            list[#list + 1] = { name = r.name, running = r.version, latest = release.version, url = release.url,
                bridgeMin = release.bridgeMin }
        end
    end
    table.sort(list, function(a, b) return a.name < b.name end)
    return list
end

--- The console line of one update; adds the te_bridge it needs when this one is older.
function Updates.line(update, bridgeVersion)
    local line = ("update available: %s %s -> %s  %s"):format(update.name, update.running, update.latest, update.url)
    if update.bridgeMin and TE.bridgeMeets(bridgeVersion, update.bridgeMin) == false then
        line = line .. (" (needs te_bridge >= %s)"):format(update.bridgeMin)
    end
    return line
end

--- The lines of updates not named before in this runtime (and remembers them).
function Updates.fresh(list, bridgeVersion)
    local lines = {}
    for _, update in ipairs(list) do
        local key = update.name .. "@" .. update.latest
        if not reported[key] then
            reported[key] = true
            lines[#lines + 1] = Updates.line(update, bridgeVersion)
        end
    end
    return lines
end

--- The updates of the running resources against the last state that could be read.
function Updates.list()
    return Updates.compute(RunningResources.list(), latest)
end

--- Replaces the known releases of one repository.
function Updates.store(repo, entries)
    for name, entry in pairs(latest) do
        if entry.repo == repo then latest[name] = nil end
    end
    for name, entry in pairs(entries) do latest[name] = entry end
end

-- ---- fetching ----

local function headers()
    return { ["User-Agent"] = "te_bridge/" .. tostring(BridgeVersion), ["Accept"] = "application/json" }
end

--- GET with a timeout: cb(status, text) once; status 0 = no answer within TIMEOUT_MS.
local function get(url, cb)
    local done = false
    local function finish(status, text)
        if done then return end
        done = true
        cb(status, text)
    end
    Http.external(url, "GET", nil, headers(), finish, { followLocation = true })
    Citizen.SetTimeout(TIMEOUT_MS, function() finish(0, nil) end)
end

local function decode(text)
    if type(text) ~= "string" or text == "" then return nil end
    local ok, data = pcall(json.decode, text)
    return ok and data or nil
end

--- The asset address of versions.json in the latest release, read through the API (fallback when the download
--- address answers nothing usable, for example when redirects are not followed).
local function assetUrl(repo, cb)
    get(("https://api.github.com/repos/%s/releases/latest"):format(repo), function(status, text)
        local data = status == 200 and decode(text)
        if type(data) ~= "table" or type(data.assets) ~= "table" then return cb(nil, "API " .. tostring(status)) end
        for _, asset in ipairs(data.assets) do
            local url = type(asset) == "table" and asset.name == "versions.json" and asset.browser_download_url
            if type(url) == "string" and url:sub(1, #("https://github.com/" .. repo .. "/")) == "https://github.com/" .. repo .. "/" then
                return cb(url)
            end
        end
        cb(nil, "no versions.json in the latest release")
    end)
end

--- Fetches versions.json of one repository: cb(entries) or cb(nil, reason).
function Updates.fetch(repo, cb)
    local function parsed(status, text)
        if status ~= 200 then return nil, "HTTP " .. tostring(status) end
        local data = decode(text)
        if not data then return nil, "broken JSON" end
        return Updates.parse(data, repo)
    end
    get(("https://github.com/%s/releases/latest/download/versions.json"):format(repo), function(status, text)
        local entries = parsed(status, text)
        if entries then return cb(entries) end
        assetUrl(repo, function(url, why)
            if not url then return cb(nil, why) end
            get(url, function(status2, text2)
                local entries2, reason = parsed(status2, text2)
                cb(entries2, reason)
            end)
        end)
    end)
end

--- One check of both repositories; afterwards prints what is new and calls done(list) when given.
function Updates.check(done)
    if checking or not Updates.enabled() then
        if done then done(Updates.list()) end
        return
    end
    checking = true
    lastCheck = os.time()
    local pending = #Updates.REPOS
    for _, repo in ipairs(Updates.REPOS) do
        Updates.fetch(repo, function(entries, reason)
            if entries then
                Updates.store(repo, entries)
            else
                -- nothing released yet (404), no network, rate limit: quiet, the last state stays
                debugPrint("update check %s: %s", repo, tostring(reason))
            end
            pending = pending - 1
            if pending > 0 then return end
            checking = false
            local list = Updates.list()
            for _, line in ipairs(Updates.fresh(list, BridgeVersion)) do
                print("^3[te_bridge] " .. line .. "^0")
            end
            if done then done(list) end
        end)
    end
end

--- Console command `te_bridge updates`: the last state, and a new check at most once a minute.
function Updates.command()
    if not Updates.enabled() then
        print("[te_bridge] update check is off (updateCheck = false in te_bridge/config/config.lua)")
        return
    end
    local function show(list)
        if #list == 0 then
            print("^2[te_bridge] updates: every known te_ resource is up to date^0")
            return
        end
        print(("^3[te_bridge] updates: %d^0"):format(#list))
        for _, update in ipairs(list) do print("  " .. Updates.line(update, BridgeVersion)) end
    end
    if os.time() - lastCheck < MANUAL_GAP_S or checking then
        return show(Updates.list())
    end
    print("[te_bridge] checking for updates ...")
    Updates.check(show)
end

--- For te_staff and other scripts: the updates of the running resources, { { name, running, latest, url, bridgeMin } }.
exports("getUpdates", function() return Updates.list() end)

local function schedule(delay)
    Citizen.SetTimeout(delay, function()
        Updates.check()
        schedule(INTERVAL_MS + math.random(0, JITTER_MS))
    end)
end

do
    local warning = Updates.legacyConvarWarning()
    if warning then print("^3[te_bridge] WARN: " .. warning .. "^0") end
end

schedule(FIRST_CHECK_MS)
