-- Moving job grades in one CASE (te_bridge server/framework/jobremap.lua) outside of FiveM.
-- Start from the repository root: lua5.3 src/test/lua/jobremap_test.lua

local failures = 0
local function check(ok, what)
    if not ok then
        failures = failures + 1
        print("FAILED: " .. what)
    end
end

dofile("te_bridge/server/framework/jobremap.lua")

check(JobRemap.cases(nil) == nil, "no map, nothing moves")
check(JobRemap.cases({}) == nil, "empty map, nothing moves")
check(JobRemap.cases({ [0] = 0, [1] = 1 }) == nil, "grades that keep their number do not move")

local one = JobRemap.cases({ [2] = 3 })
check(one.when == "WHEN 2 THEN 3" and one.list == "2", "one grade moves")

local swap = JobRemap.cases({ [1] = 2, [2] = 1, [3] = 3 })
local whens = {}
for w in swap.when:gmatch("WHEN %d+ THEN %d+") do whens[#whens + 1] = w end
table.sort(whens)
check(#whens == 2 and whens[1] == "WHEN 1 THEN 2" and whens[2] == "WHEN 2 THEN 1", "a swap in one CASE")
local olds = {}
for n in swap.list:gmatch("%d+") do olds[#olds + 1] = n end
table.sort(olds)
check(#olds == 2 and olds[1] == "1" and olds[2] == "2", "only the moving grades are listed")

local text = JobRemap.cases({ ["4"] = "5" })
check(text.when == "WHEN 4 THEN 5", "numbers as text (map from JSON)")
check(JobRemap.cases({ ["1; DROP TABLE jobs"] = 2, [1.5] = 2 }) == nil, "only integers get into the SQL")

if failures > 0 then
    print(("%d check(s) failed"):format(failures))
    os.exit(1)
end
print("all checks passed")
