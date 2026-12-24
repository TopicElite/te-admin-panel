// Keeps an <input type="color" data-color-sync="<id>"> and the text field <id> in step. The text field holds the
// value that is saved, because a colour input can never be empty and "not set" must stay possible; the picker has
// no name and only helps to choose. Docs: docs/configuration.md (game-ui.accent).
(function () {
    'use strict';

    // '#ABC', ' #aabbcc ' → '#aabbcc'; anything else → null (the picker then keeps its last colour).
    function normalize(text) {
        const value = String(text == null ? '' : text).trim().toLowerCase();
        const short = /^#([0-9a-f])([0-9a-f])([0-9a-f])$/.exec(value);
        if (short) return '#' + short[1] + short[1] + short[2] + short[2] + short[3] + short[3];
        return /^#[0-9a-f]{6}$/.test(value) ? value : null;
    }

    function bind(picker) {
        if (picker.dataset.colorSyncBound) return;
        const field = document.getElementById(picker.dataset.colorSync);
        if (!field) return;
        picker.dataset.colorSyncBound = '1';
        const fromField = function () {
            const color = normalize(field.value);
            if (color) picker.value = color;
        };
        fromField();
        field.addEventListener('input', fromField);
        picker.addEventListener('input', function () {
            field.value = picker.value;
        });
    }

    function start() {
        document.querySelectorAll('input[type="color"][data-color-sync]').forEach(bind);
    }

    window.TEColorSync = { normalize: normalize, start: start };

    if (document.readyState === 'loading') document.addEventListener('DOMContentLoaded', start);
    else start();
})();
