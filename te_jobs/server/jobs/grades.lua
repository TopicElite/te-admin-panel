-- Grades of a job: checking what the panel sends, following moved grades, reading the framework's
-- grades. Plain Lua without natives (needs only TeJobs.trim from support.lua), so
-- src/test/lua/tejobs_grades_test.lua can load it outside FiveM.
--
-- A grade number is its position in the list (from 0). A grade sent with `from` (its number so far)
-- takes its members along; the result `map` is { [old number] = new number }.

TeJobsGrades = {}

TeJobsGrades.NAME_PATTERN = '^[a-z0-9_]+$'
TeJobsGrades.MAX_GRADES = 30
TeJobsGrades.MAX_SALARY = 1000000

local trim = TeJobs.trim

--- Members of `grade` in the answer of te_bridge getJobMembers; JSON may have turned the keys into text.
function TeJobsGrades.memberCount(counts, grade)
    return tonumber(counts[grade]) or tonumber(counts[tostring(grade)]) or 0
end

--- Names and numbers of the grades a job has now: names = { [name] = true }, nameOf = { [number] = name }.
function TeJobsGrades.index(grades)
    local names, nameOf = {}, {}
    for _, g in ipairs(grades or {}) do
        names[g.name] = true
        nameOf[g.grade] = g.name
    end
    return names, nameOf
end

--- One grade of the input. Names that exist already may stay as they are (also with umlauts or dots
--- from a framework file); new and renamed ones follow NAME_PATTERN.
local function cleanGrade(g, position, existingNames)
    local name = trim(g.name, 50)
    local label = trim(g.label, 50)
    local salary = math.floor(tonumber(g.salary) or -1)
    local nameOk = name:match(TeJobsGrades.NAME_PATTERN) or (name ~= '' and existingNames[name])
    if not nameOk or label == '' or salary < 0 or salary > TeJobsGrades.MAX_SALARY then
        return nil, ('bad_grade:%d'):format(position)
    end
    return { grade = position, name = name, label = label, salary = salary }
end

--- Checks the grades sent for a job. `previousGrades` = the grades it has now (nil for a new job).
--- → grades, map | nil, reason
function TeJobsGrades.clean(input, previousGrades)
    input = type(input) == 'table' and input or {}
    if #input == 0 then return nil, 'no_grades' end
    if #input > TeJobsGrades.MAX_GRADES then return nil, 'too_many_grades' end

    local existingNames, nameOf = TeJobsGrades.index(previousGrades)
    local grades, seen, map, usedFrom = {}, {}, {}, {}
    for i, g in ipairs(input) do
        local grade, reason = cleanGrade(g, i - 1, existingNames)
        if not grade then return nil, reason end
        if seen[grade.name] then return nil, ('duplicate_grade:%s'):format(grade.name) end
        seen[grade.name] = true
        local from = tonumber(g.from)
        if from ~= nil then
            if nameOf[from] == nil then return nil, ('bad_from:%d'):format(from) end
            if usedFrom[from] then return nil, ('duplicate_from:%d'):format(from) end
            usedFrom[from] = true
            map[from] = i - 1
        end
        grades[i] = grade
    end
    return grades, map
end

--- A grade that nobody names in `from` falls away; that works only while it is empty, otherwise the
--- framework drops its members. → number of the first grade still in use | nil
function TeJobsGrades.droppedInUse(previousGrades, map, counts)
    local _, nameOf = TeJobsGrades.index(previousGrades)
    for nr in pairs(nameOf) do
        if map[nr] == nil and TeJobsGrades.memberCount(counts, nr) > 0 then return nr end
    end
    return nil
end

--- Boss grades that name a grade of `grades`, each once, in the order given.
function TeJobsGrades.cleanBossGrades(list, grades)
    local valid = {}
    for _, g in ipairs(grades) do valid[g.name] = true end
    local out, seen = {}, {}
    for _, n in ipairs(type(list) == 'table' and list or {}) do
        n = tostring(n)
        if valid[n] and not seen[n] then out[#out + 1] = n; seen[n] = true end
    end
    return out
end

--- The old boss grades with renamed grades followed (when the panel sends no list of its own).
function TeJobsGrades.followRenames(bossGrades, previousGrades, map, grades)
    local _, nameOf = TeJobsGrades.index(previousGrades)
    local renamed = {}
    for from, new in pairs(map) do renamed[nameOf[from]] = grades[new + 1].name end
    local out = {}
    for _, n in ipairs(bossGrades or {}) do out[#out + 1] = renamed[n] or n end
    return out
end

--- Only the grades that change their number: { [old] = new }, nil when none moves; and how many.
function TeJobsGrades.moved(map)
    local moved, count = {}, 0
    for old, new in pairs(map) do
        if old ~= new then moved[old] = new; count = count + 1 end
    end
    return count > 0 and moved or nil, count
end

--- New minimum grade for a threshold "from grade x" after the move. x fell away → the next higher
--- remaining grade, so a lock never gets looser; no higher one → the highest grade.
function TeJobsGrades.remapMinGrade(map, gradeCount, x)
    x = tonumber(x)
    if x == nil then return nil end
    if map[x] then return map[x] end
    local best
    for old, new in pairs(map) do
        if old > x and (best == nil or old < best.old) then best = { old = old, new = new } end
    end
    return best and best.new or (gradeCount - 1)
end

--- Grade name from a label (QBCore/Qbox grades only have a display name).
local function slug(v)
    v = tostring(v or ''):lower():gsub('[^a-z0-9_]+', '_'):gsub('^_+', ''):gsub('_+$', '')
    return v ~= '' and v or 'grade'
end

--- Grades as te_jobs stores them, from the grades te_bridge reads out of the framework: names made
--- unique, boss flags as a list of names. → grades, bossGrades
function TeJobsGrades.fromFramework(frameworkGrades)
    local grades, bossGrades, used = {}, {}, {}
    for _, g in ipairs(frameworkGrades or {}) do
        local name = trim(g.name, 50)
        if name == '' or used[name] then name = slug(g.label or g.name) end
        while used[name] do name = name .. '_' .. g.grade end
        used[name] = true
        grades[#grades + 1] = {
            grade = tonumber(g.grade) or #grades,
            name = name,
            label = trim(g.label ~= '' and g.label or name, 50),
            salary = math.floor(tonumber(g.salary) or 0),
        }
        if g.boss then bossGrades[#bossGrades + 1] = name end
    end
    return grades, bossGrades
end

--- The grades as te_bridge writes them into the framework, with the boss flag per grade.
function TeJobsGrades.toFramework(grades, bossGrades)
    local boss = {}
    for _, n in ipairs(bossGrades or {}) do boss[n] = true end
    local out = {}
    for _, g in ipairs(grades) do
        out[#out + 1] = { grade = g.grade, name = g.name, label = g.label, salary = g.salary, boss = boss[g.name] == true }
    end
    return out
end

--- Is `gradeNumber` one of the boss grades?
function TeJobsGrades.isBossGrade(grades, bossGrades, gradeNumber)
    for _, g in ipairs(grades) do
        if g.grade == tonumber(gradeNumber) then
            for _, n in ipairs(bossGrades) do if n == g.name then return true end end
        end
    end
    return false
end
