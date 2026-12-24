-- imports/ground.lua of te_bridge: choosing the floor from the probe answers and the configured z, and a ped that is
-- corrected once the player comes near. Start from the repository root: lua5.3 src/test/lua/ground_test.lua

local failures = 0
local function check(ok, what)
    if not ok then failures = failures + 1 end
    io.write((ok and "ok   " or "FAIL ") .. what .. "\n")
end
local function near(a, b) return a ~= nil and math.abs(a - b) < 0.011 end

-- ---- the game: one floor, a ped, a player ----

local world, threads
function RequestCollisionAtCoord() end
function GetGroundZFor_3dCoord(_, _, z)
    if world.ground and world.ground <= z then return true, world.ground end
    return false, 0.0
end
function StartExpensiveSynchronousShapeTestLosProbe(_, _, from, _, _, to, flags)
    local z = flags == 1 and world.map or flags == 17 and (world.objects or world.map) or nil
    return z and z <= from and z >= to and z or 0
end
function GetShapeTestResult(z) return 2, z ~= 0 and 1 or 0, { x = 0, y = 0, z = z } end
function PlayerPedId() return "player" end
function IsPedOnFoot() return not world.driving end
function IsPedFalling() return false end
function GetEntityCoords(e)
    if e == "player" then return world.player end
    return { x = 0, y = 0, z = world.peds[e] }
end
function DoesEntityExist(e) return world.peds[e] ~= nil end
function GetEntityModel() return 7 end
function SetEntityHeading() end
function SetEntityCoordsNoOffset(e, _, _, z)
    world.moves = world.moves + 1
    if not world.stuck then world.peds[e] = z end
end
function CreateThread(fn) threads[#threads + 1] = coroutine.create(fn) end
function Wait() coroutine.yield() end

TE = {}
dofile("te_bridge/imports/ground.lua")
local G = TE.ground

local function reset(player)
    world = { player = player or { x = 500, y = 0, z = 29.38 }, peds = {}, moves = 0 }
    threads = {}
end
local function rounds(n)
    for _ = 1, n do
        for _, t in ipairs(threads) do
            if coroutine.status(t) == "suspended" then assert(coroutine.resume(t)) end
        end
    end
end
local function running() return threads[1] and coroutine.status(threads[1]) == "suspended" end

-- ---- pick ----

check(near(G.pick(29.37, { 28.38 }), 28.38), "z is standing height: the floor one metre below")
check(near(G.pick(37.06, { 37.05 }), 37.05), "z is the floor: that floor")
check(near(G.pick(29.37, { 29.37, 28.38 }), 28.38), "a desk top at z and the floor below: the floor")
check(near(G.pick(29.37, { 26.9, 28.38 }), 28.38), "terrain under the interior loses against the floor")
check(near(G.pick(29.37, { 27.4 }), 27.4), "a sloppy z still finds the only floor within reach")
check(G.pick(29.37, { 20.0, 31.0 }) == nil, "other storeys do not count")
check(G.pick(29.37, {}) == nil, "no answer, no floor")
check(near(G.fallback(29.37, nil), 28.37), "no floor known: one metre below z, never floating")
check(near(G.fallback(29.37, 28.38), 28.37), "a player standing one metre below z: z is standing height")
check(near(G.fallback(37.06, 37.06), 37.06), "a player standing at z: z is the floor")

-- ---- find ----

reset()
world.ground = 28.38
local foot, found = G.find(0, 0, 29.37)
check(near(foot, 28.38) and found, "find: GetGroundZ answers")
world.ground, world.map = nil, 28.38
foot, found = G.find(0, 0, 29.37)
check(near(foot, 28.38) and found, "find: the ray answers where GetGroundZ does not")
world.ground, world.map, world.objects = 26.8, 26.8, 28.38
foot = G.find(0, 0, 29.37)
check(near(foot, 28.38), "find: a floor made of props above the terrain")
world.ground, world.map, world.objects = 28.38, 28.38, 29.3
foot = G.find(0, 0, 29.37)
check(near(foot, 28.38), "find: furniture does not count when the map fits")
reset({ x = 2, y = 0, z = 38.06 })
foot, found = G.find(0, 0, 37.06)
check(near(foot, 37.06) and not found, "find: no probe, the player next to it shows that z is the floor")
world.driving = true
check(near((G.find(0, 0, 37.06)), 36.06), "find: a player in a vehicle proves nothing")

-- ---- stand ----

local function spawn(z)
    local at = G.find(0, 0, z)
    world.peds[1] = at + 1.0
    local again = 0
    G.stand(1, { x = 0, y = 0, z = z, h = 0, foot = at, onMoved = function() again = again + 1 end })
    return function() return again end
end

for _, case in ipairs({ { 29.37, 28.38, "standing height" }, { 28.38, 28.38, "floor" } }) do
    reset()
    local again = spawn(case[1])
    rounds(5)
    check(world.moves == 0 and running() and world.peds[1] <= case[2] + 1.01, case[3] .. ", far away: waits, not floating")
    world.player = { x = 60, y = 0, z = 29.38 }
    world.ground = 26.6     -- the interior has not streamed in: only the terrain below answers
    rounds(2)
    world.player = { x = 2, y = 0, z = 29.38 }
    world.ground = 28.38
    rounds(4)
    check(near(world.peds[1], 29.38), case[3] .. ", near: the feet are on the floor")
    check(again() == world.moves and world.moves > 0, case[3] .. ": its scenario starts again after every move")
    check(not running(), case[3] .. ": the loop ends once the height was read back")
end

reset({ x = 2, y = 0, z = 29.38 })
spawn(29.37)
world.stuck, world.ground = true, 28.2
rounds(3)
check(running() and world.moves == 3, "a move without effect is repeated")
world.stuck = false
rounds(3)
check(near(world.peds[1], 29.2) and not running(), "and settles once it works")

reset({ x = 2, y = 0, z = 29.38 })
spawn(29.37)
world.stuck, world.ground = true, 28.2
rounds(12)
check(world.moves == 5 and not running(), "a ped held at another height is left alone after five tries")

reset({ x = 2, y = 0, z = 29.38 })
spawn(29.37)
rounds(4)
check(near(world.peds[1], 29.37) and running(), "never a floor: on the height of the player, still looking")
world.player = { x = 30, y = 0, z = 35.0 }
rounds(3)
check(near(world.peds[1], 29.37), "the player walks away: it stays there")
G.release(1)
rounds(2)
check(not running(), "release ends the loop")

reset()
spawn(29.37)
world.peds[1] = nil
rounds(2)
check(not running(), "a deleted ped is forgotten")

reset({ x = 2, y = 0, z = 29.38 })
world.ground = 28.38
world.peds[1] = 28.38 + 0.3
G.stand(1, { x = 0, y = 0, z = 29.37, foot = 28.38, root = 0.3 })
rounds(2)
check(world.moves == 0 and not running(), "an object keeps the distance of its own origin")

if failures > 0 then
    io.write(("%d checks failed\n"):format(failures))
    os.exit(1)
end
io.write("all checks passed\n")
