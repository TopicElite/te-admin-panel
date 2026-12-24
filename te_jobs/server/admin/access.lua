-- Who may do what in the admin UI (web/), and how often. Plain Lua without natives, so
-- src/test/lua/tejobs_admin_test.lua can load it outside FiveM. server/admin/api.lua asks here before every call.
--
-- Two levels. 'full' = the ACE command.jobadmin (or the staff right named in admin.staffRight): everything. 'edit' =
-- the staff right named in admin.staffEditRight: jobs, grades, locations and settings of a job, but neither deleting
-- a job nor the game rules and faction bans, which decide for the whole server.

TeJobsAdmin = {}

TeJobsAdmin.ACE = 'command.jobadmin'
-- Ids of the two admin tools of te_bridge. The second one is hidden: it only carries the smaller right.
TeJobsAdmin.TOOL_FULL = 'jobs'
TeJobsAdmin.TOOL_EDIT = 'edit'

--- Call of the UI → level it needs. A call that is not listed is refused.
TeJobsAdmin.NEEDS = {
    menu = 'edit',
    job = 'edit',
    createJob = 'edit',
    saveJob = 'edit',
    saveSettings = 'edit',
    savePoint = 'edit',
    deletePoint = 'edit',
    gotoPoint = 'edit',
    deleteJob = 'full',
    rules = 'full',
    saveRules = 'full',
    resetRules = 'full',
    bans = 'full',
    setBan = 'full',
    removeBan = 'full',
}

--- Calls that only read. They share a gap of their own, so opening a job right after saving is not refused.
local READS = { menu = true, job = true, rules = true, bans = true }
local READ_GAP_MS = 100
local WRITE_GAP_MS = 400

--- Level of a player; `allowed(tool)` asks te_bridge. → 'full' | 'edit' | nil
function TeJobsAdmin.level(allowed)
    if allowed(TeJobsAdmin.TOOL_FULL) then return 'full' end
    if allowed(TeJobsAdmin.TOOL_EDIT) then return 'edit' end
    return nil
end

function TeJobsAdmin.permits(level, call)
    local need = TeJobsAdmin.NEEDS[call]
    if not need or not level then return false end
    return level == 'full' or need == level
end

--- The name of a staff right from the settings; nil for false, empty or anything else.
function TeJobsAdmin.rightName(value)
    return type(value) == 'string' and value ~= '' and value or nil
end

--- Minimum time between two calls of one player, reading and writing counted apart.
function TeJobsAdmin.limiter()
    local last = {}
    return {
        allow = function(src, call, now)
            local kind = READS[call] and 'read' or 'write'
            local gap = READS[call] and READ_GAP_MS or WRITE_GAP_MS
            local own = last[src] or {}
            last[src] = own
            if own[kind] and now - own[kind] < gap then return false end
            own[kind] = now
            return true
        end,
        forget = function(src) last[src] = nil end,
    }
end
