import test from 'node:test'
import assert from 'node:assert/strict'
import fs from 'node:fs'
import path from 'node:path'

import { createPageHarness, createUniRecorder } from './helpers/page-harness.mjs'

const appRoot = path.resolve(new URL('..', import.meta.url).pathname)
const pagesJson = fs.readFileSync(path.join(appRoot, 'pages.json'), 'utf8')
const editProfileSource = fs.readFileSync(
  path.join(appRoot, 'subPages/user/editProfile.vue'),
  'utf8'
)

const GLOBAL_KEY = '__EDIT_PROFILE_PAGE__'

const harness = createPageHarness({
  pageFile: 'subPages/user/editProfile.vue',
  globalKey: GLOBAL_KEY,
  realModules: ['@/utils/content-check.js'],
  stubSources: {
    '@/utils/page-theme.js': `
import { ref } from 'vue'
export const usePageTheme = () => ({ isDarkMode: ref(false) })
`,
    '@/store/user.js': `export const useUserStore = () => globalThis.${GLOBAL_KEY}.user`,
    '@/api/user.js': `
export const getQiniuUploadToken = (...args) => globalThis.${GLOBAL_KEY}.api.getQiniuUploadToken(...args)
export const updateUserProfile = (...args) => globalThis.${GLOBAL_KEY}.api.updateUserProfile(...args)
`,
    '@/components/bindPhone.vue': `export default { template: '<view />' }`,
    '@/utils/settings-profile.js': `
export const prepareAvatarForUpload = async (filePath) => filePath
export const buildQiniuAvatarObjectKey = () => 'avatars/1/test.jpg'
export const formatSettingsPhone = (phone) => phone || ''
export const getFileExtensionFromPath = () => '.jpg'
export const normalizeQiniuUploadTokenResponse = (res) => res
export const uploadAvatarToQiniu = async ({ key }) => ({ key })
export const normalizeQiniuUploadResult = ({ domain, key }) => domain + key
`,
    '@/utils/user-profile.js': `export const resolveAvatarUrl = (avatar) => avatar || ''`
  }
})

test('pages register the standalone edit profile route', () => {
  assert.match(pagesJson, /"root":\s*"subPages\/user"[\s\S]*?"path":\s*"editProfile"[\s\S]*?"navigationBarTitleText":\s*"编辑资料"/)
})

test('edit profile supports platform avatar selection, aria-label, and current profile fields', () => {
  assert.match(editProfileSource, /open-type="chooseAvatar"/)
  assert.match(editProfileSource, /chooseavatar/)
  assert.match(editProfileSource, /拍照/)
  assert.match(editProfileSource, /从手机相册选择/)
  assert.match(editProfileSource, /昵称/)
  assert.match(editProfileSource, /手机号/)
  assert.match(editProfileSource, /上传中/)
  const matches = editProfileSource.match(/aria-label="更换头像"/g) || []
  assert.equal(matches.length, 2)
})

test('edit profile does not submit or prefill fallback nickname when real nickname is empty', async () => {
  const { reactive } = await harness.vueRuntimePromise
  const updates = []
  const recorder = createUniRecorder()
  const context = {
    user: reactive({
      userInfo: { id: 1, nickname: '', phone: '', avatar: '' },
      needBindPhone: false,
      updateUserInfo(patch) { Object.assign(this.userInfo, patch) },
      updateNickname(nickname) { this.userInfo.nickname = nickname }
    }),
    api: {
      getQiniuUploadToken: async () => ({
        uploadUrl: 'https://upload.test/',
        uploadToken: 'tok',
        key: 'avatars/1/a.jpg',
        domain: 'https://cdn.example.com/'
      }),
      updateUserProfile: async (payload) => {
        updates.push(payload)
        return { success: true, user_info: { ...context.user.userInfo, ...payload } }
      }
    }
  }

  const page = await harness.mountPage({ context, uni: recorder.uni })
  try {
    // 展示仍兜底为「用户」，但两个头像控件都有 aria-label
    assert.match(page.wrapper.text(), /用户/)
    assert.equal(page.wrapper.find('button.avatar-picker-wechat').attributes('aria-label'), '更换头像')
    assert.equal(page.wrapper.find('view.avatar-picker:not(.avatar-picker-wechat)').attributes('aria-label'), '更换头像')

    // 点昵称行打开弹窗时，空昵称应预填空字符串而不是「用户」
    await page.wrapper.findAll('.profile-row')[0].trigger('click')
    const input = page.wrapper.find('input.modal-input')
    assert.equal(input.element.value, '')

    // 微信头像选择上传时，应提交空字符串 nickname，避免把「用户」写回服务端
    await page.wrapper.find('button.avatar-picker-wechat').trigger('chooseavatar', {
      detail: { avatarUrl: '/tmp/avatar.jpg' }
    })
    await page.flushPromises()
    assert.deepEqual(updates, [{ nickname: '', avatar: 'https://cdn.example.com/avatars/1/a.jpg', wechat_login_code: 'login-code' }])

    // 真实存在昵称时，预填并提交真实昵称
    context.user.userInfo.nickname = '九球王'
    await page.flushPromises()
    await page.wrapper.findAll('.profile-row')[0].trigger('click')
    assert.equal(page.wrapper.find('input.modal-input').element.value, '九球王')
    await page.wrapper.find('button.avatar-picker-wechat').trigger('chooseavatar', {
      detail: { avatarUrl: '/tmp/avatar2.jpg' }
    })
    await page.flushPromises()
    assert.deepEqual(updates[1], { nickname: '九球王', avatar: 'https://cdn.example.com/avatars/1/a.jpg', wechat_login_code: 'login-code' })
  } finally {
    await page.cleanup()
  }
})
