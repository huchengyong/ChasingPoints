import test from 'node:test'
import assert from 'node:assert/strict'
import { existsSync, readFileSync, readdirSync } from 'node:fs'
import { join } from 'node:path'
import { fileURLToPath } from 'node:url'

const appRoot = fileURLToPath(new URL('..', import.meta.url))
const repoRoot = fileURLToPath(new URL('../../', import.meta.url))

// Legacy cool blue-black and off-token dark values that must not serve as page/card/input/modal surfaces.
const PROHIBITED_SURFACES = [
  '#101922', '#0f172a', '#0f1720', '#1e293b', '#0b1120', '#0c141d',
  '#1e2a3a', '#2c3e50', '#121212', '#191413', '#241f1d'
]

// Files that legitimately keep a cool dark canvas for posters/media overlays rather than page surfaces.
const ALLOWED_SURFACE_FILES = new Set([
  'subPages/match/shareResult.vue'
])

const listFiles = (dir) => {
  const results = []
  for (const entry of readdirSync(dir, { withFileTypes: true })) {
    // 其他测试并行运行时会在根目录建立并删除以点开头的临时目录。
    if (entry.name === 'node_modules' || entry.name === 'unpackage' || entry.name.startsWith('.')) continue
    const full = join(dir, entry.name)
    if (entry.isDirectory()) {
      results.push(...listFiles(full))
    } else if (/\.(scss|vue)$/.test(entry.name)) {
      results.push(full)
    }
  }
  return results
}

test('root DESIGN.md is the canonical public UI standard', () => {
  const designPath = join(repoRoot, 'DESIGN.md')
  assert.equal(existsSync(designPath), true, 'DESIGN.md should exist at repo root')

  const source = readFileSync(designPath, 'utf8')
  for (const section of ['适用范围', '品牌原则', '颜色 Token', '亮暗主题', '组件规范', '响应式与可访问性', '页面验收清单', '视觉 QA 矩阵']) {
    assert.match(source, new RegExp(section), `DESIGN.md should contain the "${section}" section`)
  }
})

test('App exposes the canonical semantic token set', () => {
  const appSource = readFileSync(join(appRoot, 'App.vue'), 'utf8')
  const tokens = [
    '--ui-brand-primary',
    '--ui-brand-strong',
    '--ui-surface-page',
    '--ui-surface-card',
    '--ui-surface-subtle',
    '--ui-text-primary',
    '--ui-text-secondary',
    '--ui-border-default',
    '--ui-success',
    '--ui-warning',
    '--ui-danger',
    '--ui-info',
    '--ui-radius-lg',
    '--ui-shadow-primary'
  ]
  for (const token of tokens) {
    assert.match(appSource, new RegExp(`${token}\\s*:`), `App.vue should define ${token}`)
  }
})

test('legacy cool blue-black surfaces do not reappear as foundational backgrounds', () => {
  const offenders = []
  for (const file of listFiles(appRoot)) {
    const relative = file.replace(appRoot, '').replaceAll('\\', '/')
    if (ALLOWED_SURFACE_FILES.has(relative)) continue

    const source = readFileSync(file, 'utf8')
    // SCSS 变量也要检查：页面常把深色表面先定义成 `$bg-dark` 再引用。
    const declarations = [
      ...(source.match(/background(?:-color)?\s*:[^;{}]+/g) || []),
      ...(source.match(/\$[\w-]+\s*:[^;{}]+/g) || [])
    ]
    for (const declaration of declarations) {
      const hit = PROHIBITED_SURFACES.find((color) => declaration.toUpperCase().includes(color.toUpperCase()))
      if (hit) {
        offenders.push(`${relative} -> ${declaration.trim()}`)
        break
      }
    }
  }

  assert.deepEqual(offenders, [], 'prohibited cool surfaces found:\n' + offenders.join('\n'))
})

const extractStyleBlocks = (filePath, source) => {
  if (!filePath.endsWith('.vue')) return [source]
  const blocks = []
  const re = /<style[^>]*>([\s\S]*?)<\/style>/g
  let m
  while ((m = re.exec(source)) !== null) blocks.push(m[1])
  return blocks
}

const stripCssComments = (css) =>
  css.replace(/\/\*[\s\S]*?\*\//g, '').replace(/\/\/[^\n]*/g, '')

const parseFlatRules = (css) => {
  const clean = stripCssComments(css)
  const rules = []
  const stack = []
  let buf = ''
  for (let i = 0; i < clean.length; i += 1) {
    const ch = clean[i]
    if (ch === '{') {
      const sel = buf.trim().replace(/\s+/g, ' ')
      buf = ''
      stack.push({ sel, decls: [] })
    } else if (ch === '}') {
      if (buf.trim() && stack.length) stack[stack.length - 1].decls.push(buf.trim())
      buf = ''
      if (stack.length) {
        const popped = stack.pop()
        const fullSel = [...stack.map((s) => s.sel), popped.sel].join(' > ')
        const declStr = popped.decls.join(' ')
        if (declStr) rules.push({ sel: fullSel, decl: declStr })
      }
    } else if (ch === ';') {
      buf += ch
      if (stack.length) {
        stack[stack.length - 1].decls.push(buf.trim())
        buf = ''
      }
    } else {
      buf += ch
    }
  }
  return rules
}

// 品牌金 #E0AE12 配白字只有 2.05:1，达不到 DESIGN.md 9.1 的 4.5:1，金底按钮与选中态统一用 brand-on-primary 深色字。
// 名次奖牌与身份徽章按 DESIGN.md 3.2 单独约定，不属于按钮，排除在外。
const NON_BUTTON_GOLD_SELECTOR = /medal|rank-badge|rank-num|badge|avatar-text|winner-me|member-tier-current/

test('brand gold buttons and active tabs use the brand-on-primary token instead of white text', () => {
  const goldSolidBgRe =
    /background(?:-color)?\s*:[^;]*(?:#(?:E0AE12|F0C542|D9A617|BB8400|C69200|E5B928|F7D86A|F59E0B|F4C430)|--ui-brand-primary|--ui-brand-gradient|\$primary-color|\$brand\b)/i
  const darkHeroRe = /#(?:3C2B08|2B2210|1E180D|241C0B|191308|141109|1B170F)/i
  const onPrimaryRe = /^var\(--ui-brand-on-primary\)(?:\s*!important)?$/i
  const offenders = []

  for (const file of listFiles(appRoot)) {
    const relative = file.replace(appRoot, '').replaceAll('\\', '/')
    const source = readFileSync(file, 'utf8')
    for (const css of extractStyleBlocks(file, source)) {
      for (const { sel, decl } of parseFlatRules(css)) {
        if (NON_BUTTON_GOLD_SELECTOR.test(sel)) continue
        const bgs = decl.match(/background(?:-color)?\s*:[^;]+/gi) || []
        const hasSolidGold = bgs.some(
          (bg) => goldSolidBgRe.test(bg) && !/background(?:-color)?\s*:\s*rgba\(/i.test(bg)
        )
        const isDarkHero = bgs.some((bg) => darkHeroRe.test(bg))
        if (!hasSolidGold || isDarkHero) continue
        const colorMatch = decl.match(/(?:^|[;\s])color\s*:\s*([^;]+)/i)
        if (colorMatch && !onPrimaryRe.test(colorMatch[1].trim())) {
          offenders.push(`${relative} [${sel}] -> color: ${colorMatch[1].trim()}`)
        }
      }
    }
  }

  assert.deepEqual(offenders, [], 'brand gold background without brand-on-primary text found:\n' + offenders.join('\n'))
})

const findStyleRule = (relative, selector) => {
  const file = join(appRoot, relative)
  const rule = extractStyleBlocks(file, readFileSync(file, 'utf8'))
    .flatMap((css) => parseFlatRules(css))
    .find(({ sel }) => sel === selector)
  assert.ok(rule, `${relative} should define ${selector}`)
  return rule.decl
}

// 首页给品牌金起了别名，签到按钮的文字颜色写在子元素上，上面的同规则扫描都看不到。
test('home and venue check-in buttons use the brand-on-primary token on brand gold', () => {
  for (const [relative, selector] of [
    ['pages/index/index.scss', '.play-btn'],
    ['subPages/venue/detail.scss', '.checkin-primary-text']
  ]) {
    assert.match(findStyleRule(relative, selector), /(?:^|[;\s])color\s*:\s*var\(--ui-brand-on-primary\)/, `${relative} ${selector}`)
  }
})

test('season report keeps the selected game tab gold in dark mode', () => {
  // 暗色块给普通标签设了半透明底色，选中态不重写背景就会变成深底深字。
  const activeTab = '.report-page > &.dark-mode > .game-type-tab > &.active'
  assert.match(findStyleRule('subPages/season/report.vue', activeTab), /background\s*:\s*var\(--ui-brand-primary\)/)
  assert.match(findStyleRule('subPages/season/report.vue', `${activeTab} > text`), /color\s*:\s*var\(--ui-brand-on-primary\)/)
})

test('stats page numbers and small text follow the theme tokens', () => {
  // 这些选择器嵌套深，写死浅色文字会压过页面顶部的暗色规则，变成黑底黑字。
  for (const [selector, token] of [
    ['.stats-grid > .stat-item > .stat-value', '--ui-text-primary'],
    ['.rank-summary > .rank-meta > .meta-item > .meta-value', '--ui-text-primary'],
    ['.duration-grid > .duration-item > .duration-value', '--ui-text-primary'],
    ['.opponent-list > .opponent-item > .tier-name', '--ui-text-secondary'],
    ['.stats-calendar > .calendar-cell > .calendar-result-row', '--ui-text-secondary']
  ]) {
    assert.match(findStyleRule('subPages/user/statsDetail.vue', selector), new RegExp(`(?:^|[;\\s])color\\s*:\\s*var\\(${token}\\)`), selector)
  }
})

test('off-token blue CTAs, cool slate glass bars, and off-token gold button gradients do not reappear', () => {
  const forbiddenPatterns = [
    { label: 'blue primary button/accent #2563eb/#1d4ed8', re: /#(?:2563eb|1d4ed8)\b/i },
    { label: 'cool blue sky card #e0f2fe/#bae6fd', re: /#(?:e0f2fe|bae6fd)\b/i },
    { label: 'cool slate surface rgba(248, 250, 252 / 244, 247, 251)', re: /rgba\(\s*(?:248,\s*250,\s*252|244,\s*247,\s*251)/i },
    { label: 'cool dark/slate surface rgba(15, 23, 18 / 100, 116, 139)', re: /rgba\(\s*(?:15,\s*23,\s*18|100,\s*116,\s*139)\b/i },
    { label: 'off-token bright yellow button gradient #F0C542 -> #C69200', re: /linear-gradient\([^)]*#F0C542[^)]*#C69200/i },
    { label: 'off-token gold gradient #E0AE12 -> #C69200', re: /linear-gradient\([^)]*#E0AE12[^)]*#C69200/i },
    { label: 'off-token amber button gradient #E0AE12 -> #F59E0B', re: /linear-gradient\([^)]*#E0AE12[^)]*#F59E0B/i },
    { label: 'off-token yellow CTA gradient #e5b928 -> #c99700', re: /linear-gradient\([^)]*#e5b928[^)]*#c99700/i }
  ]
  const offenders = []

  for (const file of listFiles(appRoot)) {
    const relative = file.replace(appRoot, '').replaceAll('\\', '/')
    if (ALLOWED_SURFACE_FILES.has(relative)) continue
    const source = readFileSync(file, 'utf8')
    for (const css of extractStyleBlocks(file, source)) {
      const clean = stripCssComments(css)
      for (const { label, re } of forbiddenPatterns) {
        if (re.test(clean)) {
          offenders.push(`${relative} -> ${label}`)
        }
      }
    }
  }

  assert.deepEqual(offenders, [], 'off-token CTA or cool surface patterns found:\n' + offenders.join('\n'))
})

test('refresh error banners use danger semantics instead of brand gold, and bronze badges avoid warning orange', () => {
  const offenders = []

  for (const file of listFiles(appRoot)) {
    const relative = file.replace(appRoot, '').replaceAll('\\', '/')
    const source = readFileSync(file, 'utf8')
    for (const css of extractStyleBlocks(file, source)) {
      for (const { sel, decl } of parseFlatRules(css)) {
        if (/\.refresh-error-banner\b/.test(sel) && /(?:224,\s*174,\s*18|#8a5b00|#C69200|#F0C542)/i.test(decl)) {
          offenders.push(`${relative} [${sel}] uses brand gold for error banner`)
        }
        if (/(?:\.top-3|\.rank-badge\.bronze)\b/.test(sel) && /(?:249,\s*115,\s*22|#fed7aa|#c2410c|#fdba74|#a16207)/i.test(decl)) {
          offenders.push(`${relative} [${sel}] uses warning orange or off-token bronze`)
        }
      }
    }
  }

  assert.deepEqual(offenders, [], 'semantic color violations found:\n' + offenders.join('\n'))
})

test('stylesheets follow mini-program-safe selectors without :disabled pseudo-class or wildcard *', () => {
  const offenders = []

  for (const file of listFiles(appRoot)) {
    const relative = file.replace(appRoot, '').replaceAll('\\', '/')
    const source = readFileSync(file, 'utf8')
    for (const css of extractStyleBlocks(file, source)) {
      const mpWeixinCss = css.replace(/\/\*\s*#ifndef\s+MP-WEIXIN\s*\*\/[\s\S]*?\/\*\s*#endif\s*\*\//g, '')
      const clean = stripCssComments(mpWeixinCss)
      if (/(?:&|button|\.[a-zA-Z0-9_-]+)\s*:disabled\b/.test(clean)) {
        offenders.push(`${relative} -> uses :disabled pseudo-class instead of [disabled]`)
      }
      if (/(?:^|[,{\s>~+])\*(?=[\s,{:]|::before|::after)/m.test(clean)) {
        offenders.push(`${relative} -> uses wildcard * selector`)
      }
    }
  }

  assert.deepEqual(offenders, [], 'unsafe WXSS selectors found:\n' + offenders.join('\n'))
})

const extractShowModalOptionBlocks = (source) => {
  const blocks = []
  const callRe = /uni\.showModal\s*\(\s*\{/g
  let match
  while ((match = callRe.exec(source)) !== null) {
    const start = match.index + match[0].length - 1
    let depth = 0
    let quote = ''
    for (let i = start; i < source.length; i += 1) {
      const ch = source[i]
      if (quote) {
        if (ch === '\\') {
          i += 1
        } else if (ch === quote) {
          quote = ''
        }
        continue
      }
      if (ch === '\'' || ch === '"' || ch === '`') {
        quote = ch
        continue
      }
      if (ch === '{') depth += 1
      else if (ch === '}') {
        depth -= 1
        if (depth === 0) {
          blocks.push(source.slice(start + 1, i))
          break
        }
      }
    }
  }
  return blocks
}

test('showModal literal confirmText and cancelText stay within four characters across app', () => {
  const targetDirs = ['pages', 'subPages', 'components', 'utils']
  const listModalScanFiles = (dir) => {
    const results = []
    for (const entry of readdirSync(dir, { withFileTypes: true })) {
      const full = join(dir, entry.name)
      if (entry.isDirectory()) {
        results.push(...listModalScanFiles(full))
      } else if (/\.(vue|js)$/.test(entry.name)) {
        results.push(full)
      }
    }
    return results
  }

  const offenders = []
  for (const dirName of targetDirs) {
    const dirPath = join(appRoot, dirName)
    if (!existsSync(dirPath)) continue
    for (const file of listModalScanFiles(dirPath)) {
      const relative = file.replace(appRoot, '').replaceAll('\\', '/').replace(/^\//, '')
      const source = readFileSync(file, 'utf8')
      for (const block of extractShowModalOptionBlocks(source)) {
        for (const field of ['confirmText', 'cancelText']) {
          const literal = block.match(new RegExp(`${field}\\s*:\\s*(['"\`])([^'"\`\\n]+)\\1`))
          if (!literal) continue
          const text = literal[2]
          if (!text.includes('${') && text.length > 4) {
            offenders.push(`${relative} -> ${field}: "${text}" (${text.length} chars)`)
          }
        }
      }
    }
  }

  assert.deepEqual(offenders, [], 'showModal button text longer than 4 chars:\n' + offenders.join('\n'))
})

test('challengeWaiting secondary-btn declares brand-on-primary color directly on the button rule', () => {
  const scss = readFileSync(join(appRoot, 'subPages/match/challengeWaiting.scss'), 'utf8')
  const secondaryRule = parseFlatRules(scss).find(({ sel }) => /(?:^| > )\.secondary-btn$/.test(sel))
  assert.ok(secondaryRule, 'challengeWaiting.scss should define .secondary-btn')
  assert.match(
    secondaryRule.decl,
    /(?:^|[;\s])color\s*:\s*var\(--ui-brand-on-primary\)/i,
    '.secondary-btn should declare color: var(--ui-brand-on-primary) directly instead of relying only on nested text'
  )
})
