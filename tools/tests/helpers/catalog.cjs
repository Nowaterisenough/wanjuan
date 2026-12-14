const assert = require('node:assert/strict');
const sources = require('../../../tests/shareBookSource.json');
// Only the fragments needed to exercise older imported formats. Never merge these into sources.
const retired = require('../fixtures/retired-rules.json');

function byUrl(url) {
  const matches = sources.filter(source => source.bookSourceUrl === url);
  assert.equal(matches.length, 1, `Expected exactly one source for ${url}`);
  return matches[0];
}

module.exports = { sources, byUrl, retired };
