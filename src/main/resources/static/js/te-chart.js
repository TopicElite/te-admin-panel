/**
 * Chart.js an die Design-Tokens binden (`static/css/te-tokens.css`). Braucht
 * `vendor/chartjs/chart.umd.min.js` VOR dieser Datei.
 *
 * Canvas kennt keine CSS-Variablen, und `color-mix(…)` als `fillStyle` können nicht alle Browser.
 * Deshalb wird jedes Token über ein unsichtbares Probe-Element zu `rgb(…)` aufgelöst — so kommt
 * auch heraus, was Theme (`data-theme`) und Akzent (`data-accent`) gerade daraus machen.
 *
 * Farben in Datasets stehen deshalb als Token-Name (`teColor: '--te-series-1'`), nie als Hex.
 * `TEChart.create` färbt danach ein; ändert sich `data-theme`/`data-accent` am `<html>`, werden alle
 * Diagramme neu eingefärbt.
 */
(function () {
    'use strict';
    if (!window.Chart) return;

    const charts = new Set();
    let probe = null;

    function color(token) {
        if (!probe) {
            probe = document.createElement('span');
            probe.setAttribute('aria-hidden', 'true');
            probe.style.cssText = 'position:absolute;width:0;height:0;overflow:hidden;pointer-events:none;';
            document.body.appendChild(probe);
        }
        probe.style.color = '';
        probe.style.color = 'var(' + token + ')';
        return getComputedStyle(probe).color;
    }

    /** `rgb(r, g, b)` → `rgba(r, g, b, a)`. Andere Formen bleiben unverändert. */
    function alpha(rgb, a) {
        const m = /^rgba?\(([^)]+)\)$/.exec(rgb);
        if (!m) return rgb;
        const p = m[1].split(',').map(s => s.trim());
        return 'rgba(' + p[0] + ', ' + p[1] + ', ' + p[2] + ', ' + a + ')';
    }

    const series = i => '--te-series-' + ((i % 8) + 1);

    function applyDefaults() {
        const d = Chart.defaults;
        d.font.family = getComputedStyle(document.body).fontFamily;
        d.font.size = 12;
        d.color = color('--te-fg-3');
        d.borderColor = color('--te-line-soft');
        d.plugins.legend.labels.boxWidth = 12;
        d.plugins.tooltip.backgroundColor = color('--te-raised');
        d.plugins.tooltip.titleColor = color('--te-fg');
        d.plugins.tooltip.bodyColor = color('--te-fg-2');
        d.plugins.tooltip.borderColor = color('--te-line');
        d.plugins.tooltip.borderWidth = 1;
        d.maintainAspectRatio = false;
        d.animation = window.matchMedia('(prefers-reduced-motion: reduce)').matches ? false : { duration: 250 };
    }

    /**
     * Färbt die Datasets nach `teColor` — als **neue** Objekte. Chart.js merkt sich die aufgelösten
     * Farben je Dataset; ändert man nur Felder am vorhandenen Objekt, zeichnet es Balken weiter in
     * der Standardfarbe (schwarz, 10 %), also unsichtbar. Ein neues Objekt löst neu auf.
     * Achsen und Gitter erben Chart.defaults.color/borderColor und brauchen nichts.
     */
    function paintData(type, data) {
        data.datasets = data.datasets.map(ds => {
            if (!ds.teColor) return ds;
            const c = color(ds.teColor);
            const line = (ds.type || type) === 'line';
            return Object.assign({}, ds, {
                borderColor: c,
                backgroundColor: line ? alpha(c, ds.fill ? 0.35 : 0.12) : c,
                pointBackgroundColor: c,
            });
        });
    }

    const paint = chart => paintData(chart.config.type, chart.data);

    /** Sprache der Seite (`TEI18n.lang`, `static/js/i18n.js`); ohne i18n.js Englisch. */
    const lang = () => TEI18n.lang;

    /** Kurzform für Achsen in der Sprache der Seite: 1.2 M / 350 k / 900 bzw. 1,2 Mio. / 350 Tsd. (Schlüssel `js.chart.*`) */
    function compact(v) {
        const a = Math.abs(v);
        if (a >= 1e9) return TEI18n.t('js.chart.billion', (v / 1e9).toLocaleString(lang(), { maximumFractionDigits: 1 }));
        if (a >= 1e6) return TEI18n.t('js.chart.million', (v / 1e6).toLocaleString(lang(), { maximumFractionDigits: 1 }));
        if (a >= 1e3) return TEI18n.t('js.chart.thousand', (v / 1e3).toLocaleString(lang(), { maximumFractionDigits: 0 }));
        return v.toLocaleString(lang());
    }

    const full = v => (v == null ? '–' : Math.round(v).toLocaleString(lang()));

    function create(canvas, config) {
        paintData(config.type, config.data);
        const chart = new Chart(canvas, config);
        charts.add(chart);
        return chart;
    }

    /** Baut ein Diagramm ab und vergisst es (sonst färbt `repaintAll` ein zerstörtes Diagramm neu ein). */
    function destroy(chart) {
        if (!chart) return;
        charts.delete(chart);
        chart.destroy();
    }

    function repaintAll() {
        applyDefaults();
        charts.forEach(c => { paint(c); c.update('none'); });
    }

    applyDefaults();
    new MutationObserver(repaintAll).observe(document.documentElement, {
        attributes: true, attributeFilter: ['data-theme', 'data-accent'],
    });

    window.TEChart = { color, alpha, series, compact, full, create, destroy, paint };
})();
