function trim(value) {
	return typeof value === 'string' ? value.trim() : ''
}

export function resolveHuaweiCredential(loginResult = {}) {
	const authResult = loginResult?.authResult || {}
	const candidates = [
		{ credential: trim(loginResult.code), credentialType: 'authorization_code' },
		{ credential: trim(loginResult.authCode), credentialType: 'authorization_code' },
		{ credential: trim(authResult.authorizationCode), credentialType: 'authorization_code' },
		{ credential: trim(authResult.authorization_code), credentialType: 'authorization_code' },
		{ credential: trim(authResult.code), credentialType: 'authorization_code' },
		{ credential: trim(authResult.idToken), credentialType: 'id_token' },
		{ credential: trim(authResult.id_token), credentialType: 'id_token' },
		{ credential: trim(authResult.accessToken), credentialType: 'access_token' },
		{ credential: trim(authResult.access_token), credentialType: 'access_token' }
	]
	return candidates.find((item) => item.credential) || { credential: '', credentialType: '' }
}

export function buildHuaweiOAuthLoginPayload({ loginResult, userInfo, platform }) {
	const { credential, credentialType } = resolveHuaweiCredential(loginResult)
	if (!credential) {
		throw new Error('华为授权凭据缺失，请重试')
	}
	return {
		provider: 'huawei',
		credential,
		credential_type: credentialType,
		platform: trim(platform) || 'app-plus',
		nick_name: userInfo?.userInfo?.nickName || '',
		avatar_url: userInfo?.userInfo?.avatarUrl || ''
	}
}

export function buildHuaweiOAuthReauthPayload({ loginResult, platform }) {
	const { credential, credentialType } = resolveHuaweiCredential(loginResult)
	if (!credential) {
		throw new Error('华为授权凭据缺失，请重试')
	}
	return {
		provider: 'huawei',
		credential,
		credential_type: credentialType,
		platform: trim(platform) || 'app-plus'
	}
}

export async function requestHuaweiOAuthCredentials(uniApi, shouldContinue = () => true) {
	const loginResult = await new Promise((resolve, reject) => {
		uniApi.login({
			provider: 'huawei',
			success: resolve,
			fail: reject
		})
	})
	if (!shouldContinue()) {
		return null
	}

	// 昵称头像属于非必需资料，获取失败时降级为空，由后端生成默认昵称，避免阻断登录。
	let userInfo = null
	try {
		userInfo = await new Promise((resolve, reject) => {
			uniApi.getUserInfo({
				provider: 'huawei',
				success: resolve,
				fail: reject
			})
		})
	} catch (_) {
		userInfo = null
	}
	if (!shouldContinue()) {
		return null
	}

	const systemInfo = uniApi.getSystemInfoSync?.()
	return {
		loginResult,
		userInfo,
		platform: trim(systemInfo?.uniPlatform) || 'app-plus'
	}
}
