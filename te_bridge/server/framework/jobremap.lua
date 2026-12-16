-- Moving the grades of a job (saveJob with a map) in one CASE, so all rows change at once and two
-- grades never share a number in between. Pure Lua, tested in src/test/lua/jobremap_test.lua.

JobRemap = {}

--- { when = "WHEN 1 THEN 2 …", list = "1,…" } for the grades that really move, nil when none moves.
--- Only integers get into the SQL text.
function JobRemap.cases(map)
    local when, list = {}, {}
    for old, new in pairs(map or {}) do
        old, new = math.tointeger(tonumber(old)), math.tointeger(tonumber(new))
        if old and new and old ~= new then
            when[#when + 1] = ("WHEN %d THEN %d"):format(old, new)
            list[#list + 1] = tostring(old)
        end
    end
    if #when == 0 then return nil end
    return { when = table.concat(when, " "), list = table.concat(list, ",") }
end
