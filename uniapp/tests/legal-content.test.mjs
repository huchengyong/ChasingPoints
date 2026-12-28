import test from 'node:test'
import assert from 'node:assert/strict'
import { readFile } from 'node:fs/promises'
import { dirname, join } from 'node:path'
import { fileURLToPath } from 'node:url'

import { privacyPolicy, userAgreement } from '../subPages/agreement/legal-content.js'

const repoDir = dirname(dirname(dirname(fileURLToPath(import.meta.url))))
const textOf = (document) => document.sections.flatMap((section) => section.paragraphs).join('\n')

test('协议更新日期与官网保持一致', async () => {
  const website = await readFile(join(repoDir, 'website/data/legal.ts'), 'utf8')
  // 两份文档各自更新，官网按“隐私政策、用户协议”的顺序声明。
  const dates = [...website.matchAll(/updatedAt: '([^']+)'/g)].map((match) => match[1])
  assert.deepEqual(dates, [privacyPolicy.updatedAt, userAgreement.updatedAt])
})

test('协议包含运营主体、联系方式与举报处理时限', () => {
  for (const document of [privacyPolicy, userAgreement]) {
    assert.match(textOf(document), /上海点早早互联网络科技有限公司/)
    assert.match(textOf(document), /service@dianzaozao\.com/)
    assert.match(textOf(document), /设置 → 帮助、投诉与举报/)
  }
  assert.match(textOf(userAgreement), /24 小时内审核/)
})

test('隐私政策披露本端实际使用的权限、第三方服务与注销入口', () => {
  const text = textOf(privacyPolicy)
  for (const item of ['位置权限', '相机权限', '相册权限', '剪贴板', 'OpenID', '内容安全检测', '华为账号', '阿里云短信服务', '七牛云对象存储/CDN', '高德地图开放平台', 'IP 地址还用于限制短信发送频率和保障账号安全', '设置 → 注销账号']) {
    assert.ok(text.includes(item), `隐私政策缺少：${item}`)
  }
  assert.doesNotMatch(text, /Keychain|Keystore/, '原生端的凭据存储方式不适用于小程序')
})
