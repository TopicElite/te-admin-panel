-- Format of the character key (setting characterIdFormat), the same templates as the panel's schema
-- mapping (docs/game-database.md): "char{slot}:{license}", "Char{slot}-{license}" (free prefix),
-- "{license}", "{citizenid}". "auto" takes any "<letters><slot><: . _ ->hex" key apart and counts every
-- other key as slot 1. The only place in Lua that takes a key apart. Pure Lua, tested in
-- src/test/lua/characterid_test.lua.

CharacterKey = {}

local PLACEHOLDERS = {
    slot      = "(%d%d?)",
    license   = "(%x+)",
    citizenid = "(%w+)",
}
local AUTO_PATTERN = "^[%a_]+(%d%d?)[:%._%-]%x+$"

--- Lua pattern and placeholder order of a template; nil + reason when it is no valid format.
function CharacterKey.compile(template)
    if type(template) ~= "string" or template == "" or #template > 60 then return nil, "empty or too long" end
    local pattern, names, index, last = { "^" }, {}, 1, nil
    while index <= #template do
        local name, stop = template:match("^{(%a+)}()", index)
        if name then
            if not PLACEHOLDERS[name] then return nil, "unknown placeholder {" .. name .. "}" end
            if last == "placeholder" then return nil, "two placeholders side by side" end
            for _, seen in ipairs(names) do
                if seen == name then return nil, "placeholder {" .. name .. "} twice" end
            end
            names[#names + 1] = name
            pattern[#pattern + 1] = PLACEHOLDERS[name]
            index, last = stop, "placeholder"
        else
            local text, after = template:match("^([%w_:%.%-]+)()", index)
            if not text then return nil, ("character '%s' not allowed"):format(template:sub(index, index)) end
            pattern[#pattern + 1] = (text:gsub("[%^%$%(%)%%%.%[%]%*%+%-%?]", "%%%0"))
            index, last = after, "text"
        end
    end
    local has = {}
    for _, name in ipairs(names) do has[name] = true end
    if (has.license and has.citizenid) or (not has.license and not has.citizenid) then
        return nil, "exactly one of {license} and {citizenid}"
    end
    if has.slot and not has.license then return nil, "{slot} only together with {license}" end
    pattern[#pattern + 1] = "$"
    return { pattern = table.concat(pattern), names = names, slot = has.slot == true, template = template }
end

local current = nil   -- compiled setting, false = auto

--- Uses [format] ("auto" or a template); an invalid template falls back to auto with a warning.
function CharacterKey.configure(format)
    if format == nil or format == "auto" then
        current = false
        return
    end
    local compiled, err = CharacterKey.compile(format)
    if not compiled then
        print(("^3[te_bridge] characterIdFormat '%s' is not valid (%s), using auto^0"):format(tostring(format), err))
        current = false
        return
    end
    current = compiled
end

--- The setting as the health answer reports it.
function CharacterKey.format()
    return current and current.template or "auto"
end

--- Slot of a character key: from the key where the format has one, else 1 (one character per key form).
--- nil when the key does not fit an explicit format.
function CharacterKey.slot(id)
    id = tostring(id or "")
    if current == nil then CharacterKey.configure(Config and Config.characterIdFormat) end
    if not current then
        return tonumber(id:match(AUTO_PATTERN)) or 1
    end
    local values = { id:match(current.pattern) }
    if #values == 0 then return nil end
    if not current.slot then return 1 end
    for i, name in ipairs(current.names) do
        if name == "slot" then return tonumber(values[i]) end
    end
    return 1
end
