-- Update notice of te_bridge (te_bridge/server/status/updates.lua) and the version helpers of te_bridge/imports/lib.lua
-- outside of FiveM: versions, versions.json, one line per version, the setting updateCheck, development states, the download with its
-- API fallback over a stub of Http.external. Start from the repository root: lua5.3 src/test/lua/update_check_test.lua

local failures = 0
local function check(ok, what)
    if not ok then
        failures = failures + 1
        print("FAILED: " .. what)
    end
end

-- just enough of FiveM for both files on the server side
local convars = {}
function GetCurrentResourceName() return "te_bridge" end
function IsDuplicityVersion() return true end
function RegisterNetEvent() end
function GetConvar(name, default) return convars[name] or default end
function GetResourceMetadata() return nil end
exports = setmetatable({ te_bridge = {} }, { __call = function() end })
local timers = {}
Citizen = { SetTimeout = function(ms, fn) timers[#timers + 1] = { ms = ms, fn = fn } end }
local debugLines = {}
function debugPrint(fmt, ...) debugLines[#debugLines + 1] = fmt:format(...) end
local printed = {}
local realPrint = print
print = function(text) printed[#printed + 1] = text end   -- luacheck: ignore 121

-- a JSON decoder only for the answers below: they are registered by text
local answers = {}
json = { decode = function(text)
    if answers[text] == nil then error("broken JSON") end
    return answers[text]
end }

local running = {}
RunningResources = { list = function() return running end }
BridgeVersion = "1.1.0"
Config = {}

-- Http.external stub: [url] = { status, text }; every request is remembered
local responses, requests = {}, {}
Http = { external = function(url, method, _, headers, cb)
    requests[#requests + 1] = { url = url, method = method, headers = headers }
    local r = responses[url]
    if r then cb(r[1], r[2]) end   -- without an answer the timeout of updates.lua answers
end }

dofile("te_bridge/imports/lib.lua")
dofile("te_bridge/server/status/updates.lua")
print = realPrint   -- luacheck: ignore 121

-- ---- versions (lib.lua) ----
check(TE.compareVersions("1.2.3", "1.2.3") == 0, "equal")
check(TE.compareVersions("1.2.3", "1.10.0") == -1, "numeric, not text: 1.2.3 < 1.10.0")
check(TE.compareVersions("v2.0.0", "1.99.99") == 1, "leading v")
check(TE.compareVersions("1.2", "1.2.0") == nil, "unreadable → nil")
check(TE.parseVersion("1.2.3-rc.1").pre == "rc.1", "pre-release part")
check(TE.parseVersion("1.2.3-rc.1+build.5").pre == "rc.1" and TE.parseVersion("1.2.3+build").pre == nil, "build metadata")
check(TE.parseVersion("1.2.3 beta") == nil and TE.parseVersion("1.2.3-rc..1") == nil, "garbage after the version")
-- SemVer 2.0 order, as the panel's SemanticVersion: a pre-release is older than the release of its number
local ordered = { "0.1.0-SNAPSHOT", "0.1.0", "1.0.5-SNAPSHOT", "1.1.0-SNAPSHOT", "1.1.0-alpha", "1.1.0-rc.1",
    "1.1.0-rc.2", "1.1.0-rc.10", "1.1.0", "1.1.1-SNAPSHOT", "1.2.0-SNAPSHOT", "1.2.0" }
for i = 1, #ordered - 1 do
    check(TE.compareVersions(ordered[i], ordered[i + 1]) == -1, ordered[i] .. " < " .. ordered[i + 1])
    check(TE.compareVersions(ordered[i + 1], ordered[i]) == 1, ordered[i + 1] .. " > " .. ordered[i])
end
check(TE.compareVersions("1.1.0-rc.1", "1.1.0-rc.1") == 0 and TE.compareVersions("1.1.0+a", "1.1.0+b") == 0,
    "equal pre-release, build metadata does not count")
check(TE.compareVersions("1.1.0-rc.1", "1.1.0-rc.1.1") == -1, "the shorter pre-release is older")
check(TE.compareVersions("1.1.0-1", "1.1.0-a") == -1, "numbers below text")
-- development states: -SNAPSHOT and unreadable; 0.x releases are releases
check(TE.isDevelopmentVersion("1.2.0-SNAPSHOT") and TE.isDevelopmentVersion("0.1.0-snapshot")
    and TE.isDevelopmentVersion(nil) and TE.isDevelopmentVersion("?"), "-SNAPSHOT and unreadable are development states")
check(not TE.isDevelopmentVersion("0.1.0") and not TE.isDevelopmentVersion("1.0.0")
    and not TE.isDevelopmentVersion("1.2.0-rc.1"), "0.x, releases and release candidates are not")
-- te_bridge_min: a pre-release of te_bridge counts as its release number
check(TE.bridgeMeets("1.1.0", "1.1.0") == true and TE.bridgeMeets("1.2.0", "1.1.0") == true, "release meets")
check(TE.bridgeMeets("1.1.0-SNAPSHOT", "1.1.0") == true, "1.1.0-SNAPSHOT meets 1.1.0 (the working tree of 1.1.0)")
check(TE.bridgeMeets("1.1.0-rc.1", "1.1.0") == true, "a release candidate of 1.1.0 meets 1.1.0")
check(TE.bridgeMeets("1.0.5-SNAPSHOT", "1.1.0") == false and TE.bridgeMeets("1.0.9", "1.1.0") == false, "older fails")
check(TE.bridgeMeets("0.1.0", "1.1.0") == false, "0.x is a real (old) version")
check(TE.bridgeMeets("?", "1.1.0") == nil and TE.bridgeMeets("1.1.0", "soon") == nil and TE.bridgeMeets(nil, "1.1.0") == nil,
    "unreadable → no verdict")

-- ---- versions.json ----
local A = "TopicElite/te-admin-panel"
local good = { schema = 1, repo = A, resources = {
    te_staff = { version = "1.2.0", tag = "v1.2.0", bridgeMin = "1.2.0" },
    te_jobs = { version = "1.1.0", tag = "v1.1.0" },
    te_rc = { version = "1.3.0-rc1", tag = "v1.3.0-rc1" },        -- pre-release: never offered
    te_bad = { version = "soon" },
    te_tag = { version = "1.0.0", tag = "../../evil" },          -- unusable tag → release list
    ["bad name"] = { version = "1.0.0" },
} }
local entries = Updates.parse(good, A)
check(entries and entries.te_staff and entries.te_staff.url == "https://github.com/" .. A .. "/releases/tag/v1.2.0",
    "release address from the tag")
check(entries.te_staff.bridgeMin == "1.2.0" and entries.te_jobs.bridgeMin == nil, "bridgeMin when given")
check(entries.te_rc == nil and entries.te_bad == nil and entries["bad name"] == nil, "unusable entries are left out")
check(entries.te_tag.url == "https://github.com/" .. A .. "/releases", "unsafe tag → list of releases")
local none, why = Updates.parse({ schema = 1, repo = "someone/else", resources = {} }, A)
check(none == nil and why:find("another repository"), "file of another repository refused")
check(Updates.parse({ schema = 2, resources = {} }, A) == nil, "unknown schema refused")
check(Updates.parse({ schema = 1 }, A) == nil, "no resources refused")
check(Updates.parse("text", A) == nil, "no object refused")

-- ---- compare with the running resources ----
local newest = entries
running = {
    { name = "te_staff", version = "1.1.0" },     -- older → update
    { name = "te_jobs", version = "1.1.0" },      -- same → none
    { name = "te_world", version = "1.0.0" },     -- not in the file → none
    { name = "te_tag", version = "soon" },        -- unreadable → never
    { name = "te_rc" },                            -- no version → never
}
local list = Updates.compute(running, newest)
check(#list == 1 and list[1].name == "te_staff" and list[1].running == "1.1.0" and list[1].latest == "1.2.0",
    "only the older running release")
-- development states and release candidates by SemVer: older than the release of their number
local function updatesFor(version)
    return #Updates.compute({ { name = "te_jobs", version = version } }, newest)   -- newest te_jobs: 1.1.0
end
check(updatesFor("1.1.0-SNAPSHOT") == 1, "1.1.0-SNAPSHOT runs, 1.1.0 is released → notice")
check(updatesFor("1.1.0-rc.1") == 1, "a release candidate of 1.1.0 → notice")
check(updatesFor("1.0.0-SNAPSHOT") == 1 and updatesFor("0.1.0") == 1, "older states and 0.x → notice")
check(updatesFor("1.2.0-SNAPSHOT") == 0 and updatesFor("1.1.1-SNAPSHOT") == 0, "a newer working tree → none")
check(updatesFor("1.1.0") == 0 and updatesFor("1.1.0+build.7") == 0, "the same release → none")
check(list[1].bridgeMin == "1.2.0" and list[1].url:find("v1.2.0", 1, true), "fields of the health answer")
check(Updates.line(list[1], "1.1.0"):find("needs te_bridge >= 1.2.0", 1, true), "names the te_bridge it needs")
check(not Updates.line(list[1], "1.2.0"):find("needs", 1, true), "no hint when te_bridge is new enough")
check(not Updates.line(list[1], "1.2.0-SNAPSHOT"):find("needs", 1, true), "te_bridge 1.2.0-SNAPSHOT meets 1.2.0")
check(Updates.line(list[1], "1.1.0-SNAPSHOT"):find("needs te_bridge >= 1.2.0", 1, true), "te_bridge 1.1.0-SNAPSHOT does not")
check(not Updates.line(list[1], "?"):find("needs", 1, true), "no hint when the te_bridge version is unreadable")

-- ---- once per version ----
local lines = Updates.fresh(list, "1.1.0")
check(#lines == 1 and lines[1]:find("update available: te_staff 1.1.0 -> 1.2.0", 1, true), "first time: one line")
check(#Updates.fresh(list, "1.1.0") == 0, "the same version is not named again")
local later = { { name = "te_staff", running = "1.1.0", latest = "1.3.0", url = "x" } }
check(#Updates.fresh(later, "1.1.0") == 1, "a newer version is named again")

-- ---- setting updateCheck, the old convar ----
check(Updates.enabled(), "on by default")
check(Updates.enabled({ updateCheck = true }) and not Updates.enabled({ updateCheck = false }), "the setting decides")
convars.te_bridge_update_check = "true"
check(Updates.enabled(), "the old convar does not switch it")
convars.te_bridge_update_check = "false"
check(Updates.enabled(), "the old convar does not switch it off either")
local warning = Updates.legacyConvarWarning()
check(warning and warning:find("is ignored", 1, true) and warning:find("updateCheck = false", 1, true),
    "a convar still set is named with the new place")
convars.te_bridge_update_check = nil
check(Updates.legacyConvarWarning() == nil, "no convar, no warning")
Config.updateCheck = false
requests = {}
Updates.check()
check(#requests == 0, "switched off: no request at all")
Config.updateCheck = nil

-- ---- fetching: download, API fallback, errors ----
local S = "TopicElite/te-scripts"
local download = function(repo) return "https://github.com/" .. repo .. "/releases/latest/download/versions.json" end
local api = function(repo) return "https://api.github.com/repos/" .. repo .. "/releases/latest" end
answers['{"panel"}'] = good
answers['{"scripts"}'] = { schema = 1, repo = S, resources = { te_garage = { version = "2.0.0", tag = "te_garage-v2.0.0" } } }
answers['{"api"}'] = { assets = {
    { name = "other.zip", browser_download_url = "https://github.com/" .. S .. "/releases/download/x/other.zip" },
    { name = "versions.json", browser_download_url = "https://github.com/" .. S .. "/releases/download/te_garage-v2.0.0/versions.json" },
} }
responses[download(A)] = { 200, '{"panel"}' }
responses[download(S)] = { 0, nil }                                 -- e.g. a redirect that is not followed
responses[api(S)] = { 200, '{"api"}' }
responses["https://github.com/" .. S .. "/releases/download/te_garage-v2.0.0/versions.json"] = { 200, '{"scripts"}' }

running = { { name = "te_staff", version = "1.1.0" }, { name = "te_garage", version = "1.5.0" } }
requests, printed = {}, {}
local result
print = function(text) printed[#printed + 1] = text end   -- luacheck: ignore 121
Updates.check(function(l) result = l end)
print = realPrint   -- luacheck: ignore 121
check(result and #result == 2 and result[1].name == "te_garage" and result[1].latest == "2.0.0",
    "both repositories, te-scripts through the API fallback")
check(requests[1].headers["User-Agent"] == "te_bridge/1.1.0" and requests[1].headers.Authorization == nil,
    "own user agent, no token")
check(#printed == 1 and printed[1]:find("te_garage 1.5.0 -> 2.0.0", 1, true), "only the update not named before is printed")
check(#Updates.list() == 2, "list() keeps the last state")

-- a failing check keeps the last state and stays quiet
responses[download(A)] = { 404, "Not Found" }
responses[download(S)] = { 404, "Not Found" }
responses[api(A)] = { 403, "rate limit" }
responses[api(S)] = { 200, '{"broken' }
debugLines, printed = {}, {}
print = function(text) printed[#printed + 1] = text end   -- luacheck: ignore 121
Updates.check()
print = realPrint   -- luacheck: ignore 121
check(#printed == 0 and #debugLines == 2, "errors: one debug line per repository, nothing else")
check(#Updates.list() == 2, "the last state stays after an error")

-- a release that no longer lists a resource drops it on the next good check
answers['{"panel2"}'] = { schema = 1, repo = A, resources = {} }
responses[download(A)] = { 200, '{"panel2"}' }
Updates.check()
check(#Updates.list() == 1 and Updates.list()[1].name == "te_garage", "the repository's entries are replaced")

-- no answer at all: the timeout answers once
responses = {}
timers = {}
local finished = 0
Updates.check(function() finished = finished + 1 end)
check(finished == 0, "waits for the answers")
for _, t in ipairs(timers) do if t.ms == 10000 then t.fn() end end
for _, t in ipairs(timers) do if t.ms == 10000 then t.fn() end end
check(finished == 1, "the timeouts finish the check once")

if failures > 0 then
    print(("%d check(s) failed"):format(failures))
    os.exit(1)
end
print("update_check_test: all checks passed")
