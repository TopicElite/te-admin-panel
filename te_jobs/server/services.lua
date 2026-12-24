-- Exports for the app "Dienste" of te_apps (setting Services.resource = 'te_jobs' there): company directory,
-- the jobs of a character with duty and shop, members, and the boss menu (staff, grades, hiring, personnel
-- file, bonus, business account, menu card). Framework, money, duty and multijob only through te_bridge.
-- Which jobs are listed and how comes from the job data (`services`, panel job creator) with
-- Config.services.directory as default (TeJobsDirectory); picture, "opened by hand" and menu card live in
-- te_jobs_services, hire date, suspension and duty minutes in te_jobs_staff, the personnel file in
-- te_jobs_staff_notes. Answers are tables ({ ok = true, ... } / { ok = false, reason = ... }) because an export
-- returns only its first value across resources.

local Jobs = TeJobs.Jobs
local bridge = TeJobs.bridge

local NOTE_CATS = { notiz = true, lob = true, verwarnung = true, ausbildung = true }
local ACTOR = 'te_jobs:services'

local stored = {}   -- job -> { logo, open, menu }

local function settings()
    return type(Config.services) == 'table' and Config.services or {}
end

local function directory()
    local d = settings().directory
    return type(d) == 'table' and d or {}
end

-- job data first, the config entry as default (server/directory.lua)
local function entryOf(job)
    local data = Jobs[job]
    return TeJobsDirectory.entry(directory()[job], data and data.services)
end

local function load()
    TeJobs.AwaitSchema()
    local fresh = {}
    for _, row in ipairs(MySQL.query.await('SELECT job, logo, `open`, menu FROM te_jobs_services') or {}) do
        local menu = TeJobs.decodeTable(row.menu)
        fresh[row.job] = { logo = row.logo, open = row.open == 1 or row.open == true, menu = menu }
    end
    stored = fresh
end

CreateThread(load)

local function storedOf(job)
    return stored[job] or { open = false, menu = {} }
end

local function saveStored(job, data)
    stored[job] = data
    MySQL.query.await([[INSERT INTO te_jobs_services (job, logo, `open`, menu) VALUES (?, ?, ?, ?)
        ON DUPLICATE KEY UPDATE logo = VALUES(logo), `open` = VALUES(`open`), menu = VALUES(menu)]],
        { job, data.logo, data.open and 1 or 0, json.encode(data.menu or {}) })
end

local isLink = TeJobsDirectory.isLink

local function defaultJob()
    TeJobs.AwaitSettings()
    return TeJobsRules.defaultJob(Config)
end

local function gradeOf(job, number)
    for _, g in ipairs(job and job.grades or {}) do
        if g.grade == tonumber(number) then return g end
    end
    return nil
end

local function topGrade(job)
    local top = 0
    for _, g in ipairs(job.grades or {}) do if g.grade > top then top = g.grade end end
    return top
end

-- boss grades of the job; a job without any (mirror of the framework) has its highest grade as boss
local function isBoss(job, grade)
    if not job then return false end
    if type(job.bossGrades) == 'table' and #job.bossGrades > 0 then
        return TeJobsGrades.isBossGrade(job.grades, job.bossGrades, grade)
    end
    return tonumber(grade) == topGrade(job)
end

local function characterOf(src)
    local id = bridge('getCharacterId', src)
    return type(id) == 'string' and id or nil
end

local function nameOf(src)
    local name = bridge('getCharacterName', src)
    return type(name) == 'string' and name ~= '' and name or GetPlayerName(src) or '?'
end

local function notify(src, text, kind)
    bridge('notify', src, { title = L('services_title'), text = text, kind = kind or 'inform' })
end

--- { [job] = grade } of the character: the current job plus the jobs of a multijob script
local function heldJobs(src)
    local held = {}
    local current = bridge('getJob', src)
    if current and current.name then held[current.name] = tonumber(current.grade) or 0 end
    local char = characterOf(src)
    local extra = char and bridge('getMultijobs', char)
    if type(extra) == 'table' then
        for _, j in ipairs(extra) do
            local name = j.name or j.job or j.jobname
            if type(name) == 'string' and held[name] == nil then held[name] = tonumber(j.grade or j.rank) or 0 end
        end
    end
    held[defaultJob()] = nil
    return held, current
end

local function staffRow(job, char)
    return MySQL.single.await('SELECT joined_at, suspended, duty_minutes FROM te_jobs_staff WHERE job = ? AND character_id = ?', { job, char })
end

local function setStaff(job, char, column, value)
    MySQL.query.await(('INSERT INTO te_jobs_staff (job, character_id, %s) VALUES (?, ?, ?) ON DUPLICATE KEY UPDATE %s = VALUES(%s)')
        :format(column, column, column), { job, char, value })
end

local function onDutyCount(job)
    local list = bridge('getOnDutySources', { job })
    return type(list) == 'table' and #list or 0
end

local function onlineWithJob(job)
    local out = {}
    for _, src in ipairs(bridge('getCharacterSources') or {}) do
        local j = bridge('getJob', src)
        if j and j.name == job then out[#out + 1] = { source = src, job = j } end
    end
    return out
end

local function sourceOf(char)
    local src = type(char) == 'string' and bridge('getSourceByCharacterId', char)
    return tonumber(src)
end

--- Tells an employee what the boss changed about him; nobody to tell while he is offline.
local function tellStaff(char, kind, key, ...)
    local target = sourceOf(char)
    if target then notify(target, L(key, ...), kind) end
end

--- Grade the character holds in the job (current job, multijob script, else the framework's list of employees with
--- the offline ones); nil = does not work there.
local function gradeHeld(job, char)
    if type(char) ~= 'string' or char == '' or #char > 100 then return nil end
    local src = sourceOf(char)
    local current = src and bridge('getJob', src)
    if current and current.name == job then return tonumber(current.grade) or 0 end
    local extra = bridge('getMultijobs', char)
    for _, j in ipairs(type(extra) == 'table' and extra or {}) do
        if (j.name or j.job or j.jobname) == job then return tonumber(j.grade or j.rank) or 0 end
    end
    if src then return nil end
    for _, person in ipairs(bridge('getJobEmployees', job) or {}) do
        if person.id == char then return tonumber(person.grade) or 0 end
    end
    return nil
end

local function isSuspended(job, char)
    local row = char and staffRow(job, char)
    return row ~= nil and (row.suspended == 1 or row.suspended == true)
end

-- Directory --------------------------------------------------------------------------------------------

local function ServiceList()
    TeJobs.AwaitReady()
    local out = {}
    for _, name in ipairs(TeJobsDirectory.names(directory(), Jobs)) do
        local e = entryOf(name)
        if e and e.show ~= false then
            local job = Jobs[name]
            local mine = storedOf(name)
            local blips = {}
            for _, b in ipairs(type(e.blips) == 'table' and e.blips or {}) do
                if tonumber(b.x) and tonumber(b.y) then blips[#blips + 1] = { x = tonumber(b.x), y = tonumber(b.y), title = tostring(b.title or '') } end
            end
            out[#out + 1] = {
                name = name, label = e.label or (job and job.label) or name, show = true,
                logo = mine.logo or (isLink(e.logo) and e.logo or nil),
                call = e.call ~= false, message = e.message ~= false, place = type(e.place) == 'string' and e.place or '',
                blips = blips, state = e.top == true,
            }
        end
    end
    return out
end

local function GetManualOpenSocieties()
    local out = {}
    for _, name in ipairs(TeJobsDirectory.names(directory(), Jobs)) do
        local e = entryOf(name)
        if e and e.shop == true then out[name] = true end
    end
    return out
end

local function GetOpenSocieties()
    local out = {}
    for name, data in pairs(stored) do
        if data.open then out[name] = true end
    end
    return out
end

local function GetPlayersWithJob(job)
    local out = {}
    if type(job) ~= 'string' then return out end
    for _, m in ipairs(onlineWithJob(job)) do
        out[#out + 1] = { source = m.source, identifier = characterOf(m.source) }
    end
    return out
end

-- Own jobs ---------------------------------------------------------------------------------------------

local function leaveBanDays(job)
    local days = math.floor(tonumber(settings().leaveBanDays) or 0)
    if days <= 0 or not job then return 0 end
    TeJobs.AwaitSettings()
    return TeJobsRules.isFactionType(Config, job.type) and days or 0
end

local function JobState(src)
    TeJobs.AwaitReady()
    local held, current = heldJobs(src)
    local char = characterOf(src)
    local list = {}
    for name, grade in pairs(held) do
        local job = Jobs[name]
        local e = entryOf(name) or {}
        local g = gradeOf(job, grade)
        local active = current and current.name == name or false
        local suspended = isSuspended(name, char)
        list[#list + 1] = {
            name = name, label = job and job.label or name, grade = grade,
            gradeLabel = (g and g.label) or (active and current.gradeLabel) or tostring(grade),
            salary = g and g.salary or 0,
            active = active, duty = active and current.onDuty ~= false, autoDuty = e.autoDuty == true,
            onDuty = onDutyCount(name), shop = e.shop == true, open = storedOf(name).open,
            boss = isBoss(job, grade) and not suspended, menu = e.menu == true, crime = false,
            suspended = suspended,
            leaveBan = leaveBanDays(job),
        }
    end
    table.sort(list, function(a, b)
        if a.active ~= b.active then return a.active end
        return tostring(a.label):lower() < tostring(b.label):lower()
    end)
    return { me = char, jobs = list }
end

local function activate(src, name, grade)
    if bridge('setJob', src, name, grade) == false then return false end
    return true
end

local function JobAction(src, name, op)
    TeJobs.AwaitReady()
    local held, current = heldJobs(src)
    local grade = type(name) == 'string' and held[name]
    if grade == nil then return { ok = false, reason = 'wrong_job' } end
    local e = entryOf(name) or {}
    local active = current and current.name == name
    local char = characterOf(src)

    if op == 'activate' then
        if active then return { ok = true } end
        if not activate(src, name, grade) then return { ok = false, reason = 'error' } end
        -- many frameworks put a new current job on duty
        if isSuspended(name, char) then bridge('setDuty', src, false) end
        return { ok = true }
    end

    if op == 'duty' then
        if e.autoDuty == true then return { ok = false, reason = 'auto' } end
        local suspended = isSuspended(name, char)
        local on = not (active and current.onDuty ~= false)
        if on and suspended then return { ok = false, reason = 'suspended' } end
        if not active then
            if not activate(src, name, grade) then return { ok = false, reason = 'error' } end
            on = true
        end
        if bridge('setDuty', src, on) ~= true then return { ok = false, reason = 'error' } end
        return { ok = true, onDuty = on }
    end

    if op == 'shop' then
        if e.shop ~= true then return { ok = false, reason = 'no_shop' } end
        if not active or not (current.onDuty ~= false or e.autoDuty == true) then return { ok = false, reason = 'no_duty' } end
        local data = storedOf(name)
        data.open = not data.open
        saveStored(name, data)
        return { ok = true, open = data.open }
    end

    return { ok = false, reason = 'error' }
end

local function JobLeave(src, name)
    TeJobs.AwaitReady()
    local held, current = heldJobs(src)
    if type(name) ~= 'string' or held[name] == nil then return { ok = false, reason = 'wrong_job' } end
    local char = characterOf(src)
    if char and bridge('getMultijobs', char) ~= nil then bridge('removeMultijob', char, name) end
    if current and current.name == name then bridge('setJob', src, defaultJob(), 0) end
    if char then MySQL.query.await('DELETE FROM te_jobs_staff WHERE job = ? AND character_id = ?', { name, char }) end
    local days = leaveBanDays(Jobs[name])
    if days > 0 and char then exports[GetCurrentResourceName()]:SetFactionBan(char, days, 'left ' .. name, ACTOR) end
    return { ok = true, ban = days }
end

local function JobMembers(src, name)
    local held = heldJobs(src)
    if type(name) ~= 'string' or held[name] == nil then return nil end
    local job = Jobs[name]
    local out = {}
    for _, m in ipairs(onlineWithJob(name)) do
        local g = gradeOf(job, m.job.grade)
        out[#out + 1] = {
            identifier = characterOf(m.source), name = nameOf(m.source),
            gradeLabel = (g and g.label) or m.job.gradeLabel or '', duty = m.job.onDuty ~= false, me = m.source == src,
        }
    end
    table.sort(out, function(a, b) return tostring(a.name):lower() < tostring(b.name):lower() end)
    return out
end

local function JobLogo(src, name, url)
    local held = heldJobs(src)
    local grade = type(name) == 'string' and held[name]
    if grade == nil or not isBoss(Jobs[name], grade) or isSuspended(name, characterOf(src)) then return { ok = false, reason = 'not_boss' } end
    if not isLink(url) then return { ok = false, reason = 'bad_link' } end
    local data = storedOf(name)
    data.logo = url
    saveStored(name, data)
    return { ok = true }
end

-- Boss menu -------------------------------------------------------------------------------------------

local admin = {}
local LOCK_MS = 15000
local HIRE_AGAIN_MS = 20000
local WARN_MS = 60000

local moneyLock, asked, warned = {}, {}, {}

--- One line per player and minute for a call the window never offers.
local function suspicious(ctx, op, why)
    local now = GetGameTimer()
    if warned[ctx.src] and now - warned[ctx.src] < WARN_MS then return end
    warned[ctx.src] = now
    bridge('log', 'boss_menu_refused', 'warn', ctx.src, { job = ctx.name, action = op, reason = why, grade = ctx.grade })
end

AddEventHandler('playerDropped', function()
    warned[source] = nil
end)

--- The person a boss acts on: somebody else who works in the job and does not outrank the boss. A colleague of the same
--- grade counts: jobs often have a single boss grade, and a wrong promotion must stay reversible.
local function staffMember(ctx, op, char)
    if type(char) ~= 'string' or char == ctx.char then return nil, 'denied' end
    local grade = gradeHeld(ctx.name, char)
    if not grade then return nil, 'member' end
    if grade > ctx.grade then
        suspicious(ctx, op, 'higher rank')
        return nil, 'rank'
    end
    return grade
end

--- Money of the business account: one booking at a time per job. fn(…) → like an admin function.
local function booked(ctx, fn, ...)
    local now = GetGameTimer()
    local lock = moneyLock[ctx.name]
    if lock and now - lock.at < LOCK_MS then return nil, 'busy' end
    local mine = { at = now }
    moneyLock[ctx.name] = mine
    local ok, result, reason = pcall(fn, ...)
    if moneyLock[ctx.name] == mine then moneyLock[ctx.name] = nil end
    if not ok then error(result, 0) end
    return result, reason
end

local function isoDate(value)
    if type(value) ~= 'string' then return nil end
    local y, m, d = value:match('^(%d%d%d%d)%-(%d%d)%-(%d%d)')
    if not y then return nil end
    return ('%s-%s-%s'):format(y, m, d)
end

function admin.employees(ctx)
    local list = bridge('getJobEmployees', ctx.name)
    if type(list) ~= 'table' then list = {} end
    local byId, out = {}, {}
    for _, p in ipairs(list) do
        if type(p.id) == 'string' and not byId[p.id] then
            byId[p.id] = { identifier = p.id, name = p.name, grade = p.grade }
            out[#out + 1] = byId[p.id]
        end
    end
    -- holders through a multijob script whose framework job is another one
    for _, m in ipairs(onlineWithJob(ctx.name)) do
        local id = characterOf(m.source)
        if id and not byId[id] then
            byId[id] = { identifier = id, name = nameOf(m.source), grade = tonumber(m.job.grade) or 0 }
            out[#out + 1] = byId[id]
        end
    end
    local rows = MySQL.query.await("SELECT character_id, DATE_FORMAT(joined_at, '%Y-%m-%d') AS joined, suspended, duty_minutes FROM te_jobs_staff WHERE job = ?", { ctx.name }) or {}
    local extra = {}
    for _, r in ipairs(rows) do extra[r.character_id] = r end
    for _, p in ipairs(out) do
        local g = gradeOf(ctx.job, p.grade)
        local r = extra[p.identifier] or {}
        p.grade_label = g and g.label or tostring(p.grade)
        p.online = sourceOf(p.identifier) ~= nil
        p.suspended = r.suspended == 1 or r.suspended == true
        p.joined_at_iso = isoDate(r.joined) or ''
        p.total_duty_hours = math.floor((tonumber(r.duty_minutes) or 0) / 6) / 10
    end
    table.sort(out, function(a, b)
        if a.grade ~= b.grade then return a.grade > b.grade end
        return tostring(a.name):lower() < tostring(b.name):lower()
    end)
    return out
end

function admin.grades(ctx)
    local out = {}
    for _, g in ipairs(ctx.job.grades or {}) do
        if g.grade <= ctx.grade then out[#out + 1] = { grade = g.grade, label = g.label } end
    end
    return out
end

function admin.candidates(ctx)
    local ped = GetPlayerPed(ctx.src)
    if ped == 0 then return {} end
    local here = GetEntityCoords(ped)
    local max = tonumber(settings().hireDistance) or 5.0
    local out = {}
    for _, src in ipairs(bridge('getCharacterSources') or {}) do
        if src ~= ctx.src then
            local other = GetPlayerPed(src)
            if other ~= 0 and #(GetEntityCoords(other) - here) <= max then
                local held = heldJobs(src)
                local id = characterOf(src)
                if id and held[ctx.name] == nil then out[#out + 1] = { identifier = id, name = nameOf(src) } end
            end
        end
    end
    return out
end

--- The boss as he is now: the answer of the other player may come much later than the question.
local function stillBoss(src, char, name)
    if characterOf(src) ~= char then return false end
    local grade = heldJobs(src)[name]
    return grade ~= nil and isBoss(Jobs[name], grade) and not isSuspended(name, char)
end

local function hireAccepted(ctx, target, char)
    if characterOf(target) ~= char or not stillBoss(ctx.src, ctx.char, ctx.name) or heldJobs(target)[ctx.name] ~= nil then return false end
    local current = bridge('getJob', target)
    local onDefault = not current or current.name == defaultJob()
    local multi = bridge('getMultijobs', char) ~= nil
    if multi and bridge('addMultijob', char, ctx.name, 0) ~= true then return false end
    if (onDefault or not multi) and bridge('setJob', target, ctx.name, 0) == false then return false end
    MySQL.query.await('INSERT INTO te_jobs_staff (job, character_id, joined_at) VALUES (?, ?, UTC_DATE()) ON DUPLICATE KEY UPDATE joined_at = UTC_DATE(), suspended = 0',
        { ctx.name, char })
    return true
end

function admin.hire(ctx, char)
    local target = sourceOf(char)
    if not target or target == ctx.src then return nil, 'offline' end
    local ped, other = GetPlayerPed(ctx.src), GetPlayerPed(target)
    local max = (tonumber(settings().hireDistance) or 5.0) + 2.0
    if ped == 0 or other == 0 or #(GetEntityCoords(ped) - GetEntityCoords(other)) > max then return nil, 'far' end
    if heldJobs(target)[ctx.name] ~= nil then return nil, 'has_job' end
    -- one open question per player, and a pause before the same company may ask again
    local before = asked[char]
    if before and (before.open or (before.job == ctx.name and GetGameTimer() - before.at < HIRE_AGAIN_MS)) then return nil, 'asked' end
    local mine = { open = true, job = ctx.name, at = GetGameTimer() }
    asked[char] = mine
    local boss, label = nameOf(ctx.src), ctx.job.label
    CreateThread(function()
        local ok, yes = pcall(lib.callback.await, 'te_jobs:hireAsk', target, boss, label)
        mine.open, mine.at = false, GetGameTimer()
        SetTimeout(HIRE_AGAIN_MS, function()
            if asked[char] == mine then asked[char] = nil end
        end)
        if not ok or yes ~= true then
            notify(ctx.src, L('hire_declined', nameOf(target)), 'error')
            return
        end
        local okHire, done = pcall(hireAccepted, ctx, target, char)
        if not okHire or not done then
            if not okHire then print(('^1[te_jobs] services hire: %s^0'):format(tostring(done))) end
            notify(ctx.src, L('hire_failed', nameOf(target)), 'error')
            notify(target, L('hire_failed_you', label), 'error')
            return
        end
        notify(target, L('hire_done', label), 'success')
    end)
    return true
end

-- grade change of somebody else: online through the framework, otherwise only through a multijob script
local function changeJob(ctx, char, grade)
    local target = sourceOf(char)
    local current = target and bridge('getJob', target)
    local multi = bridge('getMultijobs', char) ~= nil
    local done = false
    if multi then
        if grade then done = bridge('setMultijobGrade', char, ctx.name, grade) ~= false
        else done = bridge('removeMultijob', char, ctx.name) ~= false end
    end
    if current and current.name == ctx.name then
        if grade then bridge('setJob', target, ctx.name, grade) else bridge('setJob', target, defaultJob(), 0) end
        done = true
    end
    if not done then return nil, 'offline' end
    return true
end

function admin.setGrade(ctx, char, grade)
    grade = math.tointeger(tonumber(grade))
    if not grade or not gradeOf(ctx.job, grade) then return nil, 'denied' end
    if grade > ctx.grade then
        suspicious(ctx, 'setGrade', 'grade above the own')
        return nil, 'rank'
    end
    local held, why = staffMember(ctx, 'setGrade', char)
    if not held then return nil, why end
    local ok, reason = changeJob(ctx, char, grade)
    if not ok then return nil, reason end
    if grade ~= held then
        local up = grade > held
        tellStaff(char, up and 'success' or 'inform', up and 'promoted_you' or 'demoted_you', ctx.job.label, gradeOf(ctx.job, grade).label or grade)
    end
    return true
end

function admin.fire(ctx, char)
    local held, why = staffMember(ctx, 'fire', char)
    if not held then return nil, why end
    local ok, reason = changeJob(ctx, char, nil)
    if not ok then return nil, reason end
    MySQL.query.await('DELETE FROM te_jobs_staff WHERE job = ? AND character_id = ?', { ctx.name, char })
    tellStaff(char, 'error', 'fired_you', ctx.job.label)
    return true
end

function admin.suspend(ctx, char, on)
    local held, why = staffMember(ctx, 'suspend', char)
    if not held then return nil, why end
    on = on == true
    local before = isSuspended(ctx.name, char)
    setStaff(ctx.name, char, 'suspended', on and 1 or 0)
    local target = sourceOf(char)
    local current = target and bridge('getJob', target)
    if on and current and current.name == ctx.name and current.onDuty ~= false then bridge('setDuty', target, false) end
    if on ~= before then tellStaff(char, on and 'error' or 'success', on and 'suspended_you' or 'unsuspended_you', ctx.job.label) end
    return true
end

function admin.hireDate(ctx, char, date)
    local iso = isoDate(date)
    if not iso then return nil, 'denied' end
    local held, why = staffMember(ctx, 'hireDate', char)
    if not held then return nil, why end
    setStaff(ctx.name, char, 'joined_at', iso)
    return true
end

--- Personnel file: not the own one and not that of a higher rank. Entries of somebody who left stay readable.
local function mayFile(ctx, op, char)
    local held, why = staffMember(ctx, op, char)
    return held ~= nil or why == 'member', why
end

function admin.akte(ctx, char)
    local may, why = mayFile(ctx, 'akte', char)
    if not may then return nil, why end
    return MySQL.query.await("SELECT id, cat, text, author_name, UNIX_TIMESTAMP(created_at) AS created_at"
        .. " FROM te_jobs_staff_notes WHERE job = ? AND character_id = ? ORDER BY id DESC LIMIT 100",
        { ctx.name, char }) or {}
end

function admin.addAkte(ctx, char, cat, text)
    text = type(text) == 'string' and TeJobs.trim(text, 500) or ''
    if not NOTE_CATS[cat] or text == '' then return nil, 'denied' end
    local held, why = staffMember(ctx, 'addAkte', char)
    if not held then return nil, why end
    local author = nameOf(ctx.src)
    local id = MySQL.insert.await('INSERT INTO te_jobs_staff_notes (job, character_id, cat, text, author, author_name) VALUES (?, ?, ?, ?, ?, ?)',
        { ctx.name, char, cat, text, ctx.char, author })
    if not id then return nil, 'error' end
    return { entry = { id = id, cat = cat, text = text, author_name = author, created_at = os.time() } }
end

function admin.delAkte(ctx, id)
    id = math.tointeger(tonumber(id))
    local char = id and MySQL.scalar.await('SELECT character_id FROM te_jobs_staff_notes WHERE id = ? AND job = ?', { id, ctx.name })
    if not char then return nil, 'error' end
    local may, why = mayFile(ctx, 'delAkte', char)
    if not may then return nil, why end
    MySQL.query.await('DELETE FROM te_jobs_staff_notes WHERE id = ? AND job = ?', { id, ctx.name })
    return true
end

local function amountOf(value, max)
    local n = (type(value) == 'number' or type(value) == 'string') and math.tointeger(tonumber(value)) or nil
    if not n or n < 1 or n > max then return nil end
    return n
end

local function moneyMax()
    return math.floor(tonumber(settings().moneyMax) or 10000000)
end

function admin.menu(ctx)
    return { balance = bridge('getSocietyMoney', ctx.name) }
end

--- Takes money of a player only when the account covers it, so nobody is charged less than somebody is credited.
local function charge(src, account, amount, reason)
    local money = bridge('getMoney', src)
    if type(money) ~= 'table' then return false, 'error' end
    if (tonumber(money[account]) or 0) < amount then return false, 'money' end
    if bridge('removeMoney', src, account, amount, reason) ~= true then return false, 'money' end
    return true
end

function admin.bonus(ctx, char, amount)
    amount = amountOf(amount, math.floor(tonumber(settings().bonusMax) or 10000))
    if not amount then return nil, 'amount' end
    if type(char) ~= 'string' or not gradeHeld(ctx.name, char) then return nil, 'member' end
    local target = sourceOf(char)
    if not target then return nil, 'offline' end
    if bridge('removeSocietyMoney', ctx.name, amount, 'bonus') ~= true then return nil, 'money' end
    if bridge('addMoney', target, 'bank', amount, 'bonus ' .. ctx.name) ~= true then
        bridge('addSocietyMoney', ctx.name, amount, 'bonus failed')
        return nil, 'error'
    end
    notify(target, L('bonus_got', amount, ctx.job.label), 'success')
    return true
end

function admin.deposit(ctx, amount, bank)
    amount = amountOf(amount, moneyMax())
    if not amount then return nil, 'amount' end
    local account = bank == true and 'bank' or 'cash'
    local paid, why = charge(ctx.src, account, amount, 'deposit ' .. ctx.name)
    if not paid then return nil, why end
    if bridge('addSocietyMoney', ctx.name, amount, 'deposit') ~= true then
        bridge('addMoney', ctx.src, account, amount, 'deposit failed ' .. ctx.name)
        return nil, 'error'
    end
    return true
end

function admin.withdraw(ctx, amount, bank)
    amount = amountOf(amount, moneyMax())
    if not amount then return nil, 'amount' end
    if bridge('removeSocietyMoney', ctx.name, amount, 'withdraw') ~= true then return nil, 'money' end
    if bridge('addMoney', ctx.src, bank == true and 'bank' or 'cash', amount, 'withdraw ' .. ctx.name) ~= true then
        bridge('addSocietyMoney', ctx.name, amount, 'withdraw failed')
        return nil, 'error'
    end
    return true
end

local function menuMax()
    return math.max(1, math.floor(tonumber(settings().menuPages) or 10))
end

--- Every viewer of a page loads its picture, so the host must be one the operator trusts.
local function menuLink(url)
    return TeJobsDirectory.isHosted(url, settings().imageHosts)
end

function admin.settings(ctx)
    local pages = storedOf(ctx.name).menu or {}
    return { menupages = pages, menulink = pages[1] or '', maxpages = menuMax() }
end

function admin.saveMenu(ctx, pages)
    if type(pages) ~= 'table' then return nil, 'denied' end
    local data = storedOf(ctx.name)
    local known, clean = {}, {}
    for _, link in ipairs(data.menu or {}) do known[link] = true end
    for i = 1, math.min(#pages, menuMax()) do
        if known[pages[i]] or menuLink(pages[i]) then clean[#clean + 1] = pages[i] end
    end
    data.menu = clean
    saveStored(ctx.name, data)
    return true
end

-- the menu card takes the link as it is (no upload: te_jobs makes no HTTP requests)
function admin.uploadMenu(_, url)
    if not menuLink(url) then return nil, 'link' end
    return { url = url }
end

function admin.zones()
    return {}
end

local MONEY = { bonus = true, deposit = true, withdraw = true }
local WITH_MENU = { settings = true, saveMenu = true, uploadMenu = true }

local function JobAdmin(src, name, op, args)
    TeJobs.AwaitReady()
    local fn = type(op) == 'string' and admin[op]
    if not fn or type(name) ~= 'string' then return { ok = false, reason = 'error' } end
    local held = heldJobs(src)
    local grade = held[name]
    local job = Jobs[name]
    if grade == nil or not job or not isBoss(job, grade) then return { ok = false, reason = 'denied' } end
    if WITH_MENU[op] and not (entryOf(name) or {}).menu then return { ok = false, reason = 'denied' } end
    local char = characterOf(src)
    if not char then return { ok = false, reason = 'denied' } end
    if isSuspended(name, char) then return { ok = false, reason = 'suspended' } end
    args = type(args) == 'table' and args or {}
    local ctx = { src = src, name = name, job = job, grade = grade, char = char }
    local ok, result, reason
    if MONEY[op] then
        ok, result, reason = pcall(booked, ctx, fn, ctx, args[1], args[2], args[3])
    else
        ok, result, reason = pcall(fn, ctx, args[1], args[2], args[3])
    end
    if not ok then
        print(('^1[te_jobs] services %s: %s^0'):format(op, tostring(result)))
        return { ok = false, reason = 'error' }
    end
    if result == nil or result == false then return { ok = false, reason = reason or 'error' } end
    return { ok = true, data = result }
end

-- Minutes on duty for the staff list: once a minute for every listed job.
CreateThread(function()
    TeJobs.AwaitSchema()
    while true do
        Wait(60000)
        local rows = {}
        for _, src in ipairs(bridge('getCharacterSources') or {}) do
            local j = bridge('getJob', src)
            if j and j.onDuty ~= false and entryOf(j.name) then
                local char = characterOf(src)
                if char then rows[#rows + 1] = { j.name, char } end
            end
        end
        if #rows > 0 then
            local marks, values = {}, {}
            for i, r in ipairs(rows) do
                marks[i] = '(?, ?, 1)'
                values[#values + 1], values[#values + 2] = r[1], r[2]
            end
            MySQL.query(('INSERT INTO te_jobs_staff (job, character_id, duty_minutes) VALUES %s ON DUPLICATE KEY UPDATE duty_minutes = duty_minutes + 1')
                :format(table.concat(marks, ', ')), values)
        end
    end
end)

exports('ServiceList', ServiceList)
exports('GetManualOpenSocieties', GetManualOpenSocieties)
exports('GetOpenSocieties', GetOpenSocieties)
exports('GetPlayersWithJob', GetPlayersWithJob)
exports('JobState', JobState)
exports('JobAction', JobAction)
exports('JobLeave', JobLeave)
exports('JobMembers', JobMembers)
exports('JobLogo', JobLogo)
exports('JobAdmin', JobAdmin)
