// Live preview of a Discord message (Components V2) for the community pages (admin/discord-welcome.html,
// discord-verification.html, discord-role-panels.html) and the Discord templates
// (settings/discord-template.html). Mirrors DiscordCommunityMessageBuilder: text line above the box,
// then a container with accent bar: section (title, description, thumbnail), banner, separator, button
// rows of five, separator, footer. Wiring only through data attributes ([data-preview-form],
// [data-preview-field], [data-preview-button], [data-discord-preview], [data-modal-preview],
// [data-dialog-only], [data-emoji-target], [data-dc-emoji]). Needs: utils.js (escapeHtml), i18n.js.
//
// Everything from fields or the server is escaped before markup; images and links only as absolute
// http(s). Discord colours and sizes are hard-wired on purpose (exempt as a Discord replica). Texts
// that imitate Discord content (default dialog titles, fallback buttons) match the bot, not the UI.
(function () {
    'use strict';

    var SAMPLE_ID = '123456789012345678';
    var DEFAULT_ACCENT = '#5865F2';
    var MODAL_ACCENT = '#4e5058';
    var BUTTONS_PER_ROW = 5;
    var STYLE_CLASS = { PRIMARY: 'primary', SECONDARY: 'secondary', SUCCESS: 'success', DANGER: 'danger' };
    var CUSTOM_EMOJI = /^<(a?):(\w{1,32}):(\d{5,25})>$/;
    var TEMPLATE_TOKEN = /\{([a-z][a-z0-9_]*(?:\.[a-z][a-z0-9_]*)*)\}/g;
    // Private-use characters mark finished HTML parts held back while the rest is escaped; they are
    // removed from the input first, so user text cannot forge a marker.
    var OPEN = '';
    var CLOSE = '';
    // Same thresholds as buildRoleDialog on the server.
    var RADIO_MAX = 10;
    var CHECKBOX_MAX = 10;

    function esc(value) {
        return escapeHtml(value == null ? '' : String(value));
    }

    // Stricter than the global safeUrl(): Discord only shows absolute http(s) images and links.
    function httpUrl(url) {
        var s = (url || '').trim();
        return /^https?:\/\/[^\s"'<>]+$/i.test(s) ? s : '';
    }

    function el(tag, className, text) {
        var node = document.createElement(tag);
        if (className) node.className = className;
        if (text != null) node.textContent = text;
        return node;
    }

    function img(className, src) {
        var node = el('img', className);
        node.src = src;
        node.alt = '';
        return node;
    }

    function emojiUrl(animated, id) {
        return 'https://cdn.discordapp.com/emojis/' + id + (animated ? '.gif' : '.webp');
    }

    /** Emoji as a DOM node: a custom emoji as image, anything else as text. */
    function emojiNode(raw) {
        var value = (raw || '').trim();
        if (!value) return null;
        var m = CUSTOM_EMOJI.exec(value);
        if (!m) return el('span', 'dc-emoji-text', value);
        var image = el('img', 'dc-emoji');
        image.src = emojiUrl(m[1] === 'a', m[3]);
        image.alt = ':' + m[2] + ':';
        image.width = 20;
        image.height = 20;
        return image;
    }

    // --- Sample values ---

    /** UI language (html lang) for dates and times. */
    function locale() {
        return window.TEI18n ? TEI18n.lang : (document.documentElement.lang || 'en');
    }

    function parseValues(json) {
        if (!json) return null;
        try { return JSON.parse(json); } catch (e) { return null; }
    }

    function contextFrom(root) {
        var d = root.dataset;
        var now = new Date();
        var created = new Date(now.getFullYear() - 2, now.getMonth(), now.getDate());
        var dateOpts = { day: 'numeric', month: 'long', year: 'numeric' };
        return {
            user: d.sampleUser || TEI18n.t('js.discord-admin.preview.sample.member'),
            name: d.sampleName || d.sampleUser || TEI18n.t('js.discord-admin.preview.sample.member-name'),
            avatar: d.sampleAvatar || '',
            server: d.serverName || TEI18n.t('js.discord-admin.preview.sample.server'),
            memberCount: d.memberCount || '0',
            botName: d.botName || 'Bot',
            botAvatar: d.botAvatar || '',
            guildOnly: d.guildOnly === 'true',
            values: parseValues(d.sampleValues),
            extrasNote: d.extrasNote || '',
            today: now.toLocaleDateString(locale(), dateOpts),
            created: created.toLocaleDateString(locale(), dateOpts)
        };
    }

    /** HTML for a community placeholder, or null to leave it as typed. */
    function placeholderHtml(token, ctx) {
        var userToken = /^user/.test(token) || token === 'account_age' || token === 'account_created';
        if (ctx.guildOnly && userToken) return null;
        switch (token) {
            case 'user': return '<span class="dc-mention">@' + esc(ctx.user) + '</span>';
            case 'user_name': return esc(ctx.name);
            case 'user_display': return esc(ctx.user);
            case 'user_id': return SAMPLE_ID;
            case 'user_avatar': return esc(ctx.avatar);
            case 'server': return esc(ctx.server);
            case 'member_count': return esc(ctx.memberCount);
            case 'account_age': return esc(TEI18n.t('js.discord-admin.preview.sample.account-age'));
            case 'account_created': return esc(ctx.created);
            case 'date': return esc(ctx.today);
            default: return null;
        }
    }

    function hasEmptyPlaceholder(line, values) {
        var empty = false;
        line.replace(TEMPLATE_TOKEN, function (_, name) {
            if (values[name] == null || String(values[name]).trim() === '') empty = true;
            return '';
        });
        return empty;
    }

    /**
     * Fills the placeholders of a Discord template with the sample values like TemplateRenderer.fill:
     * a line with an empty placeholder is dropped entirely.
     */
    function fillTemplate(text, values) {
        if (!values || !text || text.indexOf('{') === -1) return text || '';
        return text.split('\n')
            .filter(function (line) { return !hasEmptyPlaceholder(line, values); })
            .map(function (line) { return line.replace(TEMPLATE_TOKEN, function (_, name) { return String(values[name]); }); })
            .join('\n');
    }

    /** Discord timestamp <t:epoch:style> as text in the UI language. */
    function timestampText(epoch, style) {
        var date = new Date(Number(epoch) * 1000);
        if (style === 't') return date.toLocaleTimeString(locale(), { hour: '2-digit', minute: '2-digit' });
        if (style === 'D') return date.toLocaleDateString(locale(), { day: 'numeric', month: 'long', year: 'numeric' });
        if (style === 'R') return TEI18n.t('js.discord-preview.just-now');
        return date.toLocaleString(locale(), { day: 'numeric', month: 'long', year: 'numeric', hour: '2-digit', minute: '2-digit' });
    }

    /** Thumbnail/banner URL with {user_avatar} replaced as plain text. */
    function resolveUrl(raw, ctx) {
        var s = (raw || '').trim();
        if (!s) return '';
        if (!ctx.guildOnly) s = s.split('{user_avatar}').join(ctx.avatar);
        return httpUrl(s);
    }

    // --- Markdown subset ---

    function inline(escaped) {
        return escaped
            .replace(/\*\*([^*\n]+?)\*\*/g, '<strong>$1</strong>')
            .replace(/__([^_\n]+?)__/g, '<u>$1</u>')
            .replace(/\*([^*\n]+?)\*/g, '<em>$1</em>')
            .replace(/~~([^~\n]+?)~~/g, '<s>$1</s>');
    }

    function mention(prefix, key) {
        return '<span class="dc-mention">' + prefix + esc(TEI18n.t(key)) + '</span>';
    }

    // Replaces code, placeholders, emojis, timestamps, mentions and links with markers and keeps their
    // finished HTML in parts.
    function holdSpecialTokens(text, ctx, parts) {
        function hold(html) {
            parts.push(html);
            return OPEN + (parts.length - 1) + CLOSE;
        }
        var s = String(text || '').split(OPEN).join('').split(CLOSE).join('');
        s = s.replace(/`([^`\n]+)`/g, function (_, code) {
            return hold('<code class="dc-code">' + esc(code) + '</code>');
        });
        s = s.replace(/\{([a-z_]+)\}/g, function (match, token) {
            var html = placeholderHtml(token, ctx);
            return html == null ? match : hold(html);
        });
        s = s.replace(/<(a?):(\w{1,32}):(\d{5,25})>/g, function (_, animated, name, id) {
            return hold('<img class="dc-emoji" alt=":' + esc(name) + ':" src="' + emojiUrl(animated === 'a', id) + '">');
        });
        s = s.replace(/<t:(\d{1,12})(?::([tTdDfFR]))?>/g, function (_, epoch, style) {
            return hold('<span class="dc-code">' + esc(timestampText(epoch, style)) + '</span>');
        });
        s = s.replace(/<@&(\d{5,25})>/g, function () { return hold(mention('@', 'js.discord-admin.preview.sample.role')); });
        s = s.replace(/<@!?(\d{5,25})>/g, function () { return hold(mention('@', 'js.discord-admin.preview.sample.mention')); });
        s = s.replace(/<#(\d{5,25})>/g, function () { return hold(mention('#', 'js.discord-admin.preview.sample.channel')); });
        s = s.replace(/\[([^\]\n]+)\]\((https?:\/\/[^\s)<>"']+)\)/g, function (_, label, url) {
            return hold('<a class="dc-link" href="' + esc(url) + '" target="_blank" rel="noopener noreferrer">' +
                inline(esc(label)) + '</a>');
        });
        return s;
    }

    // Headings and subtext are blocks (no line break after them), every other line is inline text.
    function markupLines(escaped) {
        var lines = escaped.split('\n');
        var out = '';
        lines.forEach(function (line, i) {
            var m;
            if ((m = /^-# (.*)$/.exec(line))) out += '<span class="dc-subtext">' + inline(m[1]) + '</span>';
            else if ((m = /^### (.*)$/.exec(line))) out += '<span class="dc-h3">' + inline(m[1]) + '</span>';
            else if ((m = /^## (.*)$/.exec(line))) out += '<span class="dc-h2">' + inline(m[1]) + '</span>';
            else if ((m = /^# (.*)$/.exec(line))) out += '<span class="dc-h1">' + inline(m[1]) + '</span>';
            else {
                out += inline(line);
                if (i < lines.length - 1) out += '\n';
            }
        });
        return out;
    }

    // Held parts may contain markers themselves (a link label with a placeholder), hence a few passes.
    function restoreParts(html, parts) {
        var marker = new RegExp(OPEN + '(\\d+)' + CLOSE, 'g');
        for (var pass = 0; pass < 3 && html.indexOf(OPEN) !== -1; pass++) {
            html = html.replace(marker, function (_, idx) { return parts[Number(idx)] || ''; });
        }
        return html;
    }

    /** Discord markdown to escaped HTML. */
    function renderMarkdown(text, ctx) {
        var parts = [];
        var held = holdSpecialTokens(text, ctx, parts);
        return restoreParts(markupLines(esc(held)), parts);
    }

    function textBlock(markdown, ctx, extraClass) {
        var div = el('div', 'dc-text' + (extraClass ? ' ' + extraClass : ''));
        div.innerHTML = renderMarkdown(markdown, ctx);
        return div;
    }

    // --- Reading the form ---

    function fieldValue(form, name) {
        var field = form.querySelector('[data-preview-field="' + name + '"]');
        if (!field) return null;
        if (field.type === 'checkbox') return field.checked;
        return field.value;
    }

    function trimmedField(form, name) {
        return (fieldValue(form, name) || '').trim();
    }

    /** Role panels: the selected mode is a selection dialog (data-dialog on the option). */
    function isDialogMode(form) {
        var select = form.querySelector('select[data-preview-field="mode"]');
        if (!select || select.selectedIndex < 0) return false;
        return select.options[select.selectedIndex].dataset.dialog === 'true';
    }

    function savedButtons(form) {
        var list = [];
        form.querySelectorAll('[data-preview-button]').forEach(function (node) {
            list.push({
                label: node.dataset.label || '',
                emoji: node.dataset.emoji || '',
                style: node.dataset.style || 'SECONDARY',
                roleName: node.dataset.roleName || ''
            });
        });
        return list;
    }

    // Selection dialog: only the dialog button (plus fallback); the roles are inside the window.
    function dialogButtons(form) {
        var buttons = [{
            label: fieldValue(form, 'dialogButtonLabel') || '',
            emoji: fieldValue(form, 'dialogButtonEmoji') || '',
            style: fieldValue(form, 'dialogButtonStyle') || 'PRIMARY'
        }];
        if (fieldValue(form, 'dialogFallback')) {
            buttons.push({ label: TEI18n.t('js.discord-admin.preview.show-as-buttons'), emoji: '', style: 'SECONDARY' });
        }
        return buttons;
    }

    // Verification: the live button, plus a fallback button when the rules window may not load.
    function verificationButtons(form) {
        var liveLabel = fieldValue(form, 'buttonLabel');
        if (liveLabel === null) return [];
        var buttons = [{
            label: liveLabel,
            emoji: fieldValue(form, 'buttonEmoji') || '',
            style: fieldValue(form, 'buttonStyle') || 'SUCCESS'
        }];
        if (fieldValue(form, 'rulesEnabled') && fieldValue(form, 'rulesFallback')) {
            buttons.push({ label: TEI18n.t('js.discord-admin.preview.form-not-loading'), emoji: '', style: 'SECONDARY' });
        }
        return buttons;
    }

    function collectButtons(form) {
        if (isDialogMode(form)) return dialogButtons(form);
        return verificationButtons(form).concat(savedButtons(form).map(function (b) {
            return { label: b.label, emoji: b.emoji, style: b.style };
        }));
    }

    function readMessage(form, ctx) {
        var values = ctx.values;
        var footer = fillTemplate(trimmedField(form, 'footerText'), values);
        if (fieldValue(form, 'footerTimestamp')) {
            footer = [footer, '<t:' + Math.floor(Date.now() / 1000) + ':f>'].filter(function (p) { return p; }).join(' · ');
        }
        var showContainer = fieldValue(form, 'showContainer');
        var accent = trimmedField(form, 'accentColor');
        return {
            content: trimmedField(form, 'content'),
            author: fillTemplate(trimmedField(form, 'authorName'), values),
            title: fillTemplate(trimmedField(form, 'title'), values),
            description: fillTemplate(trimmedField(form, 'description'), values).trim(),
            footer: footer,
            thumb: resolveUrl(fillTemplate(fieldValue(form, 'thumbnailUrl'), values), ctx),
            image: resolveUrl(fillTemplate(fieldValue(form, 'imageUrl'), values), ctx),
            showContainer: showContainer === null ? true : showContainer,
            accent: /^#[0-9a-f]{6}$/i.test(accent) ? accent : DEFAULT_ACCENT,
            buttons: collectButtons(form)
        };
    }

    // --- Rendering ---

    function buttonNode(spec) {
        var btn = el('span', 'dc-btn dc-btn--' + (STYLE_CLASS[spec.style] || 'secondary'));
        var emoji = emojiNode(spec.emoji);
        if (emoji) btn.appendChild(emoji);
        if (spec.label && spec.label.trim()) btn.appendChild(el('span', 'dc-btn-label', spec.label.trim()));
        return btn;
    }

    function avatarNode(ctx) {
        var avatar = el('div', 'dc-avatar');
        var botAvatar = httpUrl(ctx.botAvatar);
        if (botAvatar) avatar.appendChild(img(null, botAvatar));
        return avatar;
    }

    function headNode(ctx) {
        var head = el('div', 'dc-head');
        head.appendChild(el('span', 'dc-name', ctx.botName));
        head.appendChild(el('span', 'dc-app', 'App'));
        head.appendChild(el('span', 'dc-time', TEI18n.t('js.discord-preview.today')));
        return head;
    }

    function sectionNode(m, ctx) {
        var sectionText = [m.author ? '-# ' + m.author : '', m.title ? '## ' + m.title : '', m.description]
            .filter(function (part) { return part; }).join('\n');
        if (!sectionText && !m.thumb) return null;
        if (!m.thumb) return textBlock(sectionText, ctx);
        var section = el('div', 'dc-section');
        section.appendChild(sectionText ? textBlock(sectionText, ctx) : el('div', 'dc-text'));
        section.appendChild(img('dc-thumb', m.thumb));
        return section;
    }

    function galleryNode(image) {
        var gallery = el('div', 'dc-gallery');
        gallery.appendChild(img(null, image));
        return gallery;
    }

    function buttonRows(buttons) {
        var rows = [el('hr', 'dc-sep')];
        for (var i = 0; i < buttons.length; i += BUTTONS_PER_ROW) {
            var row = el('div', 'dc-row');
            buttons.slice(i, i + BUTTONS_PER_ROW).forEach(function (spec) { row.appendChild(buttonNode(spec)); });
            rows.push(row);
        }
        return rows;
    }

    function footerNodes(footer, ctx) {
        var subtext = footer.split('\n').map(function (line) { return '-# ' + line; }).join('\n');
        return [el('hr', 'dc-sep'), textBlock(subtext, ctx, 'dc-footer')];
    }

    function containerChildren(m, ctx) {
        var children = [];
        var section = sectionNode(m, ctx);
        if (section) children.push(section);
        if (m.image) children.push(galleryNode(m.image));
        if (ctx.extrasNote) children.push(el('p', 'dc-empty', ctx.extrasNote));
        if (m.buttons.length) children = children.concat(buttonRows(m.buttons));
        if (m.footer) children = children.concat(footerNodes(m.footer, ctx));
        return children;
    }

    function appendChildren(body, children, m) {
        if (m.showContainer && children.length) {
            var container = el('div', 'dc-container');
            container.style.setProperty('--dc-accent', m.accent);
            children.forEach(function (c) { container.appendChild(c); });
            body.appendChild(container);
        } else {
            children.forEach(function (c) { body.appendChild(c); });
        }
    }

    function render(form, root) {
        var ctx = contextFrom(root);
        var m = readMessage(form, ctx);
        root.textContent = '';
        var msg = el('div', 'dc-msg');
        msg.appendChild(avatarNode(ctx));
        var body = el('div', 'dc-body');
        body.appendChild(headNode(ctx));
        if (m.content) body.appendChild(textBlock(m.content, ctx));
        var children = containerChildren(m, ctx);
        appendChildren(body, children, m);
        if (!m.content && !children.length) {
            body.appendChild(el('p', 'dc-empty', TEI18n.t('js.discord-admin.preview.empty')));
        }
        msg.appendChild(body);
        root.appendChild(msg);
    }

    // --- Simplified preview of the Discord window (modal) ---

    function modalLine(text, className) {
        return el('div', 'dc-text' + (className ? ' ' + className : ''), text);
    }

    function modalField(label, hint) {
        var box = el('div', 'dc-text');
        box.appendChild(el('strong', null, label));
        if (hint) box.appendChild(el('span', 'dc-subtext', hint));
        return box;
    }

    function modalShell(title) {
        var box = el('div', 'dc-container');
        box.style.setProperty('--dc-accent', MODAL_ACCENT);
        box.appendChild(el('span', 'dc-h3', title));
        return box;
    }

    function modalFooter(box) {
        var row = el('div', 'dc-row');
        row.appendChild(buttonNode({ label: TEI18n.t('js.discord-admin.preview.cancel'), style: 'SECONDARY' }));
        row.appendChild(buttonNode({ label: TEI18n.t('js.discord-admin.preview.submit'), style: 'PRIMARY' }));
        box.appendChild(el('hr', 'dc-sep'));
        box.appendChild(row);
    }

    function appendRulesQuestion(form, box) {
        var question = trimmedField(form, 'rulesQuestion');
        var correct = trimmedField(form, 'rulesCorrectAnswer');
        var wrong = (fieldValue(form, 'rulesWrongAnswers') || '').split('\n')
            .map(function (a) { return a.trim(); })
            .filter(function (a) { return a; });
        if (!question || !correct || !wrong.length) return;
        box.appendChild(modalField(question, TEI18n.t('js.discord-admin.preview.question-hint', wrong.length + 1)));
        [correct].concat(wrong).slice(0, RADIO_MAX).forEach(function (a) {
            box.appendChild(modalLine('○ ' + a));
        });
    }

    function renderRulesModal(form, root, ctx) {
        root.textContent = '';
        if (!fieldValue(form, 'rulesEnabled')) {
            root.appendChild(el('p', 'dc-empty', TEI18n.t('js.discord-admin.preview.rules-off')));
            return;
        }
        var box = modalShell(trimmedField(form, 'rulesTitle') || TEI18n.t('js.discord-admin.preview.rules-title'));
        var text = trimmedField(form, 'rulesText');
        box.appendChild(text ? textBlock(text, ctx) : el('p', 'dc-empty', TEI18n.t('js.discord-admin.preview.no-rules-text')));
        box.appendChild(modalField(TEI18n.t('js.discord-admin.preview.confirmation')));
        box.appendChild(modalLine('☐ ' + (trimmedField(form, 'rulesCheckboxText') || TEI18n.t('js.discord-admin.preview.rules-accept'))));
        appendRulesQuestion(form, box);
        modalFooter(box);
        root.appendChild(box);
    }

    // Radio buttons (plus "None") or checkboxes while they fit, otherwise a select list.
    function appendRoleChoices(box, roles, unique) {
        var names = roles.map(function (r) { return (r.label || '').trim() || r.roleName || TEI18n.t('js.discord-admin.preview.sample.role'); });
        if (unique && roles.length + 1 <= RADIO_MAX) {
            names.concat([TEI18n.t('js.discord-admin.preview.none')]).forEach(function (n) { box.appendChild(modalLine('○ ' + n)); });
        } else if (!unique && roles.length <= CHECKBOX_MAX) {
            names.forEach(function (n) { box.appendChild(modalLine('☐ ' + n)); });
        } else {
            box.appendChild(modalLine('▾ ' + TEI18n.t(unique ? 'js.discord-admin.preview.placeholder-one' : 'js.discord-admin.preview.placeholder-many') + ' — ' +
                TEI18n.t(unique ? 'js.discord-admin.preview.select-one' : 'js.discord-admin.preview.select-many', names.length)));
        }
    }

    function renderRolesModal(form, root) {
        root.textContent = '';
        var roles = savedButtons(form);
        var unique = (fieldValue(form, 'mode') || '') === 'DIALOG_UNIQUE';
        var box = modalShell(trimmedField(form, 'dialogTitle') || TEI18n.t('js.discord-admin.preview.role-dialog-title'));
        var hint = trimmedField(form, 'dialogDescription') || (unique
            ? TEI18n.t('js.discord-admin.preview.hint-unique')
            : TEI18n.t('js.discord-admin.preview.hint-toggle'));
        box.appendChild(modalField(TEI18n.t(unique ? 'js.discord-admin.preview.label-one' : 'js.discord-admin.preview.label-many'), hint));
        if (roles.length) appendRoleChoices(box, roles, unique);
        else box.appendChild(el('p', 'dc-empty', TEI18n.t('js.discord-admin.preview.no-roles')));
        modalFooter(box);
        root.appendChild(box);
    }

    function previewRoot(form) {
        return form.querySelector('[data-discord-preview]') || document.querySelector('[data-discord-preview]');
    }

    function renderModals(form) {
        var ctx = contextFrom(previewRoot(form) || document.body);
        form.querySelectorAll('[data-modal-preview]').forEach(function (node) {
            if (node.dataset.modalPreview === 'rules') renderRulesModal(form, node, ctx);
            else if (node.dataset.modalPreview === 'roles') renderRolesModal(form, node);
        });
        var dialog = isDialogMode(form);
        // style.display, not hidden: .dc-fields/.dc-preview-wrap set display and would win over [hidden].
        form.querySelectorAll('[data-dialog-only]').forEach(function (node) { node.style.display = dialog ? '' : 'none'; });
    }

    function initForm(form) {
        var root = previewRoot(form);
        if (!root) return;
        var pending = false;
        function schedule() {
            if (pending) return;
            pending = true;
            window.requestAnimationFrame(function () {
                pending = false;
                render(form, root);
                renderModals(form);
            });
        }
        form.addEventListener('input', schedule);
        form.addEventListener('change', schedule);
        render(form, root);
        renderModals(form);
    }

    // --- Server emojis: a click puts the emoji into the target field ---

    document.addEventListener('click', function (event) {
        var btn = event.target.closest('.dc-emoji-btn[data-emoji-value]');
        if (!btn) return;
        var picker = btn.closest('[data-emoji-target]');
        var input = picker ? document.getElementById(picker.dataset.emojiTarget) : null;
        if (!input) return;
        event.preventDefault();
        input.value = btn.dataset.emojiValue;
        input.dispatchEvent(new Event('input', { bubbles: true }));
        input.focus();
    });

    function initEmojiCells() {
        document.querySelectorAll('[data-dc-emoji]').forEach(function (cell) {
            var raw = cell.dataset.dcEmoji || '';
            if (!CUSTOM_EMOJI.test(raw.trim())) return;
            var node = emojiNode(raw);
            if (!node) return;
            cell.textContent = '';
            cell.appendChild(node);
        });
    }

    document.addEventListener('DOMContentLoaded', function () {
        document.querySelectorAll('[data-preview-form]').forEach(initForm);
        initEmojiCells();
    });

    // For tests (src/test/js/discord-preview.test.js); no further globals.
    window.DiscordPreview = { renderMarkdown: renderMarkdown, emojiNode: emojiNode, fillTemplate: fillTemplate };
})();
