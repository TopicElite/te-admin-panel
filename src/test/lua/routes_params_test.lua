-- Query parameters of te_bridge's routes (server/routes/params.lua) outside of FiveM.
-- Start from the repository root: lua5.3 src/test/lua/routes_params_test.lua

local failures = 0
local function check(ok, what)
    if not ok then
        failures = failures + 1
        print("FAILED: " .. what)
    end
end

local sent = {}
Http = { sendJson = function(response, status, data) sent[#sent + 1] = { response = response, status = status, data = data } end }
dofile("te_bridge/server/routes/params.lua")

local p = Routes.params("/v1/player/kick?source=12&reason=Too+fast%21&kickedBy=Some%20One")
check(p.source == "12", "plain value")
check(p.reason == "Too fast!", "plus is a space, %21 is decoded")
check(p.kickedBy == "Some One", "%20 is a space")

check(next(Routes.params("/v1/server/health")) == nil, "no query, no parameters")
check(Routes.params("/v1/x?a=&b=2").a == "", "an empty value stays empty")
check(Routes.params("/v1/x?def=%7B%22name%22%3A%22police%22%7D").def == '{"name":"police"}', "JSON in a parameter")
check(Routes.params("/v1/x?id=char1%3Aabc").id == "char1:abc", "encoded character key")

check(Routes.firstMissing({ a = "1", b = "2" }, { "a", "b" }) == nil, "all fields there")
check(Routes.firstMissing({ a = "1", b = "" }, { "a", "b" }) == "b", "an empty field counts as missing")
check(Routes.firstMissing({ b = "2" }, { "a", "b" }) == "a", "the first missing field in order")
check(Routes.firstMissing({}, nil) == nil, "no required fields")

Routes.refuseMissing("response", "plate")
check(sent[1].status == 400 and sent[1].data.error == "missing field: plate", "missing field answers 400 with its name")

if failures > 0 then
    print(("%d check(s) failed"):format(failures))
    os.exit(1)
end
print("all checks passed")
