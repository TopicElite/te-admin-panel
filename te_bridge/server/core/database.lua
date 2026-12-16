-- Queries on the game database through oxmysql. Lookups answer cb(taken, err):
--   cb(true, nil) taken · cb(false, nil) free · cb(nil, 'failed') query failed, never read as free ·
--   cb(nil, 'busy') refused by the overload guard, try again shortly

-- oxmysql does not call back on an SQL error: without this watchdog the caller (and the player
-- waiting for an answer) would hang forever.
local QUERY_TIMEOUT_MS = 5000
local TRANSACTION_TIMEOUT_MS = QUERY_TIMEOUT_MS * 4

Db = {}
Lookup = {}

--- oxmysql query with a watchdog: cb(result) once, cb(nil) on an SQL error or after QUERY_TIMEOUT_MS.
function Db.query(query, params, cb)
    local done = false
    local function finish(result)
        if done then return end
        done = true
        if cb then cb(result) end
    end
    SetTimeout(QUERY_TIMEOUT_MS, function()
        if not done then
            errorPrint("database query without answer after %d ms: %s", QUERY_TIMEOUT_MS, query)
            finish(nil)
        end
    end)
    local ok, err = pcall(function() exports.oxmysql:query(query, params, finish) end)
    if not ok then
        errorPrint("database query failed (%s): %s", query, tostring(err))
        finish(nil)
    end
end

--- Db.query for code running in a thread: the result, or nil on an error or timeout.
function Db.await(query, params)
    local p = promise.new()
    Db.query(query, params, function(result) p:resolve(result) end)
    return Citizen.Await(p)
end

--- Several statements in one transaction (oxmysql), for code running in a thread. queries =
--- { { query = "...", values = { ... } }, ... }. True when committed; false on an error or timeout.
function Db.transaction(queries)
    local p = promise.new()
    local done = false
    local function finish(ok)
        if done then return end
        done = true
        p:resolve(ok == true)
    end
    SetTimeout(TRANSACTION_TIMEOUT_MS, function()
        if not done then
            errorPrint("database transaction without answer after %d ms", TRANSACTION_TIMEOUT_MS)
            finish(false)
        end
    end)
    local ok, err = pcall(function() exports.oxmysql:transaction(queries, finish) end)
    if not ok then
        errorPrint("database transaction failed: %s", tostring(err))
        finish(false)
    end
    return Citizen.Await(p)
end


-- Overload guard of the lookups, three independent steps against all callers together (a limit per
-- player is up to the caller):
-- 1. cache: the same question is not asked again within CACHE_TTL_MS. Short, because the answer is
--    information, not a reservation. At CACHE_MAX entries the cache is cleared as a whole.
-- 2. window: no more than GLOBAL_LIMIT real queries per GLOBAL_WINDOW_MS, the rest gets 'busy'
--    instead of a queue that only moves the load.
-- 3. in flight: callers asking what is being asked right now wait for that one query.
local CACHE_TTL_MS     = 30000
local CACHE_MAX        = 500
local GLOBAL_LIMIT     = 10
local GLOBAL_WINDOW_MS = 1000

local cache      = {}   -- [key] = { value = bool, expires = ms }
local cacheCount = 0
local pending    = {}   -- [key] = { cb, ... } while its query runs
local windowStart, windowCount = 0, 0

local function cachePut(key, value)
    if cache[key] == nil then
        if cacheCount >= CACHE_MAX then
            cache, cacheCount = {}, 0
            debugPrint("lookup cache cleared (limit %d reached)", CACHE_MAX)
        end
        cacheCount = cacheCount + 1
    end
    cache[key] = { value = value, expires = GetGameTimer() + CACHE_TTL_MS }
end

local function cacheGet(key)
    local hit = cache[key]
    if not hit then return nil end
    if GetGameTimer() >= hit.expires then
        cache[key] = nil
        cacheCount = cacheCount - 1
        return nil
    end
    return hit
end

local function globalAllow()
    local now = GetGameTimer()
    if (now - windowStart) >= GLOBAL_WINDOW_MS then
        windowStart, windowCount = now, 0
    end
    if windowCount >= GLOBAL_LIMIT then return false end
    windowCount = windowCount + 1
    return true
end

--- Runs a "SELECT COUNT(*) AS cnt ..." and answers whether it counted anything. COUNT instead of
--- "SELECT 1 ... LIMIT 1": an empty result is then clearly an error, not "no row".
function Lookup.count(key, query, params, cb)
    local hit = cacheGet(key)
    if hit then cb(hit.value, nil) return end

    local waiters = pending[key]
    if waiters then
        waiters[#waiters + 1] = cb
        return
    end

    if not globalAllow() then
        cb(nil, 'busy')
        return
    end

    pending[key] = { cb }

    local function finish(value, err)
        local list = pending[key]
        if not list then return end          -- answered already (timeout or callback)
        pending[key] = nil
        if err == nil then cachePut(key, value) end
        for _, waiting in ipairs(list) do waiting(value, err) end
    end

    Db.query(query, params, function(result)
        local row   = type(result) == 'table' and result[1] or nil
        local count = row and tonumber(row.cnt) or nil
        if count == nil then finish(nil, 'failed') else finish(count > 0, nil) end
    end)
end

