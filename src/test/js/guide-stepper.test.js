// static/js/guide-stepper.js: the current step of the setup guide is scrolled into view. Run: node --test src/test/js/
'use strict';
const test = require('node:test');
const assert = require('node:assert/strict');
const path = require('node:path');

global.document = { addEventListener() {} };
const { centre } = require(path.join(__dirname, '../../main/resources/static/js/guide-stepper.js'));

function bar(stepLeft, stepWidth, clientWidth, scrollWidth) {
    const current = { offsetLeft: stepLeft, offsetWidth: stepWidth };
    return { clientWidth, scrollWidth, scrollLeft: 0, querySelector: () => current };
}

test('a later step on a narrow screen is moved into the middle of the bar', () => {
    const b = bar(298, 145, 350, 900);
    centre(b);
    assert.equal(b.scrollLeft, 298 - (350 - 145) / 2);
});

test('the bar stays as it is when everything fits or the first step is current', () => {
    const wide = bar(298, 145, 900, 900);
    centre(wide);
    assert.equal(wide.scrollLeft, 0);
    const first = bar(0, 145, 350, 900);
    centre(first);
    assert.equal(first.scrollLeft, 0);
});
