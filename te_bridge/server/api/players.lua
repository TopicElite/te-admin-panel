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

-- { source, resource } while a money change of an export runs, see moneyChange.
MoneyCaller = nil

--- Money change through the framework; a successful one is reported to the area banking (fallback "bridge":
--- counts only when no other source of bookings is chosen).
--- removeMoney takes only what the account holds: some frameworks report success for any loaded player or let an
--- account go below zero, and every caller would then hand out goods for money nobody paid. Check and debit run
--- without a yield in between, so two calls in the same moment cannot both pass on one balance.
local function moneyChange(fn)
    return function(src, account, amount, reason)
        local name = frameworkAccount(account)
        if not name then return false, "unknown account" end
        local value = validAmount(amount)
        if not value then return false, "invalid amount" end
        local before = (fn == "setMoney" or fn == "removeMoney") and Framework.call("getMoney", src, name) or nil
        if fn == "removeMoney" then
            if tonumber(before) == nil then return false, "character not loaded" end
            if tonumber(before) < value then return false, "not enough money" end
        end
        local caller = GetInvokingResource()
        -- the framework reports the change by an event of its own while the call runs (integrations/areas/banking.lua)
        MoneyCaller = { source = src, resource = caller }
        -- without a reason the statement names the script that asked, never te_bridge or the export
        local text = type(reason) == "string" and reason ~= "" and reason or caller
        local ok, err = Framework.call(fn, src, name, value, text and text:sub(1, 96) or nil)
        MoneyCaller = nil
        if ok == true and fn == "removeMoney" and value > 0 then
            local after = tonumber(Framework.call("getMoney", src, name))
            if not after or after > tonumber(before) - value then ok, err = false, "refused by the framework" end
        end
        if ok == true and Banking then
            local delta = fn == "addMoney" and value or fn == "removeMoney" and -value
                or (tonumber(before) and value - tonumber(before)) or 0
            Banking.report("bridge", {
                source = src, account = ACCOUNT_ALIASES[tostring(account)], amount = delta,
                reason = text or fn, resource = caller,
            })
        end
        return ok == true, err
    end
end

--- Takes money from a character that is not online (a standing order, garnishment or direct debit of a bank script).
--- Returns true or { error = why }: online (use removeMoney), funds, unknown_account, unknown_character, bad_amount,
--- unsupported. An export across resources returns only its first value, hence the table.
--- The framework loads the money at login and saves it later: an online character is never touched here.
local function removeOfflineMoney(characterId, account, amount, reason)
    local caller = GetInvokingResource()
    if type(characterId) ~= "string" or characterId == "" then return { error = "unknown_character" } end
    local name = frameworkAccount(account)
    if not name then return { error = "unknown_account" } end
    local value = validAmount(amount)
    if not value or value == 0 then return { error = "bad_amount" } end
    local adapter = Framework.get()
    if not adapter or not adapter.removeOfflineMoney then return { error = "unsupported" } end
    if Framework.call("getSourceByCharacterId", characterId) then return { error = "online" } end
    if Framework.call("removeOfflineMoney", characterId, name, value) ~= true then return { error = "funds" } end
    if Banking then
        Banking.report("bridge", {
            characterId = characterId, account = ACCOUNT_ALIASES[tostring(account)], amount = -value,
            reason = type(reason) == "string" and reason or "removeOfflineMoney", resource = caller,
        })
    end
    return true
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

local MAX_NAMES = 500

--- Names of characters by their id, online or not: { [id] = name }. One query for the whole list instead of one per
--- character; an id nobody has is missing in the answer. nil when the database does not answer.
local function getCharacterNames(ids)
    local list, seen = {}, {}
    for _, id in ipairs(type(ids) == "table" and ids or {}) do
        if type(id) == "string" and id ~= "" and not seen[id] and #list < MAX_NAMES then
            seen[id] = true
            list[#list + 1] = id
        end
    end
    if #list == 0 then return {} end
    return Framework.call("characterNames", list)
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
exports("getCharacterNames",      getCharacterNames)
exports("getPlaytime",            function(src) return Framework.call("getPlaytime", src) end)
exports("getSourceByCharacterId", function(id) return Framework.call("getSourceByCharacterId", id) end)
exports("getCharacterSources",    function() return Framework.call("getLoadedSources") or {} end)
exports("getJob",                 function(src) return Framework.call("getJob", src) end)
exports("getGang",                function(src) return Framework.call("getGang", src) end)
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
exports("removeOfflineMoney",     removeOfflineMoney)
exports("setMoney",               moneyChange("setMoney"))

-- the area banking moves bank money of transfers through the same path (reason, money flow)
BridgeMoney = { get = getMoney, add = moneyChange("addMoney"), remove = moneyChange("removeMoney") }
