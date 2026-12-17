/*
 * Turns <textarea class="lua-editor"> into a CodeMirror Lua editor (syntax highlighting).
 * CodeMirror.fromTextArea syncs the content back into the textarea on submit,
 * so the normal form POST works unchanged.
 */
(function () {
    // Styles live in admin.css (render-blocking in the head).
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
        // Editors rendered inside collapsed <details> must be refreshed when opened.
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
