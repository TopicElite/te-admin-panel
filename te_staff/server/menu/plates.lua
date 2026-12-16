-- Plate format for "add vehicle to database", from the panel (Settings → Servers → Database → Plates).
-- Fetched at start and every REFRESH_MS through te_bridge (`fetchPlateFormat`). Without an answer the last format
-- stays; without the panel DEFAULT applies (ABC 123, at most 8).
-- Pattern: @ a letter, # a digit, * a letter or a digit, anything else stays as it is.

Plates = {}

local DEFAULT          = { pattern = '@@@ ###', maxLength = 8 }
local REFRESH_MS       = 5 * 60000
local RETRY_MS         = 30000
local STARTUP_DELAY_MS = 3000
local LETTERS          = 'ABCDEFGHIJKLMNOPQRSTUVWXYZ'
local DIGITS           = '0123456789'
local MAX_PLATE_LENGTH = 8

local format = DEFAULT

-- the limits of PlateFormat in the panel: 1 to 8 characters, the pattern not longer than the longest plate
local function validFormat(f)
    if type(f) ~= 'table' or type(f.pattern) ~= 'string' then return false end
    local maxLength = math.tointeger(f.maxLength)
    return maxLength ~= nil and maxLength >= 1 and maxLength <= MAX_PLATE_LENGTH
        and #f.pattern >= 1 and #f.pattern <= maxLength
        and f.pattern:match('^[A-Z0-9 @#*]+$') ~= nil and f.pattern:match('[@#*]') ~= nil
end

local function refresh(retryOnFailure)
    -- pcall: an older te_bridge without the export leaves the default in place instead of an error
    local ok = pcall(function()
        Bridge:fetchPlateFormat(function(answer)
            if validFormat(answer) then
                format = { pattern = answer.pattern, maxLength = math.tointeger(answer.maxLength) }
            elseif retryOnFailure then
                Citizen.SetTimeout(RETRY_MS, function() refresh(true) end)
            end
        end)
    end)
    if not ok then debugPrint('[Plates] te_bridge has no fetchPlateFormat, default format %s', DEFAULT.pattern) end
end

Citizen.SetTimeout(STARTUP_DELAY_MS, function() refresh(true) end)
Citizen.CreateThread(function()
    while true do
        Citizen.Wait(REFRESH_MS)
        refresh(false)
    end
end)

local function pick(chars)
    local r = math.random(1, #chars)
    return chars:sub(r, r)
end

function Plates.generate()
    return (format.pattern:gsub('[@#*]', function(c)
        if c == '@' then return pick(LETTERS) end
        if c == '#' then return pick(DIGITS) end
        return pick(LETTERS .. DIGITS)
    end))
end

function Plates.maxLength()
    return format.maxLength
end
