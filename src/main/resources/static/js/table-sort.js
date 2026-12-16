/*
 * Klick-Sortierung für serverseitig gerenderte Tabellen.
 *
 *   tableSortInit('fleetTable')
 *
 * Markup:
 *   <table id="fleetTable" class="user-table">
 *     <thead><tr>
 *       <th class="sortable" data-sort="0">Kennzeichen <span class="sort-icon">↕</span></th>
 *       <th class="sortable" data-sort="5" data-sort-type="num">Mindestrang <span class="sort-icon">↕</span></th>
 *       <th>Aktionen</th>                        <!-- ohne .sortable = nicht sortierbar -->
 *     </tr></thead>
 *     <tbody> … </tbody>
 *   </table>
 *
 * Sortiert wird über den **sichtbaren Zellentext** — das Markup ist damit die einzige Quelle,
 * und Spalten, die aus mehreren Spans bestehen (z. B. Garage mit Rot-Markierung für unbekannte
 * ids), funktionieren ohne Zusatzattribute.
 *
 * Die Styles (`.sortable`, `.sort-icon`, `.sort-active`) stehen in `components.css` und werden
 * von `head-admin` geladen — hier wird kein CSS erzeugt.
 *
 * Bedienung: der Kopfinhalt wandert bei der Initialisierung in einen echten `<button>`, das `<th>`
 * traegt `aria-sort`. Das Markup der Seiten bleibt davon unberuehrt.
 *
 * ⚠️ Es gibt zwei ältere Kopien derselben Logik: `faction-list.js` und `support-activity.js`.
 * Diese Datei ist die geteilte Fassung; wer an einer der beiden Seiten arbeitet, sollte sie
 * hierher umziehen, statt eine vierte Variante anzulegen.
 */
(function () {
    'use strict';

    /**
     * Leere Zellen landen **immer unten**, in beiden Richtungen. Ein „—" oben in der Liste ist
     * nie das, was jemand sucht — auch nicht beim Umdrehen der Sortierung.
     */
    function isEmpty(v) {
        return v === '' || v === '—' || v === '-';
    }

    /*
     * Der Knopf soll aussehen wie der Spaltenkopf, in dem er sitzt — dafuer muessen die
     * Browser-Vorgaben fuer `<button>` (eigener Font, Rahmen, Hintergrund, Zentrierung) weichen.
     * `font:inherit` uebernimmt dabei genau den Grad des `<th>`, drueckt die Typo-Hierarchie
     * also nicht flach. `width:100%` haelt die Klickflaeche so gross wie bisher.
     * Kein `outline:none` — der Fokusring aus `te-base.css` muss sichtbar bleiben.
     */
    var BTN_CSS = 'display:inline-flex;align-items:center;width:100%;padding:0;border:0;' +
                  'background:none;color:inherit;font:inherit;text-align:left;cursor:pointer;';

    /**
     * Macht die Spaltenkoepfe tastaturbedienbar.
     *
     * Warum ein echter `<button>` und nicht `role="button"` am `<th>`: der Knopf bringt Fokus,
     * Enter **und** Leertaste von selbst mit — samt der Feinheit, dass Enter auf keydown und die
     * Leertaste auf keyup ausloest und dabei die Seite nicht wegscrollt. Ein `role="button"` am
     * `<th>` wuerde ausserdem dessen Zellen-Rolle ueberschreiben, und dann weiss niemand mehr,
     * zu welcher Spalte die Sortierung gehoert.
     *
     * Der Knopf entsteht hier in JS statt im Markup, weil ohne JS gar nicht sortiert wird — ein
     * Knopf im HTML wuerde dann etwas versprechen, was niemand einloest.
     *
     * Der Klick-Handler bleibt am `<th>`: der Klick aus dem Knopf blubbert dorthin, und die
     * Zellen-Polsterung neben dem Knopf bleibt fuer die Maus weiter empfindlich.
     */
    function wrapInButton(th) {
        if (th.querySelector('button.sort-btn')) return; // doppelte Initialisierung ueberstehen
        var btn = document.createElement('button');
        btn.type = 'button';
        btn.className = 'sort-btn';
        btn.style.cssText = BTN_CSS;
        while (th.firstChild) btn.appendChild(th.firstChild);
        th.appendChild(btn);
        th.setAttribute('aria-sort', 'none');
    }

    function compare(av, bv, numeric) {
        if (numeric) {
            var an = parseFloat(av), bn = parseFloat(bv);
            if (!isNaN(an) && !isNaN(bn)) return an - bn;
        }
        // 'de' + numeric:true sortiert "Garage 2" vor "Garage 10" statt umgekehrt.
        return av.localeCompare(bv, 'de', { numeric: true, sensitivity: 'base' });
    }

    window.tableSortInit = function (tableId) {
        var table = document.getElementById(tableId);
        if (!table) return;
        var body = table.tBodies[0];
        if (!body) return;

        var headers = table.querySelectorAll('thead th.sortable');
        var activeCol = null;
        var asc = true;

        function sortBy(col, numeric) {
            // Nur echte Datenzeilen: die „keine Eintraege"-Zeile hat ein colspan und wuerde
            // sonst mitsortiert irgendwo in der Mitte landen.
            var rows = Array.prototype.filter.call(body.rows, function (r) {
                return r.cells.length > col && !r.cells[0].hasAttribute('colspan');
            });
            rows.sort(function (a, b) {
                var av = a.cells[col].textContent.trim();
                var bv = b.cells[col].textContent.trim();
                // Leerwerte bleiben unten — das Vorzeichen wird hier bewusst NICHT gedreht,
                // sonst stünden beim Umdrehen der Sortierung lauter „—" ganz oben.
                var ae = isEmpty(av), be = isEmpty(bv);
                if (ae || be) return (ae && be) ? 0 : (ae ? 1 : -1);
                var cmp = compare(av, bv, numeric);
                return asc ? cmp : -cmp;
            });
            rows.forEach(function (r) { body.appendChild(r); });
        }

        Array.prototype.forEach.call(headers, function (th) {
            wrapInButton(th);

            th.addEventListener('click', function () {
                var col = parseInt(th.dataset.sort, 10);
                if (isNaN(col)) return;
                var numeric = th.dataset.sortType === 'num';

                // Gleiche Spalte erneut = Richtung umdrehen, andere Spalte = wieder aufsteigend.
                asc = (activeCol === col) ? !asc : true;
                activeCol = col;

                Array.prototype.forEach.call(headers, function (other) {
                    var icon = other.querySelector('.sort-icon');
                    var active = other === th;
                    other.classList.toggle('sort-active', active);
                    if (icon) icon.textContent = active ? (asc ? '↑' : '↓') : '↕';
                    // Farbe und Pfeil sieht nur, wer sie sehen kann. `aria-sort` sagt dasselbe
                    // an — und wandert mit: immer genau eine Spalte meldet auf- oder absteigend.
                    other.setAttribute('aria-sort', !active ? 'none' : (asc ? 'ascending' : 'descending'));
                });

                sortBy(col, numeric);
            });
        });
    };
})();
