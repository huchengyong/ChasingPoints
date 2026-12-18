import { readFileSync, readdirSync } from 'node:fs'
import { join, resolve } from 'node:path'
import { describe, expect, it } from 'vitest'

const websiteRoot = resolve(import.meta.dirname, '..')
const stylesSource = readFileSync(join(websiteRoot, 'assets/styles/main.css'), 'utf8')

// Core brand, off-token semantic, and cool slate literals that must not be hardcoded in components or pages.
const CORE_LITERALS = ['#d9a617', '#bb8400', '#9f6c00', '#1f1a10', '#fff7e1', '#16794c', '#b42318', '#0f172a', '#f8fafc', '#2563eb']

const SHARED_COMPONENTS = [
  'SiteHeader.vue',
  'SiteFooter.vue',
  'HeroSection.vue',
  'PageHero.vue',
  'FeatureGrid.vue',
  'ScenarioCards.vue',
  'FaqList.vue',
  'DownloadPanel.vue',
  'LegalArticle.vue'
]

const PUBLIC_PAGES = [
  'index.vue',
  'download.vue',
  'coming-soon.vue',
  'contact.vue',
  'agreement.vue',
  'privacy.vue',
  'go/index.vue'
]

const REQUIRED_TOKENS = [
  '--ui-brand-primary',
  '--ui-brand-strong',
  '--ui-brand-gradient-start',
  '--ui-brand-gradient-end',
  '--ui-brand-tint',
  '--ui-surface-page',
  '--ui-surface-card',
  '--ui-surface-subtle',
  '--ui-surface-accent',
  '--ui-text-primary',
  '--ui-text-secondary',
  '--ui-text-muted',
  '--ui-text-on-accent',
  '--ui-border-default',
  '--ui-success',
  '--ui-warning',
  '--ui-danger',
  '--ui-info',
  '--ui-radius-sm',
  '--ui-radius-md',
  '--ui-radius-lg',
  '--ui-radius-xl',
  '--ui-radius-pill',
  '--ui-shadow-soft',
  '--ui-shadow-primary',
  '--ui-shadow-card'
]

describe('website UI token contract', () => {
  it('defines the canonical semantic token set in main.css', () => {
    for (const token of REQUIRED_TOKENS) {
      expect(stylesSource).toContain(`${token}:`)
    }
  })

  it('keeps the body background and text on the semantic surface tokens', () => {
    expect(stylesSource).toMatch(/background:\s*var\(--ui-surface-page\)/)
    expect(stylesSource).toMatch(/color:\s*var\(--ui-text-primary\)/)
  })

  it('migrated components and pages do not hardcode core brand, cool slate, or off-token semantic literals', () => {
    const offenders: string[] = []
    const targets = [
      ...SHARED_COMPONENTS.map((file) => `components/${file}`),
      ...PUBLIC_PAGES.map((file) => `pages/${file}`)
    ]
    for (const relPath of targets) {
      const source = readFileSync(join(websiteRoot, relPath), 'utf8')
      for (const literal of CORE_LITERALS) {
        if (source.toLowerCase().includes(literal.toLowerCase())) {
          offenders.push(`${relPath} -> ${literal}`)
        }
      }
    }
    expect(offenders).toEqual([])
  })

  it('keeps public pages aligned on 1120px content width and contact submit CTA on brand primary', () => {
    for (const page of PUBLIC_PAGES) {
      const source = readFileSync(join(websiteRoot, 'pages', page), 'utf8')
      if (source.includes('.page-shell')) {
        expect(source, `pages/${page} should use 1120px page shell`).toContain('min(1120px, calc(100vw - 32px))')
      }
    }

    const contactSource = readFileSync(join(websiteRoot, 'pages/contact.vue'), 'utf8')
    expect(contactSource).toMatch(/\.feedback-form button\s*\{[\s\S]*background:\s*var\(--ui-brand-primary\)/)
    expect(stylesSource).toMatch(/:focus-visible\s*\{/)
    expect(stylesSource).toMatch(/overflow-x:\s*clip/)
  })

  it('exposes a reusable primary CTA primitive', () => {
    expect(stylesSource).toMatch(/\.ui-cta\s*\{/)
    expect(stylesSource).toMatch(/var\(--ui-brand-gradient-start\)/)
  })
})
