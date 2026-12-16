-- Item data between JSON (te_items.data, te_item_report.definition) and the Lua file ox_inventory
-- loads. Vectors travel as {"__vec":[x,y,z]}; functions cannot be stored, toJson drops them and says so.

LuaData = {}

local MAX_DEPTH = 50
local KEYWORDS = {
    ["and"] = true, ["break"] = true, ["do"] = true, ["else"] = true, ["elseif"] = true, ["end"] = true,
    ["false"] = true, ["for"] = true, ["function"] = true, ["goto"] = true, ["if"] = true, ["in"] = true,
    ["local"] = true, ["nil"] = true, ["not"] = true, ["or"] = true, ["repeat"] = true, ["return"] = true,
    ["then"] = true, ["true"] = true, ["until"] = true, ["while"] = true,
}
local VECTOR_TYPES = { vector2 = 2, vector3 = 3, vector4 = 4 }

local function isVector(value)
    return VECTOR_TYPES[type(value)] ~= nil
end

local function isSequence(t)
    local n = 0
    for _ in pairs(t) do n = n + 1 end
    for i = 1, n do
        if t[i] == nil then return false end
    end
    return true
end

local function number(n)
    if n ~= n or n == math.huge or n == -math.huge then return "0" end
    if math.type(n) == "integer" then return tostring(n) end
    local text = ("%.17g"):format(n)
    if tonumber(("%.15g"):format(n)) == n then text = ("%.15g"):format(n) end
    if not text:find("[%.eEn]") then text = text .. ".0" end
    return text
end

local function key(k)
    if type(k) == "string" and k:match("^[%a_][%w_]*$") and not KEYWORDS[k] then return k end
    if type(k) == "number" then return "[" .. number(k) .. "]" end
    return "[" .. ("%q"):format(tostring(k)) .. "]"
end

local function sortedKeys(t)
    local keys = {}
    for k in pairs(t) do keys[#keys + 1] = k end
    table.sort(keys, function(a, b)
        local ta, tb = type(a), type(b)
        if ta ~= tb then return ta == "number" end
        return a < b
    end)
    return keys
end

local function write(value, indent, depth, out)
    local kind = type(value)
    if kind == "string" then
        out[#out + 1] = ("%q"):format(value):gsub("\\\n", "\\n")
    elseif kind == "number" then
        out[#out + 1] = number(value)
    elseif kind == "boolean" then
        out[#out + 1] = tostring(value)
    elseif kind == "table" then
        if depth > MAX_DEPTH then error("item data nested too deep") end
        local vec = value.__vec
        if type(vec) == "table" and #vec >= 2 and #vec <= 4 then
            local parts = {}
            for i = 1, #vec do parts[i] = number(tonumber(vec[i]) or 0) end
            out[#out + 1] = ("vector%d(%s)"):format(#vec, table.concat(parts, ", "))
            return
        end
        if next(value) == nil then
            out[#out + 1] = "{}"
            return
        end
        local inner = indent .. "\t"
        out[#out + 1] = "{\n"
        if isSequence(value) then
            for i = 1, #value do
                out[#out + 1] = inner
                write(value[i], inner, depth + 1, out)
                out[#out + 1] = ",\n"
            end
        else
            for _, k in ipairs(sortedKeys(value)) do
                out[#out + 1] = inner .. key(k) .. " = "
                write(value[k], inner, depth + 1, out)
                out[#out + 1] = ",\n"
            end
        end
        out[#out + 1] = indent .. "}"
    else
        out[#out + 1] = "nil"
    end
end

--- Lua source of a data value (tables, strings, numbers, booleans, {__vec = {…}}).
function LuaData.toLua(value, indent)
    local out = {}
    write(value, indent or "", 0, out)
    return table.concat(out)
end

--- A Lua value made fit for json.encode: vectors become {__vec = {…}}, functions are dropped.
--- Returns the value and true when something had to be dropped.
function LuaData.toJson(value, depth)
    depth = depth or 0
    local kind = type(value)
    if kind == "function" then return nil, true end
    if isVector(value) then
        local list = { value.x, value.y }
        if VECTOR_TYPES[kind] >= 3 then list[3] = value.z end
        if VECTOR_TYPES[kind] == 4 then list[4] = value.w end
        return { __vec = list }, false
    end
    if kind ~= "table" then
        if kind == "userdata" then return nil, true end
        return value, false
    end
    if depth > MAX_DEPTH then return nil, true end
    -- a function passed between resources arrives as a callable reference table
    if rawget(value, "__cfx_functionReference") then return nil, true end
    local copy, dropped = {}, false
    for k, v in pairs(value) do
        local converted, lost = LuaData.toJson(v, depth + 1)
        if lost then dropped = true end
        if converted ~= nil and (type(k) == "string" or type(k) == "number") then copy[k] = converted end
    end
    return copy, dropped
end
