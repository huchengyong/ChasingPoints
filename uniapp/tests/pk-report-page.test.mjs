import test from 'node:test'
import assert from 'node:assert/strict'
import { readFileSync } from 'node:fs'

test('pk report page keeps compliance-safe share actions and removes post publishing entry', () => {
  const source = readFileSync(new URL('../subPages/social/pkReport.vue', import.meta.url), 'utf8')
  const style = readFileSync(new URL('../subPages/social/pkReport.scss', import.meta.url), 'utf8')

  assert.match(source, /buildPkReportHero/)
  assert.match(source, /getH2HOverview\(\{ \.\.\.buildRequestParams\(\), page_size: 5 \}\)/)
  assert.doesNotMatch(source, /getH2HStats\(|getH2HHistory\(/)
  assert.match(source, /buildPkEvidenceList/)
  assert.match(source, /copyShareSummary/)
  assert.match(source, /buildShareSummary/)
  assert.match(source, /savePoster/)
  assert.match(source, /:disabled="!statsData\.total_matches \|\| posterLoading"/)
  assert.match(source, /:disabled="!statsData\.total_matches"/)
  assert.match(source, /aria-label="PK 报表海报"/)
  assert.match(source, /请稍候/)
  assert.match(source, /复制分享文案/)
  assert.match(style, /\[disabled\]/)
  assert.doesNotMatch(source, /发到动态|PK报表/)
  assert.doesNotMatch(source, /v-for="item in recentMatches".*trend-item/s)
})
