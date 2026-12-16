-- Outgoing requests of other resources (te_bridge/server/api/external.lua) outside of FiveM.
-- Start from the repository root: lua5.3 src/test/lua/external_test.lua

local failures = 0
local function check(ok, what)
    if not ok then
        failures = failures + 1
        print("FAILED: " .. what)
    end
end

exports = function() end
dofile("te_bridge/server/api/external.lua")

local convars = { sv_tebexSecret = "secret", FIVEMANAGE_MEDIA_API_KEY = "fm" }
local function getConvar(name, default) return convars[name] or default end

-- the targets as shipped in config.default.lua
local config = load(io.open("te_bridge/config/config.default.lua"):read("a"), "config", "t", {})()
local targets = config.external
check(type(targets) == "table" and targets.tebex and targets.youtube and targets.fivemanage, "default targets exist")

local r = External_prepare(targets, "tebex", { path = "payments/tbx-abc123" }, getConvar)
check(r and r.url == "https://plugin.tebex.io/payments/tbx-abc123" and r.method == "GET", "tebex: url below the target")
check(r and r.headers["X-Tebex-Secret"] == "secret" and r.headers["Accept"] == "application/json", "tebex: secret from the convar")

r = External_prepare(targets, "fivemanage", { path = "api/v3/file/presigned-url?fileType=image" }, getConvar)
check(r and r.headers["Authorization"] == "fm", "fivemanage: second convar name when the first is empty")

local _, err = External_prepare(targets, "tebex", { path = "payments/x" }, function(_, d) return d end)
check(err == "convar not set: sv_tebexSecret", "missing convar is named")

_, err = External_prepare(targets, "evil", { path = "x" }, getConvar)
check(err == "unknown target", "unknown target refused")
_, err = External_prepare(targets, nil, { path = "x" }, getConvar)
check(err == "unknown target", "no target refused")

_, err = External_prepare(targets, "tebex", { method = "POST", path = "payments/x", body = "{}" }, getConvar)
check(err == "method not allowed", "only the methods of the target")

for _, path in ipairs({ "/payments", "../x", "a//b", "a b", ("a"):rep(600), 12 }) do
    _, err = External_prepare(targets, "tebex", { path = path }, getConvar)
    check(err == "bad path", "bad path refused: " .. tostring(path):sub(1, 20))
end

_, err = External_prepare(targets, "tebex", { path = "x", body = "{}" }, getConvar)
check(err == "bad body", "no body with GET")

local own = { svc = { url = "https://example.org/api/", methods = { "POST" }, headers = {} } }
r = External_prepare(own, "svc", { method = "post", path = "v1/x", body = "{}" }, getConvar)
check(r and r.method == "POST" and r.headers["Content-Type"] == "application/json" and r.body == "{}", "POST with JSON body")
_, err = External_prepare(own, "svc", { method = "POST", path = "v1/x", body = "{}", contentType = "text/html" }, getConvar)
check(err == "bad content type", "unknown content type refused")
_, err = External_prepare({ svc = { url = "http://example.org/" } }, "svc", { path = "x" }, getConvar)
check(err == "unknown target", "plain http target refused")

if failures > 0 then
    print(("%d check(s) failed"):format(failures))
    os.exit(1)
end
print("all checks passed")
