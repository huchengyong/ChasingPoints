import test from 'node:test'
import assert from 'node:assert/strict'
import { readFileSync } from 'node:fs'

const source = readFileSync(new URL('../pages/ranking/index.vue', import.meta.url), 'utf8')

test('ranking empty state keeps only the title and the start-match action', () => {
  assert.match(source, /暂无排行数据/)
  assert.doesNotMatch(source, /快去对战提升排名/)
  assert.match(source, /发起PK/)
})

test('unranked my-ranking card says it once and matches the home wording', () => {
  assert.doesNotMatch(source, /未记录榜单分数|该模式对局/)
  assert.match(source, /'打一场排位赛即可上榜'/)
  assert.match(source, /<text v-if="myRanking\.rank > 0" class="my-score">/)
})

test('win rate uses the same "胜率 N%" format on podium and list', () => {
  assert.doesNotMatch(source, /胜率:/)
  assert.match(source, /class="item-winrate">胜率 \{\{ item\.win_rate \}\}%/)
})
