-- Grades of te_jobs (te_jobs/server/jobs/grades.lua) outside of FiveM: checking the grades sent by the
-- panel, moving grades with `from`, boss grades, thresholds after a move, grades from the framework.
-- Start from the repository root: lua5.3 src/test/lua/tejobs_grades_test.lua

local failures = 0
local function check(ok, what)
    if not ok then
        failures = failures + 1
        print("FAILED: " .. what)
    end
end

dofile("te_jobs/server/support.lua")
dofile("te_jobs/server/jobs/grades.lua")

local G = TeJobsGrades

local previous = {
    { grade = 0, name = "recruit", label = "Recruit", salary = 10 },
    { grade = 1, name = "officer", label = "Officer", salary = 20 },
    { grade = 2, name = "chef.alt", label = "Chief", salary = 30 },
}

-- A new job: positions become the numbers, text is trimmed
local grades, map = G.clean({
    { name = " recruit ", label = " Recruit ", salary = "10" },
    { name = "boss", label = "Boss", salary = 99.7 },
}, nil)
check(grades and #grades == 2, "two grades")
check(grades[1].grade == 0 and grades[1].name == "recruit" and grades[1].label == "Recruit", "trimmed grade 0")
check(grades[2].grade == 1 and grades[2].salary == 99, "salary rounded down")
check(next(map) == nil, "no move without from")

-- Refusals
local _, why = G.clean({}, nil)
check(why == "no_grades", "no grades refused")
local many = {}
for i = 1, G.MAX_GRADES + 1 do many[i] = { name = "g" .. i, label = "G", salary = 0 } end
_, why = G.clean(many, nil)
check(why == "too_many_grades", "too many grades refused")
_, why = G.clean({ { name = "ok", label = "Ok", salary = 0 }, { name = "Bad Name", label = "B", salary = 0 } }, nil)
check(why == "bad_grade:1", "bad name refused with position")
_, why = G.clean({ { name = "ok", label = "", salary = 0 } }, nil)
check(why == "bad_grade:0", "empty label refused")
_, why = G.clean({ { name = "ok", label = "Ok", salary = G.MAX_SALARY + 1 } }, nil)
check(why == "bad_grade:0", "salary too high refused")
_, why = G.clean({ { name = "ok", label = "Ok", salary = -1 } }, nil)
check(why == "bad_grade:0", "negative salary refused")
_, why = G.clean({ { name = "a", label = "A", salary = 0 }, { name = "a", label = "A2", salary = 0 } }, nil)
check(why == "duplicate_grade:a", "duplicate name refused")

-- An existing name outside the pattern may stay
grades = G.clean({ { name = "chef.alt", label = "Chief", salary = 0 } }, previous)
check(grades and grades[1].name == "chef.alt", "existing odd name kept")
_, why = G.clean({ { name = "chef.neu", label = "Chief", salary = 0 } }, previous)
check(why == "bad_grade:0", "new odd name refused")

-- Moving: officer becomes grade 0, recruit is dropped, chief stays at 2 → 1
grades, map = G.clean({
    { from = 1, name = "officer", label = "Officer", salary = 20 },
    { from = 2, name = "chef.alt", label = "Chief", salary = 30 },
}, previous)
check(map[1] == 0 and map[2] == 1 and map[0] == nil, "from builds the map")
_, why = G.clean({ { from = 7, name = "x", label = "X", salary = 0 } }, previous)
check(why == "bad_from:7", "unknown from refused")
_, why = G.clean({ { from = 1, name = "x", label = "X", salary = 0 }, { from = 1, name = "y", label = "Y", salary = 0 } }, previous)
check(why == "duplicate_from:1", "from twice refused")

local moved, count = G.moved(map)
check(count == 2 and moved[1] == 0 and moved[2] == 1, "moved lists changed numbers")
check(G.moved({ [0] = 0, [1] = 1 }) == nil, "no move without changes")

-- A dropped grade must be empty
check(G.droppedInUse(previous, map, { [0] = 0, [1] = 4 }) == nil, "empty dropped grade ok")
check(G.droppedInUse(previous, map, { ["0"] = 2 }) == 0, "members in dropped grade (text keys)")
check(G.memberCount({ ["3"] = "5" }, 3) == 5, "member count from text key")

-- Thresholds after the move: kept grade follows, dropped grade → next higher remaining, none → highest
check(G.remapMinGrade(map, 2, 1) == 0, "kept grade follows")
check(G.remapMinGrade(map, 2, 0) == 0, "dropped grade 0 → next higher (old 1 → 0)")
check(G.remapMinGrade({ [0] = 0 }, 1, 2) == 0, "nothing higher → highest grade")
check(G.remapMinGrade(map, 2, nil) == nil, "no threshold stays nil")

-- Boss grades
check(table.concat(G.cleanBossGrades({ "officer", "ghost", "officer", 5 }, previous), ",") == "officer", "boss grades cleaned")
local renamed = G.followRenames({ "officer" }, previous, { [1] = 0 }, { { grade = 0, name = "sergeant" } })
check(renamed[1] == "sergeant", "boss grade follows rename")
check(G.isBossGrade(previous, { "officer" }, "1"), "grade 1 is boss")
check(not G.isBossGrade(previous, { "officer" }, 0), "grade 0 is no boss")

-- Grades from the framework: unique names, boss flags, labels
local fromFw, boss = G.fromFramework({
    { grade = 0, name = "", label = "Rookie Cop", salary = "5.9" },
    { grade = 1, name = "rookie_cop", label = "", salary = 0, boss = true },
    { grade = 2, name = "chief", label = "Chief", boss = true },
    { grade = 3, name = "chief", label = "Chief" },
})
check(fromFw[1].name == "rookie_cop" and fromFw[1].salary == 5, "name from label")
check(fromFw[2].name == "grade" and fromFw[2].label == "grade", "taken name without label → 'grade'")
check(fromFw[4].name == "chief_3" and fromFw[4].label == "Chief", "taken name and slug → number added")
check(#boss == 2 and boss[1] == "grade" and boss[2] == "chief", "boss flags as names")
local fw = G.toFramework(fromFw, boss)
check(fw[2].boss == true and fw[1].boss == false, "boss flag back to the framework")

if failures > 0 then
    print(("tejobs_grades_test: %d checks failed"):format(failures))
    os.exit(1)
end
print("tejobs_grades_test: all checks passed")
