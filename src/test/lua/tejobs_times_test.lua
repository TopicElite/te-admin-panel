-- Times in te_jobs and te_world: DATETIME/DATE columns are written in UTC, TIMESTAMP columns (kept as a moment, shown in
-- the time zone of the database session) are only filled by the database and read through UNIX_TIMESTAMP. Looks at
-- the source text. Start from the repository root: lua5.3 src/test/lua/tejobs_times_test.lua

local failures = 0
local function check(ok, what)
    if not ok then
        failures = failures + 1
        print("FAILED: " .. what)
    end
end

local function read(path)
    local file = assert(io.open(path))
    local text = file:read("a")
    file:close()
    return text
end

local FILES = {
    "te_jobs/server/schema.lua", "te_jobs/server/settings.lua", "te_jobs/server/jobs/store.lua", "te_jobs/server/points.lua",
    "te_jobs/server/factionban.lua", "te_jobs/server/services.lua", "te_jobs/server/admin/api.lua",
    "te_world/server/schema.lua", "te_world/server/store.lua", "te_world/server/settings.lua",
}

for _, path in ipairs(FILES) do
    local text = read(path):gsub("%-%-[^\n]*", "")
    for _, fn in ipairs({ "NOW%s*%(", "CURDATE%s*%(", "SYSDATE%s*%(", "LOCALTIME" }) do
        check(not text:upper():find("%f[%w]" .. fn), path .. " asks the database for local time: " .. fn)
    end
    -- outside the table definitions CURRENT_TIMESTAMP would be local time as well
    for line in text:gmatch("[^\n]+") do
        if line:find("CURRENT_TIMESTAMP") then
            check(line:find("TIMESTAMP%s+NULL DEFAULT CURRENT_TIMESTAMP"), path .. ": CURRENT_TIMESTAMP only as default of a TIMESTAMP column")
        end
    end
    for column in text:gmatch("DATE_FORMAT%s*%(%s*([%w_%.]+)") do
        check(not column:find("created_at") and not column:find("updated_at"), path .. ": " .. column .. " read without UNIX_TIMESTAMP")
    end
end

check(read("te_jobs/server/services.lua"):find("UNIX_TIMESTAMP(created_at)", 1, true) ~= nil, "personnel file sends the moment, the page shows it in the player's time zone")

if failures > 0 then
    print(failures .. " check(s) failed")
    os.exit(1)
end
print("te_jobs times: all checks passed")
