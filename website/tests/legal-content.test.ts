import { existsSync } from 'node:fs'
import { resolve } from 'node:path'
import { describe, expect, it } from 'vitest'
import { privacyPolicy, userAgreement } from '../data/legal'

describe('legal content', () => {
  it('keeps updated dates for both legal documents', () => {
    expect(privacyPolicy.updatedAt).toBe('2027年1月1日')
    expect(userAgreement.updatedAt).toBe('2026年12月22日')
  })

  it('contains operator, permission, third-party, and deletion disclosures', () => {
    const privacyText = [privacyPolicy.intro, ...privacyPolicy.sections.flatMap((section) => section.paragraphs)].join('\n')
    const agreementText = [userAgreement.intro, ...userAgreement.sections.flatMap((section) => section.paragraphs)].join('\n')

    expect(privacyText).toContain('上海点早早互联网络科技有限公司')
    expect(privacyText).toContain('service@dianzaozao.com')
    expect(privacyText).toContain('位置权限')
    expect(privacyText).toContain('最近到访')
    expect(privacyText).toContain('不公开经纬度和实时位置')
    expect(privacyText).toContain('相机权限')
    expect(privacyText).toContain('相册权限')
    expect(privacyText).toContain('阿里云短信服务')
    expect(privacyText).toContain('七牛云对象存储/CDN')
    expect(privacyText).toContain('Apple 系统地图服务')
    expect(privacyText).toContain('IP 地址还用于限制短信发送频率和保障账号安全')
    expect(privacyText).toContain('设置 → 注销账号')
    expect(agreementText).toContain('上海点早早互联网络科技有限公司')
    expect(agreementText).toContain('service@dianzaozao.com')
  })

  it('contains at least one section in each document', () => {
    expect(privacyPolicy.sections.length).toBeGreaterThan(0)
    expect(userAgreement.sections.length).toBeGreaterThan(0)
  })

  it('has route files for download, privacy, agreement, and contact pages', () => {
    const pageDir = resolve(import.meta.dirname, '../pages')

    expect(existsSync(resolve(pageDir, 'download.vue'))).toBe(true)
    expect(existsSync(resolve(pageDir, 'privacy.vue'))).toBe(true)
    expect(existsSync(resolve(pageDir, 'agreement.vue'))).toBe(true)
    expect(existsSync(resolve(pageDir, 'contact.vue'))).toBe(true)
  })
})
