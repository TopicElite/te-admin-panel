-- Team chats of the admin menu (setting teamChats): messages in the own table te_teamchat_messages (oxmysql),
-- sent from the menu or with a chat command per chat (by default /htc, /tmc, /gdc).

local MAX_MESSAGE      = 500
local REPLY_PREVIEW    = 100
local HISTORY_SIZE     = 50
local SEND_GAP_MS      = 1000
local COMMAND_GAP_MS   = 2000
local NOTIFY_MS        = 4000

CreateThread(function()
    exports.oxmysql:execute([[
        CREATE TABLE IF NOT EXISTS `te_teamchat_messages` (
            `id` INT UNSIGNED AUTO_INCREMENT PRIMARY KEY,
            `chat_type` VARCHAR(20) NOT NULL,
            `sender_discord_id` VARCHAR(30) NOT NULL,
            `sender_name` VARCHAR(100) NOT NULL,
            `message` TEXT NOT NULL,
            `reply_to_id` INT UNSIGNED NULL,
            `created_at` TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
            INDEX idx_type_created (chat_type, created_at)
        )
    ]], {}, function()
        -- setting teamchatRetentionDays, 0 = keep every message
        local days = Config.TeamChatRetentionDays or 7
        if days <= 0 then return end
        exports.oxmysql:execute(
            'DELETE FROM te_teamchat_messages WHERE created_at < DATE_SUB(NOW(), INTERVAL ? DAY)',
            { days },
            function(result)
                local count = type(result) == 'number' and result or (type(result) == 'table' and result.affectedRows or 0)
                if count > 0 then
                    consolePrint("[TeamChat] %d messages older than %d days deleted", count, days)
                end
            end
        )
    end)
end)

-- id → IC right that may read and write the chat
local CHAT_PERMS = {}
for _, chat in ipairs(Config.TeamChats or {}) do CHAT_PERMS[chat.id] = chat.permission end

--- The chats for the NUI (openPanel): id, label, right, command and the retention.
function TeamChatsForClient()
    local chats = {}
    for _, chat in ipairs(Config.TeamChats or {}) do
        chats[#chats + 1] = { id = chat.id, label = chat.label, permission = chat.permission, command = chat.command }
    end
    return { chats = chats, retentionDays = Config.TeamChatRetentionDays or 7 }
end

local sendRate, commandRate = {}, {}

local function allowedAfter(rateTable, src, gapMs)
    local now = GetGameTimer()
    if (now - (rateTable[src] or 0)) < gapMs then return false end
    rateTable[src] = now
    return true
end

AddEventHandler('playerDropped', function()
    sendRate[source] = nil
    commandRate[source] = nil
end)

local function mayUse(session, chatType)
    local perm = CHAT_PERMS[chatType]
    return perm ~= nil and HasPermission(session, perm)
end

local function broadcastChat(chatType, msgData)
    for _, session in pairs(activeSessions) do
        if mayUse(session, chatType) then
            TriggerClientEvent('te_staff:teamchat:receive', session.playerId, msgData)
        end
    end
end

local function withReplyPreview(msgData, done)
    if not msgData.replyToId then return done() end
    exports.oxmysql:single('SELECT id, sender_name, message FROM te_teamchat_messages WHERE id = ?', { msgData.replyToId },
        function(row)
            if row then
                msgData.replyTo = {
                    id = row.id, senderName = row.sender_name, message = tostring(row.message or ''):sub(1, REPLY_PREVIEW),
                }
            end
            done()
        end)
end

--- Stores a message and sends it to everyone who may read the chat.
local function storeAndBroadcast(src, session, chatType, message, replyToId)
    local discordId  = tostring(session.discordId)
    local senderName = GetPlayerName(src) or 'Admin'
    exports.oxmysql:insert(
        'INSERT INTO te_teamchat_messages (chat_type, sender_discord_id, sender_name, message, reply_to_id) VALUES (?, ?, ?, ?, ?)',
        { chatType, discordId, senderName, message, replyToId },
        function(insertId)
            if not insertId then return end
            local msgData = {
                id            = insertId,
                chatType      = chatType,
                senderDiscord = discordId,
                senderName    = senderName,
                message       = message,
                replyToId     = replyToId,
                createdAt     = os.date('%Y-%m-%dT%H:%M:%S'),
            }
            withReplyPreview(msgData, function() broadcastChat(chatType, msgData) end)
        end
    )
end

RegisterNetEvent('te_staff:teamchat:send', function(token, chatType, message, replyToId)
    local src = source
    if type(token) ~= 'string' or not allowedAfter(sendRate, src, SEND_GAP_MS) then return end
    local session = MenuShared.session(src, token)
    if not session or not mayUse(session, chatType) then return end

    message = tostring(message or ''):gsub('^%s+', ''):gsub('%s+$', ''):sub(1, MAX_MESSAGE)
    if message == '' then return end
    storeAndBroadcast(src, session, chatType, message, tonumber(replyToId) or nil)
end)

local function historyMessage(row)
    local msg = {
        id            = row.id,
        chatType      = row.chat_type,
        senderDiscord = row.sender_discord_id,
        senderName    = row.sender_name,
        message       = row.message,
        replyToId     = row.reply_to_id,
        createdAt     = tostring(row.created_at or ''),
    }
    if row.reply_to_id and row.reply_sender_name then
        msg.replyTo = {
            id         = row.reply_to_id,
            senderName = row.reply_sender_name,
            message    = tostring(row.reply_message or ''):sub(1, REPLY_PREVIEW),
        }
    end
    return msg
end

RegisterNetEvent('te_staff:teamchat:loadHistory', function(token, chatType)
    local src = source
    local session = MenuShared.session(src, token, 'requestPlayerDetail')
    if not session or not mayUse(session, chatType) then return end

    exports.oxmysql:query([[
        SELECT m.id, m.chat_type, m.sender_discord_id, m.sender_name, m.message,
               m.reply_to_id, m.created_at,
               r.sender_name AS reply_sender_name, r.message AS reply_message
        FROM te_teamchat_messages m
        LEFT JOIN te_teamchat_messages r ON m.reply_to_id = r.id
        WHERE m.chat_type = ?
        ORDER BY m.created_at DESC
        LIMIT ]] .. HISTORY_SIZE, { chatType }, function(rows)
        local messages = {}
        -- newest first from the database, oldest first for the chat
        for i = #(rows or {}), 1, -1 do messages[#messages + 1] = historyMessage(rows[i]) end
        TriggerClientEvent('te_staff:teamchat:history', src, chatType, messages)
    end)
end)

local function sessionOf(playerId)
    for _, session in pairs(activeSessions) do
        if session.playerId == playerId then return session end
    end
    return nil
end

--- @#<serverId> becomes @[id:Name], the stored mention format.
local function resolveMentions(message)
    return (message:gsub('@#(%d+)', function(idStr)
        local targetId = tonumber(idStr)
        if not targetId or not GetPlayerName(targetId) then return '@#' .. idStr end
        return '@[' .. idStr .. ':' .. GetPlayerName(targetId) .. ']'
    end))
end

local function commandNotify(src, key, kind)
    Bridge:notify(src, { title = 'Team Chat', text = T(key), kind = kind or 'error', duration = NOTIFY_MS })
end

local function onChatCommand(chat, src, text)
    if not allowedAfter(commandRate, src, COMMAND_GAP_MS) then return end
    local session = sessionOf(src)
    if not session then return commandNotify(src, 'teamchat.open_menu_first') end
    if not mayUse(session, chat.id) then return commandNotify(src, 'teamchat.no_right') end

    local message = tostring(text or ''):gsub('%s+$', ''):sub(1, MAX_MESSAGE)
    if message == '' then return commandNotify(src, 'teamchat.empty', 'warning') end
    storeAndBroadcast(src, session, chat.id, resolveMentions(message), nil)
end

-- The operator names the command of each chat (chat.command): it has only that one spelling, no name per language
-- (the setting commands may still give it one, keyed by chat.command).
for _, chat in ipairs(Config.TeamChats or {}) do
    TE.command(chat.command, {
        help   = T('teamchat.command_help', { chat = chat.label }),
        params = {
            { name = T('teamchat.param_name'), help = T('teamchat.param_help') },
        },
    }, function(src, _, _, rest) onChatCommand(chat, src, rest) end)
end
