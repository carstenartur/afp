// SPDX-License-Identifier: MIT
import assert from 'node:assert/strict'
import {matchText} from '../../target/viewer/text-search.mjs'

assert.deepEqual(matchText('  Ku\u0308ste\n  Nord  ', 'küste NORD'), ['', 'Küste Nord', ''])
assert.deepEqual(matchText('Die Straße am Meer', 'STRASSE'), ['Die ', 'Straße', ' am Meer'])
assert.deepEqual(matchText('Fußweg zur STRAẞE', 'straße'), ['Fußweg zur ', 'STRAẞE', ''])
assert.deepEqual(matchText('Straße 9\tA [1]', '9 A'), ['Straße ', '9 A', ' [1]'])
assert.deepEqual(matchText('A .* B', '.*'), ['A ', '.*', ' B'])
assert.equal(matchText('A B', '.*'), null)
assert.equal(matchText('A B', '   '), null)
assert.deepEqual(matchText('ABC\u202eDEF', 'abc def'), ['', 'ABC DEF', ''])
assert.deepEqual(matchText('a <img> <img> b', '<img>'), ['a ', '<img>', ' <img> b'])
const [left, hit, right] = matchText('👍'.repeat(500)+'ä'+'🌊'.repeat(500), 'Ä')
assert.equal(hit,'ä')
assert.match(left, /^…👍{1,40}$/u)
assert.match(right, /^🌊{1,40}…$/u)
console.log('Page text normalization, matching and snippet bounds passed')
