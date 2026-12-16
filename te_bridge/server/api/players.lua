-- Player, job and money exports, the same on ESX, QBCore and Qbox. Everything answers nil/false when no
-- framework runs or the player has no character loaded.

-- neutral names, the ESX names are accepted as well
local ACCOUNT_ALIASES = { cash = "cash", money = "cash", bank = "bank", black = "black", black_money = "black" }

local function frameworkAccount(account)
    local neutral = ACCOUNT_ALIASES[tostring(account or "")]
    local adapter = Framework.get()
    if not neutral or not adapter then return nil end
    return adapter.accounts[neutral]
end

local function validAmount(amount)
    amount = math.tointeger(tonumber(amount))
    return amount and amount >= 0 and amount or nil
end

--- "esx" | "qbcore" | "qbox" | nil
local function getFramework()
    local adapter = Framework.get()
    return adapter and adapter.name or nil
end

local function getCharacter(src)
    return Framework.call("getCharacter", src)
end

local function getCharacterId(src)
    local c = getCharacter(src)
    return c and c.id or nil
end

local function getCharacterName(src)
    local c = getCharacter(src)
    return c and c.name or nil
end

local function getMoney(src)
    local adapter = Framework.get()
    if not adapter then return nil end
    local result = {}
    for neutral, name in pairs(adapter.accounts) do
        result[neutral] = Framework.call("getMoney", src, name)
    end
    return result
end

--- Money change through the framework; a successful one is reported to the area banking (fallback "bridge":
--- counts only when no other source of bookings is chosen).
local function moneyChange(fn)
    return function(src, account, amount, reason)
        local name = frameworkAccount(account)
        if not name then return false, "unknown account" end
        local value = validAmount(amount)
        if not value then return false, "invalid amount" end
        local before = fn == "setMoney" and Framework.call("getMoney", src, name) or nil
        local ok, err = Framework.call(fn, src, name, value, type(reason) == "string" and reason:sub(1, 96) or nil)
        if ok == true and Banking then
            local delta = fn == "addMoney" and value or fn == "removeMoney" and -value
                or (tonumber(before) and value - tonumber(before)) or 0
            Banking.report("bridge", {
                source = src, account = ACCOUNT_ALIASES[tostring(account)], amount = delta,
                reason = type(reason) == "string" and reason or fn, resource = GetInvokingResource(),
            })
        end
        return ok == true, err
    end
end

local function setJob(src, name, grade)
    local ok, err = Framework.call("setJob", src, name, math.tointeger(tonumber(grade)) or 0)
    return ok == true, err
end

--- For a job creator, which checks names, grades and members first; runs in a thread.
--- def = { name, label, whitelisted, type, grades = { { grade, name, label, salary, boss } } } (grades 0, 1, …),
--- map = { [old grade] = new grade } or nil. Returns true or { error = reason }: an export across
--- resources returns only its first value.
local function saveJob(def, map)
    if type(def) ~= "table" or type(def.name) ~= "string" or type(def.grades) ~= "table" or #def.grades == 0 then
        return { error = "bad_data" }
    end
    if not Framework.get() then return { error = "no_framework" } end
    local ok, err = Framework.call("saveJob", def, type(map) == "table" and map or nil)
    return ok == true or { error = tostring(err or "framework_error") }
end

local function deleteJob(name)
    if type(name) ~= "string" or name == "" then return { error = "bad_data" } end
    if not Framework.get() then return { error = "no_framework" } end
    local ok, err = Framework.call("deleteJob", name)
    return ok == true or { error = tostring(err or "framework_error") }
end

--- Members of a job per grade, online and offline: { [grade] = count } | nil. ESX and QBCore save the job of an
--- online character late (on logout or their save interval), so the database alone missed a player who just got
--- the job: online characters count with their live job, the database only for the others (no one twice).
local function getJobMembers(name)
    if type(name) ~= "string" or name == "" then return nil end
    local online, live = {}, {}
    for _, src in ipairs(Framework.call("getLoadedSources") or {}) do
        local id = getCharacterId(src)
        if id then
            online[#online + 1] = id
            local job = Framework.call("getJob", src)
            if job and job.name == name then
                local grade = math.tointeger(tonumber(job.grade)) or 0
                live[grade] = (live[grade] or 0) + 1
            end
        end
    end
    local counts, complete = Framework.call("jobMembers", name, online)
    if not counts or complete then return counts end
    for grade, n in pairs(live) do counts[grade] = (counts[grade] or 0) + n end
    return counts
end

exports("getFramework",           getFramework)
exports("getCharacter",           getCharacter)
exports("getCharacterId",         getCharacterId)
exports("getCharacterName",       getCharacterName)
exports("getPlaytime",            function(src) return Framework.call("getPlaytime", src) end)
exports("getSourceByCharacterId", function(id) return Framework.call("getSourceByCharacterId", id) end)
exports("getCharacterSources",    function() return Framework.call("getLoadedSources") or {} end)
exports("getJob",                 function(src) return Framework.call("getJob", src) end)
exports("setJob",                 setJob)
exports("jobExists",              function(name, grade) return Framework.call("jobExists", name, math.tointeger(tonumber(grade)) or 0) == true end)
exports("getJobs",                function() return Framework.call("getJobs") end)
exports("getJobMembers",          getJobMembers)
exports("getJobEmployees",        function(name) return type(name) == "string" and Framework.call("jobEmployees", name) or nil end)
exports("setDuty",                function(src, on) return Framework.call("setDuty", src, on == true) == true end)
exports("saveJob",                saveJob)
exports("deleteJob",              deleteJob)
exports("registerUsableItem",     function(item, fn)
    if type(item) ~= "string" or item == "" or type(fn) ~= "function" and type(fn) ~= "table" then return false end
    return Framework.call("registerUsableItem", item, fn) == true
end)
exports("getMoney",               getMoney)
exports("addMoney",               moneyChange("addMoney"))
exports("removeMoney",            moneyChange("removeMoney"))
exports("setMoney",               moneyChange("setMoney"))

-- the area banking moves bank money of transfers through the same path (reason, money flow)
BridgeMoney = { get = getMoney, add = moneyChange("addMoney"), remove = moneyChange("removeMoney") }
