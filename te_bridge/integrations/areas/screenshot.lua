-- Screenshots (client), for a camera app (te_phone): takes a picture of the game and uploads it.
--   uploadScreenshot(url, field, options, cb) → true when a screenshot script took the job, false otherwise.
--     url     = upload address (the caller's server hands it out, it may carry a token)
--     field   = name of the form field that carries the file
--     options = { encoding = "jpg" | "png" | "webp", quality = 0–1, headers = { … } }
--     cb(body) is called with the answer of the upload address (text), on errors with nil.
-- Without a screenshot script nothing happens and the export returns false.

Integrations.area("screenshot", {
    side = "client",
    required = { "upload" },
})

local SCREENSHOT_BASIC = "screenshot-basic"

Integrations.provide("screenshot", {
    id = "screenshot-basic",
    resources = { SCREENSHOT_BASIC },
    upload = function(url, field, options, cb)
        exports[SCREENSHOT_BASIC]:requestScreenshotUpload(url, field, options, cb)
        return true
    end,
})

--- Options as a provider gets them. Global for the tests.
function Screenshot_options(options)
    options = type(options) == "table" and options or {}
    local encoding = (options.encoding == "png" or options.encoding == "webp") and options.encoding or "jpg"
    local quality = tonumber(options.quality) or 0.9
    return {
        encoding = encoding,
        quality = math.max(0.1, math.min(1.0, quality)),
        headers = type(options.headers) == "table" and options.headers or nil,
    }
end

if not Integrations.IS_SERVER then
    exports("uploadScreenshot", function(url, field, options, cb)
        if type(url) ~= "string" or not url:match("^https?://") then return false end
        if type(cb) ~= "function" and type(cb) ~= "table" then return false end   -- a function of another resource
        local done = false
        local function finish(body)
            if done then return end
            done = true
            cb(type(body) == "string" and body or nil)
        end
        local ok, taken = Integrations.call("screenshot", "upload", url, type(field) == "string" and field or "file",
            Screenshot_options(options), finish)
        return ok and taken ~= false
    end)
end
