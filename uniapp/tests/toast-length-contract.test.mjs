import test from 'node:test'
import assert from 'node:assert/strict'
import { readFileSync, readdirSync } from 'node:fs'
import { join, relative } from 'node:path'
import { fileURLToPath } from 'node:url'
import { compileScript, compileTemplate, parse } from '@vue/compiler-sfc'
import { buildPostReviewSuccessCopy } from '../utils/social-review.js'

const appRoot = fileURLToPath(new URL('..', import.meta.url))
const SKIP_DIRS = new Set(['node_modules', 'unpackage', 'dist', 'tests', 'cdn-assets', 'static'])
const MAX_ICON_TOAST_CHARS = 7

// 已核对的动态成功提示：分别对应 social-review.js 与后端 bindPhone / wechatMiniBindPhone（仅返回「绑定成功」「账号已合并」）。
const VERIFIED_DYNAMIC_TITLES = new Set([
  'subPages/social/postCreate.vue::successCopy.toast',
  "pages/login/login.vue::payload?.message || '绑定成功'",
  "subPages/user/editProfile.vue::payload?.message || '绑定成功'"
])

const listSourceFiles = (dir, out = []) => {
  for (const entry of readdirSync(dir, { withFileTypes: true })) {
    if (entry.name.startsWith('.') || SKIP_DIRS.has(entry.name)) continue
    const full = join(dir, entry.name)
    if (entry.isDirectory()) listSourceFiles(full, out)
    else if (/\.(vue|js|mjs|ts|jsx|tsx)$/.test(entry.name)) out.push(full)
  }
  return out
}

const skipString = (src, start) => {
  const quote = src[start]
  for (let i = start + 1; i < src.length; i++) {
    if (src[i] === '\\') { i++; continue }
    if (src[i] === quote) return i
  }
  return src.length - 1
}

const skipComment = (src, start) => {
  if (src[start + 1] === '/') {
    const nl = src.indexOf('\n', start + 2)
    return nl === -1 ? src.length - 1 : nl
  }
  if (src[start + 1] === '*') {
    const end = src.indexOf('*/', start + 2)
    return end === -1 ? src.length - 1 : end + 1
  }
  return -1
}

const extractBalanced = (src, openIdx, openChar, closeChar) => {
  let depth = 0
  for (let i = openIdx; i < src.length; i++) {
    const ch = src[i]
    if (ch === "'" || ch === '"' || ch === '`') { i = skipString(src, i); continue }
    if (ch === '/') {
      const next = skipComment(src, i)
      if (next !== -1) { i = next; continue }
    }
    if (ch === openChar) depth++
    else if (ch === closeChar && --depth === 0) return src.slice(openIdx, i + 1)
  }
  return null
}

const splitTopLevel = (src, delimiter) => {
  const parts = []
  let depth = 0
  let start = 0
  for (let i = 0; i < src.length; i++) {
    const ch = src[i]
    if (ch === "'" || ch === '"' || ch === '`') { i = skipString(src, i); continue }
    if (ch === '/') {
      const next = skipComment(src, i)
      if (next !== -1) { i = next; continue }
    }
    if (ch === '(' || ch === '{' || ch === '[') depth++
    else if (ch === ')' || ch === '}' || ch === ']') depth--
    else if (depth === 0 && ch === delimiter) {
      parts.push(src.slice(start, i))
      start = i + 1
    }
  }
  parts.push(src.slice(start))
  return parts
}

const readObjectProps = (objLiteral) => {
  const inner = objLiteral.slice(1, -1)
  const props = {}
  for (const raw of splitTopLevel(inner, ',')) {
    const entry = raw.trim()
    if (!entry) continue
    const match = entry.match(/^([A-Za-z_$][\w$]*)\s*:\s*([\s\S]+)$/)
    if (match) props[match[1]] = match[2].trim()
  }
  return props
}

const unwrapParens = (expr) => {
  let current = expr.trim()
  while (current.startsWith('(') && current.endsWith(')')) {
    if (extractBalanced(current, 0, '(', ')') !== current) break
    current = current.slice(1, -1).trim()
  }
  return current
}

const parseStringLiteral = (expr) => {
  const trimmed = expr.trim()
  if ((trimmed.startsWith("'") && trimmed.endsWith("'")) || (trimmed.startsWith('"') && trimmed.endsWith('"'))) {
    if (skipString(trimmed, 0) === trimmed.length - 1) {
      return trimmed.slice(1, -1).replace(/\\(.)/g, '$1')
    }
  }
  return null
}

const collectLiteralBranches = (expr) => {
  const trimmed = unwrapParens(expr)
  const literal = parseStringLiteral(trimmed)
  if (literal !== null) return [literal]

  let depth = 0
  let qIdx = -1
  let ternaryDepth = 0
  for (let i = 0; i < trimmed.length; i++) {
    const ch = trimmed[i]
    if (ch === "'" || ch === '"' || ch === '`') { i = skipString(trimmed, i); continue }
    if (ch === '(' || ch === '{' || ch === '[') depth++
    else if (ch === ')' || ch === '}' || ch === ']') depth--
    else if (depth === 0) {
      if (ch === '?' && trimmed[i - 1] !== '?' && trimmed[i + 1] !== '.' && trimmed[i + 1] !== '?') {
        if (qIdx === -1) qIdx = i
        ternaryDepth++
      } else if (ch === ':' && ternaryDepth > 0) {
        ternaryDepth--
        if (ternaryDepth === 0 && qIdx !== -1) {
          const left = collectLiteralBranches(trimmed.slice(qIdx + 1, i))
          const right = collectLiteralBranches(trimmed.slice(i + 1))
          return left && right ? [...left, ...right] : null
        }
      }
    }
  }
  return null
}

const extractScriptBlocks = (fullPath, content) => {
  if (!fullPath.endsWith('.vue')) return [content]
  const { descriptor } = parse(content, { filename: fullPath })
  return [descriptor.script?.content, descriptor.scriptSetup?.content].filter(Boolean)
}

const findShowToastCalls = (code) => {
  const calls = []
  const re = /\b(?:uni|uniApi|wx)\.showToast\s*\(/g
  for (let i = 0; i < code.length; i++) {
    const ch = code[i]
    if (ch === "'" || ch === '"' || ch === '`') { i = skipString(code, i); continue }
    if (ch === '/') {
      const next = skipComment(code, i)
      if (next !== -1) { i = next; continue }
    }
    re.lastIndex = i
    const match = re.exec(code)
    if (match && match.index === i) {
      const openParen = match.index + match[0].length - 1
      const callArgs = extractBalanced(code, openParen, '(', ')')
      if (callArgs) calls.push(callArgs.slice(1, -1).trim())
      i = openParen
    }
  }
  return calls
}

test('微信小程序带图标的 showToast 文案不超过 7 个字且不直接透传长 message', () => {
  const postToast = buildPostReviewSuccessCopy().toast
  assert.ok([...postToast].length <= MAX_ICON_TOAST_CHARS, `发帖成功提示超长: ${postToast}`)

  const violations = []
  let checkedIconToasts = 0

  for (const fullPath of listSourceFiles(appRoot)) {
    const rel = relative(appRoot, fullPath).replaceAll('\\', '/')
    const content = readFileSync(fullPath, 'utf8')
    for (const block of extractScriptBlocks(fullPath, content)) {
      for (const arg of findShowToastCalls(block)) {
        if (!arg.startsWith('{')) continue
        const props = readObjectProps(arg)
        const icon = props.icon ? parseStringLiteral(props.icon) : 'success'
        if (icon === 'none' && !props.image) continue

        checkedIconToasts++
        const titleExpr = (props.title || '').replace(/\s+/g, ' ').trim()
        if (VERIFIED_DYNAMIC_TITLES.has(`${rel}::${titleExpr}`)) continue

        const branches = collectLiteralBranches(titleExpr)
        if (!branches) {
          violations.push(`${rel}: 带图标 Toast 使用了未校验的动态文案 -> ${titleExpr}`)
          continue
        }
        for (const text of branches) {
          if ([...text].length > MAX_ICON_TOAST_CHARS) {
            violations.push(`${rel}: 「${text}」长度为 ${[...text].length}，超过 ${MAX_ICON_TOAST_CHARS} 字`)
          }
        }
      }
    }
  }

  assert.ok(checkedIconToasts >= 35, `预期至少扫描到 35 处带图标 Toast，实际为 ${checkedIconToasts}`)
  assert.deepEqual(violations, [])
})

test('本次修改的球馆、凭证、消息、约球、追分值与活力页面 SFC 可正常编译', () => {
  const files = [
    'subPages/venue/submit.vue',
    'components/matchVitalityChaseCard.vue',
    'pages/message/index.vue',
    'subPages/match/challengeWaiting.vue',
    'subPages/user/chasePoints.vue',
    'subPages/user/vitalityCenter.vue'
  ]
  for (const rel of files) {
    const full = join(appRoot, rel)
    const { descriptor, errors } = parse(readFileSync(full, 'utf8'), { filename: full })
    assert.equal(errors.length, 0, `${rel} parse 失败`)
    assert.doesNotThrow(() => compileScript(descriptor, { id: rel }), `${rel} script 编译失败`)
    const tpl = compileTemplate({ source: descriptor.template.content, filename: full, id: rel })
    assert.equal(tpl.errors.length, 0, `${rel} template 编译失败`)
  }
})
