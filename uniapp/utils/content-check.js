let isWechatMiniProgram = false
// #ifdef MP-WEIXIN
isWechatMiniProgram = true
// #endif

/**
 * 小程序提交昵称、头像、附言等公开内容时附带 wx.login 凭证，后端据此调用微信内容安全检测。
 * 其他平台没有该凭证，原样返回；取不到凭证时抛错，不提交未经检测的内容。
 */
export const withWechatLoginCode = async (payload, uniApi) => {
  if (!isWechatMiniProgram) return payload
  const code = await new Promise((resolve) => {
    uniApi.login({ success: (result) => resolve(result?.code || ''), fail: () => resolve('') })
  })
  if (!code) throw new Error('微信校验失败，请重试')
  return { ...payload, wechat_login_code: code }
}
