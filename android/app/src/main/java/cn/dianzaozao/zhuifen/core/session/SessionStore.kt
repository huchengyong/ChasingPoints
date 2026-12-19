package cn.dianzaozao.zhuifen.core.session

import cn.dianzaozao.zhuifen.core.network.ApiClient
import cn.dianzaozao.zhuifen.core.network.ApiError
import cn.dianzaozao.zhuifen.core.network.HttpMethod
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.DeserializationStrategy
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationStrategy
import kotlinx.serialization.serializer

class SessionStore(
    val api: ApiClient = ApiClient(),
    private val credentialStore: CredentialStore,
) {
    private val stateLock = Any()

    private val _user = MutableStateFlow<UserInfo?>(null)
    val user: StateFlow<UserInfo?> = _user.asStateFlow()

    private val _isRestoring = MutableStateFlow(false)
    val isRestoring: StateFlow<Boolean> = _isRestoring.asStateFlow()

    private val _restoreError = MutableStateFlow<String?>(null)
    val restoreError: StateFlow<String?> = _restoreError.asStateFlow()

    /** 被动会话失效提示；每个认证代次最多设置一次，由界面确认后清除。 */
    private val _sessionExpiredNotice = MutableStateFlow<String?>(null)
    val sessionExpiredNotice: StateFlow<String?> = _sessionExpiredNotice.asStateFlow()

    /** 已验证资料的身份；退出、切号或重新登录都会改变代次，即使用户 ID 相同。 */
    private val _identity = MutableStateFlow<SessionIdentity?>(null)
    val identity: StateFlow<SessionIdentity?> = _identity.asStateFlow()

    val currentIdentity: SessionIdentity?
        get() = _identity.value

    @Volatile
    var sessionInvalidationCount: Int = 0
        private set

    private var credentials: Credentials? = credentialStore.load()
    private var authGeneration: Int = 0
    private var activeRefresh: CompletableDeferred<Credentials>? = null
    private var didAttemptRestore: Boolean = false

    suspend fun sendSms(phone: String, scene: String = "login") {
        api.post<SendSmsRequest, SendSmsResponse>(
            path = "/api/auth/send-sms",
            body = SendSmsRequest(phone = phone, scene = scene),
        )
    }

    /** 只提交 `nickname`，成功且返回匹配当前身份的完整资料后才回写共享会话。 */
    suspend fun updateNickname(rawNickname: String) {
        val nickname = normalizedNickname(rawNickname)
        nicknameValidationMessage(nickname)?.let { throw SessionError.InvalidNickname(it) }

        val (currentUser, generation) = synchronized(stateLock) {
            val u = _user.value
            if (u == null || u.status != 1) throw SessionError.SignedOut
            u to authGeneration
        }
        val body = api.json.encodeToString(
            UpdateProfileRequest.serializer(),
            UpdateProfileRequest(nickname = nickname),
        ).encodeToByteArray()

        try {
            val response: UpdateProfileResponse = authorizedRequest(
                path = "/api/user/profile",
                method = HttpMethod.POST,
                body = body,
            )
            synchronized(stateLock) {
                if (authGeneration != generation) throw SessionError.Changed
                val updated = response.userInfo
                if (updated == null || updated.id != currentUser.id || updated.status != 1) {
                    throw SessionError.InvalidResponse
                }
                setUserLocked(updated)
            }
        } catch (error: Throwable) {
            // 退出或切号后的迟到响应不能作为当前身份的反馈。
            val changed = synchronized(stateLock) { authGeneration != generation }
            if (changed) throw SessionError.Changed
            throw error
        }
    }

    /** 提交当前昵称与新头像地址，成功且返回匹配当前身份的完整资料后回写共享会话。 */
    suspend fun updateAvatar(avatarUrl: String) {
        val (currentUser, generation) = synchronized(stateLock) {
            val u = _user.value
            if (u == null || u.status != 1) throw SessionError.SignedOut
            u to authGeneration
        }
        val body = UpdateAvatarRequest(nickname = currentUser.nickname, avatar = avatarUrl)

        try {
            val response: UpdateProfileResponse = authorizedPost("/api/user/profile", body)
            synchronized(stateLock) {
                if (authGeneration != generation) throw SessionError.Changed
                val updated = response.userInfo
                if (updated == null || updated.id != currentUser.id || updated.status != 1) {
                    throw SessionError.InvalidResponse
                }
                setUserLocked(updated)
            }
        } catch (error: Throwable) {
            val changed = synchronized(stateLock) { authGeneration != generation }
            if (changed) throw SessionError.Changed
            throw error
        }
    }

    /** 注销账号（短信复核）。成功后清理本机会话，不产生被动失效提示。 */
    suspend fun deleteAccount(smsCode: String) {
        val generation = synchronized(stateLock) {
            if (_user.value == null || credentials == null) throw SessionError.SignedOut
            authGeneration
        }
        val body = DeleteAccountRequest(
            confirmText = "注销账号",
            verifyType = "sms",
            smsCode = smsCode,
        )

        try {
            val response: DeleteAccountResponse = authorizedPost("/api/user/account/delete", body)
            synchronized(stateLock) {
                if (authGeneration != generation) throw SessionError.Changed
                if (!response.success) {
                    throw ApiError(
                        message = response.message ?: "注销失败，请重试",
                        kind = ApiError.Kind.BUSINESS,
                    )
                }
                clearSessionLocked()
                _sessionExpiredNotice.value = null
            }
        } catch (error: Throwable) {
            val changed = synchronized(stateLock) { authGeneration != generation }
            if (changed) throw SessionError.Changed
            throw error
        }
    }

    suspend fun login(phone: String, code: String) {
        val startedGeneration = synchronized(stateLock) { authGeneration }
        val response: LoginResponse = api.post(
            path = "/api/auth/login",
            body = LoginRequest(phone = phone, smsCode = code),
        )
        synchronized(stateLock) {
            if (startedGeneration != authGeneration) throw SessionError.Changed
            val userInfo = response.userInfo
            if (response.accessToken.isEmpty() ||
                response.refreshToken.isEmpty() ||
                userInfo == null ||
                userInfo.status != 1
            ) {
                throw SessionError.InvalidResponse
            }

            // 先持久化再发布会话：写入失败时保持此前的会话状态。
            val next = Credentials(
                accessToken = response.accessToken,
                refreshToken = response.refreshToken,
            )
            credentialStore.save(next)
            authGeneration += 1
            cancelActiveRefreshLocked()
            credentials = next
            setUserLocked(userInfo)
            _restoreError.value = null
            _sessionExpiredNotice.value = null
        }
    }

    fun logout() {
        synchronized(stateLock) {
            clearSessionLocked()
            _sessionExpiredNotice.value = null
        }
    }

    fun acknowledgeSessionExpired() {
        synchronized(stateLock) {
            _sessionExpiredNotice.value = null
        }
    }

    suspend fun restore() {
        val shouldProceed = synchronized(stateLock) {
            if (didAttemptRestore) {
                false
            } else {
                didAttemptRestore = true
                true
            }
        }
        if (!shouldProceed) return
        loadUser()
    }

    suspend fun retryRestore() {
        loadUser()
    }

    suspend inline fun <reified Response> authorizedRequest(
        path: String,
        method: HttpMethod = HttpMethod.GET,
        body: ByteArray? = null,
    ): Response = authorizedRequest(
        path = path,
        method = method,
        body = body,
        deserializer = api.json.serializersModule.serializer<Response>(),
    )

    /** 后续页面统一走此入口，401 时单飞刷新令牌并且只重放一次。 */
    suspend fun <Response> authorizedRequest(
        path: String,
        method: HttpMethod = HttpMethod.GET,
        body: ByteArray? = null,
        deserializer: DeserializationStrategy<Response>,
    ): Response {
        val (original, generation) = synchronized(stateLock) {
            val creds = credentials ?: throw SessionError.SignedOut
            creds to authGeneration
        }

        return try {
            val value = api.request(
                path = path,
                method = method,
                body = body,
                bearerToken = original.accessToken,
                deserializer = deserializer,
            )
            ensureCurrent(generation)
            value
        } catch (error: ApiError) {
            if (!error.isUnauthorized) throw error
            ensureCurrent(generation)
            if (error.isSessionInvalid) {
                synchronized(stateLock) {
                    if (authGeneration != generation) throw SessionError.Changed
                    invalidateSessionLocked()
                }
                throw error
            }

            try {
                val current = synchronized(stateLock) {
                    if (authGeneration != generation) throw SessionError.Changed
                    val latest = credentials
                    if (latest != null && latest.refreshToken != original.refreshToken) {
                        latest
                    } else {
                        null
                    }
                } ?: refresh(original, generation)

                ensureCurrent(generation)
                val replayed = api.request(
                    path = path,
                    method = method,
                    body = body,
                    bearerToken = current.accessToken,
                    deserializer = deserializer,
                )
                ensureCurrent(generation)
                replayed
            } catch (retryError: ApiError) {
                synchronized(stateLock) {
                    if (generation != authGeneration) throw SessionError.Changed
                    // 刷新明确失效或重放后仍 401：清理当前会话，不再刷新或重放。
                    if (retryError.isSessionInvalid || retryError.isUnauthorized) {
                        invalidateSessionLocked()
                    }
                }
                throw retryError
            }
        }
    }

    suspend inline fun <reified Body, reified Response> authorizedPost(
        path: String,
        body: Body,
    ): Response = authorizedPost(
        path = path,
        body = body,
        serializer = api.json.serializersModule.serializer<Body>(),
        deserializer = api.json.serializersModule.serializer<Response>(),
    )

    /** 需要登录的写请求：请求体按 snake_case 编码后走 authorizedRequest。 */
    suspend fun <Body, Response> authorizedPost(
        path: String,
        body: Body,
        serializer: SerializationStrategy<Body>,
        deserializer: DeserializationStrategy<Response>,
    ): Response {
        val encoded = api.json.encodeToString(serializer, body).encodeToByteArray()
        return authorizedRequest(
            path = path,
            method = HttpMethod.POST,
            body = encoded,
            deserializer = deserializer,
        )
    }

    suspend inline fun <reified Response> optionalAuthRequest(
        path: String,
        method: HttpMethod = HttpMethod.GET,
        body: ByteArray? = null,
    ): Response = optionalAuthRequest(
        path = path,
        method = method,
        body = body,
        deserializer = api.json.serializersModule.serializer<Response>(),
    )

    /**
     * 访客也能访问的接口：有凭据时走 authorizedRequest（带 token、同样的刷新与失效规则），
     * 没有凭据时不带 Authorization 直接请求。
     */
    suspend fun <Response> optionalAuthRequest(
        path: String,
        method: HttpMethod = HttpMethod.GET,
        body: ByteArray? = null,
        deserializer: DeserializationStrategy<Response>,
    ): Response {
        val guestGeneration = synchronized(stateLock) {
            if (credentials == null) authGeneration else null
        }
        if (guestGeneration != null) {
            val value = api.request(
                path = path,
                method = method,
                body = body,
                bearerToken = null,
                deserializer = deserializer,
            )
            // 访客结果不带个性化字段，登录后的页面不能复用。
            ensureCurrent(guestGeneration)
            return value
        }
        return authorizedRequest(
            path = path,
            method = method,
            body = body,
            deserializer = deserializer,
        )
    }

    private suspend fun refresh(old: Credentials, generation: Int): Credentials {
        val existing: CompletableDeferred<Credentials>?
        val leaderDeferred: CompletableDeferred<Credentials>?

        synchronized(stateLock) {
            if (generation != authGeneration) throw SessionError.Changed
            val latest = credentials
            if (latest != null && latest.refreshToken != old.refreshToken) {
                return latest
            }
            val currentTask = activeRefresh
            if (currentTask != null) {
                existing = currentTask
                leaderDeferred = null
            } else {
                val created = CompletableDeferred<Credentials>()
                activeRefresh = created
                existing = null
                leaderDeferred = created
            }
        }

        if (existing != null) {
            return existing.await()
        }

        val deferred = leaderDeferred!!
        return try {
            val response: RefreshResponse = api.post(
                path = "/api/auth/refresh-token",
                body = RefreshRequest(refreshToken = old.refreshToken),
            )
            val updated = synchronized(stateLock) {
                if (generation != authGeneration || credentials?.refreshToken != old.refreshToken) {
                    throw SessionError.Changed
                }
                if (response.accessToken.isEmpty() || response.refreshToken.isEmpty()) {
                    throw SessionError.InvalidResponse
                }
                val next = Credentials(
                    accessToken = response.accessToken,
                    refreshToken = response.refreshToken,
                )
                credentialStore.save(next)
                credentials = next
                if (activeRefresh === deferred) {
                    activeRefresh = null
                }
                next
            }
            deferred.complete(updated)
            updated
        } catch (error: Throwable) {
            synchronized(stateLock) {
                if (activeRefresh === deferred) {
                    activeRefresh = null
                }
            }
            deferred.completeExceptionally(error)
            throw error
        }
    }

    private suspend fun loadUser() {
        val generation = synchronized(stateLock) {
            if (credentials == null || _user.value != null || _isRestoring.value) return
            _isRestoring.value = true
            _restoreError.value = null
            authGeneration
        }

        try {
            val response: UserInfoResponse = authorizedRequest("/api/user/info")
            val userInfo = response.userInfo ?: throw SessionError.InvalidResponse
            synchronized(stateLock) {
                if (generation != authGeneration) return
                setUserLocked(userInfo)
            }
        } catch (_: SessionError.Changed) {
            return
        } catch (e: CancellationException) {
            throw e
        } catch (error: Throwable) {
            // 暂时性故障保留凭据，仅展示可重试的错误；明确失效已由授权入口清理。
            synchronized(stateLock) {
                if (generation == authGeneration && credentials != null) {
                    _restoreError.value = error.message ?: ApiClient.GENERIC_BUSINESS_MESSAGE
                }
            }
        } finally {
            synchronized(stateLock) {
                _isRestoring.value = false
            }
        }
    }

    private fun ensureCurrent(generation: Int) {
        synchronized(stateLock) {
            if (generation != authGeneration) throw SessionError.Changed
        }
    }

    private fun setUserLocked(userInfo: UserInfo?) {
        _user.value = userInfo
        _identity.value = if (userInfo != null && userInfo.status == 1) {
            SessionIdentity(userId = userInfo.id, generation = authGeneration)
        } else {
            null
        }
    }

    private fun cancelActiveRefreshLocked() {
        val task = activeRefresh
        activeRefresh = null
        task?.completeExceptionally(SessionError.Changed)
    }

    private fun clearSessionLocked() {
        authGeneration += 1
        cancelActiveRefreshLocked()
        credentials = null
        setUserLocked(null)
        _restoreError.value = null
        credentialStore.delete()
    }

    /** 仅用于明确认证失效：清理当前代次，并保证每个代次只提示一次。 */
    private fun invalidateSessionLocked() {
        if (_user.value == null && credentials == null) return
        clearSessionLocked()
        sessionInvalidationCount += 1
        _sessionExpiredNotice.value = "登录状态已失效，请重新登录"
    }

    @Serializable
    private data class SendSmsRequest(
        val phone: String,
        val scene: String,
    )

    @Serializable
    private data class SendSmsResponse(
        val message: String = "",
    )

    @Serializable
    private data class LoginRequest(
        val phone: String,
        val smsCode: String,
    )

    @Serializable
    private data class LoginResponse(
        val accessToken: String,
        val refreshToken: String,
        val userInfo: UserInfo? = null,
    )

    @Serializable
    private data class RefreshRequest(
        val refreshToken: String,
    )

    @Serializable
    private data class RefreshResponse(
        val accessToken: String = "",
        val refreshToken: String = "",
    )

    @Serializable
    private data class UserInfoResponse(
        val userInfo: UserInfo? = null,
    )

    @Serializable
    private data class UpdateProfileRequest(
        val nickname: String,
    )

    @Serializable
    private data class UpdateAvatarRequest(
        val nickname: String,
        val avatar: String,
    )

    @Serializable
    private data class UpdateProfileResponse(
        val userInfo: UserInfo? = null,
    )

    @Serializable
    private data class DeleteAccountRequest(
        val confirmText: String,
        val verifyType: String,
        val smsCode: String,
    )

    @Serializable
    private data class DeleteAccountResponse(
        val success: Boolean,
        val message: String? = null,
    )

    companion object {
        /** 与服务端 `UpdateUserProfile` 对齐：去除两端空白后按 Unicode code point 数（Go rune）校验 2–12。 */
        fun normalizedNickname(raw: String): String = raw.trim()

        fun nicknameValidationMessage(raw: String): String? {
            val nickname = normalizedNickname(raw)
            if (nickname.isEmpty()) return "请输入昵称"
            val count = nickname.codePointCount(0, nickname.length)
            if (count !in 2..12) return "昵称长度需要在2-12个字符之间"
            return null
        }
    }
}
