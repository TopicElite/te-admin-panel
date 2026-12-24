-- Event queue: every report to the panel without a callback goes through here, strictly in order.
-- Entries are kept in the resource KVP, so they survive a restart of the resource or the server, and
-- the head waits while the panel is unreachable. Sending past the queue would break the order as soon
-- as it is not empty.
--
-- Each event carries `occurredAt` (UTC, ms) and a unique `eventId`: the panel stores the time of the
-- event, not its own, and drops an eventId it already has (a report can arrive while its answer is lost).

EventQueue = {}

local KVP_HEAD  = "evq:head"   -- number of the oldest entry
local KVP_TAIL  = "evq:tail"   -- number of the next free place
local KVP_ENTRY = "evq:e:%d"

local MAX_EVENTS         = 10000  -- above this the oldest are dropped
local MAX_REPLAY_AGE_MS  = 7 * 24 * 3600 * 1000
local RETRY_MS           = 15000
local REQUEST_TIMEOUT_MS = 15000  -- PerformHttpRequest has no timeout of its own
local IDLE_POLL_MS       = 100
local CLOCK_CALIBRATE_MS = 10 * 60000
-- A 500 is mostly temporary (database away for a moment), but it can also be an error in the event
-- itself, which would block everything behind it forever. After this many 500s in a row for the same
-- entry (~10 min) it is dropped.
local MAX_500_ATTEMPTS   = 40

local head = GetResourceKvpInt(KVP_HEAD)
local tail = GetResourceKvpInt(KVP_TAIL)
if tail < head then tail = head end

-- The head is saved before its entry is deleted, so a stop in between leaves a finished entry behind the head
-- instead of a hole at it. Those leftovers are removed here.
do
    local seq = head - 1
    while seq >= 0 and GetResourceKvpString(KVP_ENTRY:format(seq)) do
        DeleteResourceKvp(KVP_ENTRY:format(seq))
        seq = seq - 1
    end
end

local panelDown = false
local failSeq, fail500 = nil, 0
local setupProblem = nil   -- "origin" or "signature" while the panel refuses for a reason of the setup
local notMainSaid = false

-- os.time() has only seconds. GetGameTimer() counts milliseconds since the start; its offset to the wall
-- clock is taken at a change of second and taken again every CLOCK_CALIBRATE_MS.
local clockOffsetMs = nil

local function calibrateClock()
    local s = os.time()
    while os.time() == s do Citizen.Wait(0) end
    clockOffsetMs = os.time() * 1000 - GetGameTimer()
end

--- Wall clock in UTC milliseconds.
function EventQueue.nowUtcMs()
    local secMs = os.time() * 1000
    if not clockOffsetMs then return secMs end
    local ms = clockOffsetMs + GetGameTimer()
    -- the clock was set: rather exact to the second than wrong
    if math.abs(ms - secMs) > 1000 then return secMs end
    return ms
end

--- Only removes the entry that was sent: trimOverflow may have dropped it while it was on its way.
local function popHead(seq)
    if seq ~= head then return end
    head = head + 1
    SetResourceKvpInt(KVP_HEAD, head)
    DeleteResourceKvp(KVP_ENTRY:format(seq))
end

local function trimOverflow()
    local first = head
    while tail - head > MAX_EVENTS do head = head + 1 end
    local dropped = head - first
    if dropped > 0 then
        SetResourceKvpInt(KVP_HEAD, head)
        for seq = first, head - 1 do DeleteResourceKvp(KVP_ENTRY:format(seq)) end
        errorPrint("event queue full (%d): dropped the %d oldest event(s), they are missing in the panel", MAX_EVENTS, dropped)
    end
end

function EventQueue.pending()
    return tail - head
end

-- One-shot time for the next push, set by EventQueue.replayed only.
local replayAt = nil

--- Runs fn(...) so that the first report it queues carries occurredAtMs instead of now: a call another resource kept
--- while te_bridge restarted (imports/lib.lua) keeps the time it was made. One-shot and cleared after fn, so a
--- report of another thread can take it only while fn yields before its own push. A time in the future or older
--- than a week counts as now.
function EventQueue.replayed(occurredAtMs, fn, ...)
    local now = EventQueue.nowUtcMs()
    local at = math.tointeger(tonumber(occurredAtMs))
    replayAt = (at and at <= now and now - at <= MAX_REPLAY_AGE_MS) and at or nil
    local result = table.pack(pcall(fn, ...))
    replayAt = nil
    if not result[1] then error(result[2], 0) end
    return table.unpack(result, 2, result.n)
end

--- Queues a report. path = route of the panel ("/api/fivem/player/join"), label = name in the console.
--- Adds occurredAt and eventId to payload.
function EventQueue.push(path, label, payload)
    local seq = tail
    payload.occurredAt = replayAt or EventQueue.nowUtcMs()
    replayAt = nil
    payload.eventId    = ("%d-%d-%06x"):format(payload.occurredAt, seq, math.random(0, 0xFFFFFF))
    SetResourceKvp(KVP_ENTRY:format(seq), json.encode({ path = path, label = label, body = json.encode(payload) }))
    tail = seq + 1
    SetResourceKvpInt(KVP_TAIL, tail)
    trimOverflow()
end

--- The entry, or nil and "missing" (nothing stored) or "broken" (stored but not an entry).
local function readEntry(seq)
    local raw = GetResourceKvpString(KVP_ENTRY:format(seq))
    if not raw or raw == "" then return nil, "missing" end
    local ok, entry = pcall(json.decode, raw)
    if not ok or type(entry) ~= "table" or not entry.path or not entry.body then return nil, "broken" end
    return entry
end

--- Status and refusal code of the POST, status 0 on a timeout. An answer after the timeout is ignored:
--- the event goes out again and the panel drops it by its eventId.
local function post(entry)
    local p = promise.new()
    local settled = false
    local function settle(status, text)
        if settled then return end
        settled = true
        p:resolve({ status = status or 0, code = PanelAnswer.code(text) })
    end
    Http.send("POST", entry.path, entry.body, settle)
    Citizen.SetTimeout(REQUEST_TIMEOUT_MS, function() settle(0) end)
    local answer = Citizen.Await(p)
    return answer.status, answer.code
end

local function failingWith500(seq, status)
    if status ~= 500 then return false end
    if failSeq ~= seq then failSeq, fail500 = seq, 0 end
    fail500 = fail500 + 1
    return fail500 >= MAX_500_ATTEMPTS
end

--- "done" when the head is finished (accepted or refused for good), "retry" to try again later.
local function sendHead()
    local seq = head
    local entry, problem = readEntry(seq)
    if problem == "missing" then
        -- nothing stored at the head: a stop between deleting a sent entry and saving the head leaves such a hole
        consolePrint("event queue: entry %d is missing (most likely sent right before the last stop), skipped", seq)
        popHead(seq)
        return "done"
    elseif problem then
        errorPrint("event queue: entry %d is not readable, dropped", seq)
        popHead(seq)
        return "done"
    end

    local status, code = post(entry)
    local verdict = PanelAnswer.classify(status, code)
    if verdict == "sent" then
        debugPrint("%s answer: %s", entry.label, status)
        fail500 = 0
        popHead(seq)
        if panelDown or setupProblem then
            panelDown, setupProblem = false, nil
            consolePrint("panel takes reports again, sending the event queue (%d waiting)", EventQueue.pending())
        end
        return "done"
    end

    if verdict == "not_main" then
        if not notMainSaid then
            notMainSaid = true
            consolePrint(PanelAnswer.NOT_MAIN_MESSAGE)
        end
        debugPrint("%s not taken: not the main server", entry.label)
        popHead(seq)
        return "done"
    end

    if verdict == "origin" or verdict == "signature" then
        if setupProblem ~= verdict then
            setupProblem = verdict
            errorPrint("%s (%d event(s) waiting)", PanelAnswer.setupMessage(verdict, Config.URL), EventQueue.pending())
        else
            debugPrint("%s still refused (status %s), %d event(s) waiting", entry.label, status, EventQueue.pending())
        end
        return "retry"
    end

    if verdict == "drop" then
        errorPrint("%s refused by the panel (status %s%s), dropped and not repeated", entry.label, status, code and (", " .. code) or "")
        popHead(seq)
        return "done"
    end

    if failingWith500(seq, status) then
        errorPrint("%s keeps failing in the panel (%d x status 500), dropped so the events behind it get through. Body: %s",
            entry.label, fail500, entry.body)
        fail500 = 0
        popHead(seq)
        return "done"
    end

    if not panelDown then
        panelDown = true
        errorPrint("%s failed (status %s): panel unreachable, %d event(s) waiting, trying again every %d s",
            entry.label, status, EventQueue.pending(), RETRY_MS // 1000)
    else
        debugPrint("%s still failing (status %s), %d event(s) waiting", entry.label, status, EventQueue.pending())
    end
    return "retry"
end

Citizen.CreateThread(function()
    while true do
        calibrateClock()
        Citizen.Wait(CLOCK_CALIBRATE_MS)
    end
end)

Citizen.CreateThread(function()
    if EventQueue.pending() > 0 then
        consolePrint("event queue: sending %d event(s) left from the last run", EventQueue.pending())
    end
    while true do
        if head >= tail then
            Citizen.Wait(IDLE_POLL_MS)
        elseif sendHead() == "retry" then
            Citizen.Wait(RETRY_MS)
        end
    end
end)
