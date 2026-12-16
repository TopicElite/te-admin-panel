/*
 * Wandelt <textarea class="lua-editor"> in einen CodeMirror-Lua-Editor (Syntax-Highlighting).
 * CodeMirror.fromTextArea synchronisiert den Inhalt beim Absenden automatisch zurück ins Textarea,
 * daher funktioniert der normale Form-POST unverändert.
 */
(function () {
    // Styles liegen in admin.css (render-blockend im Head).
    function initAll() {
        if (typeof CodeMirror === 'undefined') return;
        document.querySelectorAll('textarea.lua-editor').forEach(function (ta) {
            if (ta._cm) return;
            var cm = CodeMirror.fromTextArea(ta, {
                mode: 'lua',
                theme: 'material-darker',
                lineNumbers: true,
                indentUnit: 2,
                tabSize: 2,
                indentWithTabs: true,
                lineWrapping: true,
                viewportMargin: Infinity,
            });
            cm.setSize(null, (ta.rows ? ta.rows * 18 : 140));
            ta._cm = cm;
        });
        // In eingeklappten <details> gerenderte Editoren müssen beim Öffnen neu berechnet werden.
        document.querySelectorAll('details').forEach(function (d) {
            d.addEventListener('toggle', function () {
                if (!d.open) return;
                d.querySelectorAll('.CodeMirror').forEach(function (el) {
                    if (el.CodeMirror) el.CodeMirror.refresh();
                });
            });
        });
    }

    if (document.readyState !== 'loading') initAll();
    else document.addEventListener('DOMContentLoaded', initAll);
})();
