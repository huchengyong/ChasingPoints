/**
 * 认证相关 API
 */

import { post } from '@/utils/request.js'

/**
 * 发送短信验证码
 * @param {String} phone 手机号
 * @param {String} scene 场景 login/bind/delete_account
 * @returns {Promise}
 */
export const sendSms = (phone, scene = 'login') => {
	return post('/api/auth/send-sms', { phone, scene })
}

/**
 * 用户登录（短信验证码登录）
 * @param {Object} data 登录数据
 * @param {String} data.phone 手机号
 * @param {String} data.sms_code 短信验证码
 * @returns {Promise}
 */
export const login = (data) => {
	return post('/api/auth/login', data)
}

/**
 * OAuth 登录
 * @param {Object} data OAuth登录数据
 * @param {String} data.provider 提供商 (huawei)
 * @param {String} data.credential Provider短期授权凭据
 * @param {String} data.credential_type 凭据类型 authorization_code/id_token/access_token
 * @param {String} data.platform 平台 (app-plus)
 * @param {String} data.nick_name 昵称
 * @param {String} data.avatar_url 头像URL
 * @returns {Promise}
 */
export const loginByOauth = (data) => {
	// 页面按错误类型给出登录专用提示，不叠加请求层的通用网络失败 toast。
	return post('/api/auth/login-by-oauth', data, { silent: true })
}

/**
 * 微信小程序一键登录
 * @param {String} code uni.login 返回的短期凭证
 * @param {String} phoneCode getPhoneNumber 返回的短期凭证；传入后同一次请求完成手机号绑定
 * @returns {Promise}
 */
export const wechatMiniLogin = (code, phoneCode = '') => {
	const data = phoneCode ? { code, phone_code: phoneCode } : { code }
	// 页面按错误类型给出登录专用提示，不叠加请求层的通用网络失败 toast。
	return post('/api/auth/wechat-mini-login', data, { silent: true })
}

/**
 * 刷新登录态
 * @param {String} refreshToken 刷新令牌
 * @returns {Promise}
 */
export const refreshToken = (refreshToken) => {
	return post('/api/auth/refresh-token', { refresh_token: refreshToken })
}

/**
 * 绑定手机号
 * @param {String} phone 手机号
 * @param {String} smsCode 短信验证码
 * @returns {Promise}
 */
export const bindPhone = (phone, smsCode) => {
	return post('/api/auth/bind-phone', { phone, sms_code: smsCode })
}

/**
 * 微信小程序绑定手机号
 * @param {String} code getPhoneNumber 返回的短期凭证
 * @returns {Promise}
 */
export const wechatMiniBindPhone = (code) => {
	return post('/api/auth/wechat-mini-bind-phone', { code })
}

export default {
	sendSms,
	login,
	loginByOauth,
	wechatMiniLogin,
	refreshToken,
	bindPhone,
	wechatMiniBindPhone
}
