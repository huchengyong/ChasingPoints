package cn.dianzaozao.zhuifen.core.session

import kotlinx.serialization.Serializable

@Serializable
data class UserInfo(
    val id: Long,
    val phone: String,
    val nickname: String,
    val avatar: String,
    val status: Int,
    val createdAt: String,
)

@Serializable
data class Credentials(
    val accessToken: String,
    val refreshToken: String,
)

/** 只读身份快照：异步读取据此判断结果是否仍属于发起时的账号与认证代次。 */
data class SessionIdentity(
    val userId: Long,
    val generation: Int,
)

sealed class SessionError(override val message: String) : Exception(message) {
    data object SignedOut : SessionError("登录状态已变更")
    data object Changed : SessionError("登录状态已变更")
    data object InvalidResponse : SessionError("服务器返回的登录信息不完整")
    data class InvalidNickname(override val message: String) : SessionError(message)
}
