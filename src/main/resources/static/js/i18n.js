/* =============================================
   i18n.js — texts for scripts in the language of the page
   The server puts every message whose key starts with "js." into
   <meta name="te-i18n"> (fragments/layout :: head-common). Loaded in the
   head of every page, before all other scripts.

   TEI18n.t('js.common.cancel')            → "Cancel" / "Abbrechen"
   TEI18n.t('js.palette.count', 3)         → "3 results" ({0}, {1} … are replaced)
   A missing key comes back as the key itself, so it shows up instead of hiding.
   New texts: docs/development.md#texts-and-languages

   Times: <meta name="te-time-zone"> carries the system time zone of the panel
   (docs/development.md#times). The server sends points in time as ISO with "Z"
   (#times.iso); scripts show them with TEI18n.dateTime(iso) in that zone.
   TEI18n.dateTime('2026-12-08T09:30:00Z')            → "08.12.2026 10:30" / "2026-12-08 10:30"
   TEI18n.dateTime(iso, { hour: '2-digit', minute: '2-digit' })
   Without options the pattern is format.date-time, the same the templates use.
   JSON sends LocalDateTime as the wall clock of the system zone without offset;
   TEI18n.date(value) / TEI18n.date(value, true) prints such a value as it is,
   with format.date / format.date-time.
   TEI18n.stored(text) resolves tokens ⟦js.key|arg⟧ in texts the server stored.
   Fields with data-te-suggest-zone get the browser's zone when they are empty.
   ============================================= */

const TEI18n = (function () {
    let messages = null;

    function load() {
        if (messages) return messages;
        const meta = document.querySelector('meta[name="te-i18n"]');
        try {
            messages = meta ? JSON.parse(meta.content) : {};
        } catch (e) {
            messages = {};
        }
        return messages;
    }

    function t(key, ...args) {
        const text = load()[key];
        if (text == null) return key;
        return text.replace(/\{(\d+)\}/g, (placeholder, index) => {
            const value = args[Number(index)];
            return value == null ? placeholder : String(value);
        });
    }

    function timeZone() {
        const meta = document.querySelector('meta[name="te-time-zone"]');
        return (meta && meta.content) || 'UTC';
    }

    // Only the parts the patterns of format.date / format.date-time use
    function applyPattern(pattern, f) {
        return pattern.replace(/yyyy|MM|dd|HH|mm|ss/g, token => f[token]);
    }

    function pattern(key, fallback) {
        return load()[key] || fallback;
    }

    // ⟦key|arg|arg⟧ in texts the server stored (StoredText); only js.* keys reach the browser
    function stored(text) {
        if (text == null) return '';
        return String(text).replace(/⟦([a-z0-9][a-z0-9.-]*)((?:\|[^⟧]*)?)⟧/g, (token, key, rest) => {
            const args = rest ? rest.substring(1).split('|') : [];
            const translated = t(key, ...args);
            return translated === key ? token : translated;
        });
    }

    function date(value, withTime) {
        if (value == null || value === '') return '';
        const m = /^(\d{4})-(\d{2})-(\d{2})(?:[T ](\d{2}):(\d{2})(?::(\d{2}))?)?/.exec(String(value));
        if (!m) return String(value);
        const f = { yyyy: m[1], MM: m[2], dd: m[3], HH: m[4] || '00', mm: m[5] || '00', ss: m[6] || '00' };
        return withTime
            ? applyPattern(pattern('format.date-time', 'yyyy-MM-dd HH:mm'), f)
            : applyPattern(pattern('format.date', 'yyyy-MM-dd'), f);
    }

    function dateTime(value, options) {
        if (value == null || value === '') return '';
        const date = value instanceof Date ? value : new Date(value);
        if (isNaN(date.getTime())) return String(value);
        if (!options) {
            try {
                const parts = {};
                new Intl.DateTimeFormat('en-GB', {
                    timeZone: timeZone(), hourCycle: 'h23',
                    year: 'numeric', month: '2-digit', day: '2-digit', hour: '2-digit', minute: '2-digit', second: '2-digit',
                }).formatToParts(date).forEach(p => { parts[p.type] = p.value; });
                return applyPattern(pattern('format.date-time', 'yyyy-MM-dd HH:mm'),
                    { yyyy: parts.year, MM: parts.month, dd: parts.day, HH: parts.hour, mm: parts.minute, ss: parts.second });
            } catch (e) {
                return date.toISOString();
            }
        }
        // dateStyle/timeStyle must not be mixed with hour/minute & co.
        const opts = Object.assign({}, options);
        opts.timeZone = timeZone();
        try {
            return new Intl.DateTimeFormat(document.documentElement.lang || 'en', opts).format(date);
        } catch (e) {
            return date.toISOString();
        }
    }

    function browserTimeZone() {
        try { return Intl.DateTimeFormat().resolvedOptions().timeZone || ''; } catch (e) { return ''; }
    }

    document.addEventListener('DOMContentLoaded', function () {
        document.querySelectorAll('[data-te-suggest-zone]').forEach(function (field) {
            if (!field.value) field.value = browserTimeZone();
        });
    });

    return {
        t,
        stored,
        date,
        dateTime,
        browserTimeZone,
        get timeZone() { return timeZone(); },
        get lang() { return document.documentElement.lang || 'en'; },
    };
})();
