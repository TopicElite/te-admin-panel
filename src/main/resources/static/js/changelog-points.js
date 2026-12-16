/**
 * Changelog-Felder: ein Punkt je Zeile (Gegenstück zu `utils/ChangelogLines.kt`, Grenzen dort).
 *
 * Jedes `textarea[data-changelog-points]` bekommt darunter einen Hinweis mit Zähler und eine Vorschau
 * der Punkte, so wie sie im Changelog stehen. Bei überschrittener Grenze setzt das Feld
 * `setCustomValidity`, das Formular geht dann nicht ab. Die Prüfung im Browser ist Bequemlichkeit,
 * der Server prüft dieselben Grenzen.
 *
 * Attribute am Feld:
 * - `data-changelog-points="compact"`: nur der Hinweis, keine Vorschau (Overlay „Changelog senden“)
 * - `data-type-emoji="✏️"`: festes Emoji vor jedem Punkt
 * - `data-type-radios="changeType"`: Emoji aus `data-emoji` des gewählten Radio-Knopfs mit diesem Namen
 * Liegt im selben Formular ein `input[data-changelog-internal]` (Schalter „Nur intern“ aus
 * `fragments/changelog-visibility.html`), sagt der Hinweis, wo die Punkte landen.
 * Ein unveränderter Alttext (bis 1.96 eine Zeile mit bis zu 500 Zeichen) gilt als in Ordnung.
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
