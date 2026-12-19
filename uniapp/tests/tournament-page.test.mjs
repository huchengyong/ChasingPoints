import test from 'node:test'
import assert from 'node:assert/strict'
import { readFileSync } from 'node:fs'
import { readPagesJson } from './helpers/pages-json.mjs'

const pageSource = readFileSync(
  new URL('../pages/tournament/index.vue', import.meta.url),
  'utf8'
)

const styleSource = readFileSync(
  new URL('../pages/tournament/index.scss', import.meta.url),
  'utf8'
)

test('tournament page reapplies theme on show for the native navigation bar', () => {
  assert.match(pageSource, /usePageTheme/)
  assert.match(pageSource, /const \{ isDarkMode \} = usePageTheme\(\)/)
  assert.doesNotMatch(pageSource, /useThemeStore|THEME_CHANGE_EVENT|applyNavigationBarTheme/)
})

test('tournament list and detail share --ui-* warm theme tokens with explicit dark-mode surfaces', () => {
  const themeSource = readFileSync(new URL('../pages/tournament/saixun-theme.scss', import.meta.url), 'utf8')
  const detailStyleSource = readFileSync(new URL('../subPages/tournament/detail.scss', import.meta.url), 'utf8')

  assert.match(themeSource, /@mixin saixun-theme-vars\s*\{[\s\S]*--sx-success-tint:/)
  assert.match(themeSource, /@mixin saixun-dark-theme-vars\s*\{[\s\S]*--sx-success-tint:/)
  assert.doesNotMatch(themeSource, /--sx-page:|--sx-card:|--sx-text:/)
  assert.match(styleSource, /@import '\.\/saixun-theme\.scss';[\s\S]*\.tournament-page\s*\{[\s\S]*@include saixun-theme-vars;[\s\S]*background:\s*#F7F4EC;[\s\S]*&\.dark-mode\s*\{[\s\S]*@include saixun-dark-theme-vars;[\s\S]*background:\s*#141109;/)
  assert.match(detailStyleSource, /@import '\.\.\/\.\.\/pages\/tournament\/saixun-theme\.scss';[\s\S]*\.detail-page\s*\{[\s\S]*@include saixun-theme-vars;[\s\S]*background:\s*#F7F4EC;[\s\S]*&\.dark-mode\s*\{[\s\S]*@include saixun-dark-theme-vars;[\s\S]*background:\s*#141109;/)
  assert.doesNotMatch(`${styleSource}${detailStyleSource}`, /var\(--sx-(?:page|card|subtle|text|border|brand|shadow)/)
  // 微信小程序 WXSS 不支持通配选择器
  assert.doesNotMatch(`${themeSource}${styleSource}${detailStyleSource}`, /(^|[\s,{])\*(\s|,|\{|::)/m)
})

test('tournament list filters by status tabs and action sheets without a custom bottom sheet', () => {
  assert.match(pageSource, /v-for="tab in STATUS_TABS"[\s\S]*@tap="selectStatus\(tab\.value\)"/)
  assert.match(pageSource, /const openYearSheet[\s\S]*uni\.showActionSheet/)
  assert.match(pageSource, /const openGameTypeSheet[\s\S]*uni\.showActionSheet/)
  assert.doesNotMatch(pageSource, /hideTabBar|showTabBar|SAIXUN_DATE_PRESETS|custom-date/)
  assert.match(pageSource, /buildSaiXunListSections\(list\.value\)/)
})

test('tournament list is the only tabbar registration and retired paths are gone', () => {
  const pagesConfig = readPagesJson()
  const pagePaths = pagesConfig.pages.map((page) => page.path)
  assert.ok(pagePaths.includes('pages/tournament/index'))
  assert.ok(pagePaths.includes('pages/social/index'))

  const tabPaths = pagesConfig.tabBar.list.map((item) => item.pagePath)
  assert.ok(tabPaths.includes('pages/tournament/index'))
  assert.ok(!tabPaths.includes('pages/social/index'))

  const tournamentPkg = pagesConfig.subPackages.find((pkg) => pkg.root === 'subPages/tournament')
  assert.deepEqual(tournamentPkg.pages.map((page) => page.path), ['create', 'detail', 'bracket'])
})

test('old social compat page is a lightweight redirect to the tournament tab', () => {
  const compatSource = readFileSync(new URL('../pages/social/index.vue', import.meta.url), 'utf8')
  assert.match(compatSource, /switchTab.*\/pages\/tournament\/index/)
  assert.doesNotMatch(compatSource, /loadEventNews|fetchData|saixun/)
})

test('home opens the tournament tab via switchTab and the user tab does not duplicate it', () => {
  const homeSource = readFileSync(new URL('../pages/index/index.vue', import.meta.url), 'utf8')
  assert.match(homeSource, /goTo\('\/pages\/tournament\/index', true\)/)
  assert.doesNotMatch(homeSource, /subPages\/tournament\/index/)

  const userSource = readFileSync(new URL('../pages/user/index.vue', import.meta.url), 'utf8')
  assert.doesNotMatch(userSource, /pages\/social\/index|subPages\/tournament\/index/)
})

test('filter merge preserves cross-filter state when year or date changes', () => {
  assert.match(pageSource, /\.\.\.filter\.value,[\s\S]*?\.\.\.nextFilter/)
})

test('filter change resets pagination to page 1', () => {
  assert.match(pageSource, /page\.value\s*=\s*1/)
  assert.match(pageSource, /list\.value\s*=\s*\[\]/)
  assert.match(pageSource, /total\.value\s*=\s*0/)
  assert.match(pageSource, /hasMore\.value\s*=\s*false/)
})

test('detail page offers ended / upcoming schedule tabs and forced pull-down refresh', () => {
  const detailSource = readFileSync(new URL('../subPages/tournament/detail.vue', import.meta.url), 'utf8')
  const pagesConfig = readPagesJson()
  const tournamentPkg = pagesConfig.subPackages.find((pkg) => pkg.root === 'subPages/tournament')
  const detailConfig = tournamentPkg.pages.find((page) => page.path === 'detail')

  assert.equal(detailConfig.style.enablePullDownRefresh, true)
  assert.match(detailSource, /onPullDownRefresh\(async \(\) => \{\s*await fetchDetail\(\{ force: true \}\)\s*uni\.stopPullDownRefresh\(\)/)
  assert.match(detailSource, /publicReadStore\.loadEventNewsView\(\{ event_id: eventNewsId\.value \}, \{ force \}\)/)
  // 轮次切换已移除，改为吸顶的状态栏目，每场比赛自带阶段名
  assert.doesNotMatch(detailSource, /round-tab|selectRound/)
  assert.match(detailSource, /<view class="schedule-tabs-bar">[\s\S]*v-for="tab in eventView\.scheduleTabs"[\s\S]*@tap="selectScheduleTab\(tab\.key\)"/)
  assert.match(detailSource, /v-for="day in visibleDays"/)
  assert.match(detailSource, /<text class="match-round">\{\{ match\.roundName \}\}<\/text>/)
  assert.match(detailSource, /onReachBottom\(\(\) => \{\s*if \(hasMoreScheduleMatches\.value\) scheduleRenderLimit\.value \+= SAIXUN_SCHEDULE_PAGE_SIZE/)
  assert.doesNotMatch(detailSource, /DEFAULT_EVENT_COVER/)
})

test('detail back preserves filter and scroll state via onShow guard', () => {
  assert.match(pageSource, /hasLoadedOnce\.value/)
  assert.match(pageSource, /uni\.navigateTo\(\{\s*url:\s*[^}]*subPages\/tournament\/detail/)
  assert.doesNotMatch(pageSource, /redirectTo[\s\S]*subPages\/tournament\/detail|reLaunch[\s\S]*subPages\/tournament\/detail/)
})

test('list and detail adhere to concise UI guidelines without redundant placeholders or duplicate back buttons', () => {
  const detailSource = readFileSync(new URL('../subPages/tournament/detail.vue', import.meta.url), 'utf8')

  assert.match(pageSource, /<view v-if="item\.highlight" class="feature-strip">/)
  assert.doesNotMatch(pageSource, /上拉加载更多|matchCountText|uni\.navigateBack/)
  assert.match(pageSource, /isCustomYear/)

  assert.match(detailSource, /v-if="eventView\.hasCustomCover"/)
  assert.doesNotMatch(detailSource, /上拉加载更多|返回上一页|empty-actions|matchCountText/)
  const tagsBlock = detailSource.match(/<view class="event-tags">([\s\S]*?)<\/view>/)?.[1] || ''
  assert.ok(tagsBlock)
  assert.doesNotMatch(tagsBlock, /sourceText/)
  assert.match(detailSource, /数据来源：\{\{\s*eventView\.sourceText\s*\}\}/)

  // 空态说明只写原因或下一步：不复述区域用途、不写与按钮去向不符的引导
  assert.doesNotMatch(pageSource, /新赛程公布后会第一时间更新|可以先看看即将开始的赛事/)
  assert.match(pageSource, /<text v-if="emptyCopy\.desc" class="state-text">/)
  assert.match(pageSource, /换个年份或球种看看/)
  assert.doesNotMatch(detailSource, /在此更新/)
  assert.match(detailSource, /赛程待公布/)
})
