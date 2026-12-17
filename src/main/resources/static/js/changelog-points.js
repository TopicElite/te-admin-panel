/**
 * Changelog fields: one point per line (counterpart of `utils/ChangelogLines.kt`, limits there).
 *
 * Every `textarea[data-changelog-points]` gets a hint with a counter below it and a preview of the
 * points as they appear in the changelog. Over the limit the field sets `setCustomValidity`, so the
 * form does not submit. The browser check is a convenience, the server checks the same limits.
 *
 * Attributes on the field:
 * - `data-changelog-points="compact"`: hint only, no preview (overlay "Send changelog")
 * - `data-type-emoji="✏️"`: fixed emoji before every point
 * - `data-type-radios="changeType"`: emoji from `data-emoji` of the checked radio button with this name
 * If the same form holds an `input[data-changelog-internal]` (switch "Internal only" from
 * `fragments/changelog-visibility.html`), the hint says where the points end up.
 * An unchanged legacy text (one line of up to 500 characters) counts as valid.
 */
(function () {
    const MAX_POINTS = 10;
    const MAX_LEN = 200;

    function points(text) {
        return (text || '').split('\n')
            .map(l => l.trim().replace(/^[-*•]\s+/, '').trim())
            .filter(Boolean);
    }

    function problem(list) {
        if (list.length === 0) return TEI18n.t('js.deploy.points.missing');
        if (list.length > MAX_POINTS) return TEI18n.t('js.deploy.points.too-many', MAX_POINTS, list.length);
        const i = list.findIndex(p => p.length > MAX_LEN);
        if (i >= 0) return TEI18n.t('js.deploy.points.too-long', i + 1, list[i].length, MAX_LEN);
        return null;
    }

    function attach(area) {
        if (!area || area.dataset.clAttached) return;
        area.dataset.clAttached = '1';
        const compact = area.dataset.changelogPoints === 'compact';
        const initial = points(area.value).join('\n');

        const box = document.createElement('div');
        box.className = 'cl-points' + (compact ? ' is-compact' : '');
        const hint = document.createElement('p');
        hint.className = 'cl-points-hint';
        hint.setAttribute('aria-live', 'polite');
        box.appendChild(hint);
        let list = null;
        if (!compact) {
            list = document.createElement('ul');
            list.className = 'cl-points-list';
            list.setAttribute('aria-label', TEI18n.t('js.deploy.points.preview'));
            box.appendChild(list);
        }
        area.after(box);

        function emoji() {
            if (area.dataset.typeEmoji) return area.dataset.typeEmoji;
            const name = area.dataset.typeRadios;
            if (!name) return '';
            const checked = area.form?.querySelector(`input[name="${name}"]:checked`);
            return checked?.dataset.emoji || '';
        }

        const internalBox = area.form?.querySelector('input[data-changelog-internal]') || null;

        function audience() {
            if (!internalBox) return '';
            return internalBox.checked ? TEI18n.t('js.deploy.points.internal') : TEI18n.t('js.deploy.points.public');
        }

        function update() {
            const pts = points(area.value);
            const unchanged = initial !== '' && pts.join('\n') === initial;
            const err = unchanged ? null : problem(pts);
            area.setCustomValidity(err && pts.length > 0 ? err : '');
            const longest = pts.reduce((m, p) => Math.max(m, p.length), 0);
            hint.classList.toggle('is-error', !!err && pts.length > 0);
            hint.textContent = err && pts.length > 0
                ? err
                : audience() + TEI18n.t('js.deploy.points.count', pts.length, MAX_POINTS) + (pts.length ? TEI18n.t('js.deploy.points.longest', longest, MAX_LEN) : '');
            if (list) {
                list.textContent = '';
                const e = emoji();
                pts.forEach(p => {
                    const li = document.createElement('li');
                    if (p.length > MAX_LEN) li.className = 'is-too-long';
                    li.textContent = (e ? e + ' ' : '') + p;
                    list.appendChild(li);
                });
                list.hidden = pts.length === 0;
            }
        }

        area.addEventListener('input', update);
        internalBox?.addEventListener('change', update);
        if (area.dataset.typeRadios && area.form) {
            area.form.querySelectorAll(`input[name="${area.dataset.typeRadios}"]`)
                .forEach(r => r.addEventListener('change', update));
        }
        update();
    }

    window.teChangelogPoints = { points, problem, attach, MAX_POINTS, MAX_LEN };

    document.addEventListener('DOMContentLoaded', () => {
        document.querySelectorAll('textarea[data-changelog-points]').forEach(attach);
    });
})();
