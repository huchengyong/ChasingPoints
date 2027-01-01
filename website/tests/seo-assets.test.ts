import { readFileSync } from 'node:fs'
import { resolve } from 'node:path'
import { describe, expect, it } from 'vitest'

describe('seo assets', () => {
  it('includes the download route in sitemap.xml', () => {
    const sitemap = readFileSync(resolve(import.meta.dirname, '../public/sitemap.xml'), 'utf8')

    expect(sitemap).toContain('/download')
  })

  it('keeps the scan entry page out of sitemap.xml', () => {
    const sitemap = readFileSync(resolve(import.meta.dirname, '../public/sitemap.xml'), 'utf8')

    expect(sitemap).not.toContain('/go')
  })

  it('uses the production www.zhuifen.cn host in static seo assets', () => {
    const sitemap = readFileSync(resolve(import.meta.dirname, '../public/sitemap.xml'), 'utf8')
    const robots = readFileSync(resolve(import.meta.dirname, '../public/robots.txt'), 'utf8')

    expect(sitemap).toContain('https://www.zhuifen.cn/')
    expect(sitemap).not.toContain('https://example.com')
    expect(robots).toContain('Sitemap: https://www.zhuifen.cn/sitemap.xml')
    expect(robots).not.toContain('https://example.com')
  })

  it('declares Android App Links for the release signing certificate', () => {
    const raw = readFileSync(resolve(import.meta.dirname, '../public/.well-known/assetlinks.json'), 'utf8')
    const statements = JSON.parse(raw)

    expect(Array.isArray(statements)).toBe(true)
    expect(statements).toEqual([
      {
        relation: ['delegate_permission/common.handle_all_urls'],
        target: {
          namespace: 'android_app',
          package_name: 'android.dianzaozao.zhuifen',
          sha256_cert_fingerprints: [
            '89:40:01:70:22:40:DD:B2:88:11:2F:C7:13:68:65:48:8A:8F:33:A7:E4:B8:86:27:AF:8F:90:0B:EE:93:49:2A',
          ],
        },
      },
    ])
  })

  it('declares iOS Universal Links for the registered bundle ID', () => {
    const raw = readFileSync(resolve(import.meta.dirname, '../public/.well-known/apple-app-site-association'), 'utf8')
    const association = JSON.parse(raw)

    expect(association).toEqual({
      applinks: {
        details: [
          {
            appIDs: ['BBFNTFR58V.ios.dianzaozao.zhuifen'],
            components: [
              { '/': '/go' },
              { '/': '/go/*' },
            ],
          },
        ],
      },
    })
  })
})
