-- State of the whole server: maintenance mode, texts in the game, the address of item images and the plate format.

--- The current maintenance state, for the sync at start. callback(nil) means the panel is unreachable
--- and the caller retries; it is not the same as "not active".
local function fetchMaintenance(callback)
    Panel.request("GET", "/api/internal/admin/maintenance", nil, function(status, data)
        if status == Panel.MODULE_OFF then return callback({ active = false }) end
        if status == 200 and data then return callback(data) end
        Panel.failed("fetchMaintenance", status)
        callback(nil)
    end)
end

--- Sends the Discord ids of the players online, gets back those without maintenance access.
--- callback(list), callback(nil) on an error.
local function fetchMaintenanceKickList(discordIds, callback)
    Panel.request("POST", "/api/fivem/maintenance/kick-filter", { discordIds = discordIds }, function(status, data)
        if status == Panel.MODULE_OFF then return callback({}) end
        if status == 200 and data then return callback(data.discordIds or {}) end
        Panel.failed("fetchMaintenanceKickList", status)
        callback(nil)
    end)
end

--- callback(data) with { cards = { [kind] = { upperLine, title, text, footer } }, texts = { [kind] = text } },
--- or nil: te_staff then keeps the texts it has.
local function fetchGameTexts(callback)
    Panel.request("GET", "/api/fivem/server/game-texts", nil, function(status, data)
        if status == 200 and data then return callback(data) end
        Panel.failed("fetchGameTexts", status, debugPrint)
        callback(nil)
    end)
end

--- callback(base) with the address from the panel settings (ends with "/"), callback(nil) without one:
--- te_staff then keeps the address it has.
local function fetchItemImageBase(callback)
    Panel.request("GET", "/api/fivem/server/item-images", nil, function(status, data)
        if status == 200 and data and type(data.base) == "string" then return callback(data.base) end
        Panel.failed("fetchItemImageBase", status, debugPrint)
        callback(nil)
    end)
end

--- callback({ pattern = "@@@ ###", maxLength = 8 }) with the plate format of the panel (Settings → Servers →
--- Database → Plates; @ letter, # digit, * either, anything else literal), callback(nil) without an answer:
--- te_staff then keeps the format it has.
local function fetchPlateFormat(callback)
    Panel.request("GET", "/api/fivem/server/plates", nil, function(status, data)
        if status == 200 and data and type(data.pattern) == "string" and math.tointeger(data.maxLength) then
            return callback({ pattern = data.pattern, maxLength = math.tointeger(data.maxLength) })
        end
        Panel.failed("fetchPlateFormat", status, debugPrint)
        callback(nil)
    end)
end

exports("fetchMaintenance",         fetchMaintenance)
exports("fetchMaintenanceKickList", fetchMaintenanceKickList)
exports("fetchGameTexts",           fetchGameTexts)
exports("fetchItemImageBase",       fetchItemImageBase)
exports("fetchPlateFormat",         fetchPlateFormat)
