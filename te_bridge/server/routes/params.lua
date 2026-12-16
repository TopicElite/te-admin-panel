-- Query parameters of the panel's routes. Every route is GET with a query: the body of a request is
-- not reliable in FiveM's SetHttpHandler. Pure Lua apart from Http, tested in src/test/lua/routes_params_test.lua.

Routes = {}

local function urlDecode(text)
    text = text:gsub("%+", " ")
    return (text:gsub("%%(%x%x)", function(hex) return string.char(tonumber(hex, 16)) end))
end

--- { name = value } of the query string of `path`, decoded.
function Routes.params(path)
    local params = {}
    local query = path:match("%?(.+)$")
    if not query then return params end
    for key, value in query:gmatch("([^&=]+)=([^&]*)") do
        params[urlDecode(key)] = urlDecode(value)
    end
    return params
end

--- The first of `fields` that is missing or empty in `params`, nil when all are there.
function Routes.firstMissing(params, fields)
    for _, field in ipairs(fields or {}) do
        if params[field] == nil or params[field] == "" then return field end
    end
    return nil
end

function Routes.refuseMissing(response, field)
    Http.sendJson(response, 400, { error = "missing field: " .. field })
end
