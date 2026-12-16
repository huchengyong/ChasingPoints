import test from 'node:test'
import assert from 'node:assert/strict'
import { readFileSync } from 'node:fs'

const matchHistorySource = readFileSync(
  new URL('../subPages/user/matchHistory.vue', import.meta.url),
  'utf8'
)

test('match history referee list disables navigation and hides chevron for cancelled matches (status === 3)', () => {
  assert.match(matchHistorySource, /:class="\{ cancelled: item\.status === 3 \}"/)
  assert.match(matchHistorySource, /v-if="item\.status !== 3"\s+type="right"/)
  assert.match(matchHistorySource, /const handleRefereeDetail = \(item\) => \{\s*if \(!item \|\| item\.status === 3\) return\s*uni\.navigateTo/)
  assert.match(matchHistorySource, /\.referee-item\.cancelled\s*\{\s*opacity:\s*0\.6;/)
})
