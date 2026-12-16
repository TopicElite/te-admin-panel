-- SHA-256 and HMAC-SHA256 in plain Lua 5.4: FiveM has no hash native. Integers are 64 bit, so every
-- 32-bit word is masked with & MASK after additions and shifts. Test vectors in docs/bridge-api.md.

Crypto = {}

local MASK = 0xffffffff

local K = {
    0x428a2f98, 0x71374491, 0xb5c0fbcf, 0xe9b5dba5, 0x3956c25b, 0x59f111f1, 0x923f82a4, 0xab1c5ed5,
    0xd807aa98, 0x12835b01, 0x243185be, 0x550c7dc3, 0x72be5d74, 0x80deb1fe, 0x9bdc06a7, 0xc19bf174,
    0xe49b69c1, 0xefbe4786, 0x0fc19dc6, 0x240ca1cc, 0x2de92c6f, 0x4a7484aa, 0x5cb0a9dc, 0x76f988da,
    0x983e5152, 0xa831c66d, 0xb00327c8, 0xbf597fc7, 0xc6e00bf3, 0xd5a79147, 0x06ca6351, 0x14292967,
    0x27b70a85, 0x2e1b2138, 0x4d2c6dfc, 0x53380d13, 0x650a7354, 0x766a0abb, 0x81c2c92e, 0x92722c85,
    0xa2bfe8a1, 0xa81a664b, 0xc24b8b70, 0xc76c51a3, 0xd192e819, 0xd6990624, 0xf40e3585, 0x106aa070,
    0x19a4c116, 0x1e376c08, 0x2748774c, 0x34b0bcb5, 0x391c0cb3, 0x4ed8aa4a, 0x5b9cca4f, 0x682e6ff3,
    0x748f82ee, 0x78a5636f, 0x84c87814, 0x8cc70208, 0x90befffa, 0xa4506ceb, 0xbef9a3f7, 0xc67178f2,
}

local function rotr(x, n)
    return ((x >> n) | (x << (32 - n))) & MASK
end

local function wordsToBytes(words)
    local out = {}
    for i, w in ipairs(words) do
        out[i] = string.char((w >> 24) & 0xff, (w >> 16) & 0xff, (w >> 8) & 0xff, w & 0xff)
    end
    return table.concat(out)
end

local function lengthSuffix(byteLength)
    local bits = byteLength * 8
    local out = {}
    for i = 7, 0, -1 do out[#out + 1] = string.char((bits >> (i * 8)) & 0xff) end
    return table.concat(out)
end

--- Raw 32-byte digest of `message`. `yieldEvery` (optional, only inside a thread) waits one tick after
--- that many 64-byte blocks, so a large body does not stall the server.
function Crypto.sha256(message, yieldEvery)
    local h0, h1, h2, h3 = 0x6a09e667, 0xbb67ae85, 0x3c6ef372, 0xa54ff53a
    local h4, h5, h6, h7 = 0x510e527f, 0x9b05688c, 0x1f83d9ab, 0x5be0cd19

    local length = #message
    local padded = message .. "\128" .. string.rep("\0", (55 - length) % 64) .. lengthSuffix(length)
    local w = {}

    for block = 0, (#padded // 64) - 1 do
        local offset = block * 64
        for i = 1, 16 do
            local b1, b2, b3, b4 = padded:byte(offset + (i - 1) * 4 + 1, offset + i * 4)
            w[i] = (b1 << 24) | (b2 << 16) | (b3 << 8) | b4
        end
        for i = 17, 64 do
            local w15, w2 = w[i - 15], w[i - 2]
            local s0 = rotr(w15, 7) ~ rotr(w15, 18) ~ (w15 >> 3)
            local s1 = rotr(w2, 17) ~ rotr(w2, 19) ~ (w2 >> 10)
            w[i] = (w[i - 16] + s0 + w[i - 7] + s1) & MASK
        end

        local a, b, c, d, e, f, g, h = h0, h1, h2, h3, h4, h5, h6, h7
        for i = 1, 64 do
            local s1 = rotr(e, 6) ~ rotr(e, 11) ~ rotr(e, 25)
            local ch = (e & f) ~ (~e & g)
            local t1 = (h + s1 + ch + K[i] + w[i]) & MASK
            local s0 = rotr(a, 2) ~ rotr(a, 13) ~ rotr(a, 22)
            local maj = (a & b) ~ (a & c) ~ (b & c)
            local t2 = (s0 + maj) & MASK
            h, g, f, e, d, c, b, a = g, f, e, (d + t1) & MASK, c, b, a, (t1 + t2) & MASK
        end

        h0, h1, h2, h3 = (h0 + a) & MASK, (h1 + b) & MASK, (h2 + c) & MASK, (h3 + d) & MASK
        h4, h5, h6, h7 = (h4 + e) & MASK, (h5 + f) & MASK, (h6 + g) & MASK, (h7 + h) & MASK

        if yieldEvery and (block + 1) % yieldEvery == 0 then Citizen.Wait(0) end
    end

    return wordsToBytes({ h0, h1, h2, h3, h4, h5, h6, h7 })
end

local BLOCK_SIZE = 64

local function xorBytes(text, byte)
    return (text:gsub(".", function(c) return string.char(c:byte() ~ byte) end))
end

--- Raw 32-byte HMAC-SHA256 (RFC 2104). The message is hashed once; `yieldEvery` as in sha256.
function Crypto.hmacSha256(key, message, yieldEvery)
    if #key > BLOCK_SIZE then key = Crypto.sha256(key) end
    key = key .. string.rep("\0", BLOCK_SIZE - #key)
    local inner = Crypto.sha256(xorBytes(key, 0x36) .. message, yieldEvery)
    return Crypto.sha256(xorBytes(key, 0x5c) .. inner)
end

function Crypto.toHex(bytes)
    return (bytes:gsub(".", function(c) return ("%02x"):format(c:byte()) end))
end

--- Compares two strings in time that depends only on their length, not on where they differ.
function Crypto.equals(a, b)
    if type(a) ~= "string" or type(b) ~= "string" then return false end
    local diff = #a ~ #b
    for i = 1, math.max(#a, #b) do
        diff = diff | ((a:byte(i) or 0) ~ (b:byte(i) or 0))
    end
    return diff == 0
end
